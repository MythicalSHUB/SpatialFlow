package com.codetrio.spatialflow.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.VisibleForTesting
import com.codetrio.spatialflow.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppIconOption(
    val id: String,
    val title: String,
    val aliasName: String,
    @DrawableRes val previewResId: Int
)

object AppIconManager {

    @Volatile
    private var cachedIconAlias: String? = null

    @Volatile
    private var iconEpoch: Long = 0L

    val availableIcons = listOf(
        AppIconOption(
            id = "default",
            title = "Classic",
            aliasName = "com.codetrio.spatialflow.MainActivityAliasDefault",
            previewResId = R.drawable.ic_preview_classic
        ),
        AppIconOption(
            id = "filled_dark",
            title = "Filled Dark",
            aliasName = "com.codetrio.spatialflow.MainActivityAliasFilledDark",
            previewResId = R.drawable.ic_filled_dark
        ),
        AppIconOption(
            id = "filled_light",
            title = "Filled Light",
            aliasName = "com.codetrio.spatialflow.MainActivityAliasFilledLight",
            previewResId = R.drawable.ic_filled_light
        ),
        AppIconOption(
            id = "nobg",
            title = "Minimalist",
            aliasName = "com.codetrio.spatialflow.MainActivityAliasNobg",
            previewResId = R.drawable.ic_nobg
        ),
        AppIconOption(
            id = "stroked_dark",
            title = "Stroked Dark",
            aliasName = "com.codetrio.spatialflow.MainActivityAliasStrokedDark",
            previewResId = R.drawable.ic_stroked_dark
        ),
        AppIconOption(
            id = "stroked_light",
            title = "Stroked Light",
            aliasName = "com.codetrio.spatialflow.MainActivityAliasStrokedLight",
            previewResId = R.drawable.ic_stroked_light
        )
    )

    fun getCurrentIconAlias(context: Context): String {
        cachedIconAlias?.let { return it }
        val epoch = iconEpoch
        val pm = context.packageManager
        val packageName = context.packageName
        val resolved = availableIcons.firstOrNull { icon ->
            val component = ComponentName(packageName, icon.aliasName)
            pm.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }?.aliasName ?: availableIcons.first().aliasName
        if (iconEpoch == epoch) {
            cachedIconAlias = resolved
        }
        return cachedIconAlias ?: resolved
    }

    suspend fun getCurrentIconAliasAsync(context: Context): String {
        cachedIconAlias?.let { return it }
        val appCtx = context.applicationContext ?: context
        return withContext(Dispatchers.IO) {
            getCurrentIconAlias(appCtx)
        }
    }

    fun setAppIcon(context: Context, targetAliasName: String) {
        iconEpoch++
        val pm = context.packageManager
        val packageName = context.packageName

        availableIcons.forEach { icon ->
            val state = if (icon.aliasName == targetAliasName) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            try {
                pm.setComponentEnabledSetting(
                    ComponentName(packageName, icon.aliasName),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            } catch (_: Exception) {}
        }
        if (availableIcons.any { it.aliasName == targetAliasName }) {
            cachedIconAlias = targetAliasName
        }
    }

    @VisibleForTesting
    internal fun resetForTest() {
        cachedIconAlias = null
    }
}
