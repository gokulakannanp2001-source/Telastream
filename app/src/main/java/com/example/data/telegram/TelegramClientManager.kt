package com.example.data.telegram

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.FileDownloadState
import com.example.data.model.TelegramAuthState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

class TelegramClientManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Initializing)
    val authState: StateFlow<TelegramAuthState> = _authState.asStateFlow()

    private val _fileUpdates = MutableSharedFlow<FileDownloadState>(extraBufferCapacity = 256)
    val fileUpdates: SharedFlow<FileDownloadState> = _fileUpdates.asSharedFlow()

    private val _fileCache = MutableStateFlow<Map<Int, FileDownloadState>>(emptyMap())
    val fileCache: StateFlow<Map<Int, FileDownloadState>> = _fileCache.asStateFlow()

    private val clientMutex = Mutex()

    @Volatile
    private var client: Client? = null

    @Volatile
    private var clientGeneration: Long = 0L

    @Volatile
    private var sentParamsForGen: Long = -1L

    @Volatile
    private var lastRawAuthState: TdApi.AuthorizationState? = null

    @Volatile
    private var closeDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var closingForRestart = false

    @Volatile
    var currentUserId: Long = 0L
        private set

    private val credPrefs by lazy {
        context.getSharedPreferences("telegram_api_credentials", Context.MODE_PRIVATE)
    }

    val apiId: Int
        get() {
            val saved = credPrefs.getInt("custom_api_id", 0)
            if (saved > 0) return saved
            return BuildConfig.TELEGRAM_API_ID.trim().toIntOrNull() ?: 0
        }

    val apiHash: String
        get() {
            val saved = credPrefs.getString("custom_api_hash", null)?.trim()
            if (!saved.isNullOrBlank()) return saved
            return BuildConfig.TELEGRAM_API_HASH.trim()
        }

    val hasValidCredentials: Boolean
        get() = apiId > 0 && apiHash.isNotBlank() && apiHash != "YOUR_TELEGRAM_API_HASH"

    fun saveCredentialsAndInitialize(id: Int, hash: String) {
        credPrefs.edit()
            .putInt("custom_api_id", id)
            .putString("custom_api_hash", hash.trim())
            .apply()
        initialize(forceRestart = true)
    }

    fun initialize(forceRestart: Boolean = false) {
        if (!hasValidCredentials) {
            _authState.value = TelegramAuthState.CredentialsMissing
            return
        }
        // Fast path: reuse live singleton session immediately on Activity/ViewModel recreation
        if (!forceRestart && client != null) {
            if (_authState.value is TelegramAuthState.Error &&
                lastRawAuthState is TdApi.AuthorizationStateWaitTdlibParameters
            ) {
                _authState.value = TelegramAuthState.Initializing
                sendTdlibParameters(client, clientGeneration)
            }
            return
        }

        scope.launch {
            clientMutex.withLock {
                if (!hasValidCredentials) {
                    _authState.value = TelegramAuthState.CredentialsMissing
                    return@withLock
                }

                val existing = client
                if (!forceRestart && existing != null) {
                    if (_authState.value is TelegramAuthState.Error &&
                        lastRawAuthState is TdApi.AuthorizationStateWaitTdlibParameters
                    ) {
                        _authState.value = TelegramAuthState.Initializing
                        sendTdlibParameters(existing, clientGeneration)
                    }
                    return@withLock
                }

                if (forceRestart && existing != null) {
                    closingForRestart = true
                    _authState.value = TelegramAuthState.Initializing
                    val deferred = CompletableDeferred<Unit>()
                    closeDeferred = deferred
                    client = null
                    clientGeneration++
                    runCatching { existing.send(TdApi.Close(), null) }
                    // Wait for TDLib to fully release td.binlog before opening a new Client
                    withTimeoutOrNull(5_000L) { deferred.await() }
                    closeDeferred = null
                    closingForRestart = false
                    delay(150L)
                }

                _authState.value = TelegramAuthState.Initializing
                try {
                    runCatching {
                        System.loadLibrary("tdjni")
                    }
                    runCatching {
                        Client.execute(TdApi.SetLogVerbosityLevel(1))
                    }
                    val gen = ++clientGeneration
                    var createdClient: Client? = null
                    createdClient = Client.create(
                        { obj ->
                            runCatching { handleUpdate(obj, gen, createdClient) }
                                .onFailure { Log.e(TAG, "Update handler error", it) }
                        },
                        { err ->
                            if (gen != clientGeneration) return@create
                            Log.e(TAG, "TDLib update exception", err)
                            if (_authState.value is TelegramAuthState.Initializing) {
                                _authState.value = TelegramAuthState.Error(
                                    err?.message ?: "Unexpected TDLib error"
                                )
                            }
                        },
                        { err ->
                            if (gen != clientGeneration) return@create
                            Log.e(TAG, "TDLib background exception", err)
                            if (_authState.value is TelegramAuthState.Initializing) {
                                _authState.value = TelegramAuthState.Error(
                                    err?.message ?: "TDLib background error"
                                )
                            }
                        }
                    )
                    client = createdClient
                    // In case WaitTdlibParameters arrived before createdClient was assigned
                    if (lastRawAuthState is TdApi.AuthorizationStateWaitTdlibParameters &&
                        _authState.value is TelegramAuthState.Initializing &&
                        sentParamsForGen != gen
                    ) {
                        sendTdlibParameters(createdClient, gen)
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to initialize TDLib", t)
                    _authState.value = TelegramAuthState.Error(
                        t.message ?: "Unable to load TDLib native engine"
                    )
                }
            }
        }
    }

    private fun handleUpdate(obj: TdApi.Object, gen: Long, sourceClient: Client?) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthStateUpdate(obj.authorizationState, gen, sourceClient)
            }
            is TdApi.UpdateFile -> {
                if (gen != clientGeneration) return
                val state = obj.file.toDownloadState()
                val prev = _fileCache.value[state.fileId]
                val meaningfulChange = prev == null ||
                    prev.isDownloadingCompleted != state.isDownloadingCompleted ||
                    prev.isDownloadingActive != state.isDownloadingActive ||
                    prev.localPath != state.localPath ||
                    (state.downloadedSize - prev.downloadedSize) >= 512L * 1024L ||
                    (state.totalSize > 0L &&
                        ((state.downloadedSize * 50L) / state.totalSize) != ((prev.downloadedSize * 50L) / state.totalSize))
                if (meaningfulChange) {
                    _fileCache.value = _fileCache.value + (state.fileId to state)
                    _fileUpdates.tryEmit(state)
                }
            }
        }
    }

    private fun handleAuthStateUpdate(
        state: TdApi.AuthorizationState,
        gen: Long,
        sourceClient: Client?
    ) {
        if (state is TdApi.AuthorizationStateClosed) {
            closeDeferred?.complete(Unit)
            if (gen == clientGeneration) {
                client = null
                lastRawAuthState = state
                if (!closingForRestart) {
                    _authState.value = TelegramAuthState.LoggedOut
                }
            }
            return
        }
        if (gen != clientGeneration) return
        lastRawAuthState = state
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                sendTdlibParameters(sourceClient ?: client, gen)
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _authState.value = TelegramAuthState.WaitPhoneOrQr
            }
            is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> {
                _authState.value = TelegramAuthState.WaitQrConfirmation(state.link)
            }
            is TdApi.AuthorizationStateWaitCode -> {
                val hint = state.codeInfo?.phoneNumber ?: "your Telegram app"
                _authState.value = TelegramAuthState.WaitCode(hint)
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                _authState.value = TelegramAuthState.WaitPassword(state.passwordHint ?: "")
            }
            is TdApi.AuthorizationStateReady -> {
                scope.launch {
                    val meResult = send(TdApi.GetMe())
                    if (gen != clientGeneration) return@launch
                    meResult.onSuccess { user ->
                        currentUserId = user.id
                        val fullName = listOf(user.firstName, user.lastName)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .ifBlank { user.usernames?.activeUsernames?.firstOrNull() ?: "Telegram User" }
                        _authState.value = TelegramAuthState.Ready(
                            userName = fullName,
                            userId = user.id,
                            phone = user.phoneNumber.takeIf { it.isNotBlank() }
                        )
                    }.onFailure {
                        _authState.value = TelegramAuthState.Ready(
                            userName = "Telegram User",
                            userId = 0L,
                            phone = null
                        )
                    }
                }
            }
            is TdApi.AuthorizationStateLoggingOut -> {
                _authState.value = TelegramAuthState.Initializing
            }
            else -> Unit
        }
    }

    private fun sendTdlibParameters(targetClient: Client?, gen: Long, attempt: Int = 0) {
        if (targetClient == null || gen != clientGeneration) return
        if (attempt == 0) {
            synchronized(this) {
                if (sentParamsForGen == gen) return
                sentParamsForGen = gen
            }
        }
        val baseDir = File(context.filesDir, "tdlib").apply { mkdirs() }
        val filesDir = File(baseDir, "files").apply { mkdirs() }
        val request = TdApi.SetTdlibParameters().apply {
            useTestDc = false
            databaseDirectory = baseDir.absolutePath
            filesDirectory = filesDir.absolutePath
            databaseEncryptionKey = byteArrayOf()
            useFileDatabase = true
            useChatInfoDatabase = true
            useMessageDatabase = true
            useSecretChats = false
            apiId = this@TelegramClientManager.apiId
            apiHash = this@TelegramClientManager.apiHash
            systemLanguageCode = Locale.getDefault().language.ifBlank { "en" }
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" }
            systemVersion = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "Android"
            applicationVersion = "1.0.0"
        }
        targetClient.send(request) { result ->
            if (gen != clientGeneration) return@send
            if (result is TdApi.Error) {
                val isLockError = result.message.contains("Can't lock file", ignoreCase = true)
                if (isLockError && attempt < 4) {
                    scope.launch {
                        delay(300L * (attempt + 1))
                        sendTdlibParameters(targetClient, gen, attempt + 1)
                    }
                } else {
                    _authState.value = TelegramAuthState.Error("${result.code}: ${result.message}")
                }
            }
        }
    }

    suspend fun requestQrCodeAuth(): Result<TdApi.Ok> {
        return send(TdApi.RequestQrCodeAuthentication(longArrayOf()))
    }

    suspend fun submitPhoneNumber(phone: String): Result<TdApi.Ok> {
        val settings = TdApi.PhoneNumberAuthenticationSettings(
            false,
            false,
            false,
            false,
            false,
            null,
            emptyArray()
        )
        return send(
            TdApi.SetAuthenticationPhoneNumber(
                phone.trim(),
                settings
            )
        )
    }

    suspend fun submitAuthCode(code: String): Result<TdApi.Ok> {
        return send(TdApi.CheckAuthenticationCode(code.trim()))
    }

    suspend fun submitPassword(password: String): Result<TdApi.Ok> {
        return send(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun logOut(): Result<TdApi.Ok> {
        return send(TdApi.LogOut())
    }

    fun sendFireAndForget(function: TdApi.Function<*>) {
        client?.send(function, null)
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun <T : TdApi.Object> send(function: TdApi.Function<T>): Result<T> {
        val activeClient = client
            ?: return Result.failure(IllegalStateException("Telegram client not initialized"))
        return suspendCancellableCoroutine { continuation ->
            activeClient.send(function) { result ->
                if (!continuation.isActive) return@send
                when (result) {
                    is TdApi.Error -> continuation.resume(
                        Result.failure(IllegalStateException("${result.code}: ${result.message}"))
                    )
                    else -> continuation.resume(Result.success(result as T))
                }
            }
        }
    }

    fun getCachedFileState(fileId: Int): FileDownloadState? = _fileCache.value[fileId]

    fun getTdlibStorageBytes(): Long {
        val dir = File(context.filesDir, "tdlib/files")
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun optimizeStorage(
        limitMb: Int,
        protectRecentSeconds: Int = 0
    ): Result<Long> {
        val sizeBytes = if (limitMb > 0) limitMb.toLong() * 1024L * 1024L else 0L
        val ttlSeconds = if (limitMb == 0 && protectRecentSeconds == 0) 0 else -1
        val request = TdApi.OptimizeStorage(
            sizeBytes,
            ttlSeconds,
            -1,
            protectRecentSeconds,
            emptyArray(),
            longArrayOf(),
            longArrayOf(),
            false,
            0
        )
        val tdlibResult = runCatching { send<TdApi.StorageStatistics>(request) }

        // Hard disk enforcement: ensure disk size actually obeys the limit
        if (limitMb > 0) {
            val limitBytes = limitMb.toLong() * 1024L * 1024L
            val targetBytes = (limitBytes * 0.85).toLong() // leave 15% headroom
            val baseDir = File(context.filesDir, "tdlib/files")
            if (baseDir.exists()) {
                var currentBytes = getTdlibStorageBytes()
                if (currentBytes > limitBytes) {
                    val candidateFiles = baseDir.walkTopDown()
                        .filter { it.isFile && !it.name.endsWith(".db") && !it.name.endsWith(".db-wal") }
                        .sortedBy { it.lastModified() } // oldest first
                        .toList()

                    for (file in candidateFiles) {
                        if (currentBytes <= targetBytes) break
                        val length = file.length()
                        if (file.delete()) {
                            currentBytes -= length
                        }
                    }
                }
            }
        }

        return Result.success(getTdlibStorageBytes())
    }

    companion object {
        private const val TAG = "TelegramClientManager"

        @Volatile
        private var instance: TelegramClientManager? = null

        fun getInstance(context: Context): TelegramClientManager {
            return instance ?: synchronized(this) {
                instance ?: TelegramClientManager(context.applicationContext).also { instance = it }
            }
        }
    }
}

fun TdApi.File.toDownloadState(): FileDownloadState {
    val total = expectedSize.takeIf { it > 0 } ?: size
    return FileDownloadState(
        fileId = id,
        totalSize = total,
        downloadedSize = local?.downloadedSize ?: 0L,
        downloadedPrefixSize = local?.downloadedPrefixSize ?: 0L,
        downloadOffset = local?.downloadOffset ?: 0L,
        isDownloadingActive = local?.isDownloadingActive ?: false,
        isDownloadingCompleted = local?.isDownloadingCompleted ?: false,
        localPath = local?.path?.takeIf { it.isNotBlank() }
    )
}
