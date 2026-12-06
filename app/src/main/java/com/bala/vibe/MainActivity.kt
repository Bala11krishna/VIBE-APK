package com.bala.vibe

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import android.webkit.*
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingIncomingUri: Uri? = null
    private var isPageReady = false
    private var pendingApkFile: File? = null

    private var activeExternalUri: Uri? = null
    private var activeExternalMime: String = "video/mp4"

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val results = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        fileUploadCallback?.onReceiveValue(results)
        fileUploadCallback = null
    }

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        pendingApkFile?.let { file ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.canRequestPackageInstalls()) {
                launchApkInstaller(file)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.parseColor("#06090E")
        window.navigationBarColor = Color.parseColor("#06090E")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
            }
        }

        webView = WebView(this)
        webView.setBackgroundColor(Color.parseColor("#06090E"))
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
        }

        webView.addJavascriptInterface(VibeBridge(), "AndroidVibe")

        MediaPlaybackService.onMediaAction = { cmd ->
            runOnUiThread {
                webView.onResume()
                webView.resumeTimers()

                val js = when (cmd) {
                    "play" -> """
                        (function(){
                            try {
                                if (typeof activeMedia !== 'undefined' && activeMedia) {
                                    activeMedia.play();
                                    if (typeof setPlayIcons === 'function') setPlayIcons(true);
                                } else {
                                    document.getElementById('playBtn')?.click();
                                }
                            } catch(e) {}
                        })();
                    """.trimIndent()
                    "pause" -> """
                        (function(){
                            try {
                                if (typeof activeMedia !== 'undefined' && activeMedia) {
                                    activeMedia.pause();
                                    if (typeof setPlayIcons === 'function') setPlayIcons(false);
                                } else {
                                    document.getElementById('playBtn')?.click();
                                }
                            } catch(e) {}
                        })();
                    """.trimIndent()
                    "toggle" -> "if(typeof togglePlay==='function'){togglePlay();}else{document.getElementById('playBtn')?.click();}"
                    "next" -> "if(typeof nextSong==='function'){nextSong();}else{document.getElementById('nextBtn')?.click();}"
                    "prev" -> "if(typeof prevSong==='function'){prevSong();}else{document.getElementById('prevBtn')?.click();}"
                    else -> ""
                }
                if (js.isNotEmpty()) webView.evaluateJavascript(js, null)
            }
        }

        webView.webViewClient = object : WebViewClient() {

            // Fast zero-RAM seeking stream using FileChannel for large (700MB - 4GB+) videos
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return super.shouldInterceptRequest(view, request)
                if (reqUrl.startsWith("https://bala11krishna.github.io/VIBE/__vibe_external_media__")) {
                    val uri = activeExternalUri ?: return null
                    return try {
                        val pfd = contentResolver.openFileDescriptor(uri, "r") ?: return null
                        val totalSize = pfd.statSize
                        val fis = ParcelFileDescriptor.AutoCloseInputStream(pfd)

                        val rangeHeader = request.requestHeaders?.entries
                            ?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value

                        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && totalSize > 0) {
                            val parts = rangeHeader.removePrefix("bytes=").split("-")
                            val start = parts[0].toLongOrNull() ?: 0L
                            val end = if (parts.size > 1 && parts[1].isNotEmpty()) {
                                (parts[1].toLongOrNull() ?: (totalSize - 1)).coerceAtMost(totalSize - 1)
                            } else {
                                totalSize - 1
                            }

                            // Instant O(1) seek to exact byte offset (moov atom / seek bar)
                            fis.channel.position(start)

                            val contentLength = (end - start + 1).coerceAtLeast(0L)
                            val boundedStream = BoundedInputStream(fis, contentLength)

                            val headers = HashMap<String, String>()
                            headers["Accept-Ranges"] = "bytes"
                            headers["Content-Range"] = "bytes $start-$end/$totalSize"
                            headers["Content-Length"] = contentLength.toString()

                            WebResourceResponse(
                                activeExternalMime,
                                null,
                                206,
                                "Partial Content",
                                headers,
                                boundedStream
                            )
                        } else {
                            val headers = HashMap<String, String>()
                            headers["Accept-Ranges"] = "bytes"
                            if (totalSize > 0) {
                                headers["Content-Length"] = totalSize.toString()
                            }
                            WebResourceResponse(
                                activeExternalMime,
                                null,
                                200,
                                "OK",
                                headers,
                                fis
                            )
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        null
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isPageReady = true
                val hookJs = """
                    (function() {
                        if (window._vibeHooked) return;
                        window._vibeHooked = true;
                        function syncMedia() {
                            try {
                                const m = (typeof activeMedia !== 'undefined' && activeMedia) ? activeMedia : document.querySelector('audio, video');
                                if (!m || !m.src) return;
                                const titleEl = document.getElementById('songTitle');
                                const subEl = document.getElementById('songSub');
                                const title = (titleEl && titleEl.innerText !== 'No Song Selected') ? titleEl.innerText.trim() : 'VIBE Media';
                                const artist = subEl ? subEl.innerText.trim() : 'VIBE Music';
                                const dur = (m.duration && !isNaN(m.duration) && isFinite(m.duration)) ? Math.floor(m.duration * 1000) : 0;
                                const pos = (m.currentTime && !isNaN(m.currentTime)) ? Math.floor(m.currentTime * 1000) : 0;
                                AndroidVibe.updatePlayback(title, artist, !m.paused, pos, dur);
                            } catch(e) {}
                        }
                        document.addEventListener('play', syncMedia, true);
                        document.addEventListener('pause', syncMedia, true);
                        setInterval(syncMedia, 1500);
                    })();
                """.trimIndent()
                view?.evaluateJavascript(hookJs, null)

                pendingIncomingUri?.let { uri ->
                    pendingIncomingUri = null
                    playExternalMediaUri(uri)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                fileChooserLauncher.launch(intent)
                return true
            }
        }

        handleIncomingIntent(intent)
        webView.loadUrl("https://bala11krishna.github.io/VIBE/")
        checkForAppUpdate()
    }

    private fun checkForAppUpdate() {
        Thread {
            try {
                val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.getPackageInfo(packageName, 0)
                }
                val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pInfo.longVersionCode.toInt()
                } else {
                    @Suppress("DEPRECATION")
                    pInfo.versionCode
                }

                val apiUrl = URL("https://api.github.com/repos/Bala11krishna/VIBE-APK/releases/latest")
                val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github.v3+json")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                if (conn.responseCode != 200) return@Thread

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "")
                val remoteCode = tagName.substringAfterLast(".").toIntOrNull() ?: return@Thread

                if (remoteCode > currentCode) {
                    val assets = json.optJSONArray("assets") ?: return@Thread
                    var apkUrl = ""
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url", "")
                            break
                        }
                    }
                    if (apkUrl.isNotEmpty()) {
                        runOnUiThread {
                            if (!isFinishing) {
                                AlertDialog.Builder(this)
                                    .setTitle("🚀 Update Available ($tagName)")
                                    .setMessage("A newer build of VIBE is ready. Tap Update Now to download and install directly.")
                                    .setPositiveButton("Update Now") { _, _ ->
                                        downloadAndInstallApk(apkUrl, tagName)
                                    }
                                    .setNegativeButton("Later", null)
                                    .show()
                            }
                        }
                    }
                }
            } catch (e: Exception) {
            }
        }.start()
    }

    private fun downloadAndInstallApk(apkUrl: String, tagName: String) {
        Toast.makeText(this, "Downloading VIBE $tagName...", Toast.LENGTH_LONG).show()
        Thread {
            try {
                val outFile = File(cacheDir, "VIBE-update.apk")
                if (outFile.exists()) outFile.delete()

                var currentUrl = apkUrl
                var conn: HttpURLConnection
                var redirects = 0
                while (true) {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15000
                        readTimeout = 30000
                    }
                    val code = conn.responseCode
                    if (code in 301..308 && redirects < 5) {
                        currentUrl = conn.getHeaderField("Location") ?: break
                        redirects++
                    } else break
                }

                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }

                runOnUiThread {
                    pendingApkFile = outFile
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                        Toast.makeText(this, "Allow 'Install unknown apps' for VIBE", Toast.LENGTH_LONG).show()
                        val settingsIntent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        )
                        unknownSourcesLauncher.launch(settingsIntent)
                    } else {
                        launchApkInstaller(outFile)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Update download failed. Try again.", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun launchApkInstaller(apkFile: File) {
        try {
            val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(installIntent)
        } catch (e: Exception) {
            Toast.makeText(this, "Could not launch installer.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data!!
            if (isPageReady) {
                playExternalMediaUri(uri)
            } else {
                pendingIncomingUri = uri
            }
        }
    }

    private fun playExternalMediaUri(uri: Uri) {
        try {
            val mimeType = contentResolver.getType(uri) ?: "video/mp4"
            var fileName = "External Media"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    fileName = cursor.getString(nameIndex) ?: fileName
                }
            }

            activeExternalUri = uri
            activeExternalMime = mimeType

            val streamUrl = "https://bala11krishna.github.io/VIBE/__vibe_external_media__?t=${System.currentTimeMillis()}"
            val safeUrl = JSONObject.quote(streamUrl)
            val safeName = JSONObject.quote(fileName)
            val safeMime = JSONObject.quote(mimeType)

            val js = """
                (function() {
                    try {
                        if (typeof playExternalStream === 'function') {
                            playExternalStream($safeUrl, $safeName, $safeMime);
                        }
                    } catch(e) {}
                })();
            """.trimIndent()
            webView.evaluateJavascript(js, null)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    inner class VibeBridge {
        @JavascriptInterface
        fun updatePlayback(title: String, artist: String, isPlaying: Boolean, position: Long, duration: Long) {
            try {
                val intent = Intent(this@MainActivity, MediaPlaybackService::class.java).apply {
                    action = MediaPlaybackService.ACTION_UPDATE
                    putExtra("title", title)
                    putExtra("artist", artist)
                    putExtra("isPlaying", isPlaying)
                    putExtra("position", position)
                    putExtra("duration", duration)
                }
                ContextCompat.startForegroundService(this@MainActivity, intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Helper InputStream that stops cleanly at exact HTTP Content-Range end byte
    class BoundedInputStream(private val inner: InputStream, private var remaining: Long) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = inner.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val toRead = len.toLong().coerceAtMost(remaining).toInt()
            val count = inner.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }

        override fun close() {
            inner.close()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else moveTaskToBack(true)
    }
}
