package com.codetrio.spatialflow.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe navigation routes for SpatialFlow (Navigation 2.8+ / Navigation 3).
 *
 * All destinations are compile-time verified using Kotlinx Serialization.
 * This eliminates runtime route string typos and bundle parsing crashes,
 * maintaining full backward compatibility down to Android 7.1 (minSdk 25).
 */
@Serializable
data object OnboardingRoute

@Serializable
data object ExploreRoute

@Serializable
data object LibraryRoute

@Serializable
data object EffectsRoute

@Serializable
data object TagEditorRoute

@Serializable
data object GoogleSignInRoute

@Serializable
data object SpotifySignInRoute

@Serializable
data object LastFmSignInRoute

@Serializable
data object DeezerSignInRoute

@Serializable
data object TidalSignInRoute

@Serializable
data object DiscordSignInRoute

@Serializable
data class SpotifyPlaylistRoute(val playlistId: String)
