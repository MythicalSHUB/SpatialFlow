![SpatialFlow Update](https://media2.giphy.com/media/v1.Y2lkPTc5MGI3NjExaW5wM2g2ZHFmMGUyNXBmZ2tpNzdva2s2OTV3NnF3ejAweDVlNXR3cSZlcD12MV9pbnRlcm5hbF9naWZfYnlfaWQmY3Q9Zw/zxPREBudQgexkeXmuI/giphy.gif)

# SpatialFlow v1.8.3.1 (Hotfix)

## What's Fixed & Improved

### Streaming & Quality Upgrades
- **Stall-Free Online Buffering**: Added bounded range-chunk streaming (`ChunkedRangeDataSource`), neutral upstream headers, 45s/120s ExoPlayer buffer tuning, preload gating, and in-place recovery on expired HTTP `403`/`410` stream chunks.
- **Safe Lossless Upgrade Rollback**: Pre-probes upgraded URLs before swapping and automatically restores the original playing stream if a lossless CDN fails mid-swap.

### USB DAC & Native Audio Engine
- **Lock-Free Oboe C++ Hardening**: Fixed seek flush race conditions, maximized AAudio hardware FIFO depth, synced frame-accurate timing cleanly, scaled ring buffer capacity by stream format, and prevented `44.1 → 48 kHz` pitch drift when Native Sample Rate is disabled.
- **USB HAL Mixer Hygiene**: Cleared stale Android 14+ `BIT_PERFECT` mixer attributes on format/rate mismatch and aligned exclusive vs shared verification status.

### Video Playback, YouTube Music & Spotify
- **InnerTubeX Video & Auto Video Mode**: Made `InnerTubeX` primary for music videos with `256 KB` chunked streaming and automatically enabled Video Mode when starting genuine Music Videos.
- **Explore & Search Recovery**: Fixed broken signed-in YouTube Explore/Search sessions with anonymous fallback and fixed startup layout crashes (`ButtonGroup` and `HomeFeedInlineSkeleton`).
- **Exact Spotify Playlist Matching**: Ranked Spotify → YouTube candidates by title, artist, and duration (`TrackMatching`), and prevented YouTube Radio from overwriting pending playlist tracks.

### Muzo Data API, UI & Updater
- **One-Tap Muzo Connect & Working Vouchers**: Added **Get & Connect Key Automatically** in Muzo Settings (`data.kouzu.in` PKCE), fixed voucher check/redeem error & quota feedback, updated Edge CDN health checks (`/health`), moved Muzo rows directly below Spotify, and updated free-tier quota labels (`100 req/day`).
- **Smooth Download Pill Progress**: Replaced spring jitter in the FullPlayer download pill with a cached clockwise capsule stroke animation.
- **Restored Loading Shimmer**: Fixed dead `shimmerEffect`, skeleton bar draw-bounds clipping/recomposition, and image loading shimmer (`SpatialImage`) with a single zero-allocation shared sweep.
- **Reliable OTA Update Manager**: Added full multi-part & prerelease version matching (`1.8.3.1`), GitHub rate-limit redirect fallback, duplicate installer launch prevention, rotation-safe download progress, formatted section headers, and offline-safe check scheduling.

---

## Credits & Inspirations
- **LastWave** — Native Oboe C++ / USB DAC & audio playback optimization insights
- **Pixel Player** — Splash animation inspiration
- **Mochy** — Animation system & controls, Lyrics Share, AutoMix, and 3D Spatial Audio (further optimized for SpatialFlow)
- **MUZO** — Lossless source providing & Muzo Data API (`data.kouzu.in`)
- **Shashwat** — Optimized LiquidAss (Liquid Glass renderer) & Muzo Data API
- **MetroList** — InnerTubeX
- **BetterLyrics** — Lyrics providers
- **Contributors** — `4nx3b (yuki)`, `vossgraves`, and `Shashwat`

---

## Previous Release (v1.8.3)
3D Spatial Audio, Crossmix & DJ AutoMix 2.0, Automatic Quality Upgrade, Motion Settings, Music Video Mode, Google Cast, BetterLyrics Suite, Share Studio, New Splash Screen, Spatial Recap, Tactile Haptics Overhaul, Muzo & MuzoCloud, Discord & Telegram integrations, and InnerTubeX PoToken support.
