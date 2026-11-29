package com.custom.tapeoperatortv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private lateinit var webView: WebView
    private lateinit var cursorView: CursorOverlayView
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var cursorX = 600f
    private var cursorY = 350f
    private val step = 30f

    private val adDomains = listOf(
        "doubleclick.net", "googleadservices.com", "googlesyndication.com",
        "adfox.ru", "an.yandex.ru", "mc.yandex.ru", "yandex.ru/ads",
        "mgid.com", "marketgid.com", "lentainform.com", "directadvert.ru",
        "trafmag.com", "popunder", "clickunder", "admixer.net",
        "adskeeper.com", "propellerads.com", "exoclick.com", "juicyads.com",
        "recreativ.ru", "adriver.ru", "mediasniper.ru", "hybrid.ai",
        "rtb.", "vast.", "preroll", "banner."
    )

    private val injectScript = """
        (function() {
            window.open = function() { return null; };

            if (!document.getElementById('custom-adblock-style')) {
                var style = document.createElement('style');
                style.id = 'custom-adblock-style';
                style.innerHTML = `
                    [class*="ad-"], [class*="ads-"], [class*="banner"],
                    [id*="ad-"], [id*="ads-"], [id*="banner"],
                    ins.adsbygoogle, iframe[src*="ads"], iframe[src*="banner"],
                    div[data-ad], div[class*="teaser"], div[class*="popup-ad"] {
                        display: none !important;
                        visibility: hidden !important;
                        opacity: 0 !important;
                        pointer-events: none !important;
                    }
                `;
                document.head.appendChild(style);
            }

            if (!window.__tapeOperatorLoaded) {
                window.__tapeOperatorLoaded = true;
                var s = document.createElement('script');
                s.src = 'https://cdn.jsdelivr.net/gh/Kirlovon/Tape-Operator@main/tape-operator.user.js';
                document.head.appendChild(s);
            }

            function ensureWatchButton() {
                var match = window.location.pathname.match(/\/(film|series)\/(\d+)/);
                var existing = document.getElementById('custom-tapeop-btn');
                if (!match) {
                    if (existing) existing.remove();
                    return;
                }
                var kpId = match[2];
                if (!existing) {
                    var btn = document.createElement('button');
                    btn.id = 'custom-tapeop-btn';
                    btn.innerText = '▶ СМОТРЕТЬ (ALLOHA)';
                    btn.style.cssText = 'position:fixed;bottom:32px;right:32px;z-index:999999;background:#ff5500;color:#fff;border:3px solid #fff;border-radius:14px;padding:16px 26px;font-size:20px;font-weight:bold;cursor:pointer;box-shadow:0 6px 20px rgba(0,0,0,0.6);';
                    btn.onclick = function() {
                        window.location.href = 'https://tapeop.dev/movie' + kpId;
                    };
                    document.body.appendChild(btn);
                }
            }
            setInterval(ensureWatchButton, 1000);
            ensureWatchButton();
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        rootLayout = FrameLayout(this)
        webView = WebView(this)
        cursorView = CursorOverlayView(this)

        webView.setInitialScale(80)
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
        }

        // Поддержка полноэкранного видео (Full Screen)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                webView.visibility = View.GONE
                rootLayout.addView(
                    customView,
                    0,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }

            override fun onHideCustomView() {
                if (customView == null) return
                rootLayout.removeView(customView)
                customView = null
                customViewCallback?.onCustomViewHidden()
                webView.visibility = View.VISIBLE
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString()?.lowercase() ?: ""
                if (adDomains.any { url.contains(it) }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(injectScript, null)
            }
        }

        rootLayout.addView(webView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        rootLayout.addView(cursorView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(rootLayout)

        webView.loadUrl("https://kinopoisk.ru")
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    moveCursor(0f, -step)
                    if (customView == null && cursorY <= 60f) webView.scrollBy(0, -120)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    moveCursor(0f, step)
                    if (customView == null && cursorY >= webView.height - 60f) webView.scrollBy(0, 120)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    moveCursor(-step, 0f)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    moveCursor(step, 0f)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    simulateClick(cursorX, cursorY)
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (customView != null) {
                        webView.webChromeClient?.onHideCustomView()
                        return true
                    }
                    if (webView.canGoBack()) {
                        webView.goBack()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun activeTargetView(): View = customView ?: webView

    private fun moveCursor(dx: Float, dy: Float) {
        val target = activeTargetView()
        val maxW = (target.width - 10).coerceAtLeast(10).toFloat()
        val maxH = (target.height - 10).coerceAtLeast(10).toFloat()
        cursorX = (cursorX + dx).coerceIn(10f, maxW)
        cursorY = (cursorY + dy).coerceIn(10f, maxH)
        cursorView.updatePosition(cursorX, cursorY)

        // Пробуждаем панель управления плеера движением мыши
        val now = SystemClock.uptimeMillis()
        val hover = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, cursorX, cursorY, 0).apply {
            source = InputDevice.SOURCE_MOUSE
        }
        target.dispatchGenericMotionEvent(hover)
        hover.recycle()
    }

    private fun simulateClick(x: Float, y: Float) {
        val target = activeTargetView()
        val downTime = SystemClock.uptimeMillis()

        val hover = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_HOVER_MOVE, x, y, 0).apply {
            source = InputDevice.SOURCE_MOUSE
        }
        target.dispatchGenericMotionEvent(hover)
        hover.recycle()

        val downEvent = MotionEvent.obtain(downTime, downTime + 10, MotionEvent.ACTION_DOWN, x, y, 0)
        val upEvent = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, x, y, 0)
        target.dispatchTouchEvent(downEvent)
        target.dispatchTouchEvent(upEvent)
        downEvent.recycle()
        upEvent.recycle()
    }

    inner class CursorOverlayView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF5500")
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        private var cx = 600f
        private var cy = 350f

        fun updatePosition(x: Float, y: Float) {
            cx = x
            cy = y
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawCircle(cx, cy, 14f, fillPaint)
            canvas.drawCircle(cx, cy, 14f, strokePaint)
        }
    }
}
