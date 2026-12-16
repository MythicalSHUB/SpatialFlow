package com.codetrio.spatialflow.telegram

import android.content.Context
import android.os.Build
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

sealed interface TelegramAuthState {
    data object Idle : TelegramAuthState
    data object Connecting : TelegramAuthState
    data object WaitPhoneNumber : TelegramAuthState

    data class WaitCode(
        val phoneNumber: String,
        val codeType: TelegramCodeType,
        val canResend: Boolean,
        val resendTimeoutSeconds: Int,
    ) : TelegramAuthState

    data class WaitPassword(
        val passwordHint: String?,
    ) : TelegramAuthState

    data object Ready : TelegramAuthState
    data object LoggingOut : TelegramAuthState

    data class RuntimeFailed(
        val detail: String?,
    ) : TelegramAuthState

    data class Unsupported(
        val stateName: String,
    ) : TelegramAuthState
}

data class EngineDownloadProgress(
    val progress: Float,
    val statusText: String,
    val currentBytes: Long = 0L,
    val totalBytes: Long = 0L,
)

enum class TelegramCodeType {
    TELEGRAM_APP,
    SMS,
    CALL,
    OTHER,
}

enum class TelegramMessageFilter {
    AUDIO,
    DOCUMENT,
}

class TelegramApiException(
    val code: Int,
    message: String,
) : IOException("Telegram error $code: $message")

object TelegramClient {
    private const val TAG = "TelegramClient"
    const val STREAM_DOWNLOAD_PRIORITY = 32
    private const val HISTORY_PRIME_LIMIT = 100
    private const val LOCAL_CHAT_SEARCH_LIMIT = 30
    private const val FIRST_AUTH_STATE_TIMEOUT_MS = 10_000L
    private const val LOGOUT_RPC_TIMEOUT_MS = 10_000L
    private const val MAX_NATIVE_CRASHES = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var account: TelegramAccount? = null
        internal set

    private val _authState = MutableStateFlow<TelegramAuthState>(TelegramAuthState.Idle)
    val authState: StateFlow<TelegramAuthState> = _authState.asStateFlow()

    private val _nativeDownloadProgress = MutableStateFlow<EngineDownloadProgress?>(null)
    val nativeDownloadProgress: StateFlow<EngineDownloadProgress?> = _nativeDownloadProgress.asStateFlow()

    private val chatCache = ConcurrentHashMap<Long, TdApi.Chat>()

    val isReady: Boolean
        get() = _authState.value is TelegramAuthState.Ready

    val hasApiCredentials: Boolean
        get() = BuildConfig.TELEGRAM_API_ID > 0 || BuildConfig.TELEGRAM_API_HASH.isNotBlank()

    suspend fun downloadNativeEngine(context: Context): Boolean = initMutex.withLock {
        if (TdEngine.isRunning || isReady) return true
        appContext = context.applicationContext

        // Reset any previous failed state so the user can cleanly retry
        if (_authState.value is TelegramAuthState.RuntimeFailed) {
            _authState.value = TelegramAuthState.Idle
            TdEngine.reset()
            TdLibNativeLibrary.clearLoadError()
        }

        _nativeDownloadProgress.value = EngineDownloadProgress(
            progress = 0f,
            statusText = "Connecting to download server...",
        )

        val downloaded = runCatching {
            TdLibNativeLibrary.download(context) { p, status, cur, total ->
                _nativeDownloadProgress.value = EngineDownloadProgress(
                    progress = p,
                    statusText = status,
                    currentBytes = cur,
                    totalBytes = total,
                )
            }
        }.getOrDefault(false)

        _nativeDownloadProgress.value = null

        if (!downloaded) {
            val err = TdLibNativeLibrary.lastLoadError ?: "Failed to download engine"
            _authState.value = TelegramAuthState.RuntimeFailed(
                runtimeFailureDetail(context, "Could not download the Telegram engine: $err", null),
            )
            return false
        }

        if (!TdEngine.start(context)) {
            val err = TdEngine.lastStartError ?: "Engine start failed"
            _authState.value = TelegramAuthState.RuntimeFailed(
                runtimeFailureDetail(context, err, null),
            )
            return false
        }

        _authState.value = TelegramAuthState.Connecting
        return true
    }

    fun ensureStarted(context: Context, allowEngineDownload: Boolean = true): Boolean {
        if (!hasApiCredentials) return false
        if (TdEngine.isRunning || isReady) return true
        if (_authState.value is TelegramAuthState.Unsupported) return false
        if (_authState.value is TelegramAuthState.RuntimeFailed) return false
        appContext = context.applicationContext
        val wantsDownload =
            allowEngineDownload &&
                runCatching { sessionDir(context).exists() }.getOrDefault(false)
        scope.launch {
            runCatching { initialize(context, allowEngineDownload = wantsDownload) }
                .onFailure { Log.w(TAG, "Telegram init failed", it) }
        }
        return true
    }

    suspend fun ensureStartedAwait(context: Context): Boolean {
        if (!hasApiCredentials) return false
        appContext = context.applicationContext
        if (readCrashCounter(context) >= MAX_NATIVE_CRASHES) {
            Log.w(TAG, "Deliberate login-screen retry: resetting the native-crash budget")
            writeCrashCounter(context, 0)
        }
        if (_authState.value is TelegramAuthState.RuntimeFailed) {
            _authState.value = TelegramAuthState.Idle
            TdEngine.reset()
            TdLibNativeLibrary.clearLoadError()
        }
        return initialize(context, allowEngineDownload = true)
    }

    fun startIfSessionExists(context: Context): Boolean {
        if (!runCatching { sessionDir(context).exists() }.getOrDefault(false)) return false
        if (!runCatching { engineHealthyMarker(context).isFile }.getOrDefault(false)) return false
        return ensureStarted(context, allowEngineDownload = false)
    }

    private fun sessionDir(context: Context): File = File(File(context.filesDir, "telegram"), "db")

    private fun engineStartMarker(context: Context): File =
        File(File(context.filesDir, "tdlib-native"), "engine-starting")

    private fun engineHealthyMarker(context: Context): File =
        File(File(context.filesDir, "tdlib-native"), "engine-healthy")

    private fun crashCounterFile(context: Context): File =
        File(File(context.filesDir, "tdlib-native"), "engine-crash-count")

    private fun readCrashCounter(context: Context): Int =
        runCatching { crashCounterFile(context).readText().trim().toIntOrNull() ?: 0 }.getOrDefault(0)

    private fun writeCrashCounter(context: Context, value: Int) =
        runCatching {
            crashCounterFile(context).apply {
                parentFile?.mkdirs()
                writeText(value.toString())
            }
        }

    private fun healCrashedEngineState(context: Context): Boolean {
        val starting = engineStartMarker(context)
        val healthy = engineHealthyMarker(context)
        val crashes = readCrashCounter(context)

        if (!runCatching { healthy.isFile }.getOrDefault(false)) {
            val crashedLastStart = runCatching { starting.isFile }.getOrDefault(false)
            val observedCrashes = crashes + if (crashedLastStart) 1 else 0
            if (crashedLastStart) writeCrashCounter(context, observedCrashes)
            if (observedCrashes >= MAX_NATIVE_CRASHES) {
                Log.e(TAG, "TDLib engine died natively $observedCrashes times in a row; refusing to start")
                runCatching { starting.delete() }
                return false
            }
            if (runCatching { sessionDir(context).exists() }.getOrDefault(false)) {
                Log.w(TAG, "Resetting a Telegram database the engine never completed a start on (crashed=$crashedLastStart)")
                runCatching {
                    File(context.filesDir, "telegram/db").deleteRecursively()
                    File(context.filesDir, "telegram/files").deleteRecursively()
                }
            }
            return true
        }

        if (!runCatching { starting.isFile }.getOrDefault(false)) {
            if (crashes != 0) writeCrashCounter(context, 0)
            return true
        }

        if (crashes < 1) {
            writeCrashCounter(context, crashes + 1)
            Log.w(TAG, "A TDLib start died mid-flight after a healthy start; retrying on the crash-safe binlog")
            runCatching { starting.delete() }
            return true
        }

        Log.w(TAG, "Repeated mid-flight TDLib deaths; resetting the local Telegram database and session")
        runCatching {
            File(context.filesDir, "telegram/db").deleteRecursively()
            File(context.filesDir, "telegram/files").deleteRecursively()
            healthy.delete()
            starting.delete()
            writeCrashCounter(context, 0)
        }
        return true
    }

    private fun runtimeFailureDetail(
        context: Context,
        base: String?,
        crashNote: String?,
    ): String? {
        val logcatEvidence = NativeCrashReporter.summarize(context)
        val stepTail = TdStartTrace.tail(context, 6)?.let { tail ->
            "last steps: " + tail.lines().joinToString(" | ") { it.substringAfter("] ") }
        }
        return listOfNotNull(
            base?.take(220),
            crashNote?.take(220)?.let { "last native crash: $it" },
            logcatEvidence,
            stepTail?.take(240),
        ).joinToString("; ").ifBlank { null }
    }

    private suspend fun initialize(
        context: Context,
        allowEngineDownload: Boolean,
    ): Boolean = initMutex.withLock {
        if (TdEngine.isRunning || isReady) return true

        NativeCrashReporter.maybeCapture(context)
        TdStartTrace.attempt(context)

        val previousCrashNote = TdEngine.readPersistedCrashNote(context)
        if (previousCrashNote != null) {
            Log.e(TAG, "TDLib died natively on a previous engine start: $previousCrashNote")
        }

        if (!healCrashedEngineState(context)) {
            _authState.value = TelegramAuthState.RuntimeFailed(
                runtimeFailureDetail(
                    context,
                    "The Telegram engine crashed repeatedly on this device; open the Telegram login screen to retry",
                    previousCrashNote,
                ),
            )
            return false
        }

        var firstStateArrived = false
        try {
            runCatching {
                engineStartMarker(context).apply {
                    parentFile?.mkdirs()
                    writeText(System.currentTimeMillis().toString())
                }
            }

            if (TdLibNativeLibrary.needsDownload(context)) {
                if (!allowEngineDownload) {
                    return true
                }
                _nativeDownloadProgress.value = EngineDownloadProgress(
                    progress = 0f,
                    statusText = "Starting TDLib download...",
                )
                val downloaded = runCatching {
                    TdLibNativeLibrary.download(context) { p, status, cur, total ->
                        _nativeDownloadProgress.value = EngineDownloadProgress(
                            progress = p,
                            statusText = status,
                            currentBytes = cur,
                            totalBytes = total,
                        )
                    }
                }.getOrDefault(false)
                _nativeDownloadProgress.value = null
                if (!downloaded) {
                    val err = TdLibNativeLibrary.lastLoadError.orEmpty()
                    TdStartTrace.step(context, "download-failed", err.take(160))
                    _authState.value = TelegramAuthState.RuntimeFailed(
                        runtimeFailureDetail(context, "Could not download the Telegram engine: $err", previousCrashNote),
                    )
                    return false
                }
            }

            if (!TdEngine.start(context)) {
                _authState.value = TelegramAuthState.RuntimeFailed(
                    runtimeFailureDetail(context, TdEngine.lastStartError?.take(220), previousCrashNote),
                )
                return false
            }

            _authState.value = TelegramAuthState.Connecting

            firstStateArrived = withTimeoutOrNull(FIRST_AUTH_STATE_TIMEOUT_MS) {
                var arrived = false
                while (!arrived) {
                    val state = _authState.value
                    if (state !is TelegramAuthState.Idle && state !is TelegramAuthState.Connecting) {
                        TdStartTrace.step(context, "first-state", state.javaClass.simpleName)
                        arrived = true
                    } else {
                        delay(100)
                    }
                }
                arrived
            } ?: false
            if (!firstStateArrived) {
                TdStartTrace.step(context, "first-state-timeout")
            }
            if (firstStateArrived) {
                runCatching {
                    engineHealthyMarker(context).apply {
                        parentFile?.mkdirs()
                        writeText(System.currentTimeMillis().toString())
                    }
                }
                writeCrashCounter(context, 0)
                TdEngine.clearPersistedCrashNote(context)
            }
            true
        } finally {
            runCatching { engineStartMarker(context).delete() }
        }
    }

    suspend fun logOut() {
        runCatching { TelegramDataSource.cancelRetainedDownloads() }
        _authState.value = TelegramAuthState.LoggingOut
        val loggedOut = runCatching {
            withTimeout(LOGOUT_RPC_TIMEOUT_MS) { TdEngine.send<TdApi.Ok>(TdApi.LogOut()) }
        }.isSuccess
        if (!loggedOut) {
            runCatching { withTimeout(LOGOUT_RPC_TIMEOUT_MS) { TdEngine.send<TdApi.Ok>(TdApi.Close()) } }
            runCatching { delay(500) }
            val context = appContext
            if (context != null) {
                runCatching { File(context.filesDir, "telegram").deleteRecursively() }
            }
            TdEngine.reset()
            _authState.value = TelegramAuthState.Idle
        }
        account = null
        chatCache.clear()
    }

    suspend fun submitPhoneNumber(phoneNumber: String) {
        requireStarted()
        TdEngine.send<TdApi.Ok>(
            TdApi.SetAuthenticationPhoneNumber(phoneNumber.trim(), null),
        )
    }

    suspend fun submitCode(code: String) {
        requireStarted()
        TdEngine.send<TdApi.Ok>(TdApi.CheckAuthenticationCode(code.trim()))
    }

    suspend fun submitPassword(password: String) {
        requireStarted()
        TdEngine.send<TdApi.Ok>(TdApi.CheckAuthenticationPassword(password))
    }

    suspend fun resendCode() {
        requireStarted()
        TdEngine.send<TdApi.Ok>(
            TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest()),
        )
    }

    suspend fun getMe(): TelegramAccount {
        requireStarted()
        val me = userToAccount(TdEngine.send<TdApi.User>(TdApi.GetMe()))
        account = me
        return me
    }

    internal suspend fun onAuthorizationStateUpdate(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> sendTdlibParameters()
            is TdApi.AuthorizationStateWaitPhoneNumber -> _authState.value = TelegramAuthState.WaitPhoneNumber
            is TdApi.AuthorizationStateWaitCode -> {
                val codeInfo = state.codeInfo
                _authState.value = TelegramAuthState.WaitCode(
                    phoneNumber = codeInfo?.phoneNumber.orEmpty(),
                    codeType = codeTypeOf(codeInfo?.type),
                    canResend = codeInfo?.nextType != null,
                    resendTimeoutSeconds = codeInfo?.timeout ?: 0,
                )
            }
            is TdApi.AuthorizationStateWaitPassword ->
                _authState.value = TelegramAuthState.WaitPassword(state.passwordHint?.takeIf(String::isNotBlank))
            is TdApi.AuthorizationStateReady -> {
                _authState.value = TelegramAuthState.Ready
                scope.launch { runCatching { getMe() } }
            }
            is TdApi.AuthorizationStateLoggingOut -> _authState.value = TelegramAuthState.LoggingOut
            is TdApi.AuthorizationStateClosed -> {
                TdEngine.reset()
                chatCache.clear()
                account = null
                _authState.value = TelegramAuthState.Idle
            }
            else -> _authState.value = TelegramAuthState.Unsupported(state.javaClass.simpleName)
        }
    }

    private suspend fun sendTdlibParameters() {
        val context = appContext ?: return
        val apiId = BuildConfig.TELEGRAM_API_ID
        val apiHash = BuildConfig.TELEGRAM_API_HASH
        val baseDir = File(context.filesDir, "telegram")
        val parameters = TdApi.SetTdlibParameters(
            false,
            File(baseDir, "db").absolutePath,
            File(baseDir, "files").absolutePath,
            ByteArray(0),
            true,
            true,
            true,
            false,
            apiId,
            apiHash,
            Locale.getDefault().language.ifBlank { "en" },
            Build.MODEL ?: "Android",
            Build.VERSION.RELEASE ?: "0",
            BuildConfig.VERSION_NAME,
        )
        try {
            TdEngine.send<TdApi.Ok>(parameters)
        } catch (e: Exception) {
            Log.e(TAG, "SetTdlibParameters failed", e)
            _authState.value = TelegramAuthState.Unsupported("InvalidApiCredentials")
        }
    }

    internal fun onChatUpdate(chat: TdApi.Chat) {
        chatCache[chat.id] = chat
    }

    internal fun onChatTitleUpdate(chatId: Long, title: String) {
        chatCache[chatId]?.title = title
    }

    internal fun onChatPhotoUpdate(chatId: Long, photo: TdApi.ChatPhotoInfo?) {
        chatCache[chatId]?.photo = photo
    }

    private fun codeTypeOf(type: TdApi.AuthenticationCodeType?): TelegramCodeType =
        when (type) {
            is TdApi.AuthenticationCodeTypeTelegramMessage -> TelegramCodeType.TELEGRAM_APP
            is TdApi.AuthenticationCodeTypeSms -> TelegramCodeType.SMS
            is TdApi.AuthenticationCodeTypeCall,
            is TdApi.AuthenticationCodeTypeFlashCall,
            is TdApi.AuthenticationCodeTypeMissedCall -> TelegramCodeType.CALL
            else -> TelegramCodeType.OTHER
        }

    suspend fun searchChannels(query: String): List<TelegramChannel> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val chatIds = linkedSetOf<Long>()
        extractInviteLink(trimmed)?.let { inviteLink ->
            runCatching {
                val inviteInfo = TdEngine.send<TdApi.ChatInviteLinkInfo>(TdApi.CheckChatInviteLink(inviteLink))
                val joinedChatId = runCatching {
                    val joinResult = TdEngine.send<TdApi.ChatJoinResult>(TdApi.JoinChatByInviteLink(inviteLink))
                    (joinResult as? TdApi.ChatJoinResultSuccess)?.chatId
                }.getOrNull()
                val chatId = joinedChatId ?: inviteInfo.chatId
                if (chatId != 0L) {
                    chatIds += chatId
                }
            }.onFailure { e -> Log.w(TAG, "Failed to resolve Telegram invite link", e) }
        }

        extractUsername(trimmed)?.let { username ->
            runCatching { TdEngine.send<TdApi.Chat>(TdApi.SearchPublicChat(username)) }
                .onSuccess { chatIds += it.id }
        }
        runCatching { TdEngine.send<TdApi.Chats>(TdApi.SearchPublicChats(trimmed, null)) }
            .onSuccess { chatIds += it.chatIds.toList() }

        runCatching { TdEngine.send<TdApi.Chats>(TdApi.SearchChats(trimmed, null, LOCAL_CHAT_SEARCH_LIMIT)) }
            .onSuccess { chatIds += it.chatIds.toList() }

        return chatIds.mapNotNull { chatId ->
            runCatching { toChannel(getChat(chatId)) }.getOrNull()
        }
    }

    suspend fun getChat(chatId: Long): TdApi.Chat = chatCache[chatId] ?: TdEngine.send<TdApi.Chat>(TdApi.GetChat(chatId))

    suspend fun channelInfo(chatId: Long): TelegramChannel? =
        runCatching { toChannel(getChat(chatId)) }.getOrNull()

    suspend fun openChat(chatId: Long) {
        runCatching { TdEngine.send<TdApi.Ok>(TdApi.OpenChat(chatId)) }
    }

    suspend fun primeChatHistory(
        chatId: Long,
        maxRounds: Int = 8,
        perRoundDelayMs: Long = 400L,
    ): Boolean {
        runCatching { getChat(chatId) }

        var fromMessageId = 0L
        repeat(maxRounds) { round ->
            val messages = runCatching {
                TdEngine.send<TdApi.Messages>(
                    TdApi.GetChatHistory(chatId, fromMessageId, 0, HISTORY_PRIME_LIMIT, false),
                )
            }.getOrNull()

            val count = messages?.messages?.size ?: 0
            if (count > 0) {
                Log.d(TAG, "primeChatHistory($chatId): round ${round + 1} loaded $count messages")
                return true
            }

            delay(perRoundDelayMs)
            fromMessageId = 0L
        }
        Log.w(TAG, "primeChatHistory($chatId): no history after $maxRounds rounds")
        return false
    }

    suspend fun fetchAudioPage(
        chatId: Long,
        fromMessageId: Long,
        limit: Int,
        filter: TelegramMessageFilter,
    ): TelegramAudioPage {
        val found = TdEngine.send<TdApi.FoundChatMessages>(
            TdApi.SearchChatMessages(
                chatId,
                null,
                "",
                null,
                fromMessageId,
                0,
                limit,
                tdFilterOf(filter),
            ),
        )
        return TelegramAudioPage(
            tracks = found.messages.mapNotNull(::messageToTrack),
            nextFromMessageId = found.nextFromMessageId,
        )
    }

    suspend fun resolveTrack(
        chatId: Long,
        messageId: Long,
    ): TelegramTrack? {
        val message = runCatching { TdEngine.send<TdApi.Message>(TdApi.GetMessage(chatId, messageId)) }
            .getOrNull() ?: return null
        return messageToTrack(message)
    }

    private fun tdFilterOf(filter: TelegramMessageFilter): TdApi.SearchMessagesFilter =
        when (filter) {
            TelegramMessageFilter.AUDIO -> TdApi.SearchMessagesFilterAudio()
            TelegramMessageFilter.DOCUMENT -> TdApi.SearchMessagesFilterDocument()
        }

    fun messageToTrack(message: TdApi.Message): TelegramTrack? =
        when (val content = message.content) {
            is TdApi.MessageAudio -> {
                val audio = content.audio
                val allThumbs = buildList {
                    audio.albumCoverThumbnail?.let { add(it) }
                    audio.externalAlbumCovers?.forEach { if (it != null) add(it) }
                }
                val bestThumb = allThumbs.maxByOrNull { it.width * it.height }
                val bestThumbFileId = bestThumb?.file?.id ?: audio.albumCoverThumbnail?.file?.id ?: 0
                TelegramTrack(
                    chatId = message.chatId,
                    messageId = message.id,
                    fileId = audio.audio.id,
                    fileUniqueId = audio.audio.remote?.uniqueId.orEmpty(),
                    title = audio.title.orEmpty(),
                    performer = audio.performer?.takeIf(String::isNotBlank),
                    fileName = audio.fileName.orEmpty(),
                    mimeType = audio.mimeType.orEmpty(),
                    durationSeconds = audio.duration,
                    sizeBytes = audio.audio.size,
                    dateSeconds = message.date,
                    albumCoverMinithumbnail = audio.albumCoverMinithumbnail?.data,
                    thumbnailFileId = bestThumbFileId,
                    hasThumbnail = bestThumbFileId > 0,
                )
            }

            is TdApi.MessageDocument -> {
                val document = content.document
                val fileName = document.fileName.orEmpty()
                val mimeType = document.mimeType.orEmpty()
                if (!isAudioDocument(mimeType, fileName)) {
                    null
                } else {
                    val thumbFileId = document.thumbnail?.file?.id ?: 0
                    TelegramTrack(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = document.document.id,
                        fileUniqueId = document.document.remote?.uniqueId.orEmpty(),
                        title = "",
                        performer = null,
                        fileName = fileName,
                        mimeType = mimeType,
                        durationSeconds = 0,
                        sizeBytes = document.document.size,
                        dateSeconds = message.date,
                        albumCoverMinithumbnail = document.minithumbnail?.data,
                        thumbnailFileId = thumbFileId,
                        hasThumbnail = thumbFileId > 0,
                    )
                }
            }

            else -> null
        }

    suspend fun getFile(fileId: Int): TdApi.File = TdEngine.send<TdApi.File>(TdApi.GetFile(fileId))

    suspend fun resolveTrackFile(
        chatId: Long,
        messageId: Long,
    ): TdApi.File? {
        runCatching { getChat(chatId) }
        val message = runCatching { TdEngine.send<TdApi.Message>(TdApi.GetMessage(chatId, messageId)) }
            .getOrNull() ?: return null
        return when (val content = message.content) {
            is TdApi.MessageAudio -> content.audio.audio
            is TdApi.MessageDocument -> content.document.document
            else -> null
        }
    }

    suspend fun startDownload(
        fileId: Int,
        offset: Long,
    ): TdApi.File = TdEngine.send<TdApi.File>(
        TdApi.DownloadFile(fileId, STREAM_DOWNLOAD_PRIORITY, offset, 0L, false),
    )

    suspend fun cancelDownload(fileId: Int) {
        runCatching { TdEngine.send<TdApi.Ok>(TdApi.CancelDownloadFile(fileId, false)) }
    }

    suspend fun readFilePart(
        fileId: Int,
        offset: Long,
        count: Long,
    ): ByteArray = TdEngine.send<TdApi.Data>(TdApi.ReadFilePart(fileId, offset, count)).data

    suspend fun downloadFileBlocking(fileId: Int): String? {
        if (fileId <= 0) return null
        val existing = runCatching { getFile(fileId) }.getOrNull()
        existing?.local?.takeIf { it.isDownloadingCompleted && it.path.isNotEmpty() }?.let {
            thumbnailPathCache[fileId] = it.path
            return it.path
        }
        val downloaded = runCatching {
            TdEngine.send<TdApi.File>(
                TdApi.DownloadFile(fileId, STREAM_DOWNLOAD_PRIORITY, 0L, 0L, true),
            )
        }.getOrNull() ?: return null
        return downloaded.local.path.takeIf { it.isNotEmpty() }?.also {
            thumbnailPathCache[fileId] = it
        }
    }

    private val thumbnailPathCache = ConcurrentHashMap<Int, String>()

    fun getCachedThumbnailPath(fileId: Int): String? {
        if (fileId <= 0) return null
        return thumbnailPathCache[fileId]?.takeIf { File(it).exists() }
    }

    suspend fun downloadThumbnailFile(fileId: Int): String? = withContext(Dispatchers.IO) {
        val cached = getCachedThumbnailPath(fileId)
        if (!cached.isNullOrEmpty() && File(cached).exists()) {
            return@withContext "file://$cached"
        }
        val path = downloadFileBlocking(fileId)
        if (!path.isNullOrEmpty() && File(path).exists()) {
            thumbnailPathCache[fileId] = path
            "file://$path"
        } else null
    }

    fun getTrackArtworkModel(track: TelegramTrack): Any? {
        val hqPath = getCachedThumbnailPath(track.thumbnailFileId)
        if (!hqPath.isNullOrEmpty() && File(hqPath).exists()) {
            return File(hqPath)
        }
        val cachedMini = cacheArtwork(
            uniqueKey = track.fileUniqueId.ifEmpty { "${track.chatId}-${track.messageId}" },
            data = track.albumCoverMinithumbnail,
        )
        if (!cachedMini.isNullOrBlank()) {
            return cachedMini
        }
        val rawMini = track.albumCoverMinithumbnail
        if (rawMini != null && rawMini.isNotEmpty()) {
            return if (TgStrippedJpeg.isStripped(rawMini)) {
                TgStrippedJpeg.reconstruct(rawMini) ?: rawMini
            } else rawMini
        }
        return null
    }

    suspend fun extractHighestQualityArtwork(track: TelegramTrack): String? = withContext(Dispatchers.IO) {
        if (track.thumbnailFileId > 0) {
            val downloaded = downloadThumbnailFile(track.thumbnailFileId)
            if (!downloaded.isNullOrBlank()) return@withContext downloaded
        }
        cacheArtwork(
            uniqueKey = track.fileUniqueId.ifEmpty { "${track.chatId}-${track.messageId}" },
            data = track.albumCoverMinithumbnail,
        )
    }

    suspend fun downloadChatPhotoFile(
        chatId: Long,
        big: Boolean = false,
    ): String? =
        runCatching {
            val chat = getChat(chatId)
            val photo = chat.photo ?: return@runCatching null
            val size = if (big) photo.big else photo.small
            downloadFileBlocking(size.id)
        }.getOrNull()

    fun cacheArtwork(
        uniqueKey: String,
        data: ByteArray?,
    ): String? {
        if (data == null || data.isEmpty()) return null
        val context = appContext ?: return null
        return runCatching {
            val dir = File(context.cacheDir, "telegram_artwork").apply { mkdirs() }
            val safeKey = uniqueKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(dir, "$safeKey.jpg")
            if (!file.exists()) {
                val jpeg = if (TgStrippedJpeg.isStripped(data)) {
                    TgStrippedJpeg.reconstruct(data) ?: data
                } else data
                file.writeBytes(jpeg)
            }
            "file://${file.absolutePath}"
        }.getOrNull()
    }

    private suspend fun requireStarted() {
        val context = appContext
        if (!TdEngine.isRunning && context != null) {
            initialize(context, allowEngineDownload = true)
        }
        if (!TdEngine.isRunning) {
            throw IOException("Telegram client is not running")
        }
    }

    private suspend fun toChannel(chat: TdApi.Chat): TelegramChannel? {
        val type = chat.type as? TdApi.ChatTypeSupergroup ?: return null
        val supergroup = runCatching { TdEngine.send<TdApi.Supergroup>(TdApi.GetSupergroup(type.supergroupId)) }.getOrNull()
        return TelegramChannel(
            chatId = chat.id,
            title = chat.title,
            username = supergroup?.usernames?.activeUsernames?.firstOrNull()?.takeIf(String::isNotBlank),
            memberCount = supergroup?.memberCount ?: 0,
            isBroadcastChannel = type.isChannel,
            photoMinithumbnail = chat.photo?.minithumbnail?.data?.let(TgStrippedJpeg::reconstruct),
        )
    }

    private fun userToAccount(user: TdApi.User): TelegramAccount =
        TelegramAccount(
            id = user.id,
            firstName = user.firstName.orEmpty(),
            lastName = user.lastName?.takeIf(String::isNotBlank),
            username = user.usernames?.activeUsernames?.firstOrNull(),
            phoneNumber = user.phoneNumber?.takeIf(String::isNotBlank),
            isBot = user.type is TdApi.UserTypeBot,
        )

    private fun extractUsername(query: String): String? {
        val trimmed = query.trim()
        val fromLink = Regex("(?:https?://)?t(?:elegram)?\\.me/([A-Za-z0-9_]{3,})", RegexOption.IGNORE_CASE)
            .find(trimmed)?.groupValues?.get(1)
        if (fromLink != null) return fromLink
        if (trimmed.startsWith("@")) {
            return trimmed.removePrefix("@").takeIf { it.matches(Regex("[A-Za-z0-9_]{3,}")) }
        }
        return null
    }

    private fun extractInviteLink(query: String): String? {
        val trimmed = query.trim()
        val inviteRegex = Regex("((?:https?://)?t(?:elegram)?\\.me/(?:\\+|joinchat/|add/)[A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
        val match = inviteRegex.find(trimmed) ?: return null
        val link = match.groupValues[1]
        return if (link.startsWith("http")) link else "https://$link"
    }
}
