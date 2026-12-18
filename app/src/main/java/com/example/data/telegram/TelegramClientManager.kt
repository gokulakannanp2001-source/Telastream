package com.example.data.telegram

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.FileDownloadState
import com.example.data.model.TelegramAuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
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

    @Volatile
    private var client: Client? = null

    @Volatile
    private var lastRawAuthState: TdApi.AuthorizationState? = null

    @Volatile
    private var initializing = false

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
        if (forceRestart && client != null) {
            val oldClient = client
            client = null
            runCatching { oldClient?.send(TdApi.Close(), null) }
        }
        if (client != null) {
            if (_authState.value is TelegramAuthState.Error &&
                lastRawAuthState is TdApi.AuthorizationStateWaitTdlibParameters
            ) {
                _authState.value = TelegramAuthState.Initializing
                sendTdlibParameters()
            }
            return
        }
        if (initializing) return
        initializing = true
        _authState.value = TelegramAuthState.Initializing

        scope.launch {
            try {
                runCatching {
                    System.loadLibrary("tdjni")
                }
                runCatching {
                    Client.execute(TdApi.SetLogVerbosityLevel(1))
                }
                client = Client.create(
                    { obj ->
                        runCatching { handleUpdate(obj) }
                            .onFailure { Log.e(TAG, "Update handler error", it) }
                    },
                    { err ->
                        Log.e(TAG, "TDLib update exception", err)
                        if (_authState.value is TelegramAuthState.Initializing) {
                            _authState.value = TelegramAuthState.Error(
                                err?.message ?: "Unexpected TDLib error"
                            )
                        }
                    },
                    { err ->
                        Log.e(TAG, "TDLib background exception", err)
                        if (_authState.value is TelegramAuthState.Initializing) {
                            _authState.value = TelegramAuthState.Error(
                                err?.message ?: "TDLib background error"
                            )
                        }
                    }
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize TDLib", t)
                _authState.value = TelegramAuthState.Error(
                    t.message ?: "Unable to load TDLib native engine"
                )
            } finally {
                initializing = false
            }
        }
    }

    private fun handleUpdate(obj: TdApi.Object) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthStateUpdate(obj.authorizationState)
            }
            is TdApi.UpdateFile -> {
                val state = obj.file.toDownloadState()
                _fileCache.value = _fileCache.value + (state.fileId to state)
                _fileUpdates.tryEmit(state)
            }
        }
    }

    private fun handleAuthStateUpdate(state: TdApi.AuthorizationState) {
        lastRawAuthState = state
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                sendTdlibParameters()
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
            is TdApi.AuthorizationStateClosed -> {
                client = null
                _authState.value = TelegramAuthState.LoggedOut
            }
            else -> Unit
        }
    }

    private fun sendTdlibParameters() {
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
        client?.send(request) { result ->
            if (result is TdApi.Error) {
                _authState.value = TelegramAuthState.Error("${result.code}: ${result.message}")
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

    private companion object {
        const val TAG = "TelegramClientManager"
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
