package com.custom.tapeoperatortv

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var cursorView: View
    private var cursorX = 600f
    private var cursorY = 350f
    private var holdSteps = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val container = FrameLayout(this)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    return false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    injectTapeOperatorScript(view)
                }
            }
        }

        cursorView = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E50914"))
                setStroke(4, Color.WHITE)
            }
            layoutParams = FrameLayout.LayoutParams(34, 34)
            elevation = 20f
            x = cursorX
            y = cursorY
        }

        container.addView(webView)
        container.addView(cursorView)
        setContentView(container)

        webView.loadUrl("https://kinopoisk.ru")
    }

    private fun injectTapeOperatorScript(view: WebView?) {
        val js = """
            (function() {
                if (window._toInjected) return;
                window._toInjected = true;
                setInterval(function() {
                    if (document.getElementById('to-tv-btn')) return;
                    var kpId = null;
                    var imdbId = null;

                    var m1 = location.href.match(/kinopoisk\.ru\/(?:film|series)\/(\d+)/);
                    if (m1) kpId = m1[1];

                    var m2 = location.href.match(/imdb\.com\/title\/(tt\d+)/);
                    if (m2) imdbId = m2[1];

                    if (!kpId && location.hostname.indexOf('hd.kinopoisk.ru') !== -1) {
                        var html = document.documentElement.innerHTML;
                        var m3 = html.match(/"kpId"\s*:\s*(\d+)/) || html.match(/film\/(\d{4,10})/);
                        if (m3) kpId = m3[1];
                    }

                    if (!kpId && !imdbId) return;

                    var param = imdbId ? ('imdb=' + imdbId) : ('movie=' + kpId);
                    var btn = document.createElement('div');
                    btn.id = 'to-tv-btn';
                    btn.innerText = '▶ СМОТРЕТЬ (TAPE-OP)';
                    btn.style.cssText = 'position:fixed;top:24px;left:24px;z-index:9999999;background:#E50914;color:#fff;padding:18px 28px;font-size:22px;font-weight:bold;border-radius:10px;border:2px solid #fff;box-shadow:0 6px 18px rgba(0,0,0,0.8);cursor:pointer;';
                    btn.onclick = function() { location.href = 'https://tapeop.dev/?' + param; };
                    document.body.appendChild(btn);
                }, 1200);
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_UP) {
            holdSteps = 0
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            holdSteps = (holdSteps + 1).coerceAtMost(10)
            val speed = 14f + (holdSteps * 3f)

            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    cursorY = (cursorY - speed).coerceAtLeast(0f)
                    if (cursorY < 50f) webView.scrollBy(0, -100)
                    moveCursor()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val maxY = (webView.height - 34).coerceAtLeast(0).toFloat()
                    cursorY = (cursorY + speed).coerceAtMost(maxY)
                    if (cursorY > maxY - 50f) webView.scrollBy(0, 100)
                    moveCursor()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    cursorX = (cursorX - speed).coerceAtLeast(0f)
                    moveCursor()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val maxX = (webView.width - 34).coerceAtLeast(0).toFloat()
                    cursorX = (cursorX + speed).coerceAtMost(maxX)
                    moveCursor()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    clickAt(cursorX + 17f, cursorY + 17f)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun moveCursor() {
        cursorView.x = cursorX
        cursorView.y = cursorY
    }

    private fun clickAt(x: Float, y: Float) {
        cursorView.animate().scaleX(0.75f).scaleY(0.75f).setDuration(70).withEndAction {
            cursorView.animate().scaleX(1f).scaleY(1f).setDuration(70).start()
        }.start()

        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0)
        webView.dispatchTouchEvent(down)
        webView.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }
}
