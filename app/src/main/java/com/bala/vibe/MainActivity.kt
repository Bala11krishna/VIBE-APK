package com.bala.vibe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.view.WindowManager
import android.webkit.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingIncomingUri: Uri? = null
    private var isPageReady = false

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val results = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        fileUploadCallback?.onReceiveValue(results)
        fileUploadCallback = null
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
                // Wake up WebView JS timers in background so Notification & Call-End Play works instantly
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
        Thread {
            try {
                val mimeType = contentResolver.getType(uri) ?: "audio/mpeg"
                var fileName = "External Media"
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1 && cursor.moveToFirst()) {
                        fileName = cursor.getString(nameIndex) ?: fileName
                    }
                }
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@Thread
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val safeName = JSONObject.quote(fileName)
                val safeMime = JSONObject.quote(mimeType)

                runOnUiThread {
                    val js = """
                        (function() {
                            try {
                                var byteChars = atob("$b64");
                                var byteNumbers = new Array(byteChars.length);
                                for (var i = 0; i < byteChars.length; i++) {
                                    byteNumbers[i] = byteChars.charCodeAt(i);
                                }
                                var byteArray = new Uint8Array(byteNumbers);
                                var file = new File([byteArray], $safeName, { type: $safeMime });
                                if (typeof playTempMediaFile === 'function') {
                                    playTempMediaFile(file);
                                }
                            } catch(e) {}
                        })();
                    """.trimIndent()
                    webView.evaluateJavascript(js, null)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else moveTaskToBack(true)
    }
}
