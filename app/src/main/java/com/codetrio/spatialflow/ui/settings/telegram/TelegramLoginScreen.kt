@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.telegram

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.telegram.TelegramApiException
import com.codetrio.spatialflow.telegram.TelegramAuthState
import com.codetrio.spatialflow.telegram.TelegramClient
import com.codetrio.spatialflow.telegram.TelegramCodeType
import com.codetrio.spatialflow.telegram.composeE164
import com.codetrio.spatialflow.telegram.defaultCallingCode
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsHeader
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TelegramBlue = Color(0xFF2AABEE)

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TelegramLoginScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val authState by TelegramClient.authState.collectAsStateWithLifecycle()
    val nativeDownloadProgress by TelegramClient.nativeDownloadProgress.collectAsStateWithLifecycle()

    var callingCode by rememberSaveable { mutableStateOf("") }
    var nationalNumber by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var resendCountdown by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        if (callingCode.isEmpty()) {
            callingCode = withContext(Dispatchers.IO) { defaultCallingCode(context) }
        }
        launch {
            TelegramClient.ensureStartedAwait(context)
        }
    }

    LaunchedEffect(authState) {
        when (val state = authState) {
            is TelegramAuthState.WaitCode -> {
                resendCountdown = state.resendTimeoutSeconds
                while (resendCountdown > 0) {
                    delay(1000)
                    resendCountdown--
                }
            }
            is TelegramAuthState.Ready -> {
                SnackbarController.showMessage("Logged in to Telegram!")
                navController.popBackStack()
            }
            else -> {}
        }
    }

    SettingsScaffold(
        title = "Connect Telegram",
        onBack = { navController.popBackStack() },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = CircleShape,
                color = TelegramBlue,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_telegram),
                        contentDescription = "Telegram Logo",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Stream & Sync with Telegram",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Sign in with your Telegram account to stream lossless FLAC/ALAC from music channels and search bots without downloading full files.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Dynamic TDLib Download Progress Card
            AnimatedVisibility(visible = nativeDownloadProgress != null) {
                nativeDownloadProgress?.let { progress ->
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = TelegramBlue)
                                Text(
                                    text = "TDLib Native Engine",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (progress.progress >= 0f) {
                                LinearWavyProgressIndicator(
                                    progress = { progress.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = progress.statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Text(
                                        text = "${(progress.progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = TelegramBlue,
                                    )
                                }
                            } else {
                                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = progress.statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }

            // Error display
            errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            when (val state = authState) {
                is TelegramAuthState.Idle,
                is TelegramAuthState.Connecting,
                is TelegramAuthState.WaitPhoneNumber -> {
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = "Your Phone Number",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = callingCode,
                                    onValueChange = { callingCode = it.filter(Char::isDigit).take(4) },
                                    label = { Text("Code") },
                                    prefix = { Text("+") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(100.dp),
                                    singleLine = true,
                                )
                                OutlinedTextField(
                                    value = nationalNumber,
                                    onValueChange = { nationalNumber = it.filter(Char::isDigit) },
                                    label = { Text("Phone Number") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                                )
                            }

                            Button(
                                onClick = {
                                    errorMessage = null
                                    busy = true
                                    coroutineScope.launch {
                                        try {
                                            val fullPhone = composeE164(callingCode, nationalNumber)
                                            TelegramClient.submitPhoneNumber(fullPhone)
                                        } catch (e: Exception) {
                                            errorMessage = (e as? TelegramApiException)?.message ?: e.localizedMessage
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy && callingCode.isNotBlank() && nationalNumber.length >= 5,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                if (busy) {
                                    LoadingIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                } else {
                                    Text("Send Login Code")
                                }
                            }
                        }
                    }
                }

                is TelegramAuthState.WaitCode -> {
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = "Enter Verification Code",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Code sent via ${if (state.codeType == TelegramCodeType.TELEGRAM_APP) "Telegram App" else "SMS"} to ${state.phoneNumber}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.trim().take(8) },
                                label = { Text("Login Code") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Sms, contentDescription = null) },
                            )

                            Button(
                                onClick = {
                                    errorMessage = null
                                    busy = true
                                    coroutineScope.launch {
                                        try {
                                            TelegramClient.submitCode(code)
                                        } catch (e: Exception) {
                                            errorMessage = (e as? TelegramApiException)?.message ?: e.localizedMessage
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy && code.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                if (busy) {
                                    LoadingIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                } else {
                                    Text("Verify & Log In")
                                }
                            }

                            if (state.canResend) {
                                TextButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            runCatching { TelegramClient.resendCode() }
                                        }
                                    },
                                    enabled = resendCountdown <= 0 && !busy,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                    shapes = ExpressiveButtonTokens.shapes()) {
                                    Text(
                                        if (resendCountdown > 0) "Resend code in ${resendCountdown}s"
                                        else "Resend Code via SMS",
                                    )
                                }
                            }
                        }
                    }
                }

                is TelegramAuthState.WaitPassword -> {
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = "Two-Step Verification (2FA)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            state.passwordHint?.let { hint ->
                                Text(
                                    text = "Password hint: $hint",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Cloud Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            )

                            Button(
                                onClick = {
                                    errorMessage = null
                                    busy = true
                                    coroutineScope.launch {
                                        try {
                                            TelegramClient.submitPassword(password)
                                        } catch (e: Exception) {
                                            errorMessage = (e as? TelegramApiException)?.message ?: e.localizedMessage
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy && password.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = TelegramBlue),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                if (busy) {
                                    LoadingIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                } else {
                                    Text("Verify Password")
                                }
                            }
                        }
                    }
                }

                is TelegramAuthState.Ready -> {
                    SettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF57F287))
                            Text(
                                text = "Successfully Connected to Telegram",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                is TelegramAuthState.RuntimeFailed -> {
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Engine Initialization Error",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = state.detail ?: "Could not start Telegram TDLib engine.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        TelegramClient.ensureStartedAwait(context)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shapes = ExpressiveButtonTokens.shapes()) {
                                Text("Retry Engine Initialization")
                            }
                        }
                    }
                }

                else -> {}
            }
        }
    }
}
