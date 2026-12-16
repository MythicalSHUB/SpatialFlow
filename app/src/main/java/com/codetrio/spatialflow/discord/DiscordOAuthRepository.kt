package com.codetrio.spatialflow.discord

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

data class DiscordAuthorizationSession(
    val state: String,
    val codeVerifier: String,
    val authorizationUri: Uri,
)

data class DiscordAccount(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
)

data class DiscordAuthSession(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long,
    val account: DiscordAccount?,
)

sealed interface DiscordAuthResult {
    data class Success(val account: DiscordAccount?) : DiscordAuthResult
    data class Failure(val message: String) : DiscordAuthResult
}

object DiscordAuthCoordinator {
    val redirects = MutableSharedFlow<Uri>(
        replay = 1,
        extraBufferCapacity = 1,
    )

    val authResults = MutableSharedFlow<DiscordAuthResult>(
        extraBufferCapacity = 1,
    )

    fun emit(uri: Uri) {
        redirects.tryEmit(uri)
    }

    fun emitResult(result: DiscordAuthResult) {
        authResults.tryEmit(result)
    }
}

object DiscordOAuthRepository {
    private const val TAG = "DiscordOAuthRepository"
    private const val AUTHORIZATION_ENDPOINT = "https://discord.com/oauth2/authorize"
    private const val TOKEN_ENDPOINT = "https://discord.com/api/oauth2/token"
    private const val CURRENT_USER_ENDPOINT = "https://discord.com/api/v10/users/@me"
    private const val REQUEST_TIMEOUT_MS = 12_000
    private const val EXPIRY_SKEW_MS = 60_000L
    private const val PENDING_SESSION_TTL_MS = 15 * 60_000L

    private const val PREFS_NAME = "discord_prefs"
    private const val KEY_TOKEN = "discord_token"
    private const val KEY_REFRESH_TOKEN = "discord_refresh_token"
    private const val KEY_TOKEN_EXPIRES_AT = "discord_token_expires_at"
    private const val KEY_USER_ID = "discord_user_id"
    private const val KEY_USERNAME = "discord_username"
    private const val KEY_DISPLAY_NAME = "discord_display_name"
    private const val KEY_AVATAR_URL = "discord_avatar_url"
    private const val KEY_PENDING_STATE = "pending_auth_state"
    private const val KEY_PENDING_VERIFIER = "pending_auth_verifier"
    private const val KEY_PENDING_STARTED_AT = "pending_auth_started_at"

    private val completionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    val applicationId: Long
        get() = BuildConfig.DISCORD_APPLICATION_ID_LONG

    val redirectUri: String
        get() = "${BuildConfig.DISCORD_REDIRECT_SCHEME}:/authorize/callback"

    internal fun isCallbackRedirect(scheme: String?, host: String?, path: String?): Boolean {
        val safeScheme = scheme.orEmpty()
        val safeHost = host.orEmpty()
        val safePath = path.orEmpty()
        val isDiscordScheme = safeScheme == BuildConfig.DISCORD_REDIRECT_SCHEME ||
            safeScheme == "discord-oauth" ||
            safeScheme.startsWith("discord-")
        val isSingleSlashCallback = safeHost.isEmpty() && safePath.startsWith("/authorize/callback")
        val isDoubleSlashCallback = safeHost == "authorize" &&
            (safePath.startsWith("/callback") || safePath.startsWith("/authorize/callback"))
        return isDiscordScheme && (isSingleSlashCallback || isDoubleSlashCallback)
    }

    fun createAuthorizationSession(): DiscordAuthorizationSession {
        val state = randomUrlSafeString(byteCount = 32)
        val verifier = randomUrlSafeString(byteCount = 64)
        val challenge = sha256Base64Url(verifier)
        val scopes = "openid identify sdk.social_layer_presence"

        val uri = Uri.parse(AUTHORIZATION_ENDPOINT)
            .buildUpon()
            .appendQueryParameter("client_id", BuildConfig.DISCORD_APPLICATION_ID)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("scope", scopes)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()

        return DiscordAuthorizationSession(
            state = state,
            codeVerifier = verifier,
            authorizationUri = uri,
        )
    }

    fun beginAuthorization(context: Context): DiscordAuthorizationSession {
        val session = createAuthorizationSession()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_PENDING_STATE, session.state)
            .putString(KEY_PENDING_VERIFIER, session.codeVerifier)
            .putLong(KEY_PENDING_STARTED_AT, System.currentTimeMillis())
            .apply()
        return session
    }

    fun completeFromRedirectAsync(context: Context, redirect: Uri) {
        completionScope.launch {
            val result = completeFromRedirect(context, redirect)
            if (result != null) {
                DiscordAuthCoordinator.emitResult(result)
            }
        }
    }

    suspend fun completeFromRedirect(context: Context, redirect: Uri): DiscordAuthResult? {
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                require(
                    redirect.scheme == BuildConfig.DISCORD_REDIRECT_SCHEME ||
                    redirect.scheme == "discord-oauth" ||
                    redirect.scheme?.startsWith("discord-") == true
                ) {
                    "Unexpected Discord redirect scheme: ${redirect.scheme}"
                }
                val path = redirect.path ?: redirect.schemeSpecificPart?.substringBefore('?')
                require(path?.contains("callback") == true) {
                    "Unexpected Discord redirect target: $path"
                }

                redirect.getQueryParameter("error")?.let { error ->
                    val description = redirect.getQueryParameter("error_description")
                    val msg = if (description?.contains("scope", ignoreCase = true) == true) {
                        "Discord Social SDK is not enabled on Application ${BuildConfig.DISCORD_APPLICATION_ID}. Please go to Discord Developer Portal -> Your App -> 'Discord Social SDK' -> 'Getting Started' to activate Rich Presence."
                    } else {
                        description ?: error
                    }
                    throw IllegalStateException(msg)
                }

                val state = redirect.getQueryParameter("state")
                val code = requireNotNull(redirect.getQueryParameter("code")) {
                    "Discord authorization code is missing"
                }

                val verifier = resolvePendingVerifier(context, state)
                requireNotNull(verifier) {
                    "Discord authorization state mismatch - session expired or belongs to another attempt"
                }

                val token = exchangeAuthorizationCode(code, verifier)
                val account = runCatching { fetchAccount(token.accessToken) }.getOrNull()
                val authSession = token.toAuthSession(account)
                storeSession(context, authSession)
                authSession
            }
        }

        outcome.exceptionOrNull()?.let { throwable ->
            if (throwable is kotlinx.coroutines.CancellationException) throw throwable
            Log.e(TAG, "Authorization failed", throwable)
        }
        return when {
            outcome.isSuccess -> DiscordAuthResult.Success(outcome.getOrNull()?.account)
            else -> DiscordAuthResult.Failure(outcome.exceptionOrNull()?.message ?: "Discord authorization failed")
        }
    }

    private fun resolvePendingVerifier(context: Context, state: String?): String? {
        if (state.isNullOrBlank()) return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pendingState = prefs.getString(KEY_PENDING_STATE, null)
        val startedAt = prefs.getLong(KEY_PENDING_STARTED_AT, 0L)
        val expired = startedAt <= 0L || System.currentTimeMillis() - startedAt > PENDING_SESSION_TTL_MS

        val verifier = if (pendingState == state && !expired) {
            prefs.getString(KEY_PENDING_VERIFIER, null)
        } else null

        if (verifier != null) {
            prefs.edit()
                .remove(KEY_PENDING_STATE)
                .remove(KEY_PENDING_VERIFIER)
                .remove(KEY_PENDING_STARTED_AT)
                .apply()
        }

        return verifier
    }

    fun getStoredSession(context: Context): DiscordAuthSession? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val token = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)
        val username = prefs.getString(KEY_USERNAME, null)
        val displayName = prefs.getString(KEY_DISPLAY_NAME, username.orEmpty()) ?: ""
        val avatarUrl = prefs.getString(KEY_AVATAR_URL, null)
        val userId = prefs.getString(KEY_USER_ID, "") ?: ""

        val account = if (!username.isNullOrBlank()) {
            DiscordAccount(
                id = userId,
                username = username,
                displayName = displayName,
                avatarUrl = avatarUrl,
            )
        } else null

        return DiscordAuthSession(
            accessToken = token,
            refreshToken = refreshToken,
            expiresAtMillis = expiresAt,
            account = account,
        )
    }

    suspend fun getValidAccessToken(context: Context): String? = withContext(Dispatchers.IO) {
        val session = getStoredSession(context) ?: return@withContext null
        val now = System.currentTimeMillis()
        if (session.expiresAtMillis <= 0L || session.expiresAtMillis - now > EXPIRY_SKEW_MS) {
            return@withContext session.accessToken
        }

        val refreshToken = session.refreshToken?.takeIf { it.isNotBlank() }
        if (refreshToken == null) {
            return@withContext session.accessToken
        }

        runCatching {
            refreshAccessToken(context, refreshToken).accessToken
        }.getOrElse { error ->
            Log.w(TAG, "Token refresh failed, using stored token as fallback", error)
            session.accessToken
        }
    }

    suspend fun fetchAccount(accessToken: String): DiscordAccount = withContext(Dispatchers.IO) {
        val raw = getJson(CURRENT_USER_ENDPOINT, accessToken)
        val response = json.decodeFromString<UserInfoResponse>(raw)
        val id = response.id ?: response.sub ?: error("Missing user id")
        val username = response.username ?: response.preferredUsername ?: "Discord User"
        val displayName = response.globalName ?: response.name ?: response.nickname ?: username

        DiscordAccount(
            id = id,
            username = username,
            displayName = displayName,
            avatarUrl = buildAvatarUrl(id, response.avatar, response.discriminator),
        )
    }

    suspend fun refreshAccessToken(context: Context, refreshToken: String): DiscordAuthSession = withContext(Dispatchers.IO) {
        val token = postForm(
            url = TOKEN_ENDPOINT,
            params = mapOf(
                "client_id" to BuildConfig.DISCORD_APPLICATION_ID,
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken,
            ),
        ).let { json.decodeFromString<TokenResponse>(it) }

        val account = runCatching { fetchAccount(token.accessToken) }.getOrNull()
        val session = token.toAuthSession(account, fallbackRefreshToken = refreshToken)
        storeSession(context, session)
        session
    }

    fun clearSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_AVATAR_URL)
            .apply()
    }

    private fun exchangeAuthorizationCode(code: String, codeVerifier: String): TokenResponse =
        postForm(
            url = TOKEN_ENDPOINT,
            params = mapOf(
                "client_id" to BuildConfig.DISCORD_APPLICATION_ID,
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to redirectUri,
                "code_verifier" to codeVerifier,
            ),
        ).let { json.decodeFromString(it) }

    private fun storeSession(context: Context, session: DiscordAuthSession) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_TOKEN, session.accessToken)
            .putLong(KEY_TOKEN_EXPIRES_AT, session.expiresAtMillis)

        session.refreshToken?.takeIf { it.isNotBlank() }?.let {
            editor.putString(KEY_REFRESH_TOKEN, it)
        }
        session.account?.let { account ->
            editor.putString(KEY_USER_ID, account.id)
            editor.putString(KEY_USERNAME, account.username)
            editor.putString(KEY_DISPLAY_NAME, account.displayName)
            editor.putString(KEY_AVATAR_URL, account.avatarUrl.orEmpty())
        }
        editor.apply()
    }

    private fun buildAvatarUrl(userId: String, avatarHash: String?, discriminator: String?): String? {
        if (userId.isBlank()) return null
        val normalizedAvatarHash = avatarHash?.takeIf { it.isNotBlank() }
        if (normalizedAvatarHash != null) {
            val extension = if (normalizedAvatarHash.startsWith("a_")) "gif" else "png"
            return "https://cdn.discordapp.com/avatars/$userId/$normalizedAvatarHash.$extension?size=256"
        }
        val defaultIndex = discriminator?.toIntOrNull()?.takeIf { it > 0 }?.rem(5)
            ?: userId.toLongOrNull()?.let { ((it shr 22) % 6L).toInt() }
            ?: 0
        return "https://cdn.discordapp.com/embed/avatars/$defaultIndex.png"
    }

    private fun TokenResponse.toAuthSession(
        account: DiscordAccount?,
        fallbackRefreshToken: String? = null,
    ): DiscordAuthSession {
        val expiresInMillis = expiresInSeconds.coerceAtLeast(0L) * 1000L
        val expiresAt = if (expiresInMillis > 0L) {
            System.currentTimeMillis() + expiresInMillis
        } else 0L

        return DiscordAuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken ?: fallbackRefreshToken,
            expiresAtMillis = expiresAt,
            account = account,
        )
    }

    private fun postForm(url: String, params: Map<String, String>): String {
        val body = params.entries.joinToString(separator = "&") { (key, value) ->
            "${key.urlEncode()}=${value.urlEncode()}"
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = REQUEST_TIMEOUT_MS
            readTimeout = REQUEST_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json")
        }

        connection.outputStream.use { output ->
            output.write(body.toByteArray(Charsets.UTF_8))
        }

        return connection.readResponse()
    }

    private fun getJson(url: String, bearerToken: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = REQUEST_TIMEOUT_MS
            readTimeout = REQUEST_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Accept", "application/json")
        }

        return connection.readResponse()
    }

    private fun HttpURLConnection.readResponse(): String {
        val status = responseCode
        val stream = if (status in 200..299) inputStream else errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        disconnect()

        if (status !in 200..299) {
            throw IOException("Discord OAuth request failed with HTTP $status: $body")
        }

        return body
    }

    private fun randomUrlSafeString(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun sha256Base64Url(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun String.urlEncode(): String = URLEncoder.encode(this, Charsets.UTF_8.name())

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresInSeconds: Long = 0L,
    )

    @Serializable
    private data class UserInfoResponse(
        @SerialName("id") val id: String? = null,
        @SerialName("sub") val sub: String? = null,
        @SerialName("avatar") val avatar: String? = null,
        @SerialName("discriminator") val discriminator: String? = null,
        @SerialName("preferred_username") val preferredUsername: String? = null,
        @SerialName("name") val name: String? = null,
        @SerialName("nickname") val nickname: String? = null,
        @SerialName("username") val username: String? = null,
        @SerialName("global_name") val globalName: String? = null,
    )
}
