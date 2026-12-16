package com.codetrio.spatialflow.telegram

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.telegram.core.TelegramException
import kotlinx.telegram.core.TelegramFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal object TdEngine {
    private const val TAG = "TdEngine"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    @PublishedApi
    internal var flow: TelegramFlow? = null
        private set

    @Volatile
    var lastStartError: String? = null
        private set

    val isRunning: Boolean
        get() = flow != null

    private fun crashNoteFile(context: Context): File =
        File(File(context.applicationContext.filesDir, "tdlib-native"), "last-crash.txt")

    fun readPersistedCrashNote(context: Context): String? =
        runCatching {
            val file = crashNoteFile(context)
            if (file.isFile) file.readText().trim().take(600) else null
        }.getOrNull()

    fun clearPersistedCrashNote(context: Context) {
        runCatching { crashNoteFile(context).delete() }
    }

    private fun installFatalLogRecorder(context: Context) {
        val noteFile = crashNoteFile(context)
        Client.setLogMessageHandler(
            2,
            Client.LogMessageHandler { level, message ->
                if (level <= 0) {
                    runCatching {
                        noteFile.parentFile?.mkdirs()
                        noteFile.writeText("[${System.currentTimeMillis()}] $message")
                    }
                    Log.e(TAG, "TDLib fatal: $message")
                } else {
                    Log.d("TdLib", "[$level] $message")
                }
            },
        )
    }

    private class ChannelResultHandler(
        private val channel: Channel<TdApi.Object>,
    ) : TelegramFlow.ResultHandlerFlow, Flow<TdApi.Object> {
        private val cold = channel.receiveAsFlow()

        override fun onResult(result: TdApi.Object?) {
            result?.let { channel.trySend(it) }
        }

        override suspend fun collect(collector: FlowCollector<TdApi.Object>) {
            cold.collect(collector)
        }
    }

    private val updateChannel = Channel<TdApi.Object>(Channel.UNLIMITED)

    fun start(context: Context): Boolean {
        if (started.get()) return true
        synchronized(this) {
            if (started.get()) return true

            val appContext = context.applicationContext
            TdStartTrace.step(appContext, "engine-start-begin")
            if (!TdLibNativeLibrary.ensureLoaded(appContext)) {
                lastStartError =
                    TdLibNativeLibrary.lastLoadError
                        ?: "TDLib native library is not available"
                return false
            }

            runCatching { installFatalLogRecorder(appContext) }
                .onFailure {
                    Log.w(TAG, "Installing the TDLib log recorder failed", it)
                    TdStartTrace.step(appContext, "log-recorder-failed", it.javaClass.simpleName)
                }
            TdStartTrace.step(appContext, "log-recorder-ok")

            runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
                .onFailure { failure ->
                    Log.e(TAG, "The TDLib native interface failed to come up", failure)
                    lastStartError =
                        ("TDLib native interface failed to come up: " +
                            "${failure.javaClass.simpleName}: ${failure.message.orEmpty()}")
                            .take(300)
                    TdStartTrace.step(appContext, "verbosity-failed", lastStartError.orEmpty().take(160))
                    return false
                }
            TdStartTrace.step(appContext, "verbosity-ok")

            val handler = ChannelResultHandler(updateChannel)
            TdStartTrace.step(appContext, "client-create-begin")
            val boot = runCatching {
                val client = Client.create(
                    handler,
                    { throwable -> Log.e(TAG, "TDLib update handler exception", throwable) },
                    { throwable -> Log.e(TAG, "TDLib exception", throwable) },
                )
                val telegramFlow = TelegramFlow(handler)
                telegramFlow.attachClient(client)
                telegramFlow to client
            }
            val (telegramFlow, _) = boot.getOrElse { failure ->
                Log.e(TAG, "Creating the TDLib client failed", failure)
                lastStartError =
                    "Engine start failed: ${failure.javaClass.simpleName}: ${failure.message.orEmpty()}"
                        .take(200)
                return false
            }
            flow = telegramFlow
            lastStartError = null
            started.set(true)
            TdStartTrace.step(appContext, "client-create-ok")

            scope.launch {
                runCatching { telegramFlow.collect { dispatch(it) } }
                    .onFailure { Log.w(TAG, "TDLib update loop ended", it) }
            }
            return true
        }
    }

    fun reset() {
        synchronized(this) {
            started.set(false)
            flow = null
        }
    }

    suspend inline fun <reified T : TdApi.Object> send(function: TdApi.Function<T>): T {
        val current = flow ?: throw IOException("Telegram engine is not running")
        return try {
            current.sendFunctionAsync(function)
        } catch (e: TelegramException.Error) {
            throw TelegramApiException(0, e.message ?: "unknown Telegram error")
        }
    }

    private suspend fun dispatch(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateAuthorizationState ->
                TelegramClient.onAuthorizationStateUpdate(update.authorizationState)

            is TdApi.UpdateNewChat -> TelegramClient.onChatUpdate(update.chat)
            is TdApi.UpdateChatTitle -> TelegramClient.onChatTitleUpdate(update.chatId, update.title)
            is TdApi.UpdateChatPhoto -> TelegramClient.onChatPhotoUpdate(update.chatId, update.photo)

            is TdApi.UpdateNewMessage -> TelegramBotClient.onNewMessage(update.message)
        }
    }
}
