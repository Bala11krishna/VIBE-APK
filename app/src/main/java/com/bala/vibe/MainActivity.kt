package com.bala.vibe

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import android.webkit.*
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingIncomingUri: Uri? = null
    private var isPageReady = false
    private var pendingApkFile: File? = null

    private var localServer: ServerSocket? = null
    private var localServerPort: Int = 0
    @Volatile private var activeMediaUri: Uri? = null
    @Volatile private var activeMediaMime: String = "video/mp4"

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = fileUploadCallback ?: return@registerForActivityResult
        fileUploadCallback = null

        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            callback.onReceiveValue(null)
            return@registerForActivityResult
        }

        val data = result.data!!
        val uris = mutableListOf<Uri>()

        val clipData = data.clipData
        if (clipData != null) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i)?.uri?.let { uris.add(it) }
            }
        } else if (data.data != null) {
            uris.add(data.data!!)
        }

        if (uris.isNotEmpty()) {
            callback.onReceiveValue(uris.toTypedArray())
        } else {
            val fallback = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            callback.onReceiveValue(fallback)
        }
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

        startLocalStreamServer()

        webView = WebView(this)
        webView.setBackgroundColor(Color.parseColor("#06090E"))
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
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

                val acceptTypes = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    if (!acceptTypes.isNullOrEmpty()) {
                        putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes)
                    } else {
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*", "image/*", "*/*"))
                    }
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                try {
                    fileChooserLauncher.launch(Intent.createChooser(intent, "Select Files"))
                } catch (_: Exception) {
                    fileUploadCallback = null
                    return false
                }
                return true
            }
        }

        // Modern Android Edge-Swipe Back Handler (navigates back inside pages instead of closing app)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript("(function(){ return (typeof window.handleNativeBack === 'function' && window.handleNativeBack()) ? '1' : '0'; })()") { handled ->
                    if (handled != null && handled.contains("1")) {
                        // Handled inside WebView page/modal navigation
                    } else if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        moveTaskToBack(true)
                    }
                }
            }
        })

        handleIncomingIntent(intent)
        webView.loadUrl("https://bala11krishna.github.io/VIBE/")
        checkForAppUpdate()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.evaluateJavascript("(function(){ var v=document.getElementById('videoPlayer'); return (typeof isVideoMode!=='undefined' && isVideoMode && v && !v.paused); })()") { isPlayingVideo ->
                if (isPlayingVideo == "true") {
                    try {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(16, 9))
                            .build()
                        enterPictureInPictureMode(params)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) {
            webView.onResume()
            webView.resumeTimers()
        }
        webView.evaluateJavascript("if(typeof onNativePiPChanged==='function'){ onNativePiPChanged($isInPictureInPictureMode); }", null)
    }

    private fun startLocalStreamServer() {
        Thread {
            try {
                val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
                localServer = server
                localServerPort = server.localPort
                while (!server.isClosed) {
                    val client = server.accept()
                    Thread { handleStreamClient(client) }.start()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }

    private fun handleStreamClient(socket: Socket) {
        try {
            socket.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                var rangeHeader: String? = null
                var line: String?
                while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) {
                    if (line!!.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line!!.substringAfter(":").trim()
                    }
                }

                val out = s.getOutputStream()
                val uri = activeMediaUri
                if (uri == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val pfd = contentResolver.openFileDescriptor(uri, "r")
                if (pfd == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                pfd.use { descriptor ->
                    val totalSize = descriptor.statSize
                    val fis = ParcelFileDescriptor.AutoCloseInputStream(descriptor)
                    var start = 0L
                    var end = if (totalSize > 0) totalSize - 1 else 0L
                    var isPartial = false

                    if (rangeHeader != null && rangeHeader!!.startsWith("bytes=") && totalSize > 0) {
                        isPartial = true
                        val parts = rangeHeader!!.removePrefix("bytes=").split("-")
                        start = parts[0].toLongOrNull() ?: 0L
                        if (parts.size > 1 && parts[1].isNotEmpty()) {
                            end = (parts[1].toLongOrNull() ?: (totalSize - 1)).coerceAtMost(totalSize - 1)
                        }
                        fis.channel.position(start)
                    }

                    val contentLength = if (totalSize > 0) (end - start + 1).coerceAtLeast(0L) else -1L
                    val sb = StringBuilder()
                    if (isPartial) {
                        sb.append("HTTP/1.1 206 Partial Content\r\n")
                        sb.append("Content-Range: bytes $start-$end/$totalSize\r\n")
                    } else {
                        sb.append("HTTP/1.1 200 OK\r\n")
                    }
                    sb.append("Content-Type: $activeMediaMime\r\n")
                    sb.append("Accept-Ranges: bytes\r\n")
                    sb.append("Access-Control-Allow-Origin: *\r\n")
                    if (contentLength >= 0) {
                        sb.append("Content-Length: $contentLength\r\n")
                    }
                    sb.append("Connection: close\r\n\r\n")
                    out.write(sb.toString().toByteArray())

                    if (!requestLine.startsWith("HEAD", ignoreCase = true)) {
                        val buffer = ByteArray(128 * 1024)
                        var remaining = contentLength
                        while (true) {
                            val toRead = if (remaining >= 0) buffer.size.toLong().coerceAtMost(remaining).toInt() else buffer.size
                            if (toRead <= 0) break
                            val read = fis.read(buffer, 0, toRead)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            if (remaining >= 0) remaining -= read
                        }
                    }
                    out.flush()
                }
            }
        } catch (_: Exception) {
        }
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
            } catch (_: Exception) {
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
            var fileName = "External_Media"
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    fileName = cursor.getString(nameIndex) ?: fileName
                }
            }

            activeMediaUri = uri
            activeMediaMime = mimeType

            val streamUrl = "http://127.0.0.1:$localServerPort/media_${System.currentTimeMillis()}"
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

        @JavascriptInterface
        fun enterPiP() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(16, 9))
                            .build()
                        enterPictureInPictureMode(params)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    override fun onDestroy() {
        try { localServer?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
