# VIBE-APK
Vibe-apk


# VIBE Music Player - Master Technical Blueprint & AI Context

నా VIBE మ్యూజిక్ & వీడియో ప్లేయర్ యాప్‌ను అప్‌డేట్/మెయింటెయిన్ చేయాలి. దీని పూర్తి ఆర్కిటెక్చర్, కోడ్ స్ట్రక్చర్, సెట్టింగ్స్ మరియు ప్రతి ఫైల్ వివరాలు ఇవి:

---

## 1. System Architecture Overview
* **App Type:** Hybrid Android WebView Wrapper + Native Foreground Media Service.
* **Development Workflow:** Built & maintained entirely from an Android smartphone via GitHub Web UI + GitHub Actions (No PC/local Android Studio).
* **Two-Repo Split Design:**
  1. **`VIBE` (Web UI Repo):** Live via GitHub Pages at `https://bala11krishna.github.io/VIBE/`. UI/player changes here update the app live without rebuilding the APK.
  2. **`VIBE-APK` (Android Wrapper Repo):** Builds signed `.apk` artifacts via GitHub Actions.

---

## 2. Repository 1: `VIBE` (Web UI & Player Logic)
* **Live URL:** `https://bala11krishna.github.io/VIBE/`
* **Files:**
  * `index.html`: Single-file HTML/CSS/JS media player featuring dark theme (`#06090E`), rotating disc UI, custom playlist management, smart shuffle, audio/video playback, and GitHub API auto-rename/sync.
  * `logo.png`: Internal app logo (displayed inside the top-left badge and rotating player disc; also supports runtime local gallery override).
* **Critical DOM IDs & JS Functions (Required by Android Bridge):**
  * **DOM Elements:** `#songTitle` (default `"No Song Selected"`), `#songSub` (artist/subtitle), `#playBtn`, `#nextBtn`, `#prevBtn`.
  * **Global JS Variables/Functions:** `activeMedia` (active `<audio>` or `<video>` element), `togglePlay()`, `nextSong()`, `prevSong()`, `setPlayIcons(isPlaying)`.
  * *(Rule: Never rename or remove these IDs/functions in `index.html`, otherwise lock-screen and notification controls will break.)*

---

## 3. Repository 2: `VIBE-APK` (Android Native Wrapper)
* **Package Name / Application ID:** `com.bala.vibe`
* **SDK & Build Versions:** `minSdk 24` (Android 7.0+), `targetSdk 34` (Android 14), `compileSdk 34`, Gradle `8.4`, JDK `17`, Kotlin JVM `17`.
* **Root Files:**
  * `build.gradle`: Project-level Gradle configuration.
  * `settings.gradle`: Module (`:app`) and Google/MavenCentral repository definitions.
  * `gradle.properties`: AndroidX and JVM memory flags.
  * `logo.png`: External launcher app icon & notification icon (copied to `mipmap-*/ic_launcher.png` during build).
  * `LICENSE`: MIT License.
  * `README.md`: This master documentation file.

### A. Build & Auto-Update Pipeline
* **`.github/workflows/build.yml`:**
  * Triggers on `push` to `main` and `workflow_dispatch`.
  * Sets up JDK 17 (`temurin`) and Gradle `8.4` (`gradle/actions/setup-gradle@v4` — note: repository does NOT contain a `./gradlew` wrapper script, always run `gradle assembleRelease`).
  * Copies root `logo.png` into `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`.
  * Generates a deterministic keystore `vibe-release.jks` (`alias: vibe`, `storepass: vibe1234`, `keypass: vibe1234`) via `keytool` so every build has the exact same signature.
  * Passes `GITHUB_RUN_NUMBER` to Gradle and uploads `app/build/outputs/apk/release/*.apk` as artifact `VIBE-APK`.
* **`app/build.gradle`:**
  * Auto-increments `versionCode` using `(System.getenv("GITHUB_RUN_NUMBER")?.toInteger() ?: 1)` and `versionName` as `"1.0.${GITHUB_RUN_NUMBER}"`.
  * Signs `release` buildType with `../vibe-release.jks`.
  * **In-Place Update Guarantee:** Because `applicationId`, signing key (`vibe-release.jks`), and monotonically increasing `versionCode` stay consistent, new APKs install directly as an **Update** over existing installations without uninstalling or losing user data/playlists.
  * Dependencies: `androidx.core:core-ktx:1.12.0`, `androidx.appcompat:appcompat:1.6.1`, `androidx.media:media:1.7.0`.

### B. Android Source Files (`app/src/main/`)
1. **`app/src/main/AndroidManifest.xml`:**
   * **Permissions:** `INTERNET`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`.
   * **Components:**
     * `.MainActivity` (`exported="true"`, `MAIN`/`LAUNCHER` intent-filter; future `Open With` support for `ACTION_VIEW` with `audio/*` and `video/*` goes here).
     * `.MediaPlaybackService` (`foregroundServiceType="mediaPlayback"`, `exported="false"`).
2. **`app/src/main/java/com/bala/vibe/MainActivity.kt`:**
   * Full-screen dark UI (`#06090E` status & navigation bars, action bar hidden).
   * Requests `POST_NOTIFICATIONS` permission on Android 13+ (API 33+).
   * Configures `WebView` (`javaScriptEnabled`, `domStorageEnabled`, `mediaPlaybackRequiresUserGesture = false`, `allowFileAccess`, `allowContentAccess`) and loads `https://bala11krishna.github.io/VIBE/`.
   * Handles `<input type="file">` via `ActivityResultContracts.StartActivityForResult` (`fileChooserLauncher`).
   * **JS Bridge (`AndroidVibe`):** Exposes `@JavascriptInterface fun updatePlayback(title: String, artist: String, isPlaying: Boolean, position: Long, duration: Long)` which sends `ACTION_UPDATE` intent to `MediaPlaybackService` via `ContextCompat.startForegroundService`.
   * Injects polling/event hook (`window._vibeHooked`, 1500ms interval + `play`/`pause` listeners) on `onPageFinished` to sync playback metadata to Android.
   * Listens to `MediaPlaybackService.onMediaAction` (`"play"`, `"pause"`, `"toggle"`, `"next"`, `"prev"`) and executes corresponding JS commands in WebView.
   * Overrides `onBackPressed()` to navigate WebView history or `moveTaskToBack(true)` (keeps audio playing in background instead of killing the activity).
3. **`app/src/main/java/com/bala/vibe/MediaPlaybackService.kt`:**
   * Foreground service with notification channel `vibe_media_channel` (`NOTIF_ID = 101`).
   * Manages `MediaSessionCompat("VibeMediaSession")` for lock-screen metadata, album art (`R.mipmap.ic_launcher`), seekbar duration/position, and hardware/Bluetooth headset media key events (`KEYCODE_MEDIA_PLAY`, `PAUSE`, `PLAY_PAUSE`, `HEADSETHOOK`, `NEXT`, `PREVIOUS`).
   * Displays `MediaStyle` notification with 3 compact actions: Previous (`ACTION_PREV`), Play/Pause (`ACTION_PLAY_PAUSE`), Next (`ACTION_NEXT`).

---

## 4. Maintenance Rules & Future Compatibility
* **Changing Logos:** Both repos use the exact filename `logo.png` (`VIBE/logo.png` for inside UI, `VIBE-APK/logo.png` for external app icon). On mobile, delete the old file first, rename the chosen image to `logo.png` locally, and upload.
* **Future Android Versions (Android 15/16/17+):** Currently targets SDK 34. If future Android versions enforce stricter Edge-to-Edge insets or Play Store targetSdk requirements, update `compileSdk`/`targetSdk` in `app/build.gradle` and add `ViewCompat.setOnApplyWindowInsetsListener` in `MainActivity.kt`.
* **Never Force `webView.onResume()` inside `onPause()`** and **never use `PARTIAL_WAKE_LOCK` without `WAKE_LOCK` permission**, as both cause immediate startup crashes.

---

## 5. Current Update Request
[ఇక్కడ మీకు కావాల్సిన కొత్త మార్పు లేదా ఫీచర్ రాయండి]
