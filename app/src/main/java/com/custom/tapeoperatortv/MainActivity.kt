package com.custom.tapeoperatortv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private lateinit var mainContainer: LinearLayout
    private lateinit var tabBarScroll: HorizontalScrollView
    private lateinit var tabBarContainer: LinearLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var cursorView: CursorOverlayView

    private val tabs = mutableListOf<TabItem>()
    private var activeTabIndex = -1

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var cursorX = 640f
    private var cursorY = 360f
    private var currentKeyCode = -1
    private var holdTicks = 0
    private var isPointerHand = false

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("tapeop_prefs", Context.MODE_PRIVATE) }

    private val moveRunnable = object : Runnable {
        override fun run() {
            if (currentKeyCode != -1) {
                holdTicks++
                val speed = (5f + holdTicks * 0.6f).coerceAtMost(13f)
                when (currentKeyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        moveCursor(0f, -speed)
                        if (customView == null && cursorY <= 55f) activeWebView()?.scrollBy(0, -90)
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveCursor(0f, speed)
                        val h = activeTargetView()?.height ?: 720
                        if (customView == null && cursorY >= h - 55f) activeWebView()?.scrollBy(0, 90)
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> moveCursor(-speed, 0f)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> moveCursor(speed, 0f)
                }
                handler.postDelayed(this, 24L)
            }
        }
    }

    private val hideCursorRunnable = Runnable {
        if (customView != null) {
            cursorView.visibility = View.GONE
        }
    }

    data class TabItem(
        val webView: WebView,
        var title: String
    )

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
            // 1. Перехват открытия новых вкладок для оригинального флажка Tape Operator
            window.open = function(url) {
                if (url && typeof url === 'string' && url.indexOf('http') === 0) {
                    if (window.AndroidBridge) {
                        window.AndroidBridge.openNewTab(url);
                    } else {
                        window.location.href = url;
                    }
                }
                return null;
            };
            
            // 2. Косметический AdBlock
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

         // 3. Общая память GM API через AndroidBridge (единая для Кинопоиска и tapeop.dev)
            window.GM = window.GM || {
                info: { script: { version: '2.4.1' } },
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
                openInTab: function(url) {
                    if (window.AndroidBridge) window.AndroidBridge.openNewTab(url);
                    else window.location.href = url;
                }
            };
            window.GM_setValue = window.GM.setValue;
            window.GM_getValue = window.GM.getValue;
            window.GM_deleteValue = window.GM.deleteValue;
            window.GM_openInTab = window.GM.openInTab;

            // Встроенный синий флажок слева с поиском в Wikidata через AndroidBridge
            function ensureTapeOperatorFlag() {
                if (window.location.hostname.indexOf('kinopoisk') === -1) return;
                var match = window.location.pathname.match(/\/(film|series)\/(\d+)/);
                var existing = document.getElementById('to-native-flag');
                if (!match) {
                    if (existing) existing.remove();
                    return;
                }
                var mediaType = match[1] === 'series' ? 'tv' : 'movie';
                var kpId = match[2];
                if (!existing) {
                    var flag = document.createElement('div');
                    flag.id = 'to-native-flag';
                    flag.title = 'Смотреть в Tape Operator';
                    flag.innerHTML = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="2"><rect x="2" y="5" width="20" height="14" rx="2"/><circle cx="8" cy="12" r="2"/><circle cx="16" cy="12" r="2"/><line x1="8" y1="14" x2="16" y2="14"/></svg>';
                    flag.style.cssText = 'position:fixed;top:115px;left:0;z-index:2147483647;width:46px;height:46px;background:#375a7f;border-radius:0 10px 10px 0;display:flex;align-items:center;justify-content:center;cursor:pointer;box-shadow:2px 4px 12px rgba(0,0,0,0.5);';
                    flag.onclick = function(e) {
                        e.preventDefault();
                        e.stopPropagation();
                        flag.style.background = '#ff5500';
                        var cleanTitle = document.title.replace(/— Кинопоиск.*/i, '').trim();
                        if (window.AndroidBridge && window.AndroidBridge.launchTapeOperator) {
                            window.AndroidBridge.launchTapeOperator(kpId, mediaType, cleanTitle);
                        }
                    };
                    document.body.appendChild(flag);
                }
            }
            setInterval(ensureTapeOperatorFlag, 800);
            ensureTapeOperatorFlag();
             // Автоматическая передача данных фильма на странице tapeop.dev (в обход блокировки внешнего CDN)
            if (window.location.hostname.indexOf('tapeop.dev') !== -1) {
                setTimeout(function() {
                    if (window.AndroidBridge && window.AndroidBridge.gmGet) {
                        var raw = window.AndroidBridge.gmGet('movie-data');
                        if (raw && raw !== 'null') {
                            try {
                                var mData = JSON.parse(raw);
                                window.postMessage({ type: 'TAPE_OPERATOR_INIT', data: mData, payload: mData }, '*');
                                if (typeof window.initPlayer === 'function') {
                                    window.initPlayer(mData);
                                }
                            } catch(e) {}
                        }
                    }
                }, 400);
            }
            
            // 4. Смена курсора (стрелка / указательный палец)
            if (!window.__cursorTrackerAdded) {
                window.__cursorTrackerAdded = true;
                document.addEventListener('mousemove', function(e) {
                    var el = document.elementFromPoint(e.clientX, e.clientY);
                    var clickable = false;
                    while (el && el !== document.body) {
                        var tag = el.tagName;
                        var style = window.getComputedStyle(el);
                        if (tag === 'A' || tag === 'BUTTON' || tag === 'INPUT' || tag === 'SELECT' || tag === 'VIDEO' || el.onclick || style.cursor === 'pointer') {
                            clickable = true;
                            break;
                        }
                        el = el.parentElement;
                    }
                    if (window.AndroidBridge) {
                        window.AndroidBridge.setPointerHand(clickable);
                    }
                }, {passive: true});
            }
        })();
    """.trimIndent()

    inner class JsBridge {
        @JavascriptInterface
        fun openNewTab(url: String) {
            runOnUiThread {
                createAndSelectTab(url)
            }
        }

        @JavascriptInterface
        fun gmSet(key: String, valueJson: String) {
            prefs.edit().putString("gm_$key", valueJson).apply()
        }

        @JavascriptInterface
        fun gmGet(key: String): String? {
            return prefs.getString("gm_$key", null)
        }

        @JavascriptInterface
        fun gmDelete(key: String) {
            prefs.edit().remove("gm_$key").apply()
        }
         @JavascriptInterface
        fun setPointerHand(isHand: Boolean) {
            if (isPointerHand != isHand) {
                isPointerHand = isHand
                runOnUiThread {
                    cursorView.setHandMode(isHand)
                }
            }
        }
         @JavascriptInterface
        fun launchTapeOperator(kpId: String, mediaType: String, title: String) {
            Thread {
                var finalId = kpId
                try {
                    val sparql = "SELECT ?item WHERE { ?item wdt:P2603 \"$kpId\" . } LIMIT 1"
                    val queryUrl = "https://query.wikidata.org/sparql?format=json&query=" +
                            java.net.URLEncoder.encode(sparql, "UTF-8")
                    val conn = java.net.URL(queryUrl).openConnection() as java.net.HttpURLConnection
                    conn.setRequestProperty("User-Agent", "TapeOperatorTV/1.0")
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    val response = conn.inputStream.bufferedReader().readText()
                    val qMatch = Regex("entity/Q(\\d+)").find(response)
                    if (qMatch != null) {
                        finalId = qMatch.groupValues[1]
                    }
                } catch (_: Exception) {}

                val jsonPayload = org.json.JSONObject().apply {
                    put("id", finalId)
                    put("kinopoisk", kpId)
                    put("type", mediaType)
                    put("title", title)
                }.toString()

                prefs.edit().putString("gm_movie-data", jsonPayload).apply()

                runOnUiThread {
                    createAndSelectTab("https://tapeop.dev/?movie=$finalId")
                }
            }.start()
        }
            }    

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        rootLayout = FrameLayout(this)
        mainContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141414"))
        }

        tabBarScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#1E1E1E"))
        }
        tabBarContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(8, 6, 8, 6)
        }
        tabBarScroll.addView(tabBarContainer)

        webContainer = FrameLayout(this)

        mainContainer.addView(
            tabBarScroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        mainContainer.addView(
            webContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        cursorView = CursorOverlayView(this)

        rootLayout.addView(mainContainer, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        rootLayout.addView(cursorView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(rootLayout)

        val lastUrl = prefs.getString("last_url", "https://www.kinopoisk.ru") ?: "https://kinopoisk.ru"
        if (lastUrl != "https://www.kinopoisk.ru" && lastUrl.startsWith("http")) {
            createAndSelectTab("https://www.kinopoisk.ru")
            createAndSelectTab(lastUrl)
        } else {
            createAndSelectTab("https://www.kinopoisk.ru")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createAndSelectTab(url: String) {
        val wv = WebView(this)
        wv.setInitialScale(85)
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
        }

        wv.addJavascriptInterface(JsBridge(), "AndroidBridge")

        wv.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val tempWebView = WebView(this@MainActivity)
                tempWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                        val targetUrl = request?.url?.toString()
                        if (!targetUrl.isNullOrEmpty()) {
                            createAndSelectTab(targetUrl)
                        }
                        tempWebView.destroy()
                        return true
                    }
                }
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                val tab = tabs.find { it.webView == view }
                if (tab != null && !title.isNullOrBlank()) {
                    tab.title = title
                    renderTabBar()
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                mainContainer.visibility = View.GONE
                rootLayout.addView(
                    customView,
                    0,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                resetCursorAutoHide()
            }

            override fun onHideCustomView() {
                if (customView == null) return
                rootLayout.removeView(customView)
                customView = null
                customViewCallback?.onCustomViewHidden()
                mainContainer.visibility = View.VISIBLE
                handler.removeCallbacks(hideCursorRunnable)
                cursorView.visibility = View.VISIBLE
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString()?.lowercase() ?: ""
                if (adDomains.any { reqUrl.contains(it) }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

             override fun onPageFinished(view: WebView?, pageUrl: String?) {
                super.onPageFinished(view, pageUrl)
                view?.evaluateJavascript(injectScript, null)
                if (!pageUrl.isNullOrEmpty() && pageUrl.startsWith("http")) {
                    prefs.edit().putString("last_url", pageUrl).apply()
                    // Загружаем оригинальный скрипт Tape Operator на стороне Android (в обход CSP Кинопоиска)
                   if (pageUrl.contains("kinopoisk.ru") || pageUrl.contains("tapeop.dev")) {
                        Thread {
                            try {
                                val scriptCode = try {
                                    java.net.URL("https://cdn.jsdelivr.net/gh/Kirlovon/Tape-Operator@main/tape-operator.user.js").readText()
                                } catch (_: Exception) {
                                    java.net.URL("https://raw.githubusercontent.com/Kirlovon/Tape-Operator/main/tape-operator.user.js").readText()
                                }
                                runOnUiThread {
                                    view?.evaluateJavascript(scriptCode, null)
                                }
                            } catch (_: Exception) {}
                        }.start()
                    } 
                }
            }
          }    
        val initialTitle = if (url.contains("tapeop.dev")) "Плеер (TapeOp)" else "Кинопоиск"
        tabs.add(TabItem(wv, initialTitle))
        webContainer.addView(wv, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        selectTab(tabs.size - 1)
        wv.loadUrl(url)
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        activeTabIndex = index
        for (i in tabs.indices) {
            tabs[i].webView.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        val currentUrl = tabs[index].webView.url
        if (!currentUrl.isNullOrEmpty() && currentUrl.startsWith("http")) {
            prefs.edit().putString("last_url", currentUrl).apply()
        }
        renderTabBar()
    }

    private fun closeTab(index: Int) {
        if (tabs.size <= 1 || index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        webContainer.removeView(removed.webView)
        removed.webView.destroy()
        val nextIndex = (index - 1).coerceAtLeast(0)
        selectTab(nextIndex)
    }

    private fun renderTabBar() {
        tabBarContainer.removeAllViews()
        for (i in tabs.indices) {
            val isSelected = i == activeTabIndex
            val tabBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(18, 8, 14, 8)
                setBackgroundColor(if (isSelected) Color.parseColor("#FF5500") else Color.parseColor("#2E2E2E"))
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 8, 0)
                layoutParams = lp
            }

            val titleTv = TextView(this).apply {
                text = tabs[i].title
                setTextColor(Color.WHITE)
                textSize = 13f
                maxLines = 1
                maxWidth = 260
                ellipsize = TextUtils.TruncateAt.END
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                setOnClickListener { selectTab(i) }
            }
            tabBox.addView(titleTv)

            if (tabs.size > 1) {
                val closeTv = TextView(this).apply {
                    text = "  ✕"
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setOnClickListener { closeTab(i) }
                }
                tabBox.addView(closeTv)
            }

            tabBarContainer.addView(tabBox)
        }

        val newTabBtn = TextView(this).apply {
            text = " + "
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(16, 6, 16, 6)
            setBackgroundColor(Color.parseColor("#2E2E2E"))
            setOnClickListener { createAndSelectTab("https://www.kinopoisk.ru") }
        }
        tabBarContainer.addView(newTabBtn)
    }

    private fun activeWebView(): WebView? = if (activeTabIndex in tabs.indices) tabs[activeTabIndex].webView else null
    private fun activeTargetView(): View? = customView ?: activeWebView()

    private fun resetCursorAutoHide() {
        cursorView.visibility = View.VISIBLE
        handler.removeCallbacks(hideCursorRunnable)
        if (customView != null) {
            handler.postDelayed(hideCursorRunnable, 3000L)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isDpadDir = code == KeyEvent.KEYCODE_DPAD_UP ||
                code == KeyEvent.KEYCODE_DPAD_DOWN ||
                code == KeyEvent.KEYCODE_DPAD_LEFT ||
                code == KeyEvent.KEYCODE_DPAD_RIGHT

        if (event.action == KeyEvent.ACTION_DOWN) {
            resetCursorAutoHide()
            if (isDpadDir) {
                if (currentKeyCode != code) {
                    currentKeyCode = code
                    holdTicks = 0
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            moveCursor(0f, -14f)
                            if (customView == null && cursorY <= 55f) activeWebView()?.scrollBy(0, -90)
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            moveCursor(0f, 14f)
                            val h = activeTargetView()?.height ?: 720
                            if (customView == null && cursorY >= h - 55f) activeWebView()?.scrollBy(0, 90)
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> moveCursor(-14f, 0f)
                        KeyEvent.KEYCODE_DPAD_RIGHT -> moveCursor(14f, 0f)
                    }
                    handler.removeCallbacks(moveRunnable)
                    handler.postDelayed(moveRunnable, 160L)
                }
                return true
            }

            when (code) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    simulateClick(cursorX, cursorY)
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (customView != null) {
                        activeWebView()?.webChromeClient?.onHideCustomView()
                        return true
                    }
                    val wv = activeWebView()
                    if (wv != null && wv.canGoBack()) {
                        wv.goBack()
                        return true
                    }
                    if (tabs.size > 1) {
                        closeTab(activeTabIndex)
                        return true
                    }
                }
            }
        } else if (event.action == KeyEvent.ACTION_UP && isDpadDir) {
            currentKeyCode = -1
            holdTicks = 0
            handler.removeCallbacks(moveRunnable)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun moveCursor(dx: Float, dy: Float) {
        val maxW = (rootLayout.width - 6).coerceAtLeast(10).toFloat()
        val maxH = (rootLayout.height - 6).coerceAtLeast(10).toFloat()
        cursorX = (cursorX + dx).coerceIn(4f, maxW)
        cursorY = (cursorY + dy).coerceIn(4f, maxH)
        cursorView.updatePosition(cursorX, cursorY)

        val target = activeTargetView() ?: return
        val loc = IntArray(2)
        target.getLocationOnScreen(loc)
        val localX = cursorX - loc[0]
val localY = cursorY - loc[1]

        if (localX >= 0 && localY >= 0) {
            val now = SystemClock.uptimeMillis()
            val hover = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, localX, localY, 0).apply {
                source = InputDevice.SOURCE_MOUSE
            }
            target.dispatchGenericMotionEvent(hover)
            hover.recycle()
        }
    }

    private fun simulateClick(x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val upEvent = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, x, y, 0)
        rootLayout.dispatchTouchEvent(downEvent)
        rootLayout.dispatchTouchEvent(upEvent)
        downEvent.recycle()
        upEvent.recycle()
    }

    inner class CursorOverlayView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            strokeJoin = Paint.Join.ROUND
        }
        private var cx = 640f
        private var cy = 360f
        private var handMode = false

        fun updatePosition(x: Float, y: Float) {
            cx = x
            cy = y
            invalidate()
        }

        fun setHandMode(isHand: Boolean) {
            handMode = isHand
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(1.85f, 1.85f)
            val path = Path()
            if (!handMode) {
                path.moveTo(0f, 0f)
                path.lineTo(0f, 18f)
                path.lineTo(4.5f, 13.8f)
                path.lineTo(8f, 20.5f)
                path.lineTo(10.5f, 19.3f)
                path.lineTo(7f, 12.6f)
                path.lineTo(13f, 12.6f)
                path.close()
            } else {
                path.moveTo(4f, 0f)
                path.lineTo(7f, 0f)
                path.lineTo(7f, 8f)
                path.lineTo(14f, 8f)
                path.lineTo(14f, 15f)
                path.lineTo(11f, 20f)
                path.lineTo(3f, 20f)
                path.lineTo(0f, 13f)
                path.lineTo(2f, 11f)
                path.lineTo(4f, 13f)
                path.close()
            }
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)
            canvas.restore()
        }
    }
}
