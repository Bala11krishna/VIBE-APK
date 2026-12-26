package com.bala.vibe

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Rational
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MainActivity : AppCompatActivity() {

    private data class StreamEntry(val uri: Uri, val mime: String, val fileName: String)

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var isInPipMode = false
    private var isEnteringPip = false
    private var pageReady = false
    private var pendingExternalScript: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var streamServerSocket: ServerSocket? = null
    private var streamPort: Int = 0
    private val uriRegistry = ConcurrentHashMap<String, StreamEntry>()

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback
        filePathCallback = null
        if (cb == null) return@registerForActivityResult

        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            cb.onReceiveValue(null)
            return@registerForActivityResult
        }

        val data = result.data!!
        val uris = mutableListOf<Uri>()
        try {
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i)?.uri?.let { uris.add(it) }
                }
            }
            if (uris.isEmpty()) {
                data.data?.let { uris.add(it) }
            }
        } catch (_: Exception) { }
        cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (_: Exception) { }

        webView = WebView(this).apply {
            setBackgroundColor(0xFF06090E.toInt())
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        setContentView(webView)

        requestRuntimePermissions()
        configureWebView()
        bindMediaServiceActions()
        setupBackNavigation()

        try {
            ContextCompat.startForegroundService(this, Intent(this, MediaPlaybackService::class.java))
        } catch (_: Exception) { }

        prepareExternalStreamScript(intent)
        webView.loadUrl("https://bala11krishna.github.io/VIBE/")
        checkForAppUpdate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        prepareExternalStreamScript(intent)
        dispatchPendingExternalStream()
    }

    private fun bindMediaServiceActions() {
        MediaPlaybackService.onMediaAction = { action ->
            mainHandler.post {
                val js = when (action) {
                    "play" -> "if (window.activeMedia && window.activeMedia.src) { window.activeMedia.play().catch(function(){}); setPlayIcons && setPlayIcons(true); }"
                    "pause" -> "if (window.activeMedia) { window.activeMedia.pause(); setPlayIcons && setPlayIcons(false); }"
                    "toggle" -> "if (typeof togglePlay === 'function') togglePlay();"
                    "next" -> "if (typeof nextSong === 'function') nextSong();"
                    "prev" -> "if (typeof prevSong === 'function') prevSong();"
                    else -> ""
                }
                if (js.isNotEmpty()) {
                    try {
                        webView.resumeTimers()
                        webView.evaluateJavascript(js, null)
                    } catch (_: Exception) { }
                }
            }
        }
    }

    private fun requestRuntimePermissions() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 201)
                }
            }
        } catch (_: Exception) { }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = true
        s.allowContentAccess = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        s.cacheMode = WebSettings.LOAD_DEFAULT

        webView.addJavascriptInterface(VibeBridge(), "AndroidVibe")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val host = uri.host ?: ""
                if (host.contains("github.io") || host == "127.0.0.1" || host == "localhost") {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                pageReady = true
                dispatchPendingExternalStream()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                try {
                    request?.grant(request.resources)
                } catch (_: Exception) { }
            }

            override fun onShowFileChooser(
                wv: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback

                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("*/*"))
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                return try {
                    fileChooserLauncher.launch(Intent.createChooser(intent, "Select File"))
                    true
                } catch (_: Exception) {
                    filePathCallback = null
                    false
                }
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript("window.handleNativeBack ? window.handleNativeBack() : false") { res ->
                    if (res != "true") {
                        if (webView.canGoBack()) {
                            webView.goBack()
                        } else {
                            moveTaskToBack(true)
                        }
                    }
                }
            }
        })
    }

    /* ================= EXTERNAL MEDIA ("OPEN WITH") & LOOPBACK HTTP STREAMER ================= */
    private fun resolveMimeType(rawMime: String?, fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val cleaned = (rawMime ?: "").trim().lowercase()
        if (cleaned.isBlank() || cleaned == "*/*" || cleaned == "application/octet-stream") {
            return when (ext) {
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "wav" -> "audio/wav"
                "ogg" -> "audio/ogg"
                "aac" -> "audio/aac"
                "flac" -> "audio/flac"
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "3gp" -> "video/3gpp"
                else -> "application/octet-stream"
            }
        }
        return rawMime!!.trim()
    }

    private fun prepareExternalStreamScript(srcIntent: Intent?) {
        if (srcIntent == null || srcIntent.action != Intent.ACTION_VIEW) return
        try {
            val uri = srcIntent.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) { }

            val fileName = resolveDisplayName(uri) ?: "external_media"
            val mime = resolveMimeType(srcIntent.type ?: contentResolver.getType(uri), fileName)
            ensureStreamServerStarted()
            if (streamPort <= 0) return

            val tokenId = UUID.randomUUID().toString()
            uriRegistry[tokenId] = StreamEntry(uri, mime, fileName)

            val encodedName = Uri.encode(fileName)
            val encodedMime = Uri.encode(mime)
            val streamUrl = "http://127.0.0.1:$streamPort/media/$tokenId?name=$encodedName&mime=$encodedMime"

            val jsName = JSONObject.quote(fileName)
            val jsMime = JSONObject.quote(mime)
            pendingExternalScript = """
                if (typeof window.playExternalStream === 'function') {
                  window.playExternalStream('$streamUrl', $jsName, $jsMime);
                } else {
                  window.__pendingExternalMedia = ['$streamUrl', $jsName, $jsMime];
                }
            """.trimIndent()
        } catch (_: Exception) { }
    }

    private fun dispatchPendingExternalStream() {
        val js = pendingExternalScript ?: return
        if (!pageReady) return
        try {
            webView.post {
                try {
                    webView.evaluateJavascript(js) {
                        pendingExternalScript = null
                    }
                } catch (_: Exception) { }
            }
        } catch (_: Exception) { }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            if (uri.scheme == "content") {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
            }
            uri.lastPathSegment
        } catch (_: Exception) {
            "external_media"
        }
    }

    private fun ensureStreamServerStarted() {
        if (streamServerSocket != null && !streamServerSocket!!.isClosed && streamPort > 0) return
        try {
            val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
            streamServerSocket = server
            streamPort = server.localPort

            Thread {
                while (!server.isClosed) {
                    try {
                        val client = server.accept()
                        Thread { handleStreamClient(client) }.apply { isDaemon = true; start() }
                    } catch (_: Exception) { }
                }
            }.apply { isDaemon = true; start() }
        } catch (_: Exception) { }
    }

    private fun handleStreamClient(client: Socket) {
        try {
            client.use { sock ->
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val reqLine = reader.readLine() ?: return
                val parts = reqLine.split(" ")
                if (parts.size < 2) return

                val method = parts[0].uppercase()
                val pathSegs = Uri.parse("http://127.0.0.1" + parts[1]).pathSegments
                val tokenId = pathSegs.lastOrNull() ?: return
                val entry = uriRegistry[tokenId] ?: return
                val mimeType = resolveMimeType(entry.mime, entry.fileName)

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(":").trim()
                    }
                }

                val pfd = contentResolver.openFileDescriptor(entry.uri, "r") ?: return
                pfd.use { fd ->
                    val totalSize = fd.statSize
                    var startByte = 0L
                    var endByte = if (totalSize > 0) totalSize - 1 else 0L
                    var partial = false

                    if (rangeHeader != null && rangeHeader.startsWith("bytes=") && totalSize > 0) {
                        val spec = rangeHeader.removePrefix("bytes=").split(",").first().trim()
                        val bounds = spec.split("-")
                        startByte = bounds[0].toLongOrNull() ?: 0L
                        if (bounds.size > 1 && bounds[1].isNotEmpty()) {
                            endByte = bounds[1].toLongOrNull() ?: (totalSize - 1)
                        }
                        endByte = endByte.coerceAtMost(totalSize - 1)
                        if (startByte <= endByte) partial = true
                    }

                    val contentLength = if (totalSize > 0) (endByte - startByte + 1) else -1L
                    val out = BufferedOutputStream(sock.getOutputStream())
                    val sb = StringBuilder()

                    if (partial && totalSize > 0) {
                        sb.append("HTTP/1.1 206 Partial Content\r\n")
                        sb.append("Content-Range: bytes $startByte-$endByte/$totalSize\r\n")
                    } else {
                        sb.append("HTTP/1.1 200 OK\r\n")
                    }
                    sb.append("Content-Type: $mimeType\r\n")
                    sb.append("Accept-Ranges: bytes\r\n")
                    if (contentLength >= 0) sb.append("Content-Length: $contentLength\r\n")
                    sb.append("Connection: close\r\n\r\n")
                    out.write(sb.toString().toByteArray(Charsets.UTF_8))
                    if (method == "HEAD") {
                        out.flush()
                        return
                    }

                    FileInputStream(fd.fileDescriptor).use { fis ->
                        if (startByte > 0 && totalSize > 0) {
                            var skipped = 0L
                            while (skipped < startByte) {
                                val n = fis.skip(startByte - skipped)
                                if (n <= 0) break
                                skipped += n
                            }
                        }
                        val buf = ByteArray(16 * 1024)
                        var rem = if (contentLength >= 0) contentLength else Long.MAX_VALUE
                        while (rem > 0) {
                            val readLen = minOf(buf.size.toLong(), rem).toInt()
                            val read = fis.read(buf, 0, readLen)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            if (contentLength >= 0) rem -= read
                        }
                    }
                    out.flush()
                }
            }
        } catch (_: Exception) { }
    }

    /* ================= SYSTEM PICTURE-IN-PICTURE ================= */
    private fun launchPipIfPossible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPipMode && !isEnteringPip) {
            isEnteringPip = true
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            try {
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
                isEnteringPip = false
            }
            mainHandler.postDelayed({ isEnteringPip = false }, 1600)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPipMode && !isEnteringPip) {
            try {
                webView.evaluateJavascript("Boolean((window.isVideoMode || isVideoMode) && window.videoPlayer && window.videoPlayer.src)") { res ->
                    if (res == "true") {
                        launchPipIfPossible()
                    }
                }
            } catch (_: Exception) { }
        }
    }

    private fun applyVideoStateAfterTransition(inPip: Boolean) {
        val pipFlag = if (inPip) "true" else "false"
        val classCmd = if (inPip) {
            "document.body.classList.add('in-system-pip');"
        } else {
            "document.body.classList.remove('in-system-pip');"
        }
        try {
            webView.onResume()
            webView.resumeTimers()
            webView.evaluateJavascript(
                """
                $classCmd
                if (typeof window.onNativePiPChanged === 'function') {
                  window.onNativePiPChanged($pipFlag);
                }
                if ((window.isVideoMode || isVideoMode) && window.videoPlayer && window.videoPlayer.src) {
                  var vb = document.getElementById('videoBox');
                  if (vb) {
                    vb.style.display = 'block';
                    vb.style.visibility = 'visible';
                  }
                  var dv = document.getElementById('discVisual');
                  if (dv) dv.style.display = 'none';
                  window.videoPlayer.muted = false;
                  window.videoPlayer.volume = 1.0;
                  if (window.videoPlayer.paused) {
                    window.videoPlayer.play().catch(function(){});
                  }
                }
                """.trimIndent(),
                null
            )
        } catch (_: Exception) { }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            isEnteringPip = false
            setSystemStatusBarHidden(false)
        }
        applyVideoStateAfterTransition(isInPictureInPictureMode)
        mainHandler.postDelayed({
            applyVideoStateAfterTransition(isInPipMode)
        }, 250)
    }

    override fun onPause() {
        super.onPause()
        try {
            webView.resumeTimers()
        } catch (_: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        try {
            webView.onResume()
            webView.resumeTimers()
            dispatchPendingExternalStream()
            if (!isInPipMode) {
                mainHandler.postDelayed({
                    if (!isInPipMode) {
                        applyVideoStateAfterTransition(false)
                    }
                }, 150)
            }
        } catch (_: Exception) { }
    }

    override fun onDestroy() {
        MediaPlaybackService.onMediaAction = null
        try { streamServerSocket?.close() } catch (_: Exception) { }
        super.onDestroy()
    }

    /* ================= STATUS BAR VISIBILITY FOR VIDEO HUD ================= */
    private fun setSystemStatusBarHidden(hidden: Boolean) {
        runOnUiThread {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val controller = window.insetsController
                    if (controller != null) {
                        if (hidden) {
                            controller.hide(WindowInsets.Type.statusBars())
                            controller.systemBarsBehavior =
                                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        } else {
                            controller.show(WindowInsets.Type.statusBars())
                        }
                        return@runOnUiThread
                    }
                }
                @Suppress("DEPRECATION")
                if (hidden) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                }
            } catch (_: Exception) { }
        }
    }

    /* ================= IN-APP AUTO-UPDATER ================= */
    private fun checkForAppUpdate() {
        Thread {
            try {
                val apiUrl = URL("https://api.github.com/repos/Bala11krishna/VIBE-APK/releases/latest")
                val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                if (conn.responseCode != 200) return@Thread
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                val remoteNum = tag.substringAfterLast(".").toIntOrNull() ?: return@Thread
                val localVer = packageManager.getPackageInfo(packageName, 0).versionCode
                if (remoteNum <= localVer) return@Thread

                val assets = json.optJSONArray("assets") ?: return@Thread
                var downloadUrl = ""
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        downloadUrl = asset.optString("browser_download_url", "")
                        break
                    }
                }
                if (downloadUrl.isBlank()) return@Thread

                val dir = File(cacheDir, "apk_updates").apply { mkdirs() }
                val apkFile = File(dir, "VIBE-update.apk")
                val dlConn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10000
                    readTimeout = 15000
                }
                BufferedInputStream(dlConn.inputStream).use { inp ->
                    FileOutputStream(apkFile).use { out -> inp.copyTo(out) }
                }
                dlConn.disconnect()

                val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
                runOnUiThread {
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(apkUri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try { startActivity(installIntent) } catch (_: Exception) { }
                }
            } catch (_: Exception) { }
        }.apply { isDaemon = true; start() }
    }

    inner class VibeBridge {
        @JavascriptInterface
        fun enterPiP() {
            runOnUiThread {
                launchPipIfPossible()
            }
        }

        @JavascriptInterface
        fun setVideoHudVisible(visible: Boolean) {
            setSystemStatusBarHidden(visible)
        }

        @JavascriptInterface
        fun updatePlayback(title: String, artist: String, isPlaying: Boolean) {
            runOnUiThread {
                try {
                    webView.resumeTimers()
                    val svcIntent = Intent(this@MainActivity, MediaPlaybackService::class.java).apply {
                        action = MediaPlaybackService.ACTION_UPDATE
                        putExtra("title", title)
                        putExtra("artist", artist)
                        putExtra("isPlaying", isPlaying)
                    }
                    ContextCompat.startForegroundService(this@MainActivity, svcIntent)
                } catch (_: Exception) { }
            }
        }
    }
}
