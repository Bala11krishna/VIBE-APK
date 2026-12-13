# VIBE Music Player - Master Technical Blueprint & AI Context

నా VIBE మ్యూజిక్ & వీడియో ప్లేయర్ యాప్‌ను అప్‌డేట్/మెయింటెయిన్ చేయాలి. నాకు కోడ్ వివరాలు గుర్తుండవు కాబట్టి, నన్ను మళ్ళీ అడగకుండా ఈ ఫైల్‌లోని పూర్తి ఆర్కిటెక్చర్, ఫైల్ స్ట్రక్చర్, ఫంక్షన్ పేర్లు, సమస్యల పరిష్కార గైడ్ మరియు నియమాల ప్రకారం నేరుగా కోడ్ అప్‌డేట్ చేయండి:

---

## 1. System Architecture Overview
* **App Type:** Hybrid Android WebView Wrapper + Native Loopback HTTP Media Streamer (`127.0.0.1` with HTTP `206 Partial Content` & `Range` support) + Foreground Media Service (`MediaPlaybackService`) + System Picture-in-Picture (PiP) + In-App Auto-Updater.
* **Development Workflow:** Built & maintained 100% from an Android smartphone via GitHub Web UI + GitHub Actions (No PC/local Android Studio).
* **Two-Repo Split Design:**
  1. **`VIBE` (Web UI Repo — Modular 3-File Web App):** Live via GitHub Pages at `https://bala11krishna.github.io/VIBE/`. Split into `index.html`, `style.css`, and `app.js` for fast mobile editing and browser caching. UI/player changes here update the app live without rebuilding the APK.
  2. **`VIBE-APK` (Android Wrapper Repo):** Builds signed `.apk` artifacts via GitHub Actions and automatically publishes GitHub Releases (`v1.0.<run_number>`) for one-tap in-app updates.
* **Default GitHub Owner:** `Bala11krishna` (Default song repos: `["My-songs", "My-Songs-2"]`).

---

## 2. Repository 1: `VIBE` (Modular Web UI & Player Logic)
* **Live URL:** `https://bala11krishna.github.io/VIBE/`
* **Files in `VIBE`:**
  1. **`index.html`:** Clean semantic layout containing top bar, search bar (`#searchInput`), repo filter chips (`#repoFilterChips`), player stage (dot-wave & floating-notes disc `#discVisual` with `#discSpinner` and `#discLogoImg`, video box `#videoBox` with `#videoPlayer`, synced lyrics box `#lyricsWrapper` + 2-row bottom control deck `.lyrics-deck`), Add/Upload view (`#view-add`), Library & Storage view (`#view-library`), persistent bottom mini-player (`#bottomMiniPlayer`), and 5 modals (`#songOptionsModal`, `#songDetailsModal`, `#lyricsSearchModal`, `#sleepModal`, `#settingsModal` including auto-coupled 8D inputs `#d8SpeedBox` & `#d8DepthBox`).
  2. **`style.css`:** Complete responsive dark-slate styling, dynamic CSS variables (`--accent`, `--accent-soft`, `--accent-glow`, `--bg`), beat-reactive CSS variables (`--pulse-scale`, `--pulse-spread`, `--ring-scale`, `--ring-spin`), borderless `.disc` stage with fixed green `#discLogoImg` (`2.5px solid #00E676`), `.floating-note` (`.n1`–`.n5`, `@keyframes noteFloat`), `.coupled-8d-grid` boxes, `.lyc-tag` badge styling, `.lyrics-deck` grid buttons, `.bottom-mini-player` bar, and `body.in-system-pip` full-viewport video rules (`z-index: 999999`) with GPU frame acceleration (`transform: translateZ(0)`, `will-change: transform`, `backface-visibility: hidden`).
  3. **`app.js`:** Complete application logic featuring:
     * **Notification & Lock Screen Playback Bridge (`notifyNativePlaybackState`):** Sends `(title, sub, playing)` to `window.AndroidVibe.updatePlayback(...)` and updates `navigator.mediaSession.metadata` + `playbackState` whenever playback starts, pauses, switches tracks, or updates song metadata.
     * **Beat-Reactive Wave Dotted Ring & Fixed Center Logo (`applySavedLogo` / `getCurrentAccentColor` / `startDiscPulseLoop` / `mountFloatingNotes`):**
       * Hides `.disc-spikes` and mounts an SVG overlay (`.vibe-dynamic-ring-svg`) inside `#discSpinner` with concentric dotted rings (`.vibe-dot-wave`) and musical notes (`♪`, `♫`, `𝄞`) tinted by `--accent`, while keeping the center app logo (`#discLogoImg`) fixed in green (`#00E676`) unless overridden by `vibe_custom_logo` (`changeCustomLogo` / `resetCustomLogo`).
       * During playback (`startDiscPulseLoop`), combines Web Audio `AnalyserNode` frequency energy (with sine-wave fallback when CORS restricts analyser data) to animate a smooth inward/outward wave ripple (`dotScale` & `ringScale`) across `.vibe-dot-wave` circles and `ringSvg` without moving the center logo.
     * **Auto-Coupled 8D Audio Surround Effect (`toggle8DAudio` / `update8DPannerLoop` / `on8DSpeedInput` / `on8DDepthInput` / `sync8DInputsUI` / `pannerNode`):**
       * Toggled via `#audio8dBtn` (`🎧 8D`) in `.quick-tools`; pans stereo audio left-to-right via Web Audio API `StereoPannerNode` connected after `GainNode` in `ensureAudioBoost()`, with safe fallback if stream/CORS blocks Web Audio routing.
       * Configured inside Settings (`⋮`) via `#d8SpeedBox` (`0.2`–`10.0`, default `2.0`) and `#d8DepthBox` (`10%`–`100%`, default `80%`) with proportional auto-coupling (`on8DDepthInput` auto-adjusts `d8SpeedVal` and `on8DSpeedInput` auto-adjusts `d8DepthVal`), persisted in `vibe_8d_speed` and `vibe_8d_depth`.
     * **PiP Continuity & Video Audio Stability (`window.onNativePiPChanged` / `triggerSystemPiP` / `setupMediaMode` / `window.playExternalStream` / `checkMiniPipVisibility` / `closeMiniPip`):**
       * Tracks `savedPipVideoTime` continuously during video playback (`updateTimeUI`) and restores it upon exiting PiP if `Math.abs(videoEl.currentTime - savedPipVideoTime) > 1.2` without resetting to the home tab or restarting from `0:00`.
       * Keeps `window.isVideoMode`, `window.activeMedia`, and `window.videoPlayer` synchronized, blocks `switchTab` while `document.body.classList.contains("in-system-pip")`, and sets `videoEl.muted = false; videoEl.volume = 1.0;` for both internal and external File Manager videos.
       * Skips Web Audio `AudioContext` capture on external File Manager streams (`allowAudioGraph = false` in `playExternalStream`, tracked via `activeExternalMediaUrl` and `window.__pendingExternalMedia`) and on `<video>` elements so audio never mutes or stalls.
     * **Per-Song 3-Dots (`⋮`) Action Sheet (`openSongOptions` / `songMenuAction` / `renameOrMoveGitHubSong`):** Every song row has a favorite toggle (`toggleFavorite`) and a `⋮` menu with 9 actions:
       1. `play` — Play Now (`playSongById` / `playAtIndex`)
       2. `details` — Song Details (`openSongDetailsModal` / `saveSongDetails`)
       3. `upload_lyrics` — Upload Lyrics `.lrc` / `.srt` / `.txt` (`handleSongLyricsGitHubUpload`)
       4. `fav` — Toggle Favorite (`toggleFavorite`)
       5. `playlist` — Add to Custom Playlist (`playlists` / `createNewPlaylist` / `renderPlaylists`)
       6. `offline` — Save Song Offline (`caches.open("vibe-offline-v1")` / `downloadPlaylistOffline`)
       7. `rename` — Rename Song on GitHub (`renameOrMoveGitHubSong`)
       8. `move` — Move Song to Another Repo (`renameOrMoveGitHubSong`)
       9. `delete` — Delete Song from GitHub (`DELETE /repos/{owner}/{repo}/contents/{file}` with `sha`)
     * **Per-Song Metadata Details & Cloud Sync (`openSongDetailsModal` / `saveSongDetails` / `getSongDetails`):**
       * Stores **Song Name** (`#detSongName`), **Movie / Album Name** (`#detMovieName`), **Song Singer(s)** (`#detSingerName`), **Movie Director** (`#detDirectorName`), and **Movie Year** (`#detMovieYear`) in `songDetailsMap` (`vibe_song_details_map`).
       * Automatically syncs per-repo metadata to GitHub as **`vibe_song_details.json`** (UTF-8 Base64 via `utf8ToBase64`) and restores it during `syncAllRepositories()` even after app Clear Data.
       * Enables searching by song, movie, singer, director, or year in `#searchInput` and displays `Movie • Singer • Year` under `#songSub`.
     * **Multi-Source Lyrics Engine (`fetchAutoLyrics` / `savePastedLyricsToGitHub` / `handleSongLyricsGitHubUpload` / `saveLyricsStringToGitHubRepo` / `openExternalGoogleLyrics` / `openLyricsSearchModal` / `executeManualLyricsSearch` / `selectLyricCandidate` / `renderLyricsContent` / `normalizeLyricQuery`):**
       1. *Priority 1:* Local custom `.lrc` cache (`vibe_custom_lrc_*`) or companion `<SongName>.lrc` file in the song's GitHub repo (`repoLyricsMap`). Songs with saved lyrics display a small lowercase **`lyc`** badge (`.lyc-tag`, `songHasLyricsFile`) next to the song title.
       2. *Priority 2:* Saved manual lyrics pick (`vibe_lyr_pick_*`).
       3. *Priority 3:* **LRCLIB (`lrclib.net/api/search`)** multi-stage search using Song Details (`Song + Movie`, `Song + Singer`, `Song Name`) with word-hit and audio duration (`±4s`/`±9s`) scoring.
       4. *Priority 4:* **Lyrics.ovh (`api.lyrics.ovh/v1/{artist}/{title}`)** fallback using Singer/Movie + Song Name.
       5. *Priority 5:* **Google Lyrics + Quick Paste to GitHub (`openExternalGoogleLyrics` / `savePastedLyricsToGitHub`):** Opens Google lyrics search and lets the user paste copied lyrics into `#pasteLyricsArea` to save directly to GitHub as `<SongName>.lrc`.
     * **Professional Lyrics Bottom Control Deck & Sync Fix:**
       * Row 1: `⏪ -0.5s Slow`, tappable reset pill `0.0s` (`resetLyricsOffset()`), and `Fast +0.5s ⏩` (`adjustLyricsOffset(delta)` — persists offset per song in `vibe_lyr_offset_*` and immediately highlights/scrolls the active line via `syncActiveLyricLine(true)`).
       * Row 2: `🔤 Size` (`toggleLyricsFontSize()`), `📋 Copy` (`copyCurrentLyrics()`), `⬆️ .LRC` (`triggerUploadLyricsForCurrentSong()`), `🔍 Find` (`openLyricsSearchModal()`), and `✕ Hide` (`hideLyricsAndShowDisc()` restores the rotating disc + `logo.png`).
     * **Edge-Swipe Back Navigation (`window.handleNativeBack` + `popstate` + `pushNavHistoryState`):** Pushes history states for tabs, modals, filters, fullscreen video, and immersive lyrics so Android's edge-swipe back gesture navigates cleanly inside the app instead of closing to the home screen.
     * **Persistent Bottom Mini-Player (`#bottomMiniPlayer` / `updateBottomMiniPlayer`):** Appears above `.bottom-nav` whenever on `Add / Upload` or `Library & Storage` (or scrolled down on `Home`), showing track title, rotating thumbnail (`#miniPlayerThumb`), and `⏮️`, `▶/⏸`, `⏭️` controls.
     * **Auto-Detected Songs-Only Repo Checklist (`discoverSongRepos` / `isSongRelatedRepo` / `renderRepoChecklist` / `toggleSelectAllRepos` / `saveSelectedReposAndSync`):** Filters out code/app repos (`vibe`, `vibe-apk`, `dox`, `*-apk`, `*.github.io`), showing only song/media repositories in Settings (`⋮`) with checkboxes, **☑️ Select All**, **🔄 Scan**, and **💾 Sync Selected Repositories**. Uses `sanitizeRepoName()` (spaces to `-`) and case-insensitive `sameRepo()`.
     * **Exact Byte-Sum Storage Meter & Repo Manager (`refreshRepoStats` / `renameGitHubRepo` / `deleteGitHubRepo` / `createGitHubRepo` / `handleManualRefresh`):** Sums exact file byte sizes (`song.size`) alongside GitHub API repo size (`Math.max(sumMB, apiMB)`) for instant MB accuracy, includes **🔄 Refresh**, repo rename (`PATCH /repos/{owner}/{repo}`, updating cached song URLs & repo lists), and repo delete (`DELETE /repos/{owner}/{repo}`, requiring `delete_repo` token scope).
     * **Cumulative Multi-File Upload Queue (`onBatchFilesSelected` / `startBatchGitHubUpload` / `renderBatchQueuePreview` / `loadLocalFiles`):** Supports tapping **➕ Add Files** repeatedly to queue multiple files in `selectedBatchFiles`, strips leading timestamps (`cleanSongDisplayName`), checks existing file SHAs before `PUT` to avoid `422` conflicts, and prepends uploaded tracks immediately.
     * **Media & Security Tools:** Golden-angle (`137.508°`) infinite dynamic color per song (`applyDynamicSongColor`), `jsDelivr CDN` (`< 20 MB`) + GitHub Raw fallback (`switchToRawFallback` / `toFastCdnUrl`), next-track preloader (`#nextPreloader`), System PiP (`onNativePiPChanged`), scroll mini-PiP (`#miniPipBox`), double-tap `±10s` video seek (`showGestureFlash`), touch lock (`toggleVideoLock`), `Fit`/`Zoom`/`Stretch` aspect cycling (`cycleVideoFit`), fullscreen toggle (`toggleVideoFullscreen`), `.srt`/`.vtt` subtitles (`handleSubtitleUpload` / `parseSrtOrVtt`), `0.75x`–`2.0x` speed (`cyclePlaybackSpeed`), `200%` Web Audio API booster (`cycleAudioBoost` / `ensureAudioBoost`), Sleep Timer (`setSleepTimer`), Smart Shuffle (`toggleShuffle` / `shuffleHistory` `Set`), natural sorting (`renderSongList`), auto-resume (`vibe_resume_state` in `init`), offline playlist cache (`vibe-offline-v1`), permanent number/tag cleaner (`autoRenameMessySongs`), duplicate scanner (`scanDuplicates`), and **Token-Only PIN Lock & Hide** (`lockAndHideToken` / `unlockAndRevealToken` / `refreshTokenLockUI`).
  4. **`logo.png`:** Internal app logo (displayed in header badge, rotating disc, and mini-player; supports local gallery override `vibe_custom_logo`).
  5. **`README.md`:** Technical documentation.

* **All `localStorage` & Cache Keys Used:**
  * `vibe_gh_token`, `vibe_gh_user`, `vibe_gh_repos`, `vibe_discovered_repos`, `vibe_token_pin`, `vibe_songs_cache`, `vibe_song_details_map`, `vibe_repo_lyrics_map`, `vibe_repo_stats`, `vibe_playlists`, `vibe_resume_state`, `vibe_custom_logo`, `vibe_8d_speed`, `vibe_8d_depth`, `vibe_lyr_offset_<songId>`, `vibe_custom_lrc_<repo>_<song>`, `vibe_lyr_pick_<query>`, and Cache Storage `"vibe-offline-v1"`.

* **Critical DOM IDs & Global JS Functions (Required by Android Bridge):**
  * **DOM Elements:** `#songTitle` (default `"No Song Selected"`), `#songSub`, `#playBtn`, `#nextBtn`, `#prevBtn`, `#videoPlayer`, `#videoBox`, `#discVisual`, `#lyricsWrapper`.
  * **Global JS Variables/Functions:** `activeMedia`, `isVideoMode`, `togglePlay()`, `nextSong()`, `prevSong()`, `setPlayIcons(isPlaying)`, `playExternalStream(streamUrl, fileName, mimeType)`, `onNativePiPChanged(isInPip)`, `handleNativeBack()`, and `notifyNativePlaybackState(forcePlaying)`.
  * *(Rule: Never rename or remove these IDs/functions, and keep `navigator.mediaSession` metadata-only without competing `play`/`pause` handlers so it never conflicts with `MediaPlaybackService`.)*

---

## 3. Repository 2: `VIBE-APK` (Android Native Wrapper)
* **Package Name / Application ID:** `com.bala.vibe`
* **SDK & Build Versions:** `minSdk 24` (Android 7.0+), `targetSdk 34` (Android 14), `compileSdk 34`, Gradle `8.4`, JDK `17`, Kotlin JVM `17`.
* **Dependencies (`app/build.gradle`):** `androidx.core:core-ktx:1.12.0`, `androidx.appcompat:appcompat:1.6.1`, `androidx.media:media:1.7.0`.
* **Root & Resource Files:**
  * `build.gradle`, `settings.gradle`, `gradle.properties`, `LICENSE`, `README.md`.
  * `logo.png`: External launcher app icon & notification icon (copied to `mipmap-*/ic_launcher.png` during build).
  * `vibe-release.jks`: Persistent release signing keystore auto-committed to repo root so every build keeps the exact same signature.
  * `app/src/main/res/xml/file_paths.xml`: `FileProvider` cache paths (`apk_updates`, `ext_apk_updates`) for safe in-app APK installation.

### A. Build & Auto-Update Pipeline
* **`.github/workflows/build.yml`:**
  * Triggers on `push` to `main` and `workflow_dispatch` with `permissions: contents: write`.
  * Sets up JDK 17 (`temurin`) and Gradle `8.4` (`gradle/actions/setup-gradle@v4` — run `gradle assembleRelease`, no `./gradlew` wrapper script in repo).
  * Copies root `logo.png` into `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`.
  * **Persistent Signing Key:** Generates `vibe-release.jks` (`alias: vibe`, `storepass: vibe1234`, `keypass: vibe1234`) once if missing and commits with `[skip ci]`.
  * Auto-increments `versionCode` via `GITHUB_RUN_NUMBER`, renames APK to `VIBE-latest.apk`, uploads artifact `VIBE-APK` with **`retention-days: 1`**, and publishes a GitHub Release (`softprops/action-gh-release@v2`) tagged `v1.0.${{ github.run_number }}` (`make_latest: true`).

### B. Android Source Files (`app/src/main/`)
1. **`app/src/main/AndroidManifest.xml`:**
   * **Permissions:** `INTERNET`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES`.
   * **Components:** `.MainActivity` (`launchMode="singleTask"`, `supportsPictureInPicture="true"`, `configChanges="screenSize|smallestScreenSize|screenLayout|orientation|uiMode"`, `MAIN`/`LAUNCHER` + `ACTION_VIEW` for `audio/*` & `video/*`), `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`), and `.MediaPlaybackService` (`foregroundServiceType="mediaPlayback"`).
2. **`app/src/main/java/com/bala/vibe/MainActivity.kt`:**
   * Full-screen dark UI (`#06090E`), requests `POST_NOTIFICATIONS` on Android 13+.
   * **Native Multi-File Chooser (`onShowFileChooser` + `fileChooserLauncher`):** Sets `Intent.EXTRA_ALLOW_MULTIPLE = true` and parses `data.clipData` as well as single `data.data` URIs.
   * **Deferred "Open With" & Local Loopback HTTP Stream Server (`prepareExternalStreamScript` / `dispatchPendingExternalStream` / `ensureStreamServerStarted` / `handleStreamClient`):** Queues incoming `ACTION_VIEW` intents until `onPageFinished` (`pageReady = true`) and streams `ContentResolver.openFileDescriptor(uri, "r")` over `127.0.0.1` with `HTTP 206 Partial Content` and `Accept-Ranges: bytes` seeking support wrapped in `try/catch` guards.
   * **Debounced System Picture-in-Picture (`launchPipIfPossible` / `onUserLeaveHint` / `onPictureInPictureModeChanged` / `applyVideoStateAfterTransition`):** Uses `isEnteringPip` (`1600ms` guard) to prevent double-triggering PiP, applies `.in-system-pip` and video resume both immediately and after `250ms` delay, and restores video state on `onResume()`.
   * **Media Service Callback Binding (`bindMediaServiceActions`):** Connects `MediaPlaybackService.onMediaAction` (`play`, `pause`, `toggle`, `next`, `prev`) to WebView player controls (`togglePlay()`, `nextSong()`, `prevSong()`).
   * **Predictive Edge-Swipe Back (`OnBackPressedDispatcher`):** Calls `window.handleNativeBack()` in JS first; falls back to `webView.goBack()` or `moveTaskToBack(true)` only when on the Home root screen.
   * **In-App Auto-Updater (`checkForAppUpdate`):** Checks `https://api.github.com/repos/Bala11krishna/VIBE-APK/releases/latest`, downloads `VIBE-update.apk` to `cacheDir`, and installs via `FileProvider`.
   * **JS Bridge (`VibeBridge`):** Exposes `updatePlayback(title, artist, isPlaying)` (which sets `action = MediaPlaybackService.ACTION_UPDATE` and starts the foreground service via `ContextCompat.startForegroundService`) and `enterPiP()`.
3. **`app/src/main/java/com/bala/vibe/MediaPlaybackService.kt`:**
   * Foreground media service (`vibe_media_channel`, `NOTIF_ID = 101`) holding `PARTIAL_WAKE_LOCK` (`VIBE::PlaybackWakeLock`) during playback, handling call auto-pause/auto-resume via `TelephonyCallback` / `PhoneStateListener` (without calling `AudioManager.requestAudioFocus`), and managing `MediaSessionCompat` + `MediaStyle` notification controls (`Prev`, `Play/Pause`, `Next`) when `ACTION_UPDATE` arrives.

---

## 4. Quick Regression & Troubleshooting Playbook (Instant Fix Guide)
If any future update re-introduces a past issue, fix it immediately using this exact checklist without asking the user for details:

1. **Notification Drawer & Lock Screen Controls Missing (`Prev`, `Play/Pause`, `Next` not showing):**
   * In `MainActivity.kt` (`VibeBridge.updatePlayback`), verify `svcIntent` sets `action = MediaPlaybackService.ACTION_UPDATE`, includes extras `"title"`, `"artist"`, `"isPlaying"`, and starts via `ContextCompat.startForegroundService(this@MainActivity, svcIntent)`.
   * In `MediaPlaybackService.kt` (`onStartCommand`), verify `when (act)` matches `ACTION_UPDATE` and calls `updateNotification(...)` + `startForeground(NOTIF_ID, notification)`.
   * In `VIBE/app.js`, verify `notifyNativePlaybackState(...)` calls `window.AndroidVibe.updatePlayback(title, sub, playing)` on `playAtIndex`, `playExternalStream`, `saveSongDetails`, and `setPlayIcons`.
   * On the phone, verify **Settings → Apps → VIBE → Notifications** has **Allow notifications**, **Lock screen**, **Banner**, and the **VIBE Playback** channel (`Notification Drawer, Lock screen, Ringtone`) enabled.
2. **PiP Shows Full App UI Instead of Video Only:**
   * Verify `style.css` still has `body.in-system-pip` hiding `.topbar, .bottom-nav, .bottom-mini-player, .disc-wrap, #lyricsWrapper` with `!important` and forcing `#videoBox` + `#videoPlayer` to `100vw x 100vh` (`z-index: 999999`) with `transform: translateZ(0); will-change: transform; backface-visibility: hidden;`.
   * Verify `onPictureInPictureModeChanged` in `MainActivity.kt` toggles `document.body.classList.add('in-system-pip')` / `remove('in-system-pip')`.
3. **Video Pauses/Freezes When Clicking `⧉ PiP` or Home, or Restarts from `0:00` / Home on Return:**
   * Keep `uiMode` in `AndroidManifest.xml` `<activity android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|uiMode">`.
   * Keep `isEnteringPip` debounce in `MainActivity.kt` so `launchPipIfPossible()` and `onUserLeaveHint()` do not double-trigger PiP.
   * Keep `applyVideoStateAfterTransition` (`immediate + 250ms` delay) and never call `webView.loadUrl(...)` or `switchTab('home')` inside PiP transitions or `onResume`.
   * Keep `savedPipVideoTime` restore logic in `window.onNativePiPChanged` and `keepExistingSrc` protection in `setupMediaMode`.
4. **"Open With" from File Manager Closes App After 1ms or Has No Audio:**
   * Keep `prepareExternalStreamScript`, `resolveDisplayName`, `ensureStreamServerStarted`, and `handleStreamClient` wrapped in `try/catch` inside `MainActivity.kt`.
   * Keep `pendingExternalScript` queued until `pageReady == true` so `playExternalStream` runs after Web UI is ready.
   * In `app.js`, keep `allowAudioGraph = false` for external File Manager streams (`playExternalStream`) and keep `videoEl.muted = false; videoEl.volume = 1.0;`.
5. **Center Logo or Dot-Wave Ring Regresses:**
   * Keep `.disc-spikes { display: none !important; }` and borderless `.disc` in `style.css`, keep `#discLogoImg` fixed green (`2.5px solid #00E676`) unless `vibe_custom_logo` is set, and keep `.vibe-dot-wave` ripple logic in `startDiscPulseLoop()`.
6. **Maintenance Rules & Future Android Compatibility:**
   * Both repos use `logo.png` (`VIBE/logo.png` for inside UI, `VIBE-APK/logo.png` for external app icon).
   * Name new music repos with a music keyword (`song`, `music`, `audio`, `track`, `mp3`, `playlist`, `album`, `media`, `hit`, `telugu`, `hindi`, or `vibe-songs`) so `isSongRelatedRepo` auto-detects them.
   * Never call `AudioManager.requestAudioFocus(...)` inside `MediaPlaybackService.kt`, keep `retention-days: 1` on `actions/upload-artifact`, and add `ViewCompat.setOnApplyWindowInsetsListener` in `MainActivity.kt` if targeting Android 15+ (`targetSdk 35+`) later.

---

## 5. Current Update Request
[ఇక్కడ మీకు కావాల్సిన కొత్త మార్పు లేదా ఫీచర్ రాయండి]
