# VIBE Music Player - Master Technical Blueprint & AI Context

నా VIBE మ్యూజిక్ & వీడియో ప్లేయర్ యాప్‌ను అప్‌డేట్/మెయింటెయిన్ చేయాలి. దీని పూర్తి ఆర్కిటెక్చర్, కోడ్ స్ట్రక్చర్, సెట్టింగ్స్ మరియు ప్రతి ఫైల్ వివరాలు ఇవి:

---

## 1. System Architecture Overview
* **App Type:** Hybrid Android WebView Wrapper + Native Loopback HTTP Media Streamer + Foreground Media Service + System PiP + In-App Auto-Updater.
* **Development Workflow:** Built & maintained entirely from an Android smartphone via GitHub Web UI + GitHub Actions (No PC/local Android Studio).
* **Two-Repo Split Design:**
  1. **`VIBE` (Web UI Repo):** Live via GitHub Pages at `https://bala11krishna.github.io/VIBE/`. UI/player changes here update the app live without rebuilding the APK.
  2. **`VIBE-APK` (Android Wrapper Repo):** Builds signed `.apk` artifacts via GitHub Actions and automatically publishes GitHub Releases (`v1.0.<run_number>`) for one-tap in-app updates.

---

## 2. Repository 1: `VIBE` (Web UI & Player Logic)
* **Live URL:** `https://bala11krishna.github.io/VIBE/`
* **Files:**
  * `index.html`: Single-file HTML/CSS/JS media studio featuring:
    * **Auto-Detected Songs-Only Repo Checklist (`discoverSongRepos` / `renderRepoChecklist` / `isSongRelatedRepo`):**
      * Automatically queries GitHub repositories and filters out code/app repos (`vibe`, `vibe-apk`, `dox`, `*-apk`, `*.github.io`), displaying only song/media repositories (matching `song`, `music`, `audio`, `track`, `mp3`, `playlist`, `album`, `media`, `hit`, `telugu`, `hindi`, `vibe-songs`) inside `#repoChecklistBox`.
      * Includes **☑️ Select All** (`toggleSelectAllRepos()`), **🔄 Scan** (`discoverSongRepos(true)`), and **💾 Sync Selected Repositories** (`saveSelectedReposAndSync()`).
      * Uses `sanitizeRepoName()` (auto-converts spaces to hyphens `-` to prevent `404` errors) and case-insensitive `sameRepo()` matching (normalizes `My-songs-2` vs `My-Songs-2`).
    * **Exact Byte-Sum Storage Meter & Repo Manager (`refreshRepoStats` / `handleManualRefresh` / `renameGitHubRepo` / `deleteGitHubRepo`):**
      * Calculates live storage usage (`Used MB / 1000 MB`, balance MB, and visual progress bar) by summing exact file byte sizes (`song.size`) alongside GitHub API metadata (`Math.max(liveSumMB, apiReportedMB)`) so newly uploaded tracks show exact MB immediately without waiting for delayed GitHub API repo `size` caching.
      * Includes **🔄 Refresh** (`#refreshStorageBtn` -> `handleManualRefresh()`) with live `⏳ Syncing...` feedback, **✏️ Rename Repo** (`PATCH /repos/{owner}/{repo}`, updating `localStorage` songs & playlist IDs automatically), and **🗑️ Delete Repo** (`DELETE /repos/{owner}/{repo}` with confirmation prompt; requires `delete_repo` token scope).
    * **Cumulative Multi-File Upload Queue & Instant Count Update (`onBatchFilesSelected` / `renderBatchQueuePreview` / `startBatchGitHubUpload`):**
      * Tapping **➕ Add Files** appends files into `selectedBatchFiles` without overwriting previous picks, showing `#batchSelectedPreview` with individual remove (`removeBatchFileAt(idx)`) and **🗑️ Clear All** (`clearBatchQueue()`).
      * Strips leading epoch timestamps (`cleanSongDisplayName`), checks existing file SHAs before `PUT` to avoid `422` conflicts, and prepends uploaded tracks immediately to `allSongs` (`justUploaded: true`) with cache-busting (`?t=${Date.now()}`) so the top song badge (`#totalCountBadge`) updates immediately.
    * **Per-Song 3-Dots Action Menu (`openSongOptions` / `songMenuAction` / `renameOrMoveGitHubSong`):**
      * Every song row includes both a quick favorite heart (`toggleFavorite`) and a **`⋮` (3-dots)** bottom sheet (`#songOptionsModal`) with 7 actions: **▶️ Play Now** (`play`), **❤️ Toggle Favorite** (`fav`), **➕ Add to Custom Playlist** (`playlist`), **⬇️ Save Song Offline** (`offline`), **✏️ Rename Song on GitHub** (`rename`), **📤 Move to Another Repo** (`move`), and **🗑️ Delete from GitHub** (`delete`).
    * **Infinite Dynamic Color Theme (`applyDynamicSongColor`):** Computes a unique golden-angle (`137.508°`) HSL accent (`--accent`, `--accent-soft`, `--accent-glow`) and dark background tint (`--bg`) per song, ensuring adjacent tracks differ by at least `28°`.
    * **Fast Streaming & Preloading:** `jsDelivr CDN` (`toFastCdnUrl` for files `< 20 MB`) with automatic `switchToRawFallback()` to GitHub Raw, `Buffering...` indicator (`#bufferBadge`), `AbortError` handling, and background next-track preloading (`#nextPreloader`).
    * **Duration-Matched Synced Lyrics & Timing Sync (`lrclib.net`):** Matches track duration (`±7s`) to prevent wrong-song lyrics, includes an in-app lyrics search & candidate picker modal (`openLyricsSearchModal`), live timing offset buttons (`-0.5s` / `+0.5s` via `adjustLyricsOffset`), immersive fullscreen lyrics (`toggleImmersiveLyrics`), and instant restoration of the rotating middle logo disc (`hideLyricsAndShowDisc`).
    * **Video Studio, System PiP & Subtitles:** Supports Android System PiP (`onNativePiPChanged` toggling `body.in-system-pip` so only `#videoPlayer` fills the floating window), in-app scroll mini-PiP (`#miniPipBox`), double-tap `±10s` seek gestures, touch lock (`🔒 Lock`), `Fit`/`Zoom`/`Stretch` aspect cycling, landscape fullscreen, and external `.srt`/`.vtt` subtitles (`handleSubtitleUpload`) for both audio and video.
    * **Audio Tools, Playlists & Token-Only Lock:** Playback speed (`0.75x`–`2.0x`), Web Audio API volume booster (`100%`, `150%`, `200%`), Sleep Timer (`15`–`60` min), full-cycle Smart Shuffle (`shuffleHistory` `Set`), A–Z / Z–A / Newest / Oldest natural sorting (`localeCompare`), playback position auto-resume (`vibe_resume_state`), offline playlist caching (`vibe-offline-v1`), permanent GitHub number/tag cleaner (`autoRenameMessySongs`), duplicate scanner (`scanDuplicates`), and **Token-Only PIN Lock & Hide** (`lockAndHideToken` / `unlockAndRevealToken`) inside Settings (`⋮`).
  * `logo.png`: Internal app logo (displayed inside the top-left badge and rotating player disc; also supports runtime local gallery override `vibe_custom_logo`).
  * `README.md`: Technical documentation.
* **Critical DOM IDs & JS Functions (Required by Android Bridge):**
  * **DOM Elements:** `#songTitle` (default `"No Song Selected"`), `#songSub` (artist/subtitle), `#playBtn`, `#nextBtn`, `#prevBtn`, `#videoPlayer`, `#videoBox`, `#discVisual`, `#lyricsWrapper`.
  * **Global JS Variables/Functions:** `activeMedia` (active `<audio>` or `<video>` element), `isVideoMode` (boolean), `togglePlay()`, `nextSong()`, `prevSong()`, `setPlayIcons(isPlaying)`, `playExternalStream(streamUrl, fileName, mimeType)` (used by Android `Open With` intent over the local `127.0.0.1` HTTP server), and `onNativePiPChanged(isInPip)` (called by `onPictureInPictureModeChanged`).
  * *(Rule: Never rename or remove these IDs/functions in `index.html`, and keep `navigator.mediaSession` as metadata-only without competing `play`/`pause` action handlers so it never conflicts with `MediaPlaybackService`.)*

---

## 3. Repository 2: `VIBE-APK` (Android Native Wrapper)
* **Package Name / Application ID:** `com.bala.vibe`
* **SDK & Build Versions:** `minSdk 24` (Android 7.0+), `targetSdk 34` (Android 14), `compileSdk 34`, Gradle `8.4`, JDK `17`, Kotlin JVM `17`.
* **Root & Resource Files:**
  * `build.gradle`: Project-level Gradle configuration.
  * `settings.gradle`: Module (`:app`) and Google/MavenCentral repository definitions.
  * `gradle.properties`: AndroidX and JVM memory flags.
  * `logo.png`: External launcher app icon & notification icon (copied to `mipmap-*/ic_launcher.png` during build).
  * `vibe-release.jks`: Persistent release signing keystore auto-committed to the repo root so every build keeps the exact same signature.
  * `app/src/main/res/xml/file_paths.xml`: `FileProvider` cache paths (`apk_updates`, `ext_apk_updates`) for safe in-app APK installation.
  * `LICENSE`: MIT License.
  * `README.md`: This master documentation file.

### A. Build & Auto-Update Pipeline
* **`.github/workflows/build.yml`:**
  * Triggers on `push` to `main` and `workflow_dispatch` with `permissions: contents: write`.
  * Sets up JDK 17 (`temurin`) and Gradle `8.4` (`gradle/actions/setup-gradle@v4` — note: repository does NOT contain a `./gradlew` wrapper script, always run `gradle assembleRelease`).
  * Copies root `logo.png` into `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`.
  * **Persistent Signing Key (`Ensure Persistent Signing Key`):** Checks `if [ ! -f vibe-release.jks ]`; generates `vibe-release.jks` (`alias: vibe`, `storepass: vibe1234`, `keypass: vibe1234`) once and commits it with `[skip ci]` so all subsequent builds share the exact same certificate.
  * Passes `GITHUB_RUN_NUMBER` to Gradle, renames the release output to `VIBE-latest.apk`, uploads artifact `VIBE-APK` with **`retention-days: 1`** (so Actions storage stays well under the 0.5 GB free tier), and publishes a GitHub Release (`softprops/action-gh-release@v2`) tagged `v1.0.${{ github.run_number }}` marked `make_latest: true`.
* **`app/build.gradle`:**
  * Auto-increments `versionCode` using `(System.getenv("GITHUB_RUN_NUMBER")?.toInteger() ?: 1)` and `versionName` as `"1.0.${GITHUB_RUN_NUMBER}"`.
  * Signs `release` buildType with `../vibe-release.jks`.
  * **In-Place Update Guarantee:** Because `applicationId`, persistent `vibe-release.jks`, and monotonically increasing `versionCode` stay consistent, new APKs install directly as an **Update** over existing installations without uninstalling or losing user data/playlists.
  * Dependencies: `androidx.core:core-ktx:1.12.0`, `androidx.appcompat:appcompat:1.6.1`, `androidx.media:media:1.7.0`.

### B. Android Source Files (`app/src/main/`)
1. **`app/src/main/AndroidManifest.xml`:**
   * **Permissions:** `INTERNET`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES`.
   * **Components:**
     * `.MainActivity` (`exported="true"`, `launchMode="singleTask"`, `supportsPictureInPicture="true"`, `configChanges="screenSize|smallestScreenSize|screenLayout|orientation"`, `MAIN`/`LAUNCHER` + `ACTION_VIEW` intent-filters for `audio/*` and `video/*` `Open With` support).
     * `androidx.core.content.FileProvider` (`authorities="${applicationId}.fileprovider"`, `resource="@xml/file_paths"`).
     * `.MediaPlaybackService` (`foregroundServiceType="mediaPlayback"`, `exported="false"`).
2. **`app/src/main/java/com/bala/vibe/MainActivity.kt`:**
   * Full-screen dark UI (`#06090E` status & navigation bars, action bar hidden).
   * Requests `POST_NOTIFICATIONS` permission on Android 13+ (API 33+).
   * **Native Multi-File Chooser (`onShowFileChooser` + `fileChooserLauncher`):** Explicitly sets `Intent.EXTRA_ALLOW_MULTIPLE = true` and parses `data.clipData` (long-press multi-select in Android file picker) as well as single `data.data` URIs.
   * **Local Loopback HTTP Stream Server (`startLocalStreamServer` / `handleStreamClient`):** Runs a multi-threaded `ServerSocket` on `127.0.0.1` streaming directly from `ContentResolver.openFileDescriptor(uri, "r")` with `HTTP 206 Partial Content` and `Accept-Ranges: bytes` seeking support. Avoids `OutOfMemoryError` crashes when opening large local video/audio files via `playExternalStream(streamUrl, fileName, mimeType)`.
   * **System Picture-in-Picture (`onUserLeaveHint` / `onPictureInPictureModeChanged` / `VibeBridge.enterPiP`):** Enters `16:9` PiP automatically on Home press when video is playing (or on manual `⧉ PiP` tap), calls `webView.onResume()` / `resumeTimers()` when entering PiP so video continues smoothly, and notifies JS via `onNativePiPChanged(isInPip)`.
   * **In-App Auto-Updater (`checkForAppUpdate`):** Queries `https://api.github.com/repos/Bala11krishna/VIBE-APK/releases/latest` on startup, compares remote `tag_name` build number against installed `versionCode`, shows a `"🚀 Update Available"` dialog, downloads `VIBE-update.apk` to `cacheDir`, handles `ACTION_MANAGE_UNKNOWN_APP_SOURCES` if needed, and launches the Android package installer via `FileProvider`.
   * **JS Bridge (`VibeBridge`):** Exposes `@JavascriptInterface fun updatePlayback(...)` sending `ACTION_UPDATE` to `MediaPlaybackService`, `@JavascriptInterface fun enterPiP()`, and wakes sleeping WebView timers (`webView.onResume()`, `webView.resumeTimers()`) whenever notification/call media actions arrive via `MediaPlaybackService.onMediaAction`.
   * Overrides `onBackPressed()` to navigate WebView history or `moveTaskToBack(true)`.
3. **`app/src/main/java/com/bala/vibe/MediaPlaybackService.kt`:**
   * Foreground service with notification channel `vibe_media_channel` (`NOTIF_ID = 101`).
   * **Background Stability (`PARTIAL_WAKE_LOCK`):** Holds `VIBE::PlaybackWakeLock` while `isPlaying == true` (with a 6-hour safety timeout) and releases it on pause/destroy so playback continues during gaming or screen-off.
   * **Call Auto-Pause & Auto-Resume:** Uses `TelephonyCallback` (Android 12+) / `PhoneStateListener` (older Android) to detect `CALL_STATE_RINGING` / `CALL_STATE_OFFHOOK` (pauses playback and sets `pausedByCall = true`) and `CALL_STATE_IDLE` (automatically resumes playback when the call ends, without stealing WebView audio focus).
   * Manages `MediaSessionCompat("VibeMediaSession")` and `MediaStyle` notification with Previous (`ACTION_PREV`), Play/Pause (`ACTION_PLAY_PAUSE`), and Next (`ACTION_NEXT`).

---

## 4. Maintenance Rules & Future Compatibility
* **Changing Logos:** Both repos use the exact filename `logo.png` (`VIBE/logo.png` for inside UI, `VIBE-APK/logo.png` for external app icon). On mobile, delete the old file first, rename the chosen image to `logo.png` locally, and upload.
* **Naming New Music Repositories:** Include a music keyword (`song`, `music`, `audio`, `track`, `mp3`, `playlist`, `album`, `media`, `hit`, `telugu`, `hindi`, or `vibe-songs` — e.g., `My-Songs-3`) so the Settings auto-discovery checklist (`isSongRelatedRepo`) automatically detects and displays it.
* **Future Android Versions (Android 15/16/17+):** Currently targets SDK 34. If future Android versions enforce stricter Edge-to-Edge insets or Play Store targetSdk requirements, update `compileSdk`/`targetSdk` in `app/build.gradle` and add `ViewCompat.setOnApplyWindowInsetsListener` in `MainActivity.kt`.
* **Audio Focus Rule:** Do NOT call `AudioManager.requestAudioFocus(...)` inside `MediaPlaybackService.kt`, because Chromium WebView treats external audio focus requests as a competing app and pauses `<audio>` after 1ms. Keep call detection on `TelephonyCallback` / `PhoneStateListener`.
* **Activity Lifecycle & PiP Rule:** Do not force `webView.onResume()` inside Activity `onPause()` unconditionally (keep it inside `onPictureInPictureModeChanged(true)`), and keep `WAKE_LOCK` permission declared whenever `PARTIAL_WAKE_LOCK` is used.
* **GitHub Actions Storage Rule:** Keep `retention-days: 1` on `actions/upload-artifact` and repository Actions General settings so build artifacts expire after 24 hours without exhausting the `0.5 GB` free storage limit (permanent APKs remain stored in **GitHub Releases**).

---

## 5. Current Update Request
[ఇక్కడ మీకు కావాల్సిన కొత్త మార్పు లేదా ఫీచర్ రాయండి]
