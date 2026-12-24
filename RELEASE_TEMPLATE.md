![SpatialFlow Update](https://media.giphy.com/media/v1.Y2lkPWVjZjA1ZTQ3aHRyZXB6bTlmOWQyc29laDhsZTB3MGxxcjk0eXluOTl4cmh1cDZiYSZlcD12MV9naWZzX3NlYXJjaCZjdD1n/NAdEYIRFMCBhMGkXSq/giphy.gif)

# SpatialFlow v1.8.4

🎄 **Merry Christmas & Happy Holidays!** Wishing you warm nights, good vibes, and great music—try out the seasonal **Christmas** theme inside Share Lyrics Studio!

## What's New

### Music Recap
- **All-New Story Music Recap**: 13-scene portrait story synced to **55–56 s** autoplay with tap navigation, hold-to-pause, swipe-down to close, synced preview audio, keep-screen-on, swipe-down Library Hub, and one-tap **Create Recap Playlist**.
- **2026 Explore Recap Banner**: Pinned below the Explore search bar, tinted from your top song's artwork with smooth, glitch-free transitions across app theme changes.
- **Save Every Slide & 1080p60 Video**: Export any slide to the gallery as a clean `1080×1920` PNG (including OpenGL/AGSL shader effects, without progress bars or buttons) or export the full story as a `1080×1920` 60 fps MP4.
- **Upgraded Visuals & Listening DB v8**: Per-slide dynamic artwork palettes (true silver/charcoal on B&W covers), single-line auto-sizing titles, rebuilt high-precision layered ring shader with hero stat & artwork, centered album-art card, matching `#1` and `#2` artist slides with plays & minutes, and event-driven Room DB v8 tracking (`30 s` real-play threshold, seek-safe minutes, unique songs, and top albums).

### Share Lyrics Studio & Lyrics Engine
- **Redesigned Share Lyrics Studio**: Material 3 Expressive bottom sheet with streamlined **Fluid**, **Canvas**, and **Solid** backdrops, persistent `HardwareRenderer` reuse, and optimized Compose/GL export locked to **60 fps** with always-on watermark and synced audio (romanized lyrics excluded on exported cards).
- **Canvas Dual-Kawase Blur & Stability**: Deep 4-level Dual-Kawase blur pyramid with L3–L4 bounces, HTTP 403 Canvas fallback to Fluid, and synchronous `Surface` teardown to prevent playback/export crashes.
- **Seasonal Christmas Theme Polish**: Shared GLSL ES shaders with lighter sparse snowfall, softer twinkling string lights, subtle warm tint, and tighter active-line glow and sparkles that stay inside the active line without bleeding onto neighbors.
- **Unified Native & Share Lyrics Motion**: Interrupted-transition chaining for fast songs, smooth BG vocal expand/fade animations, overlapping active-line timing matching the main player lyrics, `v1000` group + 3-singer alignment, app font parity, and unbounded scrolling.

### Theme, Defaults, Navigation & Backups
- **Material 3 Dynamic App Colors**: Replaced hardcoded HSL theming with official Material 3 HCT `SchemeContent` palettes that faithfully match album artwork hues and keep B&W covers neutral monochrome while preserving Pure Black AMOLED mode.
- **Smarter Update Defaults & Weekly Auto-Backup**: Automatically applied once on update — Volume Normalization ON (`Loud / -11 LUFS`), Dolby Atmos OFF, Community Playlist Canvas OFF, Force Max Refresh Rate ON (when supported), Artwork Display set to `Always Immersive`, and scheduled **Weekly Auto-Backup** via WorkManager.
- **FLAC High Downloads with True MP3 High Fallback**: Downloads default to `FLAC High` and now encode to `MP3 320 kbps` when no lossless source is available instead of wrapping lossy audio in `.flac`.
- **Streamlined Navigation Bar**: Removed the separate Expressive Docked Nav Bar toggle — hiding navigation labels now automatically switches the docked bar to compact Expressive proportions.

### Audio Engine, Social & Streaming
- **Redesigned Effects Hub & Studio DSP Engine**: Material 3 Expressive segmented lists with collapsing header, live visualizers, `16/24/32-bit` and `Float32` PCM up to `384 kHz`, 10/20-band Graphic & 10-band Parametric EQ, ReplayGain, USB DAC Bit-Perfect bypass lock, refined 8D/Spatial/Crossfade processing, and Oboe JNI fixes.
- **Online AutoEQ Library**: Browse `8,850+` headphone compensation profiles with offline cache, category filters, compact pill search, saved profiles, and local `.txt` preset import.
- **Muzo World Chat & Media Sharing**: New World Chat screen with media attachments, reactions, and refreshed `MuzoChat` / `MuzoSocial` UI.
- **Lossless Streaming & Underrun Fixes**: Single-connection passthrough for lossless CDNs (`workers.dev`, Qobuz, Tidal, JioSaavn), `5 s` rebuffer cushion, 15-minute host cooldown with mid-song mirror failover, next-track preloading gated at `15 s` buffered, accurate FLAC bitrate diagnostics, and removal of the retired `MlsLosslessProvider`.

---

## Previous Release (v1.8.3.1)
Chunked online buffering, lossless upgrade rollback, Oboe C++ & USB DAC fixes, InnerTubeX video recovery, Spotify track matching, Muzo PKCE auto-connect, smoother download progress, loading shimmer, and OTA updater improvements.
