# VIBE-APK
Vibe-apk

# VIBE Music Player - Master Technical Blueprint & AI Context

నా VIBE మ్యూజిక్ & వీడియో ప్లేయర్ యాప్‌ను అప్‌డేట్/మెయింటెయిన్ చేయాలి. దీని పూర్తి ఆర్కిటెక్చర్, కోడ్ స్ట్రక్చర్, సెట్టింగ్స్ మరియు ప్రతి ఫైల్ వివరాలు ఇవి:

---

## 1. System Architecture Overview
* **App Type:** Hybrid Android WebView Wrapper + Native Foreground Media Service + In-App Auto-Updater.
* **Development Workflow:** Built & maintained entirely from an Android smartphone via GitHub Web UI + GitHub Actions (No PC/local Android Studio).
* **Two-Repo Split Design:**
  1. **`VIBE` (Web UI Repo):** Live via GitHub Pages at `https://bala11krishna.github.io/VIBE/`. UI/player changes here update the app live without rebuilding the APK.
  2. **`VIBE-APK` (Android Wrapper Repo):** Builds signed `.apk` artifacts via GitHub Actions and automatically publishes GitHub Releases (`v1.0.<run_number>`) for one-tap in-app updates.

---

## 2. Repository 1: `VIBE` (Web UI & Player Logic)
* **Live URL:** `https://bala11krishna.github.io/VIBE/`
* **Files:**
  * `index.html`: Single-file HTML/CSS/JS media player featuring dark theme (`#06090E`), rotating disc UI, custom playlist management, full-cycle smart shuffle, audio/video playback, **A–Z natural alphabetical sorting** (`localeCompare`), **jsDelivr CDN fast streaming** (`toFastCdnUrl` with smooth `switchToRawFallback()` to GitHub Raw, `Buffering...` loading indicator, `AbortError` handling, and automatic subtitle reset on `onplay`), **background Next-Song pre-loading** (`#nextPreloader`), and GitHub API auto-rename/sync.
  * `logo.png`: Internal app logo (displayed inside the top-left badge and rotating player disc; also supports runtime local gallery override).
* **Critical DOM IDs & JS Functions (Required by Android Bridge):**
  * **DOM Elements:** `#songTitle` (default `"No Song Selected"`), `#songSub` (artist/subtitle), `#playBtn`, `#nextBtn`, `#prevBtn`.
  * **Global JS Variables/Functions:** `activeMedia` (active `<audio>` or `<video>` element), `togglePlay()`, `nextSong()`, `prevSong()`, `setPlayIcons(isPlaying)`, `playTempMediaFile(file)` (used by Android `Open With` intent).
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
  * Passes `GITHUB_RUN_NUMBER` to Gradle, renames the release output to `VIBE-latest.apk`, uploads artifact `VIBE-APK`, and publishes a GitHub Release (`softprops/action-gh-release@v2`) tagged `v1.0.${{ github.run_number }}` marked `make_latest: true`.
* **`app/build.gradle`:**
  * Auto-increments `versionCode` using `(System.getenv("GITHUB_RUN_NUMBER")?.toInteger() ?: 1)` and `versionName` as `"1.0.${GITHUB_RUN_NUMBER}"`.
  * Signs `release` buildType with `../vibe-release.jks`.
  * **In-Place Update Guarantee:** Because `applicationId`, persistent `vibe-release.jks`, and monotonically increasing `versionCode` stay consistent, new APKs install directly as an **Update** over existing installations without uninstalling or losing user data/playlists.
  * Dependencies: `androidx.core:core-ktx:1.12.0`, `androidx.appcompat:appcompat:1.6.1`, `androidx.media:media:1.7.0`.

### B. Android Source Files (`app/src/main/`)
1. **`app/src/main/AndroidManifest.xml`:**
   * **Permissions:** `INTERNET`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES`.
   * **Components:**
     * `.MainActivity` (`exported="true"`, `launchMode="singleTask"`, `MAIN`/`LAUNCHER` + `ACTION_VIEW` intent-filters for `audio/*` and `video/*` `Open With` support).
     * `androidx.core.content.FileProvider` (`authorities="${applicationId}.fileprovider"`, `resource="@xml/file_paths"`).
     * `.MediaPlaybackService` (`foregroundServiceType="mediaPlayback"`, `exported="false"`).
2. **`app/src/main/java/com/bala/vibe/MainActivity.kt`:**
   * Full-screen dark UI (`#06090E` status & navigation bars, action bar hidden).
   * Requests `POST_NOTIFICATIONS` permission on Android 13+ (API 33+).
   * **In-App Auto-Updater (`checkForAppUpdate`):** Queries `https://api.github.com/repos/Bala11krishna/VIBE-APK/releases/latest` on startup, compares remote `tag_name` build number against installed `versionCode`, shows a `"🚀 Update Available"` dialog, downloads `VIBE-latest.apk` to `cacheDir`, handles `ACTION_MANAGE_UNKNOWN_APP_SOURCES` if needed, and launches the Android package installer via `FileProvider`.
   * **External Media `Open With` (`handleIncomingIntent` / `onNewIntent`):** Reads incoming `content://` or `file://` audio/video URIs and passes them to WebView's `playTempMediaFile(file)` without saving to permanent storage.
   * **JS Bridge (`AndroidVibe`):** Exposes `@JavascriptInterface fun updatePlayback(...)` sending `ACTION_UPDATE` to `MediaPlaybackService`, and wakes sleeping WebView timers (`webView.onResume()`, `webView.resumeTimers()`) whenever notification/call media actions arrive.
   * Overrides `onBackPressed()` to navigate WebView history or `moveTaskToBack(true)`.
3. **`app/src/main/java/com/bala/vibe/MediaPlaybackService.kt`:**
   * Foreground service with notification channel `vibe_media_channel` (`NOTIF_ID = 101`).
   * **Background Stability (`PARTIAL_WAKE_LOCK`):** Holds `VIBE::PlaybackWakeLock` while `isPlaying == true` (with a 6-hour safety timeout) and releases it on pause/destroy so playback does not stop during gaming or screen-off.
   * **Call Auto-Pause & Auto-Resume:** Uses `TelephonyCallback` (Android 12+) / `PhoneStateListener` (older Android) to detect `CALL_STATE_RINGING` / `CALL_STATE_OFFHOOK` (pauses playback and sets `pausedByCall = true`) and `CALL_STATE_IDLE` (automatically resumes playback when the call ends, without stealing WebView audio focus).
   * Manages `MediaSessionCompat("VibeMediaSession")` and `MediaStyle` notification with Previous (`ACTION_PREV`), Play/Pause (`ACTION_PLAY_PAUSE`), and Next (`ACTION_NEXT`).

---

## 4. Maintenance Rules & Future Compatibility
* **Changing Logos:** Both repos use the exact filename `logo.png` (`VIBE/logo.png` for inside UI, `VIBE-APK/logo.png` for external app icon). On mobile, delete the old file first, rename the chosen image to `logo.png` locally, and upload.
* **Future Android Versions (Android 15/16/17+):** Currently targets SDK 34. If future Android versions enforce stricter Edge-to-Edge insets or Play Store targetSdk requirements, update `compileSdk`/`targetSdk` in `app/build.gradle` and add `ViewCompat.setOnApplyWindowInsetsListener` in `MainActivity.kt`.
* **Audio Focus Rule:** Do NOT call `AudioManager.requestAudioFocus(...)` inside `MediaPlaybackService.kt`, because Chromium WebView treats external audio focus requests as a competing app and pauses `<audio>` after 1ms. Keep call detection on `TelephonyCallback` / `PhoneStateListener`.
* **Never Force `webView.onResume()` inside Activity `onPause()`** and **never use `PARTIAL_WAKE_LOCK` without `WAKE_LOCK` permission**, as both cause immediate startup crashes.

---

## 5. Current Update Request
[ఇక్కడ మీకు కావాల్సిన కొత్త మార్పు లేదా ఫీచర్ రాయండి]
