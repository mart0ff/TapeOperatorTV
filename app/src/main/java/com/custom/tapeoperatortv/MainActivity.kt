package com.custom.tapeoperatortv

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private lateinit var tabBarContainer: LinearLayout
    private lateinit var tabScrollView: HorizontalScrollView
    private lateinit var webContainer: FrameLayout
    private lateinit var cursorView: ImageView
    private lateinit var prefs: SharedPreferences

    private val tabs = mutableListOf<TabItem>()
    private var activeTabIndex = -1

    private var cursorX = 640f
    private var cursorY = 360f
    private val cursorStep = 28f
    private var isPointerHand = false

    data class TabItem(
        val webView: WebView,
        val tabView: LinearLayout,
        val titleView: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WebView.setWebContentsDebuggingEnabled(true)
        prefs = getSharedPreferences("tape_operator_prefs", Context.MODE_PRIVATE)

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(16, 8, 16, 8)
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val homeBtn = TextView(this).apply {
            text = "🏠 Home"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(20, 10, 20, 10)
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            setOnClickListener {
                activeWebView()?.loadUrl("https://www.kinopoisk.ru/")
            }
        }
        topBar.addView(homeBtn)

        tabScrollView = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(12, 0, 12, 0)
            }
        }

        tabBarContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabScrollView.addView(tabBarContainer)
        topBar.addView(tabScrollView)

        val newTabBtn = TextView(this).apply {
            text = " + "
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(20, 8, 20, 8)
            setBackgroundColor(Color.parseColor("#2C2C2C"))
            setOnClickListener {
                createAndSelectTab("https://www.kinopoisk.ru/")
            }
        }
        topBar.addView(newTabBtn)

        mainColumn.addView(topBar)

        webContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        mainColumn.addView(webContainer)
        rootLayout.addView(mainColumn)

        cursorView = ImageView(this).apply {
            setImageBitmap(createArrowCursorBitmap(false))
            layoutParams = FrameLayout.LayoutParams(42, 42)
            elevation = 100f
        }
        rootLayout.addView(cursorView)

        setContentView(rootLayout)

        rootLayout.post {
            cursorX = (rootLayout.width / 2f).coerceAtLeast(100f)
            cursorY = (rootLayout.height / 2f).coerceAtLeast(100f)
            updateCursorPosition()
        }

        createAndSelectTab("https://www.kinopoisk.ru/")
    }

    private fun createArrowCursorBitmap(isHand: Boolean): Bitmap {
        val size = 48
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val path = Path().apply {
            moveTo(4f, 4f)
            lineTo(4f, 36f)
            lineTo(13f, 27f)
            lineTo(20f, 42f)
            lineTo(25f, 39f)
            lineTo(18f, 24f)
            lineTo(30f, 24f)
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isHand) Color.parseColor("#FF5500") else Color.WHITE
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.BLACK
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
        return bmp
    }

    private fun activeWebView(): WebView? {
        return if (activeTabIndex in tabs.indices) tabs[activeTabIndex].webView else null
    }

    private fun updateCursorPosition() {
        cursorView.x = cursorX
        cursorView.y = cursorY
    }

    private fun fetchOverHttp11(targetUrl: String): String {
        return try {
            val u = URL(targetUrl)
            val host = u.host
            val port = if (u.port != -1) u.port else 443
            val pathWithQuery = buildString {
                append(if (u.path.isNullOrEmpty()) "/" else u.path)
                if (!u.query.isNullOrEmpty()) {
                    append("?")
                    append(u.query)
                }
            }
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val socket = factory.createSocket(host, port) as SSLSocket
            socket.soTimeout = 10000
            try {
                val sslParams = socket.sslParameters
                sslParams.applicationProtocols = arrayOf("http/1.1")
                socket.sslParameters = sslParams
            } catch (_: Throwable) {}
            socket.startHandshake()

            val out = socket.outputStream.bufferedWriter(Charsets.UTF_8)
            out.write("GET $pathWithQuery HTTP/1.1\r\n")
            out.write("Host: $host\r\n")
            out.write("User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36\r\n")
            out.write("Accept: application/json, text/plain, */*\r\n")
            out.write("Origin: https://tapeop.dev\r\n")
            out.write("Referer: https://tapeop.dev/\r\n")
            out.write("Connection: close\r\n\r\n")
            out.flush()

            val rawResponse = socket.inputStream.readBytes().toString(Charsets.UTF_8)
            socket.close()

            val sepIndex = rawResponse.indexOf("\r\n\r\n")
            if (sepIndex == -1) return ""
            val headerBlock = rawResponse.substring(0, sepIndex)
            var body = rawResponse.substring(sepIndex + 4)

            if (headerBlock.lowercase().contains("transfer-encoding: chunked")) {
                val sb = StringBuilder()
                var pos = 0
                while (pos < body.length) {
                    val lineEnd = body.indexOf("\r\n", pos)
                    if (lineEnd == -1) break
                    val hex = body.substring(pos, lineEnd).trim().substringBefore(";")
                    val chunkSize = hex.toIntOrNull(16) ?: break
                    if (chunkSize == 0) break
                    val start = lineEnd + 2
                    if (start + chunkSize <= body.length) {
                        sb.append(body.substring(start, start + chunkSize))
                    }
                    pos = start + chunkSize + 2
                }
                body = sb.toString()
            }
            body.trim()
        } catch (_: Exception) {
            ""
        }
    }

    inner class JsBridge {
        @JavascriptInterface
        fun gmSet(key: String, value: String) {
            prefs.edit().putString("gm_$key", value).apply()
            if (value.contains("kinopoisk") || value.contains("id")) {
                prefs.edit().putString("gm_last_movie_payload", value).apply()
            }
        }

        @JavascriptInterface
        fun gmGet(key: String): String {
            return prefs.getString("gm_$key", "null") ?: "null"
        }

        @JavascriptInterface
        fun gmDelete(key: String) {
            prefs.edit().remove("gm_$key").apply()
        }

        @JavascriptInterface
        fun openNewTab(url: String) {
            runOnUiThread {
                createAndSelectTab(url)
            }
        }

        @JavascriptInterface
        fun setPointerHand(isHand: Boolean) {
            runOnUiThread {
                if (isPointerHand != isHand) {
                    isPointerHand = isHand
                    cursorView.setImageBitmap(createArrowCursorBitmap(isHand))
                }
            }
        }

        @JavascriptInterface
        fun gmFetch(url: String): String {
            val res = fetchOverHttp11(url)
            if (res.isNotEmpty()) return res
            if (url.contains("api.kinobox.tv")) {
                val fallback = url.replace("https://api.kinobox.tv", "https://kinobox.tv")
                return fetchOverHttp11(fallback)
            }
            return try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.inputStream.bufferedReader().readText()
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun reinjectScript() {
            runOnUiThread {
                injectUserScriptFromAssets(activeWebView())
            }
        }
    }

    private fun buildBootstrapScript(): String {
        return """
            (function() {
                if (!Array.prototype.at) {
                    Array.prototype.at = function(n) {
                        n = Math.trunc(n) || 0;
                        if (n < 0) n += this.length;
                        if (n < 0 || n >= this.length) return undefined;
                        return this[n];
                    };
                }
                if (!String.prototype.at) {
                    String.prototype.at = function(n) {
                        n = Math.trunc(n) || 0;
                        if (n < 0) n += this.length;
                        if (n < 0 || n >= this.length) return undefined;
                        return this.charAt(n);
                    };
                }

                if (!window.__toFetchPatched && typeof window.fetch === 'function') {
                    window.__toFetchPatched = true;
                    var origFetch = window.fetch.bind(window);
                    window.fetch = function(input, init) {
                        var u = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                        if (u.indexOf('kinobox.tv') !== -1 && window.AndroidBridge && window.AndroidBridge.gmFetch) {
                            return new Promise(function(resolve, reject) {
                                setTimeout(function() {
                                    var body = window.AndroidBridge.gmFetch(u);
                                    if (body && body.length > 2) {
                                        resolve(new Response(body, {
                                            status: 200,
                                            statusText: 'OK',
                                            headers: { 'Content-Type': 'application/json; charset=utf-8' }
                                        }));
                                    } else {
                                        reject(new TypeError('Failed to fetch from kinobox'));
                                    }
                                }, 10);
                            });
                        }
                        return origFetch(input, init);
                    };
                }

                if (!window.__toEnvInstalled) {
                    window.__toEnvInstalled = true;
                    window.GM = window.GM || {
                        info: { script: { version: '3.3.3' } },
                        setValue: function(k, v) {
                            if (window.AndroidBridge) window.AndroidBridge.gmSet(k, JSON.stringify(v));
                            return Promise.resolve();
                        },
                        getValue: function(k, d) {
                            if (window.AndroidBridge) {
                                var raw = window.AndroidBridge.gmGet(k);
                                if (raw && raw !== 'null') {
                                    try { return Promise.resolve(JSON.parse(raw)); } catch(e) {}
                                }
                            }
                            return Promise.resolve(d);
                        },
                        deleteValue: function(k) {
                            if (window.AndroidBridge) window.AndroidBridge.gmDelete(k);
                            return Promise.resolve();
                        },
                        openInTab: function(u) {
                            if (window.AndroidBridge) window.AndroidBridge.openNewTab(u);
                            else window.location.href = u;
                        },
                        xmlHttpRequest: function(opts) {
                            setTimeout(function() {
                                var resText = window.AndroidBridge ? window.AndroidBridge.gmFetch(opts.url) : '';
                                if (opts.onload) {
                                    opts.onload({ status: resText ? 200 : 500, responseText: resText });
                                }
                            }, 10);
                        }
                    };
                    window.GM_info = window.GM.info;
                    window.unsafeWindow = window;
                    window.GM_setValue = window.GM.setValue;
                    window.GM_getValue = window.GM.getValue;
                    window.GM_deleteValue = window.GM.deleteValue;
                    window.GM_openInTab = window.GM.openInTab;
                    window.GM_xmlhttpRequest = window.GM.xmlHttpRequest;
                    window.GM_getResourceURL = function() {
                        return 'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="2"><rect x="2" y="5" width="20" height="14" rx="2"/><circle cx="8" cy="12" r="2"/><circle cx="16" cy="12" r="2"/><line x1="8" y1="14" x2="16" y2="14"/></svg>';
                    };

                    document.addEventListener('mousemove', function(e) {
                        var el = document.elementFromPoint(e.clientX, e.clientY);
                        var clickable = el && (el.tagName === 'A' || el.tagName === 'BUTTON' || el.onclick || window.getComputedStyle(el).cursor === 'pointer');
                        if (window.AndroidBridge) window.AndroidBridge.setPointerHand(!!clickable);
                    }, {passive: true});

                    var lastHref = location.href;
                    setInterval(function() {
                        if (location.href !== lastHref) {
                            lastHref = location.href;
                            if (window.AndroidBridge && window.AndroidBridge.reinjectScript) {
                                window.AndroidBridge.reinjectScript();
                            }
                        }
                    }, 1000);
                }
            })();
        """.trimIndent()
    }

    private fun injectUserScriptFromAssets(webView: WebView?) {
        if (webView == null) return
        try {
            val bytes = assets.open("tape-operator.user.js").readBytes()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            webView.evaluateJavascript(
                """
                (function() {
                    if (window.__toLastInjectedHref === location.href) return;
                    window.__toLastInjectedHref = location.href;
                    try {
                        eval(new TextDecoder().decode(Uint8Array.from(atob('$b64'), c => c.charCodeAt(0))));
                    } catch(e) {
                        console.error('TO_ERR:', e);
                    }
                })();
                """.trimIndent(),
                null
            )
        } catch (_: Exception) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createAndSelectTab(initialUrl: String) {
        val wv = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(JsBridge(), "AndroidBridge")
            webChromeClient = WebChromeClient()
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, buildBootstrapScript(), setOf("*"))
        }

        val tabTitleView = TextView(this).apply {
            text = "Загрузка..."
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            setPadding(16, 8, 12, 8)
        }

        val closeBtn = TextView(this).apply {
            text = " ✕ "
            setTextColor(Color.LTGRAY)
            textSize = 13f
            setPadding(8, 8, 14, 8)
        }

        val tabItemLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#333333"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(6, 0, 6, 0)
            }
            addView(tabTitleView)
            addView(closeBtn)
        }

        val newTab = TabItem(wv, tabItemLayout, tabTitleView)
        tabs.add(newTab)
        val tabIndex = tabs.size - 1

        tabItemLayout.setOnClickListener {
            selectTab(tabs.indexOf(newTab))
        }

        closeBtn.setOnClickListener {
            closeTab(tabs.indexOf(newTab))
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val rawUrl = request?.url?.toString() ?: ""
                val lowerUrl = rawUrl.lowercase()

                val adDomains = listOf("doubleclick.net", "googlesyndication.com", "yandex.ru/ads", "an.yandex.ru", "adfox.ru")
                if (adDomains.any { lowerUrl.contains(it) }) {
                    return WebResourceResponse("text/plain", "UTF-8", null)
                }

                // Перехват OPTIONS и GET к kinobox.tv на уровне сети (обход ERR_HTTP2_PROTOCOL_ERROR)
                if (lowerUrl.contains("kinobox.tv")) {
                    val corsHeaders = mapOf(
                        "Access-Control-Allow-Origin" to "*",
                        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
                        "Access-Control-Allow-Headers" to "*"
                    )
                    if (request?.method.equals("OPTIONS", ignoreCase = true)) {
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            200,
                            "OK",
                            corsHeaders,
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    val jsonBody = fetchOverHttp11(rawUrl)
                    if (jsonBody.isNotEmpty()) {
                        return WebResourceResponse(
                            "application/json",
                            "UTF-8",
                            200,
                            "OK",
                            corsHeaders,
                            ByteArrayInputStream(jsonBody.toByteArray(Charsets.UTF_8))
                        )
                    }
                }

                // Снятие CSP-заголовков на Kinopoisk для запуска скрипта
                if (request?.isForMainFrame == true && lowerUrl.contains("kinopoisk.ru")) {
                    try {
                        val conn = URL(rawUrl).openConnection() as HttpURLConnection
                        conn.instanceFollowRedirects = true
                        val cookies = CookieManager.getInstance().getCookie(rawUrl)
                        if (!cookies.isNullOrEmpty()) {
                            conn.setRequestProperty("Cookie", cookies)
                        }
                        request.requestHeaders?.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                        conn.connect()
                        val headers = mutableMapOf<String, String>()
                        conn.headerFields?.forEach { (k, v) ->
                            if (k != null && !k.equals("Content-Security-Policy", true) && !k.equals("Content-Security-Policy-Report-Only", true)) {
                                headers[k] = v.joinToString(", ")
                            }
                        }
                        val status = if (conn.responseCode in 200..299) conn.responseCode else 200
                        return WebResourceResponse("text/html", "UTF-8", status, "OK", headers, conn.inputStream)
                    } catch (_: Exception) {}
                }

                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                view?.evaluateJavascript(buildBootstrapScript(), null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val pageUrl = url ?: ""
                tabTitleView.text = (view?.title ?: pageUrl).take(22)

                view?.evaluateJavascript(buildBootstrapScript(), null)

                if (pageUrl.contains("kinopoisk.ru") || pageUrl.contains("tapeop.dev") || pageUrl.contains("tapeoperator.surge.sh")) {
                    injectUserScriptFromAssets(view)
                }
            }
        }

        tabBarContainer.addView(tabItemLayout)
        webContainer.addView(wv)
        selectTab(tabIndex)
        wv.loadUrl(initialUrl)
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        tabs.forEachIndexed { i, tab ->
            if (i == index) {
                tab.webView.visibility = View.VISIBLE
                tab.tabView.setBackgroundColor(Color.parseColor("#FF5500"))
            } else {
                tab.webView.visibility = View.GONE
                tab.tabView.setBackgroundColor(Color.parseColor("#333333"))
            }
        }
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val tab = tabs[index]
        webContainer.removeView(tab.webView)
        tabBarContainer.removeView(tab.tabView)
        tab.webView.destroy()
        tabs.removeAt(index)

        if (tabs.isEmpty()) {
            createAndSelectTab("https://www.kinopoisk.ru/")
        } else {
            selectTab((index - 1).coerceAtLeast(0))
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val wv = activeWebView()
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (cursorY <= 60f) {
                        wv?.scrollBy(0, -140)
                    } else {
                        cursorY = (cursorY - cursorStep).coerceAtLeast(0f)
                        updateCursorPosition()
                        dispatchHoverEvent(wv)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (cursorY >= rootLayout.height - 80f) {
                        wv?.scrollBy(0, 140)
                    } else {
                        cursorY = (cursorY + cursorStep).coerceAtMost((rootLayout.height - 44).toFloat())
                        updateCursorPosition()
                        dispatchHoverEvent(wv)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    cursorX = (cursorX - cursorStep).coerceAtLeast(0f)
                    updateCursorPosition()
                    dispatchHoverEvent(wv)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    cursorX = (cursorX + cursorStep).coerceAtMost((rootLayout.width - 44).toFloat())
                    updateCursorPosition()
                    dispatchHoverEvent(wv)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    simulateClickAtCursor()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (wv != null && wv.canGoBack()) {
                        wv.goBack()
                    } else if (tabs.size > 1) {
                        closeTab(activeTabIndex)
                    } else {
                        finish()
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dispatchHoverEvent(wv: WebView?) {
        if (wv == null) return
        val loc = IntArray(2)
        wv.getLocationOnScreen(loc)
        val relX = cursorX - loc[0]
        val relY = cursorY - loc[1]
        if (relY >= 0) {
            val now = SystemClock.uptimeMillis()
            val move = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, relX, relY, 0)
            wv.dispatchGenericMotionEvent(move)
            move.recycle()
        }
    }

    private fun simulateClickAtCursor() {
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, cursorX + 10f, cursorY + 10f, 0)
        val up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, cursorX + 10f, cursorY + 10f, 0)
        rootLayout.dispatchTouchEvent(down)
        rootLayout.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }
}
