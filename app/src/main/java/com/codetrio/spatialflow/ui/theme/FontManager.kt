package com.codetrio.spatialflow.ui.theme

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

object FontManager {
    private const val TAG = "FontManager"
    private const val PREFS_NAME = "AppSettings"
    const val KEY_APP_FONT = "app_font"
    const val KEY_CUSTOM_FONT_NAME = "custom_font_name"
    private const val KEY_CUSTOM_FONTS_JSON = "custom_fonts_list_json"
    private const val CUSTOM_FONTS_DIR = "custom_fonts"

    data class FontOption(
        val key: String,
        val title: String,
        val subtitle: String
    )

    data class CustomFontItem(
        val id: String,
        val fileName: String,
        val displayName: String,
        val addedAt: Long = System.currentTimeMillis()
    )

    val STANDARD_FONT_OPTIONS = listOf(
        FontOption("google_sans_flex", "Google Sans Flex", "Bundled variable font tuned for Material Expressive"),
        FontOption("system", "System Default", "Android device native font"),
        FontOption("sans_serif", "Sans-Serif", "Clean modern sans-serif typeface"),
        FontOption("serif", "Serif", "Classic editorial serif typeface"),
        FontOption("monospace", "Monospace", "Fixed-width monospace typeface")
    )

    // Backward compatible alias
    val FONT_OPTIONS: List<FontOption> get() = STANDARD_FONT_OPTIONS

    private val gson: Gson by lazy { Gson() }
    private val customFontsLock = Any()

    @Volatile
    private var cachedCustomFonts: List<CustomFontItem>? = null

    private val fontFamilyCache = ConcurrentHashMap<String, FontFamily>()

    // Live reactive font states for immediate lyrics and app recomposition
    var activeFontKey by mutableStateOf("google_sans_flex")
        private set

    private var activeCustomFontFamily: FontFamily? = null

    fun updateActiveFont(context: Context, key: String) {
        activeFontKey = key
        activeCustomFontFamily = getFontFamilyForKey(context, key)
    }

    @VisibleForTesting
    internal fun resetForTest() {
        synchronized(customFontsLock) {
            cachedCustomFonts = null
        }
        fontFamilyCache.clear()
        activeFontKey = "google_sans_flex"
        activeCustomFontFamily = null
    }

    @VisibleForTesting
    internal fun setCachedFontFamilyForTest(key: String, family: FontFamily) {
        fontFamilyCache[key] = family
    }

    /**
     * Resolves the font family for lyrics display.
     * When using Google Sans Flex, returns [defaultFamily] (fine-tuned variable axis metrics).
     * When any other system or custom font is selected, returns the active font family
     * so that lyrics completely and dynamically follow user typography choices.
     */
    fun getLyricsFontFamily(defaultFamily: FontFamily): FontFamily {
        return if (activeFontKey == "google_sans_flex") {
            defaultFamily
        } else {
            activeCustomFontFamily ?: defaultFamily
        }
    }

    fun getCustomFontsDir(context: Context): File {
        val dir = File(context.filesDir, CUSTOM_FONTS_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getCustomFontFile(context: Context, id: String): File {
        return File(getCustomFontsDir(context), "$id.ttf")
    }

    fun getCustomFonts(context: Context): List<CustomFontItem> {
        cachedCustomFonts?.let { return it }
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_CUSTOM_FONTS_JSON, null)
        val loaded = if (json.isNullOrBlank()) {
            // Check for legacy single custom font migration
            val legacyFile = File(appCtx.filesDir, "custom_font.ttf")
            if (legacyFile.exists() && legacyFile.length() > 0) {
                val legacyName = prefs.getString(KEY_CUSTOM_FONT_NAME, "custom_font.ttf") ?: "custom_font.ttf"
                val item = CustomFontItem(
                    id = "legacy",
                    fileName = legacyName,
                    displayName = legacyName.substringBeforeLast(".")
                )
                val target = getCustomFontFile(appCtx, "legacy")
                try {
                    legacyFile.copyTo(target, overwrite = true)
                } catch (_: Exception) {}
                val list = listOf(item)
                saveCustomFonts(appCtx, list)
                list
            } else {
                emptyList()
            }
        } else {
            try {
                val type = object : TypeToken<List<CustomFontItem>>() {}.type
                gson.fromJson<List<CustomFontItem>>(json, type) ?: emptyList()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse custom fonts json", e)
                emptyList()
            }
        }
        synchronized(customFontsLock) {
            if (cachedCustomFonts == null) {
                cachedCustomFonts = loaded
            }
            return cachedCustomFonts ?: loaded
        }
    }

    suspend fun getCustomFontsAsync(context: Context): List<CustomFontItem> {
        cachedCustomFonts?.let { return it }
        val appCtx = context.applicationContext ?: context
        return withContext(Dispatchers.IO) {
            getCustomFonts(appCtx)
        }
    }

    private fun saveCustomFonts(context: Context, list: List<CustomFontItem>) {
        val snapshot = list.toList()
        synchronized(customFontsLock) {
            cachedCustomFonts = snapshot
        }
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = gson.toJson(snapshot)
        prefs.edit().putString(KEY_CUSTOM_FONTS_JSON, json).apply()
    }

    fun hasCustomFont(context: Context): Boolean {
        return getCustomFonts(context).isNotEmpty()
    }

    fun getCustomFontName(context: Context): String {
        val fonts = getCustomFonts(context)
        return fonts.firstOrNull()?.fileName ?: "custom_font.ttf"
    }

    @Synchronized
    fun importCustomFont(context: Context, uri: Uri): Result<CustomFontItem> {
        return runCatching {
            var fileName = "font_${System.currentTimeMillis()}.ttf"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    fileName = cursor.getString(nameIndex) ?: fileName
                }
            }

            val id = "font_${System.currentTimeMillis()}"
            val targetFile = getCustomFontFile(context, id)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to open input stream for font file")

            val rawName = fileName.substringBeforeLast(".")
            val cleanDisplayName = rawName.replace('_', ' ').replace('-', ' ').trim()
            val item = CustomFontItem(
                id = id,
                fileName = fileName,
                displayName = cleanDisplayName.ifBlank { "Custom Font" }
            )

            val currentList = getCustomFonts(context).toMutableList()
            currentList.add(0, item) // Add to top
            saveCustomFonts(context, currentList)

            // Activate newly added font
            val newKey = "custom_$id"
            fontFamilyCache.remove(newKey)
            fontFamilyCache.remove("custom")
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_APP_FONT, newKey)
                .putString(KEY_CUSTOM_FONT_NAME, fileName)
                .apply()

            updateActiveFont(context, newKey)

            Log.d(TAG, "Successfully imported custom font '$fileName' id=$id (${targetFile.length()} bytes)")
            item
        }
    }

    suspend fun importCustomFontAsync(context: Context, uri: Uri): Result<CustomFontItem> {
        val appCtx = context.applicationContext ?: context
        return withContext(Dispatchers.IO) {
            importCustomFont(appCtx, uri)
        }
    }

    @Synchronized
    fun deleteCustomFont(context: Context, id: String): Boolean {
        val file = getCustomFontFile(context, id)
        if (file.exists()) {
            file.delete()
        }
        fontFamilyCache.remove("custom_$id")
        fontFamilyCache.remove("custom")
        val currentList = getCustomFonts(context).filter { it.id != id }
        saveCustomFonts(context, currentList)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeKey = prefs.getString(KEY_APP_FONT, "google_sans_flex") ?: "google_sans_flex"
        if (activeKey == "custom_$id" || (id == "legacy" && activeKey == "custom")) {
            val fallbackKey = if (currentList.isNotEmpty()) "custom_${currentList.first().id}" else "google_sans_flex"
            prefs.edit().putString(KEY_APP_FONT, fallbackKey).apply()
            updateActiveFont(context, fallbackKey)
        }
        return true
    }

    suspend fun deleteCustomFontAsync(context: Context, id: String): Boolean {
        val appCtx = context.applicationContext ?: context
        return withContext(Dispatchers.IO) {
            deleteCustomFont(appCtx, id)
        }
    }

    fun getCachedFontFamilyOrNull(key: String): FontFamily? {
        return when {
            key == "google_sans_flex" -> GoogleSansFlex
            key == "system" -> FontFamily.Default
            key == "sans_serif" -> FontFamily.SansSerif
            key == "serif" -> FontFamily.Serif
            key == "monospace" -> FontFamily.Monospace
            key.startsWith("custom_") || key == "custom" -> fontFamilyCache[key]
            else -> GoogleSansFlex
        }
    }

    fun getFontFamilyForKey(context: Context, key: String): FontFamily {
        getCachedFontFamilyOrNull(key)?.let { return it }
        val appCtx = context.applicationContext ?: context
        return when {
            key.startsWith("custom_") -> {
                val id = key.removePrefix("custom_")
                val file = getCustomFontFile(appCtx, id)
                if (file.exists() && file.length() > 0) {
                    try {
                        FontFamily(Font(file)).also { fontFamilyCache[key] = it }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to load custom font $id, falling back to default", e)
                        FontFamily.Default
                    }
                } else {
                    FontFamily.Default
                }
            }
            key == "custom" -> {
                val fonts = getCustomFonts(appCtx)
                if (fonts.isNotEmpty()) {
                    val file = getCustomFontFile(appCtx, fonts.first().id)
                    if (file.exists() && file.length() > 0) {
                        try {
                            FontFamily(Font(file)).also { fontFamilyCache[key] = it }
                        } catch (e: Exception) {
                            FontFamily.Default
                        }
                    } else {
                        FontFamily.Default
                    }
                } else {
                    FontFamily.Default
                }
            }
            else -> GoogleSansFlex
        }
    }

    suspend fun getFontFamilyForKeyAsync(context: Context, key: String): FontFamily {
        getCachedFontFamilyOrNull(key)?.let { return it }
        val appCtx = context.applicationContext ?: context
        return withContext(Dispatchers.IO) {
            getFontFamilyForKey(appCtx, key)
        }
    }

    internal fun getCachedTypographyOrNull(fontKey: String): Typography? {
        val family = getCachedFontFamilyOrNull(fontKey) ?: return null
        activeFontKey = fontKey
        activeCustomFontFamily = family
        return if (fontKey == "google_sans_flex") {
            Typography
        } else {
            createTypographyForFontFamily(family)
        }
    }

    suspend fun getAppTypographyAsync(context: Context, fontKey: String): Typography {
        val family = getFontFamilyForKeyAsync(context, fontKey)
        activeFontKey = fontKey
        activeCustomFontFamily = family
        return if (fontKey == "google_sans_flex") {
            Typography
        } else {
            createTypographyForFontFamily(family)
        }
    }

    fun getAppTypography(context: Context, fontKey: String): Typography {
        updateActiveFont(context, fontKey)
        if (fontKey == "google_sans_flex") {
            return Typography
        }
        val family = getFontFamilyForKey(context, fontKey)
        return createTypographyForFontFamily(family)
    }

    fun createTypographyForFontFamily(fontFamily: FontFamily): Typography {
        return Typography(
            displayLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 57.sp,
                lineHeight = 64.sp
            ),
            displayMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 45.sp,
                lineHeight = 52.sp
            ),
            displaySmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                lineHeight = 44.sp
            ),
            headlineLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                lineHeight = 40.sp
            ),
            headlineMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 36.sp
            ),
            headlineSmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 32.sp
            ),
            titleLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 28.sp
            ),
            titleMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 24.sp
            ),
            titleSmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            bodyLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp
            ),
            bodyMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 22.sp
            ),
            bodySmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 18.sp
            ),
            labelLarge = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            labelMedium = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                lineHeight = 16.sp
            ),
            labelSmall = TextStyle(
                fontFamily = fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        )
    }
}
