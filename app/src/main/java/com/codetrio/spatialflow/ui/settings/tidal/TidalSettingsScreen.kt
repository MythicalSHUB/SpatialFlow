@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.tidal

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.settings.SettingsCard
import com.codetrio.spatialflow.ui.settings.SettingsHeader
import com.codetrio.spatialflow.ui.settings.SettingsScaffold
import com.codetrio.spatialflow.util.QualityModeSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TidalCyan = Color(0xFF00E5FF)

private data class TidalAccountUiState(
    val isConnected: Boolean = false,
    val userId: String = "",
    val isPremium: Boolean = false,
    val accessToken: String? = null,
    val isLoaded: Boolean = false
)

@Composable
fun TidalSettingsScreen(
    navController: NavController,
    onNavigateToSignIn: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var uiState by remember { mutableStateOf(TidalAccountUiState()) }

    suspend fun refreshStateAsync() {
        uiState = withContext(Dispatchers.IO) {
            TidalAccountUiState(
                isConnected = QualityModeSelector.isTidalLoggedIn(context),
                userId = QualityModeSelector.getTidalUserId(context),
                isPremium = QualityModeSelector.isTidalPremium(context),
                accessToken = QualityModeSelector.getTidalAccessToken(context),
                isLoaded = true
            )
        }
    }

    LaunchedEffect(Unit) {
        refreshStateAsync()
    }

    SettingsScaffold(
        title = "Tidal Integration",
        onBack = { navController.popBackStack() }
    ) { paddingValues ->
        if (!uiState.isLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                LoadingIndicator(color = TidalCyan)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 120.dp)
            ) {
                item(key = "account_header", contentType = "header") {
                    SettingsHeader(text = "Account Status")
                }

                if (uiState.isConnected) {
                    item(key = "connected_card", contentType = "connected_card") {
                        SettingsCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFF1A1A1A),
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_tidal),
                                            contentDescription = "Tidal Logo",
                                            tint = TidalCyan,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (uiState.userId.isNotBlank()) "Tidal User #${uiState.userId}" else "Tidal Account",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Connected",
                                            tint = TidalCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (uiState.isPremium) "Tidal HiFi / Hi-Res Lossless Active" else "Tidal Standard Account",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    val token = uiState.accessToken
                                    if (!token.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Bearer: ${token.take(8)}••••••••",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = onNavigateToSignIn,
                                    shapes = ExpressiveButtonTokens.shapes()
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reconnect")
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                FilledTonalButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            withContext(Dispatchers.IO) {
                                                QualityModeSelector.clearTidalAccount(context)
                                            }
                                            refreshStateAsync()
                                            SnackbarController.showMessage("Tidal disconnected.")
                                        }
                                    },
                                    shapes = ExpressiveButtonTokens.shapes()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sign Out")
                                }
                            }
                        }
                    }
                } else {
                    item(key = "connect_card", contentType = "connect_card") {
                        SettingsCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_tidal),
                                            contentDescription = "Tidal Logo",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "Connect Tidal for Studio Quality",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = "Access bit-perfect 16-bit 44.1kHz FLAC and up to 24-bit 192kHz Hi-Res master tracks via your own Tidal account or public candidate pool.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                Button(
                                    onClick = onNavigateToSignIn,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shapes = ExpressiveButtonTokens.shapes()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sign in to Tidal", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                item(key = "about_spacer", contentType = "spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
                item(key = "about_header", contentType = "header") {
                    SettingsHeader(text = "About Tidal Playback")
                }

                item(key = "about_card", contentType = "about_card") {
                    SettingsCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = TidalCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    "Progressive DASH & Direct FLAC",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Tidal streams are acquired in pure FLAC or progressive DASH audio representations. SpatialFlow plays these streams with zero quality loss directly through ExoPlayer.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
