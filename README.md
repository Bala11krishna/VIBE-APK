# VIBE Music Player - Master Technical Blueprint & AI Context

నా VIBE మ్యూజిక్ & వీడియో ప్లేయర్ యాప్‌ను అప్‌డేట్/మెయింటెయిన్ చేయాలి. నాకు కోడ్ వివరాలు గుర్తుండవు కాబట్టి, నన్ను మళ్ళీ అడగకుండా ఈ ఫైల్‌లోని పూర్తి ఆర్కిటెక్చర్, ఫైల్ స్ట్రక్చర్, ఫంక్షన్ పేర్లు మరియు నియమాల ప్రకారం నేరుగా కోడ్ అప్‌డేట్ చేయండి:

---

## 1. System Architecture Overview
* **App Type:** Hybrid Android WebView Wrapper + Native Loopback HTTP Media Streamer + Foreground Media Service + System PiP + In-App Auto-Updater.
* **Development Workflow:** Built & maintained entirely from an Android smartphone via GitHub Web UI + GitHub Actions (No PC/local Android Studio).
* **Two-Repo Split Design:**
  1. **`VIBE` (Web UI Repo — Modular 3-File Web App):** Live via GitHub Pages at `https://bala11krishna.github.io/VIBE/`. Split into `index.html`, `style.css`, and `app.js` for fast mobile editing and browser caching. UI/player changes here update the app live without rebuilding the APK.
  2. **`VIBE-APK` (Android Wrapper Repo):** Builds signed `.apk` artifacts via GitHub Actions and automatically publishes GitHub Releases (`v1.0.<run_number>`) for one-tap in-app updates.
* **Default GitHub Owner:** `Bala11krishna` (Default song repos: `["My-songs", "My-Songs-2"]`).

---

## 2. Repository 1: `VIBE` (Modular Web UI & Player Logic)
* **Live URL:** `https://bala11krishna.github.io/VIBE/`
* **Files in `VIBE`:**
  1. **`index.html` (~245 lines):** Clean semantic layout containing top bar, search bar (`#searchInput`), repo filter chips (`#repoFilterChips`), player stage (reactive dotted-ring & floating-notes disc `#discVisual` with `#discSpinner`, video box `#videoBox`, synced lyrics box `#lyricsWrapper` + 2-row bottom control deck `.lyrics-deck`), Add/Upload view (`#view-add`), Library & Storage view (`#view-library`), persistent bottom mini-player (`#bottomMiniPlayer`), and 5 modals (`#songOptionsModal`, `#songDetailsModal`, `#lyricsSearchModal`, `#sleepModal`, `#settingsModal` including auto-coupled 8D inputs `#d8SpeedBox` & `#d8DepthBox`). Loads `style.css?v=5` and `app.js?v=5`.
  2. **`style.css` (~230 lines):** Complete responsive dark-slate styling, dynamic CSS variables (`--accent`, `--accent-soft`, `--accent-glow`, `--bg`), beat-reactive CSS variables (`--pulse-scale`, `--pulse-spread`, `--ring-scale`, `--ring-spin`), `.disc-spikes` concentric dotted ring, `.floating-note` (`.n1`–`.n5`, `@keyframes noteFloat`), `.coupled-8d-grid` boxes, `.lyc-tag` badge styling, `.lyrics-deck` grid buttons, `.bottom-mini-player` bar, and `body.in-system-pip` full-viewport video rules.
  3. **`app.js` (~660 lines):** Complete application logic featuring:
     * **Auto-Coupled 8D Audio Surround Effect (`toggle8DAudio` / `update8DPannerLoop` / `on8DSpeedInput` / `on8DDepthInput` / `sync8DInputsUI` / `pannerNode`):**
       * Toggled via `#audio8dBtn` (`🎧 8D`) in `.quick-tools`; pans stereo audio left-to-right via Web Audio API `StereoPannerNode` connected after `GainNode` in `ensureAudioBoost()`, with safe fallback if stream/CORS blocks Web Audio routing.
       * Configured inside Settings (`⋮`) via `#d8SpeedBox` (`0.2`–`10.0`, default `2.0`) and `#d8DepthBox` (`10%`–`100%`, default `80%`) with proportional auto-coupling (`on8DDepthInput` auto-adjusts `d8SpeedVal` and `on8DSpeedInput` auto-adjusts `d8DepthVal`), persisted in `vibe_8d_speed` and `vibe_8d_depth`.
     * **Beat-Reactive Dotted Ring & Floating Musical Notes (`startDiscPulseLoop` / `mountFloatingNotes`):**
       * Mounts 5 floating note glyphs (`♪`, `♫`, `𝄞`, `♪`, `♫` with `.n1`–`.n5`) inside `#discVisual` and combines Web Audio `AnalyserNode` frequency energy (with smooth sine-wave fallback when CORS restricts analyser output) during playback to pulse `--pulse-scale`, `--pulse-spread`, `--ring-scale`, and `--ring-spin` on `.disc-spikes` while rotating `#discSpinner`.
     * **Per-Song 3-Dots (`⋮`) Action Sheet (`openSongOptions` / `songMenuAction`):** Every song row has a favorite toggle (`toggleFavorite`) and a `⋮` menu with 9 actions:
       1. `play` — Play Now (`playSongById`)
       2. `details` — Song Details (`openSongDetailsModal` / `saveSongDetails`)
       3. `upload_lyrics` — Upload Lyrics `.lrc` / `.srt` / `.txt` (`handleSongLyricsGitHubUpload`)
       4. `fav` — Toggle Favorite (`toggleFavorite`)
       5. `playlist` — Add to Custom Playlist (`playlists`)
       6. `offline` — Save Song Offline (`caches.open("vibe-offline-v1")`)
       7. `rename` — Rename Song on GitHub (`renameOrMoveGitHubSong`)
       8. `move` — Move Song to Another Repo (`renameOrMoveGitHubSong`)
       9. `delete` — Delete Song from GitHub (`DELETE /repos/{owner}/{repo}/contents/{file}` with `sha`)
     * **Per-Song Metadata Details & Cloud Sync (`openSongDetailsModal` / `saveSongDetails`):**
       * Stores **Song Name** (`#detSongName`), **Movie / Album Name** (`#detMovieName`), **Song Singer(s)** (`#detSingerName`), **Movie Director** (`#detDirectorName`), and **Movie Year** (`#detMovieYear`) in `songDetailsMap` (`vibe_song_details_map`).
       * Automatically syncs per-repo metadata to GitHub as **`vibe_song_details.json`** (UTF-8 Base64 via `utf8ToBase64`) and restores it during `syncAllRepositories()` even after app Clear Data.
       * Enables searching by song, movie, singer, director, or year in `#searchInput` and displays `Movie • Singer • Year` under `#songSub`.
     * **Multi-Source Lyrics Engine (`fetchAutoLyrics` / `savePastedLyricsToGitHub` / `handleSongLyricsGitHubUpload`):**
       1. *Priority 1:* Local custom `.lrc` cache (`vibe_custom_lrc_*`) or companion `<SongName>.lrc` file in the song's GitHub repo (`repoLyricsMap`). Songs with saved lyrics display a small lowercase **`lyc`** badge (`.lyc-tag`) next to the song title.
       2. *Priority 2:* Saved manual lyrics pick (`vibe_lyr_pick_*`).
       3. *Priority 3:* **LRCLIB (`lrclib.net/api/search`)** multi-stage search using Song Details (`Song + Movie`, `Song + Singer`, `Song Name`) with word-hit and audio duration (`±4s`/`±9s`) scoring.
       4. *Priority 4:* **Lyrics.ovh (`api.lyrics.ovh/v1/{artist}/{title}`)** fallback using Singer/Movie + Song Name.
       5. *Priority 5:* **Google Lyrics + Quick Paste to GitHub (`openExternalGoogleLyrics` / `savePastedLyricsToGitHub`):** Opens Google lyrics search and lets the user paste copied lyrics into `#pasteLyricsArea` to save directly to GitHub as `<SongName>.lrc`.
     * **Professional Lyrics Bottom Control Deck & Sync Fix:**
       * Row 1: `⏪ -0.5s Slow`, tappable reset pill `0.0s` (`resetLyricsOffset()`), and `Fast +0.5s ⏩` (`adjustLyricsOffset(delta)` — persists offset per song in `vibe_lyr_offset_*` and immediately highlights/scrolls the active line via `syncActiveLyricLine(true)`).
       * Row 2: `🔤 Size` (`toggleLyricsFontSize()`), `📋 Copy` (`copyCurrentLyrics()`), `⬆️ .LRC` (`triggerUploadLyricsForCurrentSong()`), `🔍 Find` (`openLyricsSearchModal()`), and `✕ Hide` (`hideLyricsAndShowDisc()` restores the rotating disc + `logo.png`).
     * **Edge-Swipe Back Navigation (`window.handleNativeBack` + `popstate`):** Pushes history states (`pushNavHistoryState`) for tabs, modals, filters, fullscreen video, and immersive lyrics so Android's edge-swipe back gesture navigates cleanly inside the app instead of closing to the home screen.
     * **Persistent Bottom Mini-Player (`#bottomMiniPlayer` / `updateBottomMiniPlayer`):** Appears above `.bottom-nav` whenever on `Add / Upload` or `Library & Storage` (or scrolled down on `Home`), showing track title, rotating thumbnail (`#miniPlayerThumb`), and `⏮️`, `▶/⏸`, `⏭️` controls.
     * **Auto-Detected Songs-Only Repo Checklist (`discoverSongRepos` / `isSongRelatedRepo`):** Filters out code/app repos (`vibe`, `vibe-apk`, `dox`, `*-apk`, `*.github.io`), showing only song/media repositories in Settings (`⋮`) with checkboxes, **☑️ Select All** (`toggleSelectAllRepos`), **🔄 Scan**, and **💾 Sync Selected Repositories** (`saveSelectedReposAndSync`). Uses `sanitizeRepoName()` (spaces to `-`) and case-insensitive `sameRepo()`.
     * **Exact Byte-Sum Storage Meter & Repo Manager (`refreshRepoStats` / `renameGitHubRepo` / `deleteGitHubRepo`):** Sums exact file byte sizes (`song.size`) alongside GitHub API repo size (`Math.max(sumMB, apiMB)`) for instant MB accuracy, includes **🔄 Refresh** (`handleManualRefresh`), repo rename (`PATCH /repos/{owner}/{repo}`, updating cached song URLs & repo lists), and repo delete (`DELETE /repos/{owner}/{repo}`, requiring `delete_repo` token scope).
     * **Cumulative Multi-File Upload Queue (`onBatchFilesSelected` / `startBatchGitHubUpload`):** Supports tapping **➕ Add Files** repeatedly to queue multiple files in `selectedBatchFiles`, strips leading timestamps (`cleanSongDisplayName`), checks existing file SHAs before `PUT` to avoid `422` conflicts, and prepends uploaded tracks immediately.
     * **Media & Security Tools:** Golden-angle (`137.508°`) infinite dynamic color per song (`applyDynamicSongColor`), `jsDelivr CDN` (`< 20 MB`) + GitHub Raw fallback (`switchToRawFallback`), next-track preloader (`#nextPreloader`), System PiP (`onNativePiPChanged`), scroll mini-PiP (`#miniPipBox`), double-tap `±10s` video seek, touch lock (`toggleVideoLock`), `Fit`/`Zoom`/`Stretch` aspect cycling (`cycleVideoFit`), `.srt`/`.vtt` subtitles (`handleSubtitleUpload`), `0.75x`–`2.0x` speed, `200%` Web Audio API booster (`ensureAudioBoost`), Sleep Timer (`setSleepTimer`), Smart Shuffle (`shuffleHistory` `Set`), natural sorting, auto-resume (`vibe_resume_state`), offline playlist cache (`vibe-offline-v1`), permanent number/tag cleaner (`autoRenameMessySongs`), duplicate scanner (`scanDuplicates`), and **Token-Only PIN Lock & Hide** (`lockAndHideToken` / `unlockAndRevealToken`).
  4. **`logo.png`:** Internal app logo (displayed in header badge, rotating disc, and mini-player; supports local gallery override `vibe_custom_logo`).
  5. **`README.md`:** Technical documentation.

* **All `localStorage` & Cache Keys Used:**
  * `vibe_gh_token`, `vibe_gh_user`, `vibe_gh_repos`, `vibe_discovered_repos`, `vibe_token_pin`, `vibe_songs_cache`, `vibe_song_details_map`, `vibe_repo_lyrics_map`, `vibe_repo_stats`, `vibe_playlists`, `vibe_resume_state`, `vibe_custom_logo`, `vibe_8d_speed`, `vibe_8d_depth`, `vibe_lyr_offset_<songId>`, `vibe_custom_lrc_<repo>_<song>`, `vibe_lyr_pick_<query>`, and Cache Storage `"vibe-offline-v1"`.

* **Critical DOM IDs & Global JS Functions (Required by Android Bridge):**
  * **DOM Elements:** `#songTitle` (default `"No Song Selected"`), `#songSub`, `#playBtn`, `#nextBtn`, `#prevBtn`, `#videoPlayer`, `#videoBox`, `#discVisual`, `#lyricsWrapper`.
  * **Global JS Variables/Functions:** `activeMedia`, `isVideoMode`, `togglePlay()`, `nextSong()`, `prevSong()`, `setPlayIcons(isPlaying)`, `playExternalStream(streamUrl, fileName, mimeType)`, `onNativePiPChanged(isInPip)`, and `handleNativeBack()`.
  * *(Rule: Never rename or remove these IDs/functions, and keep `navigator.mediaSession` as metadata-only without competing `play`/`pause` handlers so it never conflicts with `MediaPlaybackService`.)*

---

## 3. Repository 2: `VIBE-APK` (Android Native Wrapper)
* **Package Name / Application ID:** `com.bala.vibe`
* **SDK & Build Versions:** `minSdk 24` (Android 7.0+), `targetSdk 34` (Android 14), `compileSdk 34`, Gradle `8.4`, JDK `17`, Kotlin JVM `17`.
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
   * **Components:** `.MainActivity` (`launchMode="singleTask"`, `supportsPictureInPicture="true"`, `configChanges="screenSize|smallestScreenSize|screenLayout|orientation"`, `MAIN`/`LAUNCHER` + `ACTION_VIEW` for `audio/*` & `video/*`), `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`), and `.MediaPlaybackService` (`foregroundServiceType="mediaPlayback"`).
2. **`app/src/main/java/com/bala/vibe/MainActivity.kt`:**
   * Full-screen dark UI (`#06090E`), requests `POST_NOTIFICATIONS` on Android 13+.
   * **Native Multi-File Chooser (`onShowFileChooser` + `fileChooserLauncher`):** Sets `Intent.EXTRA_ALLOW_MULTIPLE = true` and parses `data.clipData` as well as single `data.data` URIs.
   * **Local Loopback HTTP Stream Server (`startLocalStreamServer`):** Streams `ContentResolver.openFileDescriptor(uri, "r")` over `127.0.0.1` with `HTTP 206 Partial Content` and `Accept-Ranges: bytes` seeking support for `Open With` external files (`playExternalStream`).
   * **System Picture-in-Picture (`onUserLeaveHint` / `onPictureInPictureModeChanged` / `VibeBridge.enterPiP`):** Enters `16:9` PiP on Home press when video is playing, resumes WebView timers inside PiP, and notifies JS via `onNativePiPChanged(isInPip)`.
   * **Predictive Edge-Swipe Back (`OnBackPressedDispatcher`):** Calls `window.handleNativeBack()` in JS first; falls back to `webView.goBack()` or `moveTaskToBack(true)` only when on the Home root screen.
   * **In-App Auto-Updater (`checkForAppUpdate`):** Checks `https://api.github.com/repos/Bala11krishna/VIBE-APK/releases/latest`, downloads `VIBE-update.apk` to `cacheDir`, and installs via `FileProvider`.
   * **JS Bridge (`VibeBridge`):** Exposes `updatePlayback(...)` and `enterPiP()`, and wakes sleeping WebView timers on notification/call media actions.
3. **`app/src/main/java/com/bala/vibe/MediaPlaybackService.kt`:**
   * Foreground media service (`vibe_media_channel`, `NOTIF_ID = 101`) holding `PARTIAL_WAKE_LOCK` (`VIBE::PlaybackWakeLock`) during playback, handling call auto-pause/auto-resume via `TelephonyCallback` / `PhoneStateListener` (without calling `AudioManager.requestAudioFocus`), and managing `MediaSessionCompat` + `MediaStyle` notification controls (`Prev`, `Play/Pause`, `Next`).

---

## 4. Maintenance Rules & Future Compatibility
* **Changing Logos:** Both repos use the exact filename `logo.png` (`VIBE/logo.png` for inside UI, `VIBE-APK/logo.png` for external app icon).
* **Naming New Music Repositories:** Include a music keyword (`song`, `music`, `audio`, `track`, `mp3`, `playlist`, `album`, `media`, `hit`, `telugu`, `hindi`, or `vibe-songs` — e.g., `My-Songs-3`) so the Settings auto-discovery checklist (`isSongRelatedRepo`) automatically detects it.
* **GitHub Token Permissions:** Must include `repo` scope (for uploading songs, saving `.lrc` lyrics, saving `vibe_song_details.json`, and renaming repos) plus `delete_repo` scope if deleting entire repositories from the app.
* **Future Android Versions (Android 15/16/17+):** Currently targets SDK 34. When updating `compileSdk`/`targetSdk` in `app/build.gradle` for future Android versions, add `ViewCompat.setOnApplyWindowInsetsListener` in `MainActivity.kt` if strict edge-to-edge padding is required.
* **Audio Focus & PiP Rules:** Never call `AudioManager.requestAudioFocus(...)` inside `MediaPlaybackService.kt` (it pauses Chromium WebView `<audio>`), never force `webView.onResume()` unconditionally in Activity `onPause()`, and keep `retention-days: 1` on `actions/upload-artifact` so Actions storage stays within the `0.5 GB` free limit.

---

## 5. Current Update Request
[ఇక్కడ మీకు కావాల్సిన కొత్త మార్పు లేదా ఫీచర్ రాయండి]
