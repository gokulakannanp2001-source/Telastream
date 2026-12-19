package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.TelegramAuthState
import com.example.ui.components.isTelevisionDevice
import com.example.ui.theme.LocalTeleStreamColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.QrCodeGenerator

private enum class AuthMethod {
    QR_CODE,
    PHONE
}

@Composable
fun AuthScreen(
    authState: TelegramAuthState,
    isBusy: Boolean,
    errorMessage: String?,
    onRequestQr: () -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onClearError: () -> Unit,
    onResetAuth: () -> Unit,
    onRetryInit: () -> Unit,
    onSaveCredentials: ((Int, String) -> Unit)? = null,
    currentApiId: Int = 0,
    currentApiHash: String = "",
    modifier: Modifier = Modifier
) {
    val isTv = isTelevisionDevice()
    val extColors = LocalTeleStreamColors.current
    var selectedMethod by remember(isTv) {
        mutableStateOf(AuthMethod.QR_CODE)
    }
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    LaunchedEffect(authState, selectedMethod) {
        if (authState is TelegramAuthState.WaitPhoneOrQr && selectedMethod == AuthMethod.QR_CODE) {
            onRequestQr()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isWideTv = isTv || maxWidth >= 640.dp

        Image(
            painter = painterResource(id = R.drawable.img_cinema_hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (isWideTv) 0.55f else 0.25f,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isWideTv) {
                        Brush.horizontalGradient(
                            0.0f to Color.Black.copy(alpha = 0.94f),
                            0.46f to Color.Black.copy(alpha = 0.78f),
                            1.0f to Color.Black.copy(alpha = 0.88f)
                        )
                    } else {
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
                            )
                        )
                    }
                )
        )

        val authCardContent: @Composable () -> Unit = {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isWideTv) 440.dp else 520.dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0D1017).copy(alpha = 0.92f)
                ),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Column(
                    modifier = Modifier.padding(if (isWideTv) 20.dp else 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedContent(targetState = authState, label = "authStateTransition") { state ->
                        when (state) {
                            is TelegramAuthState.CredentialsMissing -> {
                                CredentialsMissingContent(
                                    initialApiId = if (currentApiId > 0) currentApiId.toString() else "",
                                    initialApiHash = if (currentApiHash != "YOUR_TELEGRAM_API_HASH") currentApiHash else "",
                                    onSaveCredentials = onSaveCredentials ?: { _, _ -> }
                                )
                            }

                            is TelegramAuthState.Initializing -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Starting TDLib encrypted media engine...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            is TelegramAuthState.WaitPhoneOrQr,
                            is TelegramAuthState.WaitQrConfirmation -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    SingleChoiceSegmentedButtonRow(
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        SegmentedButton(
                                            selected = selectedMethod == AuthMethod.QR_CODE,
                                            onClick = {
                                                onClearError()
                                                selectedMethod = AuthMethod.QR_CODE
                                                if (state !is TelegramAuthState.WaitQrConfirmation) {
                                                    onRequestQr()
                                                }
                                            },
                                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                                            modifier = Modifier.testTag("qr_login_button")
                                        ) {
                                            Text("QR Code (TV)")
                                        }
                                        SegmentedButton(
                                            selected = selectedMethod == AuthMethod.PHONE,
                                            onClick = {
                                                onClearError()
                                                selectedMethod = AuthMethod.PHONE
                                            },
                                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                                            modifier = Modifier.testTag("phone_login_button")
                                        ) {
                                            Text("Phone Number")
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(22.dp))

                                    if (selectedMethod == AuthMethod.QR_CODE) {
                                        val link = (state as? TelegramAuthState.WaitQrConfirmation)?.link
                                        val bitmap = remember(link) {
                                            link?.let { QrCodeGenerator.generateQrBitmap(it, 520) }
                                        }
                                        if (bitmap != null) {
                                            Surface(
                                                shape = RoundedCornerShape(20.dp),
                                                color = Color.White,
                                                modifier = Modifier.size(220.dp)
                                            ) {
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = stringResource(R.string.cd_qr_code),
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(14.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(16.dp))
                                            Text(
                                                text = "Scan with Telegram on your phone",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "Open Telegram → Settings → Devices → Link Desktop Device",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                        } else if (isBusy) {
                                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.height(12.dp))
                                            Text(
                                                text = "Requesting QR code from Telegram...",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            Text(
                                                text = "Tap below to generate a QR login code",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        OutlinedButton(
                                            onClick = {
                                                onClearError()
                                                onRequestQr()
                                            },
                                            enabled = !isBusy
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(if (bitmap != null) "Refresh QR Code" else "Generate QR Code")
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            OutlinedTextField(
                                                value = phoneInput,
                                                onValueChange = {
                                                    phoneInput = it
                                                    onClearError()
                                                },
                                                label = { Text("Phone number (e.g. +14155551234)") },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.PhoneAndroid, contentDescription = null)
                                                },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Phone,
                                                    imeAction = ImeAction.Done
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onDone = { onSubmitPhone(phoneInput) }
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("phone_input")
                                            )
                                            Spacer(modifier = Modifier.height(16.dp))
                                            Button(
                                                onClick = { onSubmitPhone(phoneInput) },
                                                enabled = !isBusy && phoneInput.isNotBlank(),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(50.dp)
                                                    .testTag("auth_submit_button")
                                            ) {
                                                if (isBusy) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        strokeWidth = 2.dp
                                                    )
                                                } else {
                                                    Text("Send Login Code")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            is TelegramAuthState.WaitCode -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Enter Verification Code",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Check Telegram messages sent to ${state.hint}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    OutlinedTextField(
                                        value = codeInput,
                                        onValueChange = {
                                            codeInput = it
                                            onClearError()
                                        },
                                        label = { Text("5-digit code") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = { onSubmitCode(codeInput) }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("otp_input")
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Button(
                                        onClick = { onSubmitCode(codeInput) },
                                        enabled = !isBusy && codeInput.isNotBlank(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("auth_submit_button")
                                    ) {
                                        Text("Verify Code")
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TextButton(onClick = onResetAuth) {
                                        Text("Use a different number or QR")
                                    }
                                }
                            }

                            is TelegramAuthState.WaitPassword -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Two-Step Verification",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (state.hint.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Hint: ${state.hint}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(16.dp))
                                    OutlinedTextField(
                                        value = passwordInput,
                                        onValueChange = {
                                            passwordInput = it
                                            onClearError()
                                        },
                                        label = { Text("Cloud Password") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = { onSubmitPassword(passwordInput) }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("password_input")
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Button(
                                        onClick = { onSubmitPassword(passwordInput) },
                                        enabled = !isBusy && passwordInput.isNotBlank(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("auth_submit_button")
                                    ) {
                                        Text("Unlock Account")
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TextButton(onClick = onResetAuth) {
                                        Text("Cancel & Sign In Another Way")
                                    }
                                }
                            }

                            is TelegramAuthState.Error -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Connection Issue",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    FilledTonalButton(onClick = onRetryInit) {
                                        Text("Reconnect TDLib")
                                    }
                                }
                            }

                            is TelegramAuthState.LoggedOut -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Signed Out",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(onClick = onRetryInit) {
                                        Text("Sign In Again")
                                    }
                                }
                            }

                            is TelegramAuthState.Ready -> Unit
                        }
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isWideTv) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 42.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(32.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "T",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = extColors.cinemaAccent
                        )
                        Text(
                            text = "TV CINEMA",
                            style = MaterialTheme.typography.labelLarge.copy(
                                letterSpacing = 3.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 42.sp,
                        lineHeight = 44.sp,
                        color = Color.White
                    )
                    Text(
                        text = "Stream movies, series, and split archive files straight from your Telegram channels on the big screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.widthIn(max = 380.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    authCardContent()
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tv,
                            contentDescription = stringResource(R.string.cd_app_logo),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Progressive Telegram Cinema for Mobile & TV",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
                authCardContent()
            }
        }
    }
}

@Composable
private fun CredentialsMissingContent(
    initialApiId: String,
    initialApiHash: String,
    onSaveCredentials: (Int, String) -> Unit
) {
    var apiIdInput by rememberSaveable { mutableStateOf(initialApiId) }
    var apiHashInput by rememberSaveable { mutableStateOf(initialApiHash) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.size(56.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Key,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(14.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Telegram API Credentials Required",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Enter your Telegram App credentials from my.telegram.org below to connect, or add them on GitHub under Secrets or Variables.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))

        OutlinedTextField(
            value = apiIdInput,
            onValueChange = {
                apiIdInput = it.filter { ch -> ch.isDigit() }
                localError = null
            },
            label = { Text("Telegram API ID (e.g. 12345678)") },
            placeholder = { Text("Numbers only") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_telegram_api_id")
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = apiHashInput,
            onValueChange = {
                apiHashInput = it.trim()
                localError = null
            },
            label = { Text("Telegram API HASH (32-character string)") },
            placeholder = { Text("e.g. 0123456789abcdef0123456789abcdef") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_telegram_api_hash")
        )

        if (localError != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = localError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = {
                val parsedId = apiIdInput.trim().toIntOrNull()
                val trimmedHash = apiHashInput.trim()
                when {
                    parsedId == null || parsedId <= 0 -> {
                        localError = "Please enter a valid numeric Telegram API ID"
                    }
                    trimmedHash.isBlank() || trimmedHash.length < 10 -> {
                        localError = "Please enter a valid Telegram API HASH"
                    }
                    else -> {
                        localError = null
                        onSaveCredentials(parsedId, trimmedHash)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_save_telegram_credentials")
        ) {
            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save & Connect")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "Free API credentials in 1 minute:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "1. Open https://my.telegram.org and log in.\n2. Click 'API development tools'.\n3. Create an app (any title/shortname) and copy App api_id and App api_hash.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
