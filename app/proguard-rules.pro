# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Keep line numbers for crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ============ Glide ============
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule {
    <init>(...);
}
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
    **[] $VALUES;
    public *;
}

# ============ Serialization Attributes ============
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# ============ Un-annotated Gson / Retrofit DTOs ============
# Model & Room entities serialized directly via Gson
-keep class com.codetrio.spatialflow.model.SongItem { *; }
-keep class com.codetrio.spatialflow.data.db.PlaylistEntity { *; }
-keep class com.codetrio.spatialflow.data.db.PlaylistSongEntity { *; }
-keep class com.codetrio.spatialflow.data.db.HistoryEventEntity { *; }

# Lyrics & security DTOs
-keep class com.codetrio.spatialflow.data.lyrics.BetterLyricsResponse { *; }
-keep class com.codetrio.spatialflow.data.lyrics.BiniLyricsSearchResponse { *; }
-keep class com.codetrio.spatialflow.data.lyrics.BiniLyricsItem { *; }
-keep class com.codetrio.spatialflow.data.lyrics.UnisonApiResponse { *; }
-keep class com.codetrio.spatialflow.data.lyrics.UnisonLyricData { *; }
-keep class com.codetrio.spatialflow.data.lyrics.SimpMusicApiResponse { *; }
-keep class com.codetrio.spatialflow.data.lyrics.SimpMusicLyricItem { *; }
-keep class com.codetrio.spatialflow.data.lyrics.LyricsResult { *; }
-keep class com.codetrio.spatialflow.data.lyrics.LyricLine { *; }
-keep class com.codetrio.spatialflow.data.lyrics.LyricWord { *; }
-keep class com.codetrio.spatialflow.data.lyrics.security.DeviceKeyIdentityManager$KeyIdentity { *; }

# InnerTube & account DTOs
-keep class com.codetrio.spatialflow.data.innertube.OnlineSong { *; }
-keep class com.codetrio.spatialflow.data.innertube.OnlineArtistRef { *; }
-keep class com.codetrio.spatialflow.data.innertube.SavedAccount { *; }
-keep class com.codetrio.spatialflow.data.innertube.EditPlaylistBody { *; }
-keep class com.codetrio.spatialflow.data.innertube.CreatePlaylistBody { *; }
-keep class com.codetrio.spatialflow.data.innertube.PlaylistAction { *; }
-keep class com.codetrio.spatialflow.data.innertube.PlaylistAction$** { *; }

# SourcePool & FontManager DTOs
-keep class com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager$TidalAccount { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.QobuzToken { *; }
-keep class com.codetrio.spatialflow.ui.theme.FontManager$CustomFontItem { *; }

# ============ Kuromoji Japanese Tokenizer ============
-keep class com.atilika.kuromoji.** { *; }
-dontwarn com.atilika.kuromoji.**

# ============ Retrofit & OkHttp ============
-dontwarn retrofit2.**
-dontwarn okhttp3.**

# ============ Jaudiotagger ============
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# ============ Strip Debug/Verbose Logs in Release ============
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# ============ SLF4J & Ktor ============
-dontwarn org.slf4j.**
-dontwarn org.slf4j.impl.StaticLoggerBinder
-dontwarn io.ktor.**

# ============ Kotlinx Serialization ============
-keepclassmembernames class * {
    @kotlinx.serialization.SerialName <fields>;
}

# ============ Media3 / ExoPlayer & Haze ============
-dontwarn androidx.media3.**
-dontwarn dev.chrisbanes.haze.**

# ============ SourcePool Security & Models ============
-keep class com.codetrio.spatialflow.data.sourcepool.SourcePoolSecurity {
    public static *** *(...);
}
-keep class com.codetrio.spatialflow.data.sourcepool.SourcePoolStatusResponse { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.SourcesFeedResponse { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.DiscoveryResponse { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.ServiceSources { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.SourceCategoryStatus { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.SourceApiEntry { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.SourceAccountEntry { *; }
-keep class com.codetrio.spatialflow.data.sourcepool.SourcePoolSummary { *; }

# ============ TDLib & Telegram ============
-keep class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**
-keep class kotlinx.telegram.** { *; }
-dontwarn kotlinx.telegram.**
-keep class com.codetrio.spatialflow.telegram.** { *; }
-dontwarn com.codetrio.spatialflow.telegram.**

# ============ Native Audio & Oboe JNI ============
-keep class com.codetrio.spatialflow.service.dac.NativeOboeEngine { *; }
-keepclassmembers class com.codetrio.spatialflow.service.dac.NativeOboeEngine { *; }

-keepclasseswithmembernames class * {
    native <methods>;
}
