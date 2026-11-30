package com.bala.vibe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val results = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        fileUploadCallback?.onReceiveValue(results)
        fileUploadCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
            }
        }

        webView = WebView(this)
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
                val js = when (cmd) {
                    "play" -> "document.querySelector('audio,video')?.play();"
                    "pause" -> "document.querySelector('audio,video')?.pause();"
                    "next" -> "document.getElementById('nextBtn')?.click();"
                    "prev" -> "document.getElementById('prevBtn')?.click();"
                    else -> ""
                }
                if (js.isNotEmpty()) webView.evaluateJavascript(js, null)
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val hookJs = """
                    (function() {
                        if (window._vibeHooked) return;
                        window._vibeHooked = true;
                        function syncMedia() {
                            const m = document.querySelector('audio, video');
                            if (!m) return;
                            const titleEl = document.querySelector('#songTitle, #trackTitle, .song-title, h2, h3');
                            const title = (navigator.mediaSession?.metadata?.title) || (titleEl ? titleEl.innerText.trim() : 'VIBE Media');
                            AndroidVibe.updatePlayback(title, 'VIBE Player', !m.paused);
                        }
                        document.addEventListener('play', syncMedia, true);
                        document.addEventListener('pause', syncMedia, true);
                        setInterval(syncMedia, 2000);
                    })();
                """.trimIndent()
                view?.evaluateJavascript(hookJs, null)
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

        webView.loadUrl("https://bala11krishna.github.io/VIBE/")
    }

    inner class VibeBridge {
        @JavascriptInterface
        fun updatePlayback(title: String, artist: String, isPlaying: Boolean) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java).apply {
                action = MediaPlaybackService.ACTION_UPDATE
                putExtra("title", title)
                putExtra("artist", artist)
                putExtra("isPlaying", isPlaying)
            }
            ContextCompat.startForegroundService(this@MainActivity, intent)
        }
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else moveTaskToBack(true)
    }
}
