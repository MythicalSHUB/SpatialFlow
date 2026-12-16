@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings.discord

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.discord.DiscordAuthCoordinator
import com.codetrio.spatialflow.discord.DiscordAuthResult
import com.codetrio.spatialflow.discord.DiscordOAuthRepository
import com.codetrio.spatialflow.ui.SnackbarController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DiscordBlurple = Color(0xFF5865F2)

/**
 * Full-screen Discord sign-in screen designed with Material 3 Expressive.
 * Matches SpotifySignInScreen and TidalSignInScreen architecture:
 *  - Embedded WebView executing OAuth 2.0 PKCE code exchange
 *  - Intercepts callback `discord-<appId>:/authorize/callback?code=...`
 *  - Automatically exchanges code for access token & refresh token
 *  - Saves Discord account session and updates presence immediately
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiscordSignInScreen(
    onSignInSuccess: () -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(false) }
    var webProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var hasCompletedAuth by remember { mutableStateOf(false) }
    var initialLoginUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val authSession = withContext(Dispatchers.IO) {
            DiscordOAuthRepository.beginAuthorization(context)
        }
        initialLoginUrl = authSession.authorizationUri.toString()
    }

    val animatedProgressState = animateFloatAsState(
        targetValue = (webProgress / 100f).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "DiscordWebProgress",
    )

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                clearHistory()
                removeAllViews()
                destroy()
            }
            webViewRef = null
        }
    }

    fun handleCallbackUri(uri: Uri) {
        if (hasCompletedAuth) return
        hasCompletedAuth = true
        isLoading = true

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                DiscordOAuthRepository.completeFromRedirect(context, uri)
            }

            isLoading = false
            when (result) {
                is DiscordAuthResult.Success -> {
                    DiscordAuthCoordinator.emitResult(result)
                    val username = result.account?.username ?: "User"
                    SnackbarController.showMessage("Connected to Discord as $username")
                    onSignInSuccess()
                }
                is DiscordAuthResult.Failure -> {
                    hasCompletedAuth = false
                    DiscordAuthCoordinator.emitResult(result)
                    SnackbarController.showMessage("Discord login failed: ${result.message}")
                }
                null -> {
                    hasCompletedAuth = false
                    SnackbarController.showMessage("Discord login cancelled or invalid callback")
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_discord),
                            contentDescription = null,
                            tint = DiscordBlurple,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = "Sign in with Discord",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp, shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            CookieManager.getInstance().removeAllCookies(null)
                            webViewRef?.clearCache(true)
                            initialLoginUrl?.let { url -> webViewRef?.loadUrl(url) }
                            SnackbarController.showMessage("Session cleared")
                        },
                        shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Clear Cookies",
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.reload() },
                        shapes = ExpressiveButtonTokens.iconShapes()) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                if (webProgress in 1..99 && !isLoading) {
                    LinearProgressIndicator(
                        progress = { animatedProgressState.value },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = DiscordBlurple,
                        trackColor = DiscordBlurple.copy(alpha = 0.2f),
                    )
                } else if (isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = DiscordBlurple,
                        trackColor = DiscordBlurple.copy(alpha = 0.2f),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val loginUrl = initialLoginUrl
                        if (loginUrl == null) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingIndicator(color = DiscordBlurple)
                            }
                        } else {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        webViewRef = this
                                        layoutParams = android.view.ViewGroup.LayoutParams(
                                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                        setBackgroundColor(android.graphics.Color.parseColor("#121212"))

                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            setSupportMultipleWindows(true)
                                            javaScriptCanOpenWindowsAutomatically = true
                                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                            allowContentAccess = true
                                            allowFileAccess = true
                                            cacheMode = WebSettings.LOAD_DEFAULT
                                            useWideViewPort = true
                                            loadWithOverviewMode = true
                                            mediaPlaybackRequiresUserGesture = false
                                            userAgentString =
                                                "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
                                        }

                                        disableRequestedWithHeader(settings)

                                        val cookieManager = CookieManager.getInstance()
                                        cookieManager.setAcceptCookie(true)
                                        cookieManager.setAcceptThirdPartyCookies(this, true)

                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                webProgress = newProgress
                                            }
                                        }

                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val uri = request?.url ?: return false
                                                return checkAndHandleUri(uri)
                                            }

                                            @Deprecated("Deprecated in Java")
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                url: String?,
                                            ): Boolean {
                                                if (url == null) return false
                                                return checkAndHandleUri(Uri.parse(url))
                                            }

                                            override fun onPageStarted(
                                                view: WebView?,
                                                url: String?,
                                                favicon: android.graphics.Bitmap?,
                                            ) {
                                                super.onPageStarted(view, url, favicon)
                                                if (url != null) {
                                                    val uri = Uri.parse(url)
                                                    if (checkAndHandleUri(uri)) {
                                                        view?.stopLoading()
                                                    }
                                                }
                                            }

                                            override fun onReceivedSslError(
                                                view: WebView?,
                                                handler: android.webkit.SslErrorHandler?,
                                                error: android.net.http.SslError?
                                            ) {
                                                handler?.cancel()
                                                SnackbarController.showMessage("SSL certificate verification failed. Connection blocked for your security.")
                                            }

                                            private fun checkAndHandleUri(uri: Uri): Boolean {
                                                if (DiscordOAuthRepository.isCallbackRedirect(uri.scheme, uri.host, uri.path)) {
                                                    handleCallbackUri(uri)
                                                    return true
                                                }
                                                return false
                                            }
                                        }

                                        loadUrl(loginUrl)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isLoading,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Card(
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            modifier = Modifier.padding(32.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                LoadingIndicator(
                                    color = DiscordBlurple,
                                    modifier = Modifier.size(44.dp),
                                )
                                Text(
                                    text = "Authenticating with Discord...",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Connecting your account and setting up Rich Presence",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("RestrictedApi")
private fun disableRequestedWithHeader(settings: WebSettings) {
    try {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
        }
    } catch (e: Throwable) {
        android.util.Log.w("DiscordWebView", "Header allowlist error: ${e.message}")
    }
}
