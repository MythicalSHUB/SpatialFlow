package com.codetrio.spatialflow.ui.muzocloud

import android.content.SharedPreferences
import androidx.core.content.edit

internal object MuzoChatPrefs {
    const val KEY_MUTED_FRIENDS = "chat_muted_friends"
    const val KEY_PINNED_FRIENDS = "chat_pinned_friends"
    const val KEY_WALLPAPER = "chat_wallpaper"

    const val WALLPAPER_DEFAULT = "default"
    const val WALLPAPER_AMOLED = "amoled"
    const val WALLPAPER_TINT = "tint"
    const val WALLPAPER_GRADIENT = "gradient"

    val wallpaperOptions = listOf(
        WALLPAPER_DEFAULT to "Default",
        WALLPAPER_AMOLED to "AMOLED",
        WALLPAPER_TINT to "Soft Tint",
        WALLPAPER_GRADIENT to "Gradient"
    )

    fun readMutedFriends(prefs: SharedPreferences): Set<Long> =
        prefs.getStringSet(KEY_MUTED_FRIENDS, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun readPinnedFriends(prefs: SharedPreferences): Set<Long> =
        prefs.getStringSet(KEY_PINNED_FRIENDS, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun setMuted(prefs: SharedPreferences, friendIds: Collection<Long>, muted: Boolean) {
        val current = prefs.getStringSet(KEY_MUTED_FRIENDS, emptySet()).orEmpty().toMutableSet()
        if (muted) friendIds.forEach { current.add(it.toString()) }
        else friendIds.forEach { current.remove(it.toString()) }
        prefs.edit { putStringSet(KEY_MUTED_FRIENDS, current) }
    }

    fun setPinned(prefs: SharedPreferences, friendIds: Collection<Long>, pinned: Boolean) {
        val current = prefs.getStringSet(KEY_PINNED_FRIENDS, emptySet()).orEmpty().toMutableSet()
        if (pinned) friendIds.forEach { current.add(it.toString()) }
        else friendIds.forEach { current.remove(it.toString()) }
        prefs.edit { putStringSet(KEY_PINNED_FRIENDS, current) }
    }

    fun readWallpaper(prefs: SharedPreferences): String =
        prefs.getString(KEY_WALLPAPER, WALLPAPER_DEFAULT) ?: WALLPAPER_DEFAULT

    fun setWallpaper(prefs: SharedPreferences, wallpaper: String) {
        prefs.edit { putString(KEY_WALLPAPER, wallpaper) }
    }
}
