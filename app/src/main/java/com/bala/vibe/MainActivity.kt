package com.bala.vibe

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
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
                    "play" -> "if(typeof activeMedia!=='undefined'){activeMedia.play();setPlayIcons(true);}else{document.getElementById('playBtn')?.click();}"
                    "pause" -> "if(typeof activeMedia!=='undefined'){activeMedia.pause();setPlayIcons(false);}else{document.getElementById('playBtn')?.click();}"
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
                val hookJs = """
                    (function() {
                        if (window._vibeHooked) return;
                        window._vibeHooked = true;
                        function syncMedia() {
                            const m = (typeof activeMedia !== 'undefined' && activeMedia) ? activeMedia : document.querySelector('audio, video');
                            if (!m || !m.src) return;
                            const titleEl = document.getElementById('songTitle');
                            const subEl = document.getElementById('songSub');
                            const title = (titleEl && titleEl.innerText !== 'No Song Selected') ? titleEl.innerText.trim() : 'VIBE Media';
                            const artist = subEl ? subEl.innerText.trim() : 'VIBE Music';
                            const dur = (m.duration && !isNaN(m.duration) && isFinite(m.duration)) ? Math.floor(m.duration * 1000) : 0;
                            const pos = (m.currentTime && !isNaN(m.currentTime)) ? Math.floor(m.currentTime * 1000) : 0;
                            AndroidVibe.updatePlayback(title, artist, !m.paused, pos, dur);
                        }
                        document.addEventListener('play', syncMedia, true);
                        document.addEventListener('pause', syncMedia, true);
                        document.addEventListener('loadedmetadata', syncMedia, true);
                        setInterval(syncMedia, 1000);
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

    // స్క్రీన్ లాక్ అయినప్పుడు కూడా WebView ఆగిపోకుండా
    override fun onPause() {
        super.onPause()
        webView.onResume()
        webView.resumeTimers()
    }

    override fun onStop() {
        super.onStop()
        webView.onResume()
        webView.resumeTimers()
    }

    inner class VibeBridge {
        @JavascriptInterface
        fun updatePlayback(title: String, artist: String, isPlaying: Boolean, position: Long, duration: Long) {
            val intent = Intent(this@MainActivity, MediaPlaybackService::class.java).apply {
                action = MediaPlaybackService.ACTION_UPDATE
                putExtra("title", title)
                putExtra("artist", artist)
                putExtra("isPlaying", isPlaying)
                putExtra("position", position)
                putExtra("duration", duration)
            }
            ContextCompat.startForegroundService(this@MainActivity, intent)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else moveTaskToBack(true)
    }
}
