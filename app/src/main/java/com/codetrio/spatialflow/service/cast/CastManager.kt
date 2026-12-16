package com.codetrio.spatialflow.service.cast

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.cast.Cast
import androidx.media3.cast.CastParams
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.app.MediaRouteChooserDialog
import androidx.mediarouter.app.MediaRouteControllerDialog
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.ApplicationMetadata
import com.google.android.gms.cast.Cast as GmsCast
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

enum class CastDeviceType {
    PHONE,
    TV,
    SPEAKER,
    GROUP,
    RECEIVER
}

enum class CastConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    UNAVAILABLE
}

data class CastDeviceRoute(
    val routeId: String,
    val name: String,
    val description: String,
    val deviceType: CastDeviceType,
    val connectionState: Int,
    val isSelected: Boolean,
    val isGroup: Boolean,
    val volume: Int,
    val volumeMax: Int,
    val isVolumeFixed: Boolean,
    val modelName: String?,
    val ipAddress: String?,
    val hasAudioOut: Boolean,
    val hasVideoOut: Boolean,
    val hasMultiZoneGroup: Boolean
)

data class CastGroupMember(
    val routeId: String,
    val name: String,
    val isSelectedInGroup: Boolean,
    val isGroupable: Boolean,
    val isUnselectable: Boolean,
    val volume: Int,
    val volumeMax: Int,
    val isVolumeFixed: Boolean
)

data class CastLiveState(
    val isCastFrameworkAvailable: Boolean = true,
    val castUnavailableReason: String? = null,
    val isWifiConnected: Boolean = true,
    val isScanning: Boolean = false,
    val connectionStatus: CastConnectionStatus = CastConnectionStatus.DISCONNECTED,
    val connectedDeviceName: String? = null,
    val connectedDeviceModel: String? = null,
    val connectedDeviceIp: String? = null,
    val connectedDeviceVersion: String? = null,
    val hasAudioOutCapability: Boolean = false,
    val hasVideoOutCapability: Boolean = false,
    val hasMultiZoneCapability: Boolean = false,
    val receiverAppName: String? = null,
    val receiverAppStatus: String? = null,
    val standbyState: Int = GmsCast.STANDBY_STATE_UNKNOWN,
    val activeInputState: Int = GmsCast.ACTIVE_INPUT_STATE_UNKNOWN,
    val volume: Double = 0.5,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val isPlayingRemote: Boolean = false,
    val isBuffering: Boolean = false,
    val remoteTitle: String? = null,
    val remoteArtist: String? = null,
    val remoteArtworkUrl: String? = null,
    val isCurrentTrackCastable: Boolean = true,
    val castWarningMessage: String? = null,
    val stopReceiverOnDisconnect: Boolean = true,
    val localPhoneOutputLabel: String = "This Phone",
    val routes: List<CastDeviceRoute> = emptyList(),
    val groupMembers: List<CastGroupMember> = emptyList()
) {
    val isConnected: Boolean
        get() = connectionStatus == CastConnectionStatus.CONNECTED

    val isConnecting: Boolean
        get() = connectionStatus == CastConnectionStatus.CONNECTING
}

/**
 * Unified Google Cast & MediaRouter engine for SpatialFlow.
 *
 * Designed with strict runtime availability checks and exception isolation
 * so lower Android devices (minSdk 25+) and non-GMS / AOSP ROMs never crash.
 */
@OptIn(UnstableApi::class)
object CastManager {

    private const val TAG = "CastManager"
    private const val PREFS_NAME = "AppSettings"
    private const val KEY_STOP_RECEIVER_ON_DISCONNECT = "cast_stop_receiver_on_disconnect"

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _liveState = MutableStateFlow(CastLiveState())
    val liveState: StateFlow<CastLiveState> = _liveState.asStateFlow()

    @Volatile
    private var appContextRef: WeakReference<Context>? = null

    @Volatile
    private var remotePlayerRef: WeakReference<RemoteCastPlayer>? = null

    @Volatile
    private var isMedia3CastInitialized = false

    private var cachedSelector: MediaRouteSelector? = null
    private var activeCastSession: CastSession? = null
    private var attachedSessionListener = false
    private var attachedRouterCallback = false

    private val castDeviceListener = object : GmsCast.Listener() {
        override fun onApplicationStatusChanged() = refreshActiveSessionTelemetry()
        override fun onApplicationMetadataChanged(applicationMetadata: ApplicationMetadata?) = refreshActiveSessionTelemetry()
        override fun onActiveInputStateChanged(activeInputState: Int) = refreshActiveSessionTelemetry()
        override fun onStandbyStateChanged(standbyState: Int) = refreshActiveSessionTelemetry()
        override fun onVolumeChanged() = refreshActiveSessionTelemetry()
        override fun onDeviceNameChanged() = refreshActiveSessionTelemetry()
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _liveState.update { it.copy(connectionStatus = CastConnectionStatus.CONNECTING) }
            refreshRoutes()
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            bindCastSession(session)
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            unbindCastSession()
            _liveState.update {
                it.copy(
                    connectionStatus = CastConnectionStatus.DISCONNECTED,
                    castWarningMessage = "Could not start Cast session (code $error)"
                )
            }
            refreshRoutes()
        }

        override fun onSessionEnding(session: CastSession) {}

        override fun onSessionEnded(session: CastSession, error: Int) {
            unbindCastSession()
            refreshRoutes()
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _liveState.update { it.copy(connectionStatus = CastConnectionStatus.CONNECTING) }
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            bindCastSession(session)
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            unbindCastSession()
            refreshRoutes()
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            _liveState.update { it.copy(connectionStatus = CastConnectionStatus.CONNECTING) }
        }
    }

    private val mediaRouterCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int, requestedRoute: MediaRouter.RouteInfo) {
            refreshRoutes()
            refreshActiveSessionTelemetry()
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshRoutes()
            refreshActiveSessionTelemetry()
        }

        override fun onProviderAdded(router: MediaRouter, provider: MediaRouter.ProviderInfo) = refreshRoutes()
        override fun onProviderRemoved(router: MediaRouter, provider: MediaRouter.ProviderInfo) = refreshRoutes()
        override fun onProviderChanged(router: MediaRouter, provider: MediaRouter.ProviderInfo) = refreshRoutes()
    }

    private fun runOnMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    /**
     * Checks if Google Play Services is available on the device without throwing.
     */
    fun isCastSupported(context: Context): Boolean {
        return try {
            val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context.applicationContext)
            status == ConnectionResult.SUCCESS
        } catch (t: Throwable) {
            Log.d(TAG, "Play Services unavailable: ${t.message}")
            false
        }
    }

    /**
     * Initializes Media3 Cast early in [android.app.Application.onCreate].
     * Strictly safe on lower Android versions (minSdk 25+) and non-GMS ROMs.
     */
    fun initializeApp(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = WeakReference(appCtx)

        val stopOnDisconnect = try {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_STOP_RECEIVER_ON_DISCONNECT, true)
        } catch (_: Throwable) {
            true
        }
        _liveState.update { it.copy(stopReceiverOnDisconnect = stopOnDisconnect) }

        if (!isCastSupported(appCtx)) {
            _liveState.update {
                it.copy(
                    isCastFrameworkAvailable = false,
                    connectionStatus = CastConnectionStatus.UNAVAILABLE,
                    castUnavailableReason = "Google Play Services is required for Google Cast on this device."
                )
            }
            return
        }

        runOnMain {
            try {
                val cast = Cast.getSingletonInstance(appCtx)
                if (cast.needsInitialization()) {
                    val params = CastParams.Builder()
                        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
                        .setRemoteToLocalEnabled(true)
                        .build()
                    cast.initialize(params)
                }
                isMedia3CastInitialized = true
                val failure = cast.castContextLoadFailure
                if (failure != null) {
                    _liveState.update {
                        it.copy(
                            isCastFrameworkAvailable = false,
                            connectionStatus = CastConnectionStatus.UNAVAILABLE,
                            castUnavailableReason = failure.localizedMessage ?: "Cast initialization unavailable"
                        )
                    }
                } else {
                    _liveState.update {
                        it.copy(
                            isCastFrameworkAvailable = true,
                            castUnavailableReason = null
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Safe fallback: failed to initialize Media3 Cast: ${t.message}")
                _liveState.update {
                    it.copy(
                        isCastFrameworkAvailable = false,
                        connectionStatus = CastConnectionStatus.UNAVAILABLE,
                        castUnavailableReason = "Google Cast unavailable on this system build"
                    )
                }
            }
        }
    }

    /**
     * Safely retrieves [CastContext] or null when unavailable on device.
     */
    fun getCastContextSafely(context: Context): CastContext? {
        val appCtx = context.applicationContext
        if (!isCastSupported(appCtx)) return null
        return try {
            CastContext.getSharedInstance(appCtx)
        } catch (t: Throwable) {
            Log.d(TAG, "CastContext unavailable: ${t.message}")
            null
        }
    }

    /**
     * Safely instantiates Media3 [RemoteCastPlayer] using the non-deprecated Builder API.
     */
    fun createRemoteCastPlayerSafely(
        context: Context,
        mediaItemConverter: MediaItemConverter
    ): RemoteCastPlayer? {
        val appCtx = context.applicationContext
        appContextRef = WeakReference(appCtx)
        if (!isCastSupported(appCtx)) return null
        return try {
            if (!isMedia3CastInitialized) {
                initializeApp(appCtx)
            }
            val cast = Cast.getSingletonInstance(appCtx)
            if (cast.castContextLoadFailure != null) {
                return null
            }
            val player = RemoteCastPlayer.Builder(appCtx)
                .setMediaItemConverter(mediaItemConverter)
                .setSeekBackIncrementMs(5_000L)
                .setSeekForwardIncrementMs(15_000L)
                .setMaxSeekToPreviousPositionMs(3_000L)
                .build()
            remotePlayerRef = WeakReference(player)
            attachSessionListener(appCtx)
            player
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to build RemoteCastPlayer: ${t.message}")
            _liveState.update {
                it.copy(
                    isCastFrameworkAvailable = false,
                    castUnavailableReason = "Unable to initialize remote Cast player"
                )
            }
            null
        }
    }

    fun attachRemotePlayer(player: RemoteCastPlayer?) {
        remotePlayerRef = player?.let { WeakReference(it) }
    }

    private fun attachSessionListener(context: Context) {
        runOnMain {
            if (attachedSessionListener) return@runOnMain
            try {
                val castCtx = getCastContextSafely(context) ?: return@runOnMain
                val sessionManager = castCtx.sessionManager
                sessionManager.addSessionManagerListener(sessionManagerListener, CastSession::class.java)
                attachedSessionListener = true
                sessionManager.currentCastSession?.let { existing ->
                    if (existing.isConnected || existing.isConnecting) {
                        bindCastSession(existing)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Could not attach Cast session listener: ${t.message}")
            }
        }
    }

    private fun bindCastSession(session: CastSession) {
        runOnMain {
            if (activeCastSession !== session) {
                try {
                    activeCastSession?.removeCastListener(castDeviceListener)
                } catch (_: Throwable) {}
                activeCastSession = session
                try {
                    session.addCastListener(castDeviceListener)
                } catch (_: Throwable) {}
            }
            refreshActiveSessionTelemetry()
            refreshRoutes()
        }
    }

    private fun unbindCastSession() {
        runOnMain {
            try {
                activeCastSession?.removeCastListener(castDeviceListener)
            } catch (_: Throwable) {}
            activeCastSession = null
            _liveState.update {
                it.copy(
                    connectionStatus = CastConnectionStatus.DISCONNECTED,
                    connectedDeviceName = null,
                    connectedDeviceModel = null,
                    connectedDeviceIp = null,
                    connectedDeviceVersion = null,
                    hasAudioOutCapability = false,
                    hasVideoOutCapability = false,
                    hasMultiZoneCapability = false,
                    receiverAppName = null,
                    receiverAppStatus = null,
                    standbyState = GmsCast.STANDBY_STATE_UNKNOWN,
                    activeInputState = GmsCast.ACTIVE_INPUT_STATE_UNKNOWN,
                    isPlayingRemote = false,
                    isBuffering = false,
                    remoteTitle = null,
                    remoteArtist = null,
                    remoteArtworkUrl = null,
                    groupMembers = emptyList()
                )
            }
        }
    }

    private fun getRouteSelector(context: Context): MediaRouteSelector {
        cachedSelector?.let { return it }
        val fromCastCtx = try {
            getCastContextSafely(context)?.mergedSelector
        } catch (_: Throwable) {
            null
        }
        val selector = fromCastCtx ?: MediaRouteSelector.Builder()
            .addControlCategory(
                CastMediaControlIntent.categoryForCast(
                    CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
                )
            )
            .build()
        cachedSelector = selector
        return selector
    }

    fun startDiscovery(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = WeakReference(appCtx)
        runOnMain {
            updateWifiStatus(appCtx)
            updateLocalOutputLabel(appCtx)
            attachSessionListener(appCtx)
            if (!isCastSupported(appCtx)) {
                refreshRoutes()
                return@runOnMain
            }
            try {
                val router = MediaRouter.getInstance(appCtx)
                val selector = getRouteSelector(appCtx)
                if (attachedRouterCallback) {
                    router.removeCallback(mediaRouterCallback)
                }
                router.addCallback(
                    selector,
                    mediaRouterCallback,
                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY
                )
                attachedRouterCallback = true
                _liveState.update { it.copy(isScanning = true) }
                refreshRoutes()
                refreshActiveSessionTelemetry()
            } catch (t: Throwable) {
                Log.w(TAG, "MediaRouter discovery failed: ${t.message}")
                _liveState.update { it.copy(isScanning = false) }
            }
        }
    }

    fun stopDiscovery(context: Context) {
        val appCtx = context.applicationContext
        runOnMain {
            try {
                if (attachedRouterCallback) {
                    MediaRouter.getInstance(appCtx).removeCallback(mediaRouterCallback)
                    attachedRouterCallback = false
                }
            } catch (_: Throwable) {}
            _liveState.update { it.copy(isScanning = false) }
        }
    }

    @SuppressLint("RestrictedApi")
    fun refreshRoutes() {
        val appCtx = appContextRef?.get() ?: return
        runOnMain {
            updateWifiStatus(appCtx)
            updateLocalOutputLabel(appCtx)
            if (!isCastSupported(appCtx)) {
                _liveState.update {
                    it.copy(
                        isCastFrameworkAvailable = false,
                        connectionStatus = CastConnectionStatus.UNAVAILABLE,
                        routes = emptyList(),
                        groupMembers = emptyList()
                    )
                }
                return@runOnMain
            }
            try {
                val router = MediaRouter.getInstance(appCtx)
                val selector = getRouteSelector(appCtx)
                val selectedRoute = router.selectedRoute

                val mappedRoutes = router.routes
                    .filter { route ->
                        route.isEnabled &&
                            !route.isDefaultOrBluetooth &&
                            !route.isDeviceSpeaker &&
                            route.matchesSelector(selector)
                    }
                    .map { route ->
                        val castDevice = try {
                            route.extras?.let { CastDevice.getFromBundle(it) }
                        } catch (_: Throwable) {
                            null
                        }
                        val isGroup = route.isGroup
                        val type = when {
                            isGroup || route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_GROUP -> CastDeviceType.GROUP
                            route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV -> CastDeviceType.TV
                            route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_AUDIO_VIDEO_RECEIVER -> CastDeviceType.RECEIVER
                            route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_REMOTE_SPEAKER ||
                                route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER -> CastDeviceType.SPEAKER
                            castDevice?.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) == true -> CastDeviceType.TV
                            else -> CastDeviceType.SPEAKER
                        }
                        CastDeviceRoute(
                            routeId = route.id,
                            name = route.name.ifBlank { castDevice?.friendlyName ?: "Cast Device" },
                            description = route.description.orEmpty(),
                            deviceType = type,
                            connectionState = route.connectionState,
                            isSelected = route.isSelected,
                            isGroup = isGroup,
                            volume = route.volume,
                            volumeMax = route.volumeMax.coerceAtLeast(1),
                            isVolumeFixed = route.volumeHandling == MediaRouter.RouteInfo.PLAYBACK_VOLUME_FIXED,
                            modelName = castDevice?.modelName,
                            ipAddress = try {
                                castDevice?.inetAddress?.hostAddress
                            } catch (_: Throwable) {
                                null
                            },
                            hasAudioOut = castDevice?.hasCapability(CastDevice.CAPABILITY_AUDIO_OUT) ?: true,
                            hasVideoOut = castDevice?.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) ?: false,
                            hasMultiZoneGroup = castDevice?.hasCapability(CastDevice.CAPABILITY_MULTIZONE_GROUP) ?: isGroup
                        )
                    }
                    .sortedWith(compareByDescending<CastDeviceRoute> { it.isSelected }.thenBy { it.name })

                val groupInfo = selectedRoute.asGroup()
                val members = if (groupInfo != null) {
                    val selectedIds = groupInfo.routesInGroup.map { it.id }.toSet()
                    router.routes
                        .filter { r ->
                            !r.isDefaultOrBluetooth &&
                                !r.isDeviceSpeaker &&
                                r.matchesSelector(selector) &&
                                r.id != selectedRoute.id &&
                                (r.id in selectedIds || groupInfo.isGroupable(r))
                        }
                        .map { member ->
                            CastGroupMember(
                                routeId = member.id,
                                name = member.name,
                                isSelectedInGroup = member.id in selectedIds,
                                isGroupable = groupInfo.isGroupable(member),
                                isUnselectable = groupInfo.isUnselectable(member),
                                volume = member.volume,
                                volumeMax = member.volumeMax.coerceAtLeast(1),
                                isVolumeFixed = member.volumeHandling == MediaRouter.RouteInfo.PLAYBACK_VOLUME_FIXED
                            )
                        }
                } else {
                    emptyList()
                }

                val session = activeCastSession ?: getCastContextSafely(appCtx)?.sessionManager?.currentCastSession
                val derivedStatus = when {
                    session?.isConnected == true -> CastConnectionStatus.CONNECTED
                    session?.isConnecting == true || selectedRoute.isConnecting -> CastConnectionStatus.CONNECTING
                    mappedRoutes.any { it.isSelected && it.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTED } ->
                        CastConnectionStatus.CONNECTED
                    mappedRoutes.any { it.isSelected && it.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING } ->
                        CastConnectionStatus.CONNECTING
                    else -> CastConnectionStatus.DISCONNECTED
                }

                _liveState.update { state ->
                    state.copy(
                        isCastFrameworkAvailable = true,
                        connectionStatus = derivedStatus,
                        routes = mappedRoutes,
                        groupMembers = members,
                        connectedDeviceName = if (derivedStatus != CastConnectionStatus.DISCONNECTED) {
                            state.connectedDeviceName ?: selectedRoute.name
                        } else null
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "refreshRoutes error: ${t.message}")
            }
        }
    }

    fun refreshActiveSessionTelemetry() {
        val appCtx = appContextRef?.get()
        runOnMain {
            val session = activeCastSession ?: appCtx?.let { getCastContextSafely(it)?.sessionManager?.currentCastSession }
            if (session == null || (!session.isConnected && !session.isConnecting)) {
                return@runOnMain
            }
            try {
                val device = session.castDevice
                val appMeta = session.applicationMetadata
                val appStatus = try { session.applicationStatus } catch (_: Throwable) { null }
                val standby = try { session.standbyState } catch (_: Throwable) { GmsCast.STANDBY_STATE_UNKNOWN }
                val activeInput = try { session.activeInputState } catch (_: Throwable) { GmsCast.ACTIVE_INPUT_STATE_UNKNOWN }
                val vol = try { session.volume.coerceIn(0.0, 1.0) } catch (_: Throwable) { _liveState.value.volume }
                val muted = try { session.isMute } catch (_: Throwable) { false }

                _liveState.update { state ->
                    state.copy(
                        connectionStatus = if (session.isConnected) CastConnectionStatus.CONNECTED else CastConnectionStatus.CONNECTING,
                        connectedDeviceName = device?.friendlyName ?: state.connectedDeviceName ?: "Cast Device",
                        connectedDeviceModel = device?.modelName ?: state.connectedDeviceModel,
                        connectedDeviceIp = try { device?.inetAddress?.hostAddress } catch (_: Throwable) { null } ?: state.connectedDeviceIp,
                        connectedDeviceVersion = device?.deviceVersion,
                        hasAudioOutCapability = device?.hasCapability(CastDevice.CAPABILITY_AUDIO_OUT) ?: true,
                        hasVideoOutCapability = device?.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) ?: false,
                        hasMultiZoneCapability = device?.hasCapability(CastDevice.CAPABILITY_MULTIZONE_GROUP) ?: false,
                        receiverAppName = appMeta?.name ?: "Default Media Receiver",
                        receiverAppStatus = appStatus,
                        standbyState = standby,
                        activeInputState = activeInput,
                        volume = vol,
                        isMuted = muted
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error refreshing Cast session telemetry: ${t.message}")
            }
        }
    }

    fun selectRoute(context: Context, routeId: String) {
        val appCtx = context.applicationContext
        runOnMain {
            try {
                val router = MediaRouter.getInstance(appCtx)
                val target = router.routes.firstOrNull { it.id == routeId }
                if (target != null) {
                    _liveState.update {
                        it.copy(
                            connectionStatus = CastConnectionStatus.CONNECTING,
                            connectedDeviceName = target.name,
                            castWarningMessage = null
                        )
                    }
                    router.selectRoute(target)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to select Cast route $routeId: ${t.message}")
            }
        }
    }

    fun disconnectCast(
        context: Context,
        stopReceiverApp: Boolean = _liveState.value.stopReceiverOnDisconnect
    ) {
        val appCtx = context.applicationContext
        runOnMain {
            try {
                val castCtx = getCastContextSafely(appCtx)
                if (castCtx?.sessionManager?.currentCastSession != null) {
                    castCtx.sessionManager.endCurrentSession(stopReceiverApp)
                } else {
                    MediaRouter.getInstance(appCtx).unselect(MediaRouter.UNSELECT_REASON_DISCONNECTED)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to end Cast session cleanly: ${t.message}")
                try {
                    MediaRouter.getInstance(appCtx).unselect(MediaRouter.UNSELECT_REASON_DISCONNECTED)
                } catch (_: Throwable) {}
            }
        }
    }

    fun hasVideoOutCapabilityNow(): Boolean {
        val stateVal = _liveState.value.hasVideoOutCapability
        if (stateVal) return true
        val appCtx = appContextRef?.get() ?: return false
        return try {
            val session = activeCastSession ?: getCastContextSafely(appCtx)?.sessionManager?.currentCastSession
            session?.castDevice?.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun setStopReceiverOnDisconnect(context: Context, stopReceiver: Boolean) {
        try {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_STOP_RECEIVER_ON_DISCONNECT, stopReceiver)
                .apply()
        } catch (_: Throwable) {}
        _liveState.update { it.copy(stopReceiverOnDisconnect = stopReceiver) }
    }

    @SuppressLint("RestrictedApi")
    fun setCastVolume(volume: Double) {
        val clamped = volume.coerceIn(0.0, 1.0)
        runOnMain {
            val session = activeCastSession
            if (session != null && session.isConnected) {
                try {
                    session.setVolume(clamped)
                    _liveState.update { it.copy(volume = clamped) }
                    return@runOnMain
                } catch (t: Throwable) {
                    Log.w(TAG, "CastSession.setVolume failed: ${t.message}")
                }
            }
            val appCtx = appContextRef?.get() ?: return@runOnMain
            try {
                val route = MediaRouter.getInstance(appCtx).selectedRoute
                if (!route.isDefaultOrBluetooth && route.volumeHandling == MediaRouter.RouteInfo.PLAYBACK_VOLUME_VARIABLE) {
                    val maxVol = route.volumeMax.coerceAtLeast(1)
                    route.requestSetVolume((clamped * maxVol).toInt().coerceIn(0, maxVol))
                    _liveState.update { it.copy(volume = clamped) }
                }
            } catch (_: Throwable) {}
        }
    }

    fun setCastMuted(muted: Boolean) {
        runOnMain {
            val session = activeCastSession
            if (session != null && session.isConnected) {
                try {
                    session.setMute(muted)
                    _liveState.update { it.copy(isMuted = muted) }
                } catch (t: Throwable) {
                    Log.w(TAG, "CastSession.setMute failed: ${t.message}")
                }
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(RemoteCastPlayer.MIN_SPEED_SUPPORTED, RemoteCastPlayer.MAX_SPEED_SUPPORTED)
        runOnMain {
            try {
                remotePlayerRef?.get()?.let { player ->
                    if (player.isCastSessionAvailable) {
                        player.playbackParameters = PlaybackParameters(clamped)
                        _liveState.update { it.copy(playbackSpeed = clamped) }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to update Cast playback speed: ${t.message}")
            }
        }
    }

    @SuppressLint("RestrictedApi")
    fun addSpeakerToGroup(context: Context, routeId: String) {
        val appCtx = context.applicationContext
        runOnMain {
            try {
                val router = MediaRouter.getInstance(appCtx)
                val group = router.selectedRoute.asGroup() ?: return@runOnMain
                val member = router.routes.firstOrNull { it.id == routeId } ?: return@runOnMain
                group.addRoute(member)
                refreshRoutes()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed adding speaker to Cast group: ${t.message}")
            }
        }
    }

    @SuppressLint("RestrictedApi")
    fun removeSpeakerFromGroup(context: Context, routeId: String) {
        val appCtx = context.applicationContext
        runOnMain {
            try {
                val router = MediaRouter.getInstance(appCtx)
                val group = router.selectedRoute.asGroup() ?: return@runOnMain
                val member = router.routes.firstOrNull { it.id == routeId } ?: return@runOnMain
                group.removeRoute(member)
                refreshRoutes()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed removing speaker from Cast group: ${t.message}")
            }
        }
    }

    fun setGroupMemberVolume(context: Context, routeId: String, volumeFraction: Float) {
        val appCtx = context.applicationContext
        runOnMain {
            try {
                val router = MediaRouter.getInstance(appCtx)
                val member = router.routes.firstOrNull { it.id == routeId } ?: return@runOnMain
                val maxVol = member.volumeMax.coerceAtLeast(1)
                member.requestSetVolume((volumeFraction.coerceIn(0f, 1f) * maxVol).toInt())
            } catch (t: Throwable) {
                Log.w(TAG, "Failed adjusting member speaker volume: ${t.message}")
            }
        }
    }

    /**
     * Opens the native AndroidX MediaRouter chooser/controller dialog safely as a fallback
     * (requires Activity context descending from AppCompat/Material3 theme).
     */
    fun openNativeRouteDialog(context: Context) {
        if (!isCastSupported(context)) return
        runOnMain {
            try {
                if (_liveState.value.isConnected) {
                    MediaRouteControllerDialog(context).show()
                } else {
                    val dialog = MediaRouteChooserDialog(context)
                    dialog.routeSelector = getRouteSelector(context)
                    dialog.show()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Native MediaRouter dialog unavailable: ${t.message}")
            }
        }
    }

    fun updateRemotePlaybackTelemetry(
        isPlaying: Boolean? = null,
        isBuffering: Boolean? = null,
        title: String? = null,
        artist: String? = null,
        artworkUrl: String? = null,
        speed: Float? = null,
        isTrackCastable: Boolean? = null,
        warningMessage: String? = null
    ) {
        _liveState.update { state ->
            state.copy(
                isPlayingRemote = isPlaying ?: state.isPlayingRemote,
                isBuffering = isBuffering ?: state.isBuffering,
                remoteTitle = title ?: state.remoteTitle,
                remoteArtist = artist ?: state.remoteArtist,
                remoteArtworkUrl = artworkUrl ?: state.remoteArtworkUrl,
                playbackSpeed = speed ?: state.playbackSpeed,
                isCurrentTrackCastable = isTrackCastable ?: state.isCurrentTrackCastable,
                castWarningMessage = warningMessage
            )
        }
    }

    private fun updateWifiStatus(context: Context) {
        val wifiOk = try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm == null) {
                true
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(network)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            } else {
                @Suppress("DEPRECATION")
                val info = cm.activeNetworkInfo
                @Suppress("DEPRECATION")
                info?.type == ConnectivityManager.TYPE_WIFI && info.isConnected
            }
        } catch (_: Throwable) {
            true
        }
        _liveState.update { it.copy(isWifiConnected = wifiOk) }
    }

    private fun updateLocalOutputLabel(context: Context) {
        val label = try {
            com.codetrio.spatialflow.ui.player.getActiveAudioOutput(context)?.deviceName?.takeIf { it.isNotBlank() }
                ?: "This Phone"
        } catch (_: Throwable) {
            "This Phone"
        }
        _liveState.update { it.copy(localPhoneOutputLabel = label) }
    }
}
