package com.jiro.visualbrowser

import android.content.Context
import android.util.Log
import android.os.Environment
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.data.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import java.util.UUID
import android.graphics.Bitmap
import android.graphics.Canvas
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import androidx.compose.runtime.mutableLongStateOf

data class ImageLongClickInfo(
    val imageUrl: String,
    val linkUrl: String?
)

class BrowserStateManager(
    private val context: Context,
    val dbHelper: BrowserDbHelper
) {
    val settingsManager = SettingsManager(context)
    var tabs = mutableStateListOf<BrowserTab>()
    private var _activeTabId by mutableStateOf<String?>(null)
    var activeTabId: String?
        get() = _activeTabId
        set(value) {
            if (isCrawlerRunning && showCrawlerTabRealtime) {
                val crawlerTab = tabs.find { it.isCrawlerTab }
                if (crawlerTab != null) {
                    _activeTabId = crawlerTab.id
                    return
                }
            }
            _activeTabId = value
        }
    var isPrivateMode by mutableStateOf(false)
    var isFullscreen by mutableStateOf(false)

    // Download tracking state
    var activeDownloads by mutableIntStateOf(0)
    var lastDownloadFileName by mutableStateOf<String?>(null)

    // Crawler State
    var isCrawlerRunning by mutableStateOf(false)
    var crawlerVisitedCount by mutableIntStateOf(0)
    var crawlerDownloadedCount by mutableIntStateOf(0)
    var crawlerCurrentUrl by mutableStateOf("")
    var crawlerCurrentImageUrl by mutableStateOf("")
    var crawlerTaskId by mutableStateOf<Long?>(null)
    var crawlerIntervalMs by mutableLongStateOf(2000L)
    var isCrawlerCompletedAlertTriggered by mutableStateOf(false)
    var showCrawlerTabRealtime by mutableStateOf(false)
    private var crawlerJob: kotlinx.coroutines.Job? = null


    var longPressedImageInfo by mutableStateOf<ImageLongClickInfo?>(null)

    private var _openInNewTabEnabled by mutableStateOf(settingsManager.openInNewTab)
    var openInNewTabEnabled: Boolean
        get() = _openInNewTabEnabled
        set(value) {
            _openInNewTabEnabled = value
            settingsManager.openInNewTab = value
        }

    private var _sameDomainOnlyEnabled by mutableStateOf(settingsManager.sameDomainOnly)
    var sameDomainOnlyEnabled: Boolean
        get() = _sameDomainOnlyEnabled
        set(value) {
            _sameDomainOnlyEnabled = value
            settingsManager.sameDomainOnly = value
            if (value) {
                sameDomainTargetHost = activeTab?.url?.let { getDomain(it) }
                startSameDomainChecker()
            } else {
                sameDomainTargetHost = null
                stopSameDomainChecker()
            }
        }

    var sameDomainTargetHost by mutableStateOf<String?>(null)
    private var sameDomainCheckerJob: kotlinx.coroutines.Job? = null

    private fun startSameDomainChecker() {
        sameDomainCheckerJob?.cancel()
        sameDomainCheckerJob = CoroutineScope(Dispatchers.Main).launch {
            while (sameDomainOnlyEnabled) {
                kotlinx.coroutines.delay(2000)
                val targetHost = sameDomainTargetHost
                if (targetHost != null) {
                    val tabsToClose = tabs.filter { tab ->
                        val tabDomain = getDomain(tab.url)
                        tabDomain != null && tabDomain != targetHost
                    }
                    tabsToClose.forEach { tab ->
                        closeTab(tab)
                    }
                }
            }
        }
    }

    private fun stopSameDomainChecker() {
        sameDomainCheckerJob?.cancel()
        sameDomainCheckerJob = null
    }

    private var _isMinimumMode by mutableStateOf(settingsManager.isMinimumMode)
    var isMinimumMode: Boolean
        get() = _isMinimumMode
        set(value) {
            _isMinimumMode = value
            settingsManager.isMinimumMode = value
        }

    // Callbacks for Chrome/Opera browser features
    var fileChooserCallback: ((android.webkit.ValueCallback<Array<android.net.Uri>>?, android.webkit.WebChromeClient.FileChooserParams?) -> Boolean)? = null
    var geolocationPermissionCallback: ((String?, android.webkit.GeolocationPermissions.Callback?) -> Unit)? = null
    var webRtcPermissionCallback: ((android.webkit.PermissionRequest?) -> Unit)? = null

    val activeTab: BrowserTab?
        get() = tabs.find { it.id == activeTabId }

    companion object {
        const val MOBILE_USER_AGENT = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/605.1.15"
        const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15"
    }

    init {
        dbHelper.resetRunningTasksToPaused()
        openTab("https://www.youtube.com")
        if (sameDomainOnlyEnabled) {
            CoroutineScope(Dispatchers.Main).launch {
                while (activeTab == null || activeTab?.url.isNullOrEmpty()) {
                    kotlinx.coroutines.delay(500)
                }
                sameDomainTargetHost = activeTab?.url?.let { getDomain(it) }
                startSameDomainChecker()
            }
        }
    }

    fun openTab(
        url: String = "https://www.google.com",
        parentIsDesktop: Boolean = false,
        selectTab: Boolean = true,
        openedFromLink: Boolean = false,
        originDomain: String? = null
    ) {
        val webView = createWebView(url, parentIsDesktop)
        val tab = BrowserTab(webView = webView, initialUrl = url)
        tab.isDesktopMode = parentIsDesktop
        tab.openedFromLink = openedFromLink
        tab.originDomain = originDomain
        tabs.add(tab)
        if (selectTab) {
            activeTabId = tab.id
        }
    }

    fun closeTab(tab: BrowserTab) {
        if (tab.isCrawlerTab) {
            return
        }
        val index = tabs.indexOf(tab)
        tabs.remove(tab)
        tab.destroy()
        if (activeTabId == tab.id) {
            activeTabId = if (tabs.isNotEmpty()) {
                val rule = settingsManager.tabCloseActiveRule
                val nextIndex = when (rule) {
                    "LEFT" -> maxOf(0, index - 1)
                    "RIGHT" -> minOf(tabs.size - 1, index)
                    "FAR_RIGHT" -> tabs.size - 1
                    "FAR_LEFT" -> 0
                    else -> maxOf(0, index - 1)
                }
                tabs[nextIndex].id
            } else {
                null
            }
        }
        if (tabs.isEmpty()) {
            openTab("https://www.google.com")
        }
    }

    fun toggleDesktopMode(tab: BrowserTab) {
        tab.isDesktopMode = !tab.isDesktopMode
        tab.webView.tag = tab.isDesktopMode
        configureUserAgent(tab)
        tab.webView.reload()
    }

    fun getDomain(url: String): String? {
        return try {
            val uri = java.net.URI(url)
            val host = uri.host?.lowercase() ?: ""
            if (host.startsWith("www.")) host.substring(4) else host
        } catch (e: Exception) {
            null
        }
    }

    private fun configureUserAgent(tab: BrowserTab) {
        tab.webView.settings.apply {
            userAgentString = if (tab.isDesktopMode) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
        }
    }

    private fun createWebView(url: String, isDesktop: Boolean = false): WebView {
        return WebView(context).apply {
            tag = isDesktop
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )

            // Configure Cookie Manager (always accept for the session, cleared on exit/destroy if private)
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                setGeolocationEnabled(true)
                mediaPlaybackRequiresUserGesture = false
                cacheMode = if (isPrivateMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(true)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                
                allowFileAccess = true
                allowContentAccess = true
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = true

                // Configure Desktop / Mobile settings
                userAgentString = if (isDesktop) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
            }

            addJavascriptInterface(BlobDownloaderInterface(), "AndroidBlobDownloader")

            setOnLongClickListener {
                val result = hitTestResult
                if (result.type == WebView.HitTestResult.IMAGE_TYPE || result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                    val handler = this.handler
                    if (handler != null) {
                        val msg = handler.obtainMessage()
                        val hrefHandler = android.os.Handler(android.os.Looper.getMainLooper()) { message ->
                            val data = message.data
                            val srcUrl = data.getString("src")
                            val linkUrl = data.getString("url")
                            
                            val finalImageUrl = srcUrl ?: (if (result.type == WebView.HitTestResult.IMAGE_TYPE) result.extra else null)
                            val finalLinkUrl = linkUrl ?: (if (result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) result.extra else null)
                            
                            if (!finalImageUrl.isNullOrEmpty() || !finalLinkUrl.isNullOrEmpty()) {
                                longPressedImageInfo = ImageLongClickInfo(
                                    imageUrl = finalImageUrl ?: "",
                                    linkUrl = finalLinkUrl
                                )
                            }
                            true
                        }
                        msg.target = hrefHandler
                        requestFocusNodeHref(msg)
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }

            webViewClient = object : WebViewClient() {
                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    findTabForWebView(this@apply)?.let { tab ->
                        tab.canGoBack = canGoBack()
                        tab.canGoForward = canGoForward()
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    url?.let {
                        if (it.contains("accounts.google.com")) {
                            view?.settings?.userAgentString = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        } else {
                            val isDesktop = findTabForWebView(this@apply)?.isDesktopMode == true
                            view?.settings?.userAgentString = if (isDesktop) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                        }
                        findTabForWebView(this@apply)?.let { tab ->
                            tab.url = it
                            tab.isLoading = true

                            // Check "same domain only" requirement
                            if (sameDomainOnlyEnabled && tab.openedFromLink && tab.originDomain != null) {
                                val currentDomain = getDomain(it)
                                if (currentDomain != tab.originDomain) {
                                    view?.post {
                                        closeTab(tab)
                                    }
                                    return
                                }
                            }

                            // Inject early HTML5 polyfill and JS error listener
                            injectHtml5Polyfill(view)

                            // Inject PC mode spoofing as early as possible
                            val currentUA = view?.settings?.userAgentString ?: (if (tab.isDesktopMode) DESKTOP_USER_AGENT else MOBILE_USER_AGENT)
                            if (tab.isDesktopMode) {
                                val spoofJs = """
                                    (function() {
                                        try {
                                            const desktopUA = '$currentUA';
                                            Object.defineProperty(navigator, 'platform', { get: () => 'Win32', configurable: true });
                                            Object.defineProperty(navigator, 'userAgent', { get: () => desktopUA, configurable: true });
                                            Object.defineProperty(navigator, 'appVersion', { get: () => desktopUA.replace('Mozilla/', ''), configurable: true });
                                            
                                            const mockUAData = {
                                                brands: [
                                                    { brand: 'Google Chrome', version: '120' },
                                                    { brand: 'Not_A Brand', version: '8' },
                                                    { brand: 'Chromium', version: '120' }
                                                ],
                                                mobile: false,
                                                platform: 'Windows',
                                                getHighEntropyValues: function(hints) {
                                                    return new Promise((resolve) => {
                                                        resolve({
                                                            brands: mockUAData.brands,
                                                            mobile: mockUAData.mobile,
                                                            platform: mockUAData.platform,
                                                            platformVersion: '10.0.0',
                                                            architecture: 'x86',
                                                            bitness: '64',
                                                            model: '',
                                                            uaFullVersion: '120.0.0.0',
                                                            fullVersionList: mockUAData.brands
                                                        });
                                                    });
                                                }
                                            };
                                            Object.defineProperty(navigator, 'userAgentData', {
                                                get: () => mockUAData,
                                                configurable: true
                                            });
                                            
                                            function applyDesktopViewport() {
                                                let meta = document.querySelector('meta[name="viewport"]');
                                                if (!meta) {
                                                    meta = document.createElement('meta');
                                                    meta.name = 'viewport';
                                                    document.head.appendChild(meta);
                                                }
                                                meta.setAttribute('content', 'width=1280, initial-scale=0.5, minimum-scale=0.1, maximum-scale=5.0');
                                            }
                                            if (document.head) {
                                                applyDesktopViewport();
                                            } else {
                                                document.addEventListener('DOMContentLoaded', applyDesktopViewport);
                                            }
                                        } catch (e) {}
                                    })();
                                """.trimIndent()
                                view?.evaluateJavascript(spoofJs, null)
                            }
                        }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    url?.let {
                        findTabForWebView(this@apply)?.let { tab ->
                            tab.url = it
                            tab.isLoading = false
                            tab.canGoBack = canGoBack()
                            tab.canGoForward = canGoForward()

                            val pageTitle = view?.title ?: "Web Page"
                            tab.title = if (pageTitle.isNotEmpty()) pageTitle else it

                            // Add to history if not in private/incognito mode and not a crawler tab
                            if (!isPrivateMode && !tab.isCrawlerTab) {
                                dbHelper.addHistory(tab.title, it)
                            }

                            // Inject PC mode spoofing again to ensure persistence
                            val currentUA = view?.settings?.userAgentString ?: (if (tab.isDesktopMode) DESKTOP_USER_AGENT else MOBILE_USER_AGENT)
                            if (tab.isDesktopMode) {
                                val spoofJs = """
                                    (function() {
                                        try {
                                            const desktopUA = '$currentUA';
                                            Object.defineProperty(navigator, 'platform', { get: () => 'Win32', configurable: true });
                                            Object.defineProperty(navigator, 'userAgent', { get: () => desktopUA, configurable: true });
                                            Object.defineProperty(navigator, 'appVersion', { get: () => desktopUA.replace('Mozilla/', ''), configurable: true });
                                            
                                            const mockUAData = {
                                                brands: [
                                                    { brand: 'Google Chrome', version: '120' },
                                                    { brand: 'Not_A Brand', version: '8' },
                                                    { brand: 'Chromium', version: '120' }
                                                ],
                                                mobile: false,
                                                platform: 'Windows',
                                                getHighEntropyValues: function(hints) {
                                                    return new Promise((resolve) => {
                                                        resolve({
                                                            brands: mockUAData.brands,
                                                            mobile: mockUAData.mobile,
                                                            platform: mockUAData.platform,
                                                            platformVersion: '10.0.0',
                                                            architecture: 'x86',
                                                            bitness: '64',
                                                            model: '',
                                                            uaFullVersion: '120.0.0.0',
                                                            fullVersionList: mockUAData.brands
                                                        });
                                                    });
                                                }
                                            };
                                            Object.defineProperty(navigator, 'userAgentData', {
                                                get: () => mockUAData,
                                                configurable: true
                                            });
                                            
                                            function applyDesktopViewport() {
                                                let meta = document.querySelector('meta[name="viewport"]');
                                                if (!meta) {
                                                    meta = document.createElement('meta');
                                                    meta.name = 'viewport';
                                                    document.head.appendChild(meta);
                                                }
                                                meta.setAttribute('content', 'width=1280, initial-scale=0.5, minimum-scale=0.1, maximum-scale=5.0');
                                            }
                                            if (document.head) {
                                                applyDesktopViewport();
                                            } else {
                                                document.addEventListener('DOMContentLoaded', applyDesktopViewport);
                                            }
                                        } catch (e) {}
                                    })();
                                """.trimIndent()
                                view?.evaluateJavascript(spoofJs, null)
                            }
                            
                            // Flush cookies to disk after page load for persistence
                            try {
                                CookieManager.getInstance().flush()
                            } catch (e: Exception) {}

                            // Inject HTML5 polyfill and JS error listener
                            injectHtml5Polyfill(view)

                            // YouTube / Video Site auto-control
                            val js = """
                                (function() {
                                    console.log("Auto-play controller script loaded.");
                                    if (window._userInteracted === undefined) {
                                        window._userInteracted = false;
                                        const setInteracted = (e) => {
                                            if (e.isTrusted) {
                                                window._userInteracted = true;
                                                console.log("User interaction detected: " + e.type);
                                            }
                                        };
                                        window.addEventListener('click', setInteracted, { capture: true, passive: true });
                                        window.addEventListener('touchstart', setInteracted, { capture: true, passive: true });
                                        window.addEventListener('keydown', setInteracted, { capture: true, passive: true });
                                    }

                                    const processed = new Set();
                                    function processVideos() {
                                        document.querySelectorAll('video').forEach(video => {
                                            if (processed.has(video)) return;
                                            processed.add(video);
                                            console.log("New video element detected.");

                                            // Initial pause/mute if user hasn't interacted yet
                                            if (!window._userInteracted && !video.dataset.autoPaused) {
                                                console.log("Auto-pausing video on load.");
                                                video.muted = true;
                                                video.pause();
                                                video.dataset.autoPaused = "true";
                                            }

                                            video.addEventListener('play', () => {
                                                console.log("Play event fired. UserInteracted: " + window._userInteracted + ", AutoPaused: " + video.dataset.autoPaused);
                                                if (!window._userInteracted && !video.dataset.autoPaused) {
                                                    console.log("Auto-pausing video on play.");
                                                    video.muted = true;
                                                    video.pause();
                                                    video.dataset.autoPaused = "true";
                                                } else if (window._userInteracted) {
                                                    // Restore sound when playing after interaction
                                                    console.log("Restoring sound for user play.");
                                                    video.muted = false;
                                                }
                                            });

                                            video.addEventListener('loadstart', () => {
                                                console.log("Video source loadstart event fired. Resetting auto-pause state.");
                                                delete video.dataset.autoPaused;
                                            });
                                        });
                                    }
                                    setInterval(processVideos, 1000);
                                    processVideos();
                                })();
                            """.trimIndent()
                            view?.evaluateJavascript(js, null)
                            tab.onPageFinishedCallback?.invoke(it)
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: ""
                    val currentTab = findTabForWebView(this@apply)
                    if (url.isNotEmpty() && currentTab != null) {
                        // Check if "Open in new tab" is enabled, and the navigation was triggered by a user gesture
                        if (openInNewTabEnabled && request?.hasGesture() == true && request?.isForMainFrame == true) {
                            val originDomainStr = getDomain(currentTab.url)
                            openTab(
                                url = url,
                                parentIsDesktop = currentTab.isDesktopMode,
                                selectTab = false,
                                openedFromLink = true,
                                originDomain = originDomainStr
                            )
                            return true // block current webview navigation
                        }
                    }
                    return false
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    return null
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    findTabForWebView(this@apply)?.let { tab ->
                        tab.progress = newProgress
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    title?.let {
                        findTabForWebView(this@apply)?.let { tab ->
                            if (it.isNotEmpty()) {
                                tab.title = it
                            }
                        }
                    }
                }

                override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                    consoleMessage?.let {
                        val msg = "JS Console [${it.messageLevel()}]: ${it.message()} -- From line ${it.lineNumber()} of ${it.sourceId()}"
                        if (it.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                            Log.e("BrowserConsole", msg)
                        } else {
                            Log.d("BrowserConsole", msg)
                        }
                    }
                    return true
                }

                override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: android.webkit.GeolocationPermissions.Callback?) {
                    geolocationPermissionCallback?.invoke(origin, callback) ?: callback?.invoke(origin, false, false)
                }

                override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                    webRtcPermissionCallback?.invoke(request) ?: request?.deny()
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    return fileChooserCallback?.invoke(filePathCallback, fileChooserParams) ?: false
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean {
                    if (resultMsg == null) return false

                    val currentTab = activeTab
                    val parentIsDesktop = currentTab?.isDesktopMode == true
                    val originUrl = currentTab?.url ?: ""
                    val originDomainStr = getDomain(originUrl)

                    // Create a lightweight, temporary WebView to intercept target URL redirects
                    val tempWebView = WebView(view?.context ?: context)
                    tempWebView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val url = request?.url?.toString() ?: ""
                            if (url.isNotEmpty() && url != "about:blank") {
                                val select = !openInNewTabEnabled
                                openTab(
                                    url = url,
                                    parentIsDesktop = parentIsDesktop,
                                    selectTab = select,
                                    openedFromLink = true,
                                    originDomain = originDomainStr
                                )
                            }
                            return true
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            if (!url.isNullOrEmpty() && url != "about:blank") {
                                val select = !openInNewTabEnabled
                                openTab(
                                    url = url,
                                    parentIsDesktop = parentIsDesktop,
                                    selectTab = select,
                                    openedFromLink = true,
                                    originDomain = originDomainStr
                                )
                                view?.stopLoading()
                            }
                        }
                    }

                    val transport = resultMsg.obj as WebView.WebViewTransport
                    transport.webView = tempWebView
                    resultMsg.sendToTarget()
                    return true
                }
            }

            setDownloadListener { downloadUrl, userAgentStr, contentDisposition, mimetype, contentLength ->
                if (downloadUrl.startsWith("blob:", ignoreCase = true)) {
                    val escapedUrl = downloadUrl.replace("'", "\\'")
                    val escapedContentDisposition = (contentDisposition ?: "").replace("'", "\\'")
                    val escapedMimeType = (mimetype ?: "").replace("'", "\\'")
                    
                    val js = """
                        (function() {
                            fetch('$escapedUrl')
                            .then(function(r) { return r.blob(); })
                            .then(function(blob) {
                                var reader = new FileReader();
                                reader.onloadend = function() {
                                    AndroidBlobDownloader.onBlobDownloaded(
                                        reader.result,
                                        '$escapedContentDisposition',
                                        '$escapedMimeType'
                                    );
                                };
                                reader.readAsDataURL(blob);
                            })
                            .catch(function(err) {
                                AndroidBlobDownloader.onBlobDownloadError(err.message || String(err));
                            });
                        })();
                    """.trimIndent()
                    
                    this@apply.post {
                        this@apply.evaluateJavascript(js, null)
                    }
                } else {
                    downloadFile(
                        context = context,
                        url = downloadUrl,
                        userAgent = userAgentStr,
                        contentDisposition = contentDisposition,
                        mimetype = mimetype,
                        contentLength = contentLength,
                        destinationFolder = settingsManager.downloadFolder
                    )
                }
            }

            loadUrl(url)
        }
    }

    private fun downloadFile(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimetype: String?,
        contentLength: Long,
        destinationFolder: String
    ) {
        activeDownloads++
        lastDownloadFileName = null  // clear previous completion
        Toast.makeText(context, "Download started...", Toast.LENGTH_SHORT).show()
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                userAgent?.let { conn.setRequestProperty("User-Agent", it) }
                
                val responseCode = conn.responseCode
                if (responseCode == 200) {
                    var fileName = "downloaded_file"
                    contentDisposition?.let {
                        val matches = Regex("filename=\"?([^\";]+)\"?").find(it)
                        if (matches != null && matches.groupValues.size > 1) {
                            fileName = matches.groupValues[1]
                        }
                    }
                    if (fileName == "downloaded_file") {
                        val path = URL(url).path
                        val slash = path.lastIndexOf('/')
                        if (slash != -1 && slash < path.length - 1) {
                            fileName = path.substring(slash + 1)
                        }
                    }
                    
                    val destDir = File(destinationFolder)
                    if (!destDir.exists()) {
                        destDir.mkdirs()
                    }
                    
                    var targetFile = File(destDir, fileName)
                    if (targetFile.exists()) {
                        val base = targetFile.nameWithoutExtension
                        val ext = targetFile.extension
                        var counter = 1
                        while (targetFile.exists()) {
                            targetFile = File(destDir, if (ext.isNotEmpty()) "$base-$counter.$ext" else "$base-$counter")
                            counter++
                        }
                    }
                    
                    val input = conn.inputStream
                    val output = FileOutputStream(targetFile)
                    val buffer = ByteArray(4096)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                    output.close()
                    input.close()
                    
                    withContext(Dispatchers.Main) {
                        activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
                        lastDownloadFileName = targetFile.name
                        Toast.makeText(context, "Download complete: ${targetFile.name}", Toast.LENGTH_LONG).show()
                    }
                } else {
                    throw Exception("Server returned code $responseCode")
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
                    Toast.makeText(context, "Download failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun findTabForWebView(webView: WebView): BrowserTab? {
        return tabs.find { it.webView === webView }
    }

    fun stopParameterizedCrawler() {
        isCrawlerRunning = false
        crawlerTaskId = null
        crawlerJob?.cancel()
        crawlerJob = null
    }

    fun startParameterizedCrawler(taskId: Long, intervalMs: Long) {
        if (isCrawlerRunning) return
        isCrawlerRunning = true
        crawlerIntervalMs = intervalMs
        isCrawlerCompletedAlertTriggered = false
        crawlerVisitedCount = 0
        crawlerDownloadedCount = 0
        crawlerCurrentImageUrl = ""

        crawlerJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                while (isCrawlerRunning) {
                    val task = dbHelper.getNextPendingCrawlerTask()
                    if (task == null) {
                        break
                    }

                    val currentTaskId = task.id
                    withContext(Dispatchers.Main) {
                        crawlerTaskId = currentTaskId
                        showCrawlerTabRealtime = task.showTab
                    }

                    dbHelper.updateCrawlerTaskStatus(currentTaskId, "RUNNING")

                    val crawlerTab = withContext(Dispatchers.Main) {
                        val tab = openCrawlerTab("about:blank")
                        tab.webView.settings.javaScriptEnabled = task.jsEnabled
                        
                        tab.displayMode = task.displayMode
                        tab.viewportWidth = task.viewportWidth
                        tab.viewportHeight = task.viewportHeight
                        
                        if (task.displayMode == "PC") {
                            tab.webView.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                            tab.webView.settings.useWideViewPort = true
                            tab.webView.settings.loadWithOverviewMode = true
                        } else {
                            tab.webView.settings.userAgentString = null
                            tab.webView.settings.useWideViewPort = false
                            tab.webView.settings.loadWithOverviewMode = false
                        }
                        
                        if (task.showTab) {
                            activeTabId = tab.id
                        }
                        tab
                    }

                    var currentNum = task.currentNum
                    val endNum = task.endNum

                    try {
                        while (currentNum <= endNum && isCrawlerRunning) {
                            val currentTaskStatus = dbHelper.getCrawlerTaskStatus(currentTaskId)
                            if (currentTaskStatus == "PAUSED") {
                                break
                            }

                            val targetUrl = task.urlPattern.replace("$1", currentNum.toString())
                            
                            withContext(Dispatchers.Main) {
                                crawlerCurrentUrl = targetUrl
                                crawlerVisitedCount++
                            }

                            val loadSuccess = kotlinx.coroutines.withTimeoutOrNull(30000) {
                                loadPageInTabOnly(crawlerTab, targetUrl)
                            } ?: false

                            if (task.jsEnabled) {
                                kotlinx.coroutines.delay(intervalMs)
                            }

                            val imageUrls = if (task.jsEnabled) {
                                kotlinx.coroutines.withTimeoutOrNull(5000) {
                                    withContext(Dispatchers.Main) {
                                        extractImageUrlsFromWebView(crawlerTab.webView)
                                    }
                                } ?: emptyList()
                            } else {
                                withContext(Dispatchers.IO) {
                                    try {
                                        val doc = org.jsoup.Jsoup.connect(targetUrl)
                                            .userAgent(MOBILE_USER_AGENT)
                                            .timeout(8000)
                                            .get()
                                        val imgs = doc.select("img").map { it.absUrl("src") }
                                        val sources = doc.select("picture source").map {
                                            val srcset = it.attr("srcset")
                                            if (srcset.isNotEmpty()) srcset.split(',')[0].trim().split(' ')[0] else ""
                                        }
                                        (imgs + sources).filter { it.isNotEmpty() && (it.startsWith("http") || it.startsWith("data:")) }.distinct()
                                    } catch (e: Exception) {
                                        emptyList<String>()
                                    }
                                }
                            }

                            var imageFoundAndSaved = false

                            for (imageUrl in imageUrls) {
                                if (!isCrawlerRunning) break
                                
                                withContext(Dispatchers.Main) {
                                    crawlerCurrentImageUrl = imageUrl
                                }

                                val currentWebViewUrl = withContext(Dispatchers.Main) { crawlerTab.webView.url }
                                val isLargeImage = checkImageSize(imageUrl, currentWebViewUrl)
                                if (isLargeImage) {
                                    val savedFile = downloadCrawlerImage(imageUrl, targetUrl, currentTaskId)
                                    if (savedFile != null) {
                                        imageFoundAndSaved = true
                                        withContext(Dispatchers.Main) {
                                            crawlerDownloadedCount++
                                        }
                                        break 
                                    }
                                }
                            }

                            withContext(Dispatchers.Main) {
                                crawlerCurrentImageUrl = ""
                            }

                            if (!imageFoundAndSaved && isCrawlerRunning) {
                                val screenshotFile = captureWholePageScreenshot(crawlerTab, currentTaskId, currentNum)
                                if (screenshotFile != null) {
                                    withContext(Dispatchers.Main) {
                                        crawlerDownloadedCount++
                                    }
                                }
                            }

                            currentNum++
                            dbHelper.updateCrawlerTaskProgress(currentTaskId, currentNum, if (currentNum > endNum) "COMPLETED" else "RUNNING")
                        }

                        if (currentNum > endNum) {
                            dbHelper.updateCrawlerTaskStatus(currentTaskId, "COMPLETED")
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        saveErrorLogToDesktop("Crawler exception in task $currentTaskId: ${e.message}")
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "エラー発生: ${e.javaClass.simpleName}\n${e.message}", Toast.LENGTH_LONG).show()
                        }
                    } finally {
                        withContext(Dispatchers.Main) {
                            closeTab(crawlerTab)
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    isCrawlerCompletedAlertTriggered = true
                    Toast.makeText(context, "自動巡回（キュー）が終了しました！", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                withContext(Dispatchers.Main) {
                    isCrawlerRunning = false
                    crawlerTaskId = null
                }
            }
        }
    }

    private suspend fun loadPageInTabOnly(tab: BrowserTab, url: String): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            var isResumed = false

            tab.onPageFinishedCallback = { finishedUrl ->
                if (!isResumed) {
                    isResumed = true
                    tab.onPageFinishedCallback = null
                    if (continuation.isActive) {
                        continuation.resume(true)
                    }
                }
            }

            tab.webView.loadUrl(url)

            continuation.invokeOnCancellation {
                tab.onPageFinishedCallback = null
                tab.webView.post {
                    try {
                        tab.webView.stopLoading()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    private suspend fun extractImageUrlsFromWebView(webView: WebView): List<String> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val js = """
                (function() {
                    const imgs = Array.from(document.querySelectorAll('img')).map(function(i) { return i.src; });
                    const pictures = Array.from(document.querySelectorAll('picture source')).map(function(s) {
                        return s.srcset ? s.srcset.split(',')[0].trim().split(' ')[0] : "";
                    });
                    const all = Array.from(new Set([...imgs, ...pictures])).filter(function(src) {
                        return src && (src.startsWith('http') || src.startsWith('data:'));
                    });
                    return JSON.stringify(all);
                })();
            """.trimIndent()
            var isResumed = false
            webView.evaluateJavascript(js) { jsonStr ->
                if (!isResumed) {
                    isResumed = true
                    if (continuation.isActive) {
                        val list = try {
                            val decoded = if (jsonStr.startsWith("\"") && jsonStr.endsWith("\"")) {
                                org.json.JSONTokener(jsonStr).nextValue() as String
                            } else {
                                jsonStr
                            }
                            val arr = org.json.JSONArray(decoded)
                            val res = mutableListOf<String>()
                            for (i in 0 until arr.length()) {
                                res.add(arr.getString(i))
                            }
                            res
                        } catch (e: Exception) {
                            emptyList<String>()
                        }
                        continuation.resume(list)
                    }
                }
            }
        }
    }

    private suspend fun checkImageSize(imageUrl: String, pageUrl: String?): Boolean = withContext(Dispatchers.IO) {
        if (imageUrl.startsWith("data:image/", ignoreCase = true)) {
            val commaIndex = imageUrl.indexOf(',')
            if (commaIndex == -1) return@withContext false
            val base64Data = imageUrl.substring(commaIndex + 1)
            val header = imageUrl.substring(0, commaIndex)
            val isBase64 = header.contains(";base64", ignoreCase = true)
            val size = if (isBase64) {
                (base64Data.length * 3) / 4
            } else {
                base64Data.length
            }
            return@withContext size >= 204800
        }

        try {
            val url = URL(imageUrl)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            conn.setRequestProperty("User-Agent", MOBILE_USER_AGENT)
            val cookies = CookieManager.getInstance().getCookie(imageUrl)
            if (!cookies.isNullOrEmpty()) {
                conn.setRequestProperty("Cookie", cookies)
            }
            if (!pageUrl.isNullOrEmpty()) {
                conn.setRequestProperty("Referer", pageUrl)
            }
            val code = conn.responseCode
            if (code == 200) {
                val len = conn.contentLengthLong
                if (len > 0) {
                    return@withContext len >= 204800
                }
            }
            if (code == 405 || code == 501 || conn.contentLengthLong <= 0) {
                val connGet = url.openConnection() as HttpURLConnection
                connGet.requestMethod = "GET"
                connGet.connectTimeout = 3000
                connGet.readTimeout = 3000
                connGet.setRequestProperty("User-Agent", MOBILE_USER_AGENT)
                if (!cookies.isNullOrEmpty()) {
                    connGet.setRequestProperty("Cookie", cookies)
                }
                if (!pageUrl.isNullOrEmpty()) {
                    connGet.setRequestProperty("Referer", pageUrl)
                }
                if (connGet.responseCode == 200) {
                    val len = connGet.contentLengthLong
                    return@withContext len >= 204800
                }
            }
            false
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun downloadCrawlerImage(imageUrl: String, pageUrl: String, taskId: Long): File? = withContext(Dispatchers.IO) {
        try {
            val destFolder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "images/$taskId")
            if (!destFolder.exists()) {
                destFolder.mkdirs()
            }

            var fileBytes: ByteArray? = null
            var ext = "jpg"

            if (imageUrl.startsWith("data:image/", ignoreCase = true)) {
                val commaIndex = imageUrl.indexOf(',')
                if (commaIndex != -1) {
                    val header = imageUrl.substring(0, commaIndex)
                    val base64Data = imageUrl.substring(commaIndex + 1)
                    val mimeType = header.substringAfter("data:").substringBefore(";base64")
                    ext = getExtensionFromMime(mimeType)
                    val isBase64 = header.contains(";base64", ignoreCase = true)
                    fileBytes = if (isBase64) {
                        android.util.Base64.decode(base64Data, android.util.Base64.DEFAULT)
                    } else {
                        base64Data.toByteArray()
                    }
                }
            } else {
                val url = URL(imageUrl)
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("User-Agent", MOBILE_USER_AGENT)
                val cookies = CookieManager.getInstance().getCookie(imageUrl)
                if (!cookies.isNullOrEmpty()) {
                    conn.setRequestProperty("Cookie", cookies)
                }
                conn.setRequestProperty("Referer", pageUrl)

                if (conn.responseCode == 200) {
                    val contentType = conn.contentType ?: ""
                    ext = getExtensionFromMime(contentType).takeIf { it != "bin" } ?: try {
                        val path = url.path
                        val lastDot = path.lastIndexOf('.')
                        if (lastDot != -1 && lastDot < path.length - 1) {
                            path.substring(lastDot + 1).lowercase()
                        } else {
                            "jpg"
                        }
                    } catch (e: Exception) {
                        "jpg"
                    }
                    fileBytes = conn.inputStream.use { it.readBytes() }
                }
            }

            if (fileBytes != null) {
                val fileName = "img_${System.currentTimeMillis()}.$ext"
                val targetFile = File(destFolder, fileName)
                targetFile.writeBytes(fileBytes)

                dbHelper.addCrawlerImage(
                    taskId = taskId,
                    filePath = targetFile.absolutePath,
                    sourceUrl = imageUrl,
                    fileSize = targetFile.length()
                )
                return@withContext targetFile
            }
            null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private suspend fun captureWholePageScreenshot(tab: BrowserTab, taskId: Long, currentNum: Int): File? = withContext(Dispatchers.Main) {
        try {
            val webView = tab.webView
            val width = webView.width
            val contentHeight = (webView.contentHeight * webView.scale).toInt()
            
            if (width <= 0 || contentHeight <= 0) {
                throw Exception("Invalid WebView dimensions: ${width}x${contentHeight}")
            }
            
            val bitmap = Bitmap.createBitmap(width, contentHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            webView.draw(canvas)
            
            val destFolder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "images/$taskId")
            if (!destFolder.exists()) {
                destFolder.mkdirs()
            }
            val file = File(destFolder, "screenshot_$currentNum.png")
            
            withContext(Dispatchers.IO) {
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            
            dbHelper.addCrawlerImage(
                taskId = taskId,
                filePath = file.absolutePath,
                sourceUrl = webView.url ?: "",
                fileSize = file.length()
            )
            
            file
        } catch (e: Exception) {
            saveErrorLogToDesktop("Screenshot failed for task $taskId step $currentNum: ${e.message}")
            null
        }
    }

    private fun saveErrorLogToDesktop(errorMsg: String) {
        try {
            val desktopDir = File(Environment.getExternalStorageDirectory(), "Desktop")
            if (!desktopDir.exists()) {
                desktopDir.mkdirs()
            }
            val logFile = File(desktopDir, "crawler_error_log.txt")
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            logFile.appendText("[$timestamp] $errorMsg\n")
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun startCrawler(startUrl: String) {
        if (isCrawlerRunning) return
        isCrawlerRunning = true
        dbHelper.clearCrawlerHistory() // Clear crawler history on start
        crawlerVisitedCount = 0
        crawlerDownloadedCount = 0
        crawlerCurrentUrl = startUrl
        crawlerCurrentImageUrl = ""

        val depthLimit = settingsManager.crawlerDepth
        val sameDomainOnly = settingsManager.crawlerSameDomainOnly
        val belowPrefixOnly = settingsManager.crawlerBelowPrefixOnly
        
        val startUri = try { URI(startUrl) } catch (e: Exception) { null }
        val baseHost = startUri?.host ?: ""
        val pathPrefix = if (startUrl.contains('?')) {
            startUrl.substringBefore('?')
        } else {
            startUrl
        }.substringBeforeLast('/') + "/"

        crawlerJob = CoroutineScope(Dispatchers.IO).launch {
            val queue = java.util.LinkedList<Pair<String, Int>>()
            queue.add(Pair(startUrl, 1))

            val crawlerTab = withContext(Dispatchers.Main) {
                openCrawlerTab(startUrl)
            }

            try {
                val activeWebView = withContext(Dispatchers.Main) { activeTab?.webView }

                while (queue.isNotEmpty() && isCrawlerRunning) {
                    val (currentUrl, currentDepth) = queue.removeFirst()

                    if (dbHelper.isCrawlerVisited(currentUrl)) {
                        continue
                    }

                    dbHelper.addCrawlerVisited(currentUrl)

                    withContext(Dispatchers.Main) {
                        crawlerVisitedCount++
                        crawlerCurrentUrl = currentUrl
                    }

                    try {
                        // 1. Load page and run analysis (using WebView JS)
                        val analysisResult = if (currentUrl == startUrl && activeWebView != null) {
                            val jsonResult = executePageAnalysisJs(activeWebView)
                            if (jsonResult != null) {
                                val decodedJson = try {
                                    if (jsonResult.startsWith("\"") && jsonResult.endsWith("\"")) {
                                        org.json.JSONTokener(jsonResult).nextValue() as String
                                    } else {
                                        jsonResult
                                    }
                                } catch (e: Exception) {
                                    jsonResult
                                }
                                parseAnalysisJson(decodedJson)
                            } else {
                                null
                            }
                        } else {
                            kotlinx.coroutines.withTimeoutOrNull(25000) {
                                loadPageInTabAndAnalyze(crawlerTab, currentUrl)
                            }
                        }

                        if (analysisResult != null) {
                            val imageUrls = mutableSetOf<String>()
                            
                            // Collect from imgSources
                            analysisResult.imgSources.forEach { item ->
                                imageUrls.add(item.resolvedUrl)
                            }
                            
                            // Collect from pictureSources
                            analysisResult.pictureSources.forEach { item ->
                                imageUrls.add(item.resolvedUrl)
                            }

                            val currentWebView = if (currentUrl == startUrl && activeWebView != null) {
                                activeWebView
                            } else {
                                crawlerTab.webView
                            }

                            // 2. Download valid image URLs (larger than settingsManager.crawlerMinImageSizeKb)
                            for (src in imageUrls) {
                                if (!isCrawlerRunning) break
                                withContext(Dispatchers.Main) {
                                    crawlerCurrentImageUrl = src
                                }
                                val file = if (src.startsWith("blob:", ignoreCase = true)) {
                                    val base64 = fetchBlobAsBase64(currentWebView, src)
                                    if (base64 != null) {
                                        saveBlobBase64ToStorage(base64, src, currentUrl, ignoreSizeLimit = false)
                                    } else {
                                        null
                                    }
                                } else {
                                    downloadImageToStorage(src, currentUrl, ignoreSizeLimit = false)
                                }
                                if (file != null) {
                                    withContext(Dispatchers.Main) {
                                        crawlerDownloadedCount++
                                    }
                                }
                            }
                            withContext(Dispatchers.Main) {
                                crawlerCurrentImageUrl = ""
                            }

                            // 3. Extract page links for crawling queue expansion (A tags)
                            if (currentDepth < depthLimit) {
                                val links = if (currentUrl == startUrl && activeWebView != null) {
                                    getLinksFromWebView(activeWebView)
                                } else {
                                    getLinksFromWebView(crawlerTab.webView)
                                }

                                for (href in links) {
                                    if (!isCrawlerRunning) break
                                    val nextUri = try { URI(href) } catch (e: Exception) { null }
                                    val nextHost = nextUri?.host ?: ""

                                    if (sameDomainOnly && baseHost != nextHost) {
                                        continue
                                    }
                                    if (belowPrefixOnly && !href.startsWith(pathPrefix)) {
                                        continue
                                    }

                                    queue.add(Pair(href, currentDepth + 1))
                                }
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }

                    // Slow down requests
                    kotlinx.coroutines.delay(1000)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isCrawlerRunning = false
                    crawlerCurrentImageUrl = ""
                    Toast.makeText(context, "自動巡回が完了しました。画像数: ${crawlerDownloadedCount}個", Toast.LENGTH_LONG).show()
                    try {
                        closeTab(crawlerTab)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    fun openCrawlerTab(url: String): BrowserTab {
        val webView = createWebView(url, false)
        val tab = BrowserTab(webView = webView, initialUrl = url)
        tab.isCrawlerTab = true
        tabs.add(tab)
        return tab
    }

    private suspend fun loadPageInTabAndAnalyze(tab: BrowserTab, url: String): PageAnalysisResult? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            var isResumed = false

            tab.onPageFinishedCallback = { finishedUrl ->
                if (!isResumed) {
                    // Wait 1.5 seconds for JS to settle down
                    CoroutineScope(Dispatchers.Main).launch {
                        kotlinx.coroutines.delay(1500)
                        if (isResumed) return@launch
                        
                        val jsonResult = executePageAnalysisJs(tab.webView)
                        isResumed = true
                        tab.onPageFinishedCallback = null
                        if (continuation.isActive) {
                            if (jsonResult != null) {
                                val decodedJson = try {
                                    if (jsonResult.startsWith("\"") && jsonResult.endsWith("\"")) {
                                        org.json.JSONTokener(jsonResult).nextValue() as String
                                    } else {
                                        jsonResult
                                    }
                                } catch (e: Exception) {
                                    jsonResult
                                }
                                val result = parseAnalysisJson(decodedJson)
                                continuation.resume(result)
                            } else {
                                continuation.resume(null)
                            }
                        }
                    }
                }
            }

            tab.webView.loadUrl(url)

            continuation.invokeOnCancellation {
                tab.onPageFinishedCallback = null
                tab.webView.post {
                    try {
                        tab.webView.stopLoading()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    suspend fun getLinksFromWebView(webView: WebView): List<String> = withContext(Dispatchers.Main) {
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            val js = """
                (function() {
                    const links = Array.from(document.querySelectorAll('a')).map(function(a) { return a.href; });
                    return JSON.stringify(links);
                })();
            """.trimIndent()
            var isResumed = false
            webView.evaluateJavascript(js) { jsonStr ->
                if (!isResumed) {
                    isResumed = true
                    val list = mutableListOf<String>()
                    try {
                        val decoded = if (jsonStr != null && jsonStr.startsWith("\"") && jsonStr.endsWith("\"")) {
                            org.json.JSONTokener(jsonStr).nextValue() as String
                        } else {
                            jsonStr ?: "[]"
                        }
                        val arr = org.json.JSONArray(decoded)
                        for (i in 0 until arr.length()) {
                            val href = arr.getString(i)
                            if (href.isNotEmpty()) {
                                list.add(href)
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (continuation.isActive) {
                        continuation.resume(list.distinct())
                    }
                }
            }
        }
    }

    suspend fun executePageAnalysisJs(webView: WebView): String? = withContext(Dispatchers.Main) {
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            val js = """
                (function() {
                    const results = {
                        imgSources: [],
                        pictureSources: [],
                        videoSources: [],
                        linkSources: [],
                        scriptSources: [],
                        pictureHasBlob: false
                    };
                    
                    function getAbsoluteUrl(url) {
                        if (!url) return "";
                        try {
                            const a = document.createElement('a');
                            a.href = url;
                            return a.href;
                        } catch(e) {
                            return url;
                        }
                    }
                    
                    function isImageUrl(val) {
                        if (!val) return false;
                        val = val.trim();
                        if (val.startsWith('http://') || val.startsWith('https://') || val.startsWith('data:image/') || val.startsWith('blob:')) {
                            return true;
                        }
                        const extensions = ['.jpg', '.jpeg', '.png', '.gif', '.webp', '.svg', '.bmp'];
                        const valLower = val.toLowerCase();
                        return extensions.some(function(ext) { return valLower.indexOf(ext) !== -1; });
                    }

                    function parseSrcset(srcset, targetList, tagNamePrefix) {
                        if (!srcset) return;
                        const entries = [];
                        let start = 0;
                        let i = 0;
                        while (i < srcset.length) {
                            if (srcset[i] === ',') {
                                const sub = srcset.substring(start, i).trim();
                                if (sub.startsWith('data:') && sub.endsWith('base64')) {
                                    i++;
                                    continue;
                                }
                                entries.push(sub);
                                start = i + 1;
                            }
                            i++;
                        }
                        if (start < srcset.length) {
                            entries.push(srcset.substring(start).trim());
                        }

                        entries.forEach(function(entry) {
                            const trimmed = entry.trim();
                            if (trimmed) {
                                const urlPart = trimmed.split(/\s+/)[0];
                                if (urlPart) {
                                    targetList.push({
                                        originalUrl: urlPart,
                                        resolvedUrl: getAbsoluteUrl(urlPart),
                                        tagName: tagNamePrefix + ' (srcset)'
                                    });
                                }
                            }
                        });
                    }

                    function traverse(root) {
                        if (!root) return;
                        
                        if (root.tagName) {
                            const tagName = root.tagName.toLowerCase();
                            
                            if (tagName === 'img') {
                                for (let i = 0; i < root.attributes.length; i++) {
                                    const attr = root.attributes[i];
                                    const name = attr.name;
                                    const value = attr.value;
                                    if (isImageUrl(value) || name === 'src' || name === 'srcset') {
                                        if (name === 'srcset') {
                                            parseSrcset(value, results.imgSources, 'img');
                                        } else {
                                            results.imgSources.push({
                                                originalUrl: value,
                                                resolvedUrl: getAbsoluteUrl(value),
                                                tagName: 'img (' + name + ')'
                                            });
                                        }
                                    }
                                }
                            }
                            
                            if (tagName === 'source') {
                                const parent = root.parentElement;
                                const isPicture = parent && parent.tagName.toLowerCase() === 'picture';
                                const targetList = isPicture ? results.pictureSources : results.videoSources;
                                const targetTagName = isPicture ? 'source' : 'video source';
                                
                                for (let i = 0; i < root.attributes.length; i++) {
                                    const attr = root.attributes[i];
                                    const name = attr.name;
                                    const value = attr.value;
                                    if (isImageUrl(value) || name === 'src' || name === 'srcset') {
                                        if (name === 'srcset') {
                                            parseSrcset(value, targetList, targetTagName);
                                        } else {
                                            targetList.push({
                                                originalUrl: value,
                                                resolvedUrl: getAbsoluteUrl(value),
                                                tagName: targetTagName + ' (' + name + ')'
                                            });
                                        }
                                    }
                                }
                            }
                            
                            if (tagName === 'video') {
                                for (let i = 0; i < root.attributes.length; i++) {
                                    const attr = root.attributes[i];
                                    const name = attr.name;
                                    const value = attr.value;
                                    if (name === 'src' && value) {
                                        results.videoSources.push({
                                            originalUrl: value,
                                            resolvedUrl: getAbsoluteUrl(value),
                                            tagName: 'video (' + name + ')'
                                        });
                                    }
                                }
                            }

                            if (tagName === 'link') {
                                const href = root.getAttribute('href');
                                if (href) {
                                    const rel = root.getAttribute('rel') || '';
                                    results.linkSources.push({
                                        originalUrl: href,
                                        resolvedUrl: getAbsoluteUrl(href),
                                        tagName: rel ? 'link (' + rel + ')' : 'link'
                                    });
                                }
                            }

                            if (tagName === 'script') {
                                const src = root.getAttribute('src');
                                if (src) {
                                    results.scriptSources.push({
                                        originalUrl: src,
                                        resolvedUrl: getAbsoluteUrl(src),
                                        tagName: 'script'
                                    });
                                }
                            }
                            
                            const styleAttr = root.getAttribute('style');
                            if (styleAttr) {
                                const match = styleAttr.match(/url\(['"]?([^'")]+)['"]?\)/);
                                if (match) {
                                    const val = match[1];
                                    results.imgSources.push({
                                        originalUrl: val,
                                        resolvedUrl: getAbsoluteUrl(val),
                                        tagName: 'style (background-image)'
                                    });
                                }
                            }
                            
                            if (tagName === 'image') {
                                const href = root.getAttribute('href') || root.getAttribute('xlink:href');
                                if (href) {
                                    results.imgSources.push({
                                        originalUrl: href,
                                        resolvedUrl: getAbsoluteUrl(href),
                                        tagName: 'svg <image>'
                                    });
                                }
                            }
                        }
                        
                        const children = root.children || [];
                        for (let i = 0; i < children.length; i++) {
                            traverse(children[i]);
                        }
                        
                        if (root.shadowRoot) {
                            traverse(root.shadowRoot);
                        }
                    }
                    
                    traverse(document.documentElement);
                    
                    results.pictureHasBlob = results.pictureSources.some(function(item) { 
                        return item.resolvedUrl.startsWith('blob:') || item.resolvedUrl.startsWith('data:');
                    });
                    
                    return JSON.stringify(results);
                })();
            """.trimIndent()
            
            var isResumed = false
            webView.evaluateJavascript(js) { jsonStr ->
                if (!isResumed) {
                    isResumed = true
                    if (continuation.isActive) {
                        continuation.resume(jsonStr)
                    }
                }
            }
        }
    }

    fun parseAnalysisJson(json: String): PageAnalysisResult {
        val jsonObj = org.json.JSONObject(json)
        
        val imgSources = mutableListOf<PageSourceItem>()
        val imgArray = jsonObj.getJSONArray("imgSources")
        for (i in 0 until imgArray.length()) {
            val item = imgArray.getJSONObject(i)
            imgSources.add(PageSourceItem(
                originalUrl = item.getString("originalUrl"),
                resolvedUrl = item.getString("resolvedUrl"),
                tagName = item.getString("tagName")
            ))
        }
        
        val pictureSources = mutableListOf<PageSourceItem>()
        val picArray = jsonObj.getJSONArray("pictureSources")
        for (i in 0 until picArray.length()) {
            val item = picArray.getJSONObject(i)
            pictureSources.add(PageSourceItem(
                originalUrl = item.getString("originalUrl"),
                resolvedUrl = item.getString("resolvedUrl"),
                tagName = item.getString("tagName")
            ))
        }
        
        val videoSources = mutableListOf<PageSourceItem>()
        val vidArray = jsonObj.getJSONArray("videoSources")
        for (i in 0 until vidArray.length()) {
            val item = vidArray.getJSONObject(i)
            videoSources.add(PageSourceItem(
                originalUrl = item.getString("originalUrl"),
                resolvedUrl = item.getString("resolvedUrl"),
                tagName = item.getString("tagName")
            ))
        }

        val linkSources = mutableListOf<PageSourceItem>()
        val linkArray = if (jsonObj.has("linkSources")) jsonObj.getJSONArray("linkSources") else org.json.JSONArray()
        for (i in 0 until linkArray.length()) {
            val item = linkArray.getJSONObject(i)
            linkSources.add(PageSourceItem(
                originalUrl = item.getString("originalUrl"),
                resolvedUrl = item.getString("resolvedUrl"),
                tagName = item.getString("tagName")
            ))
        }

        val scriptSources = mutableListOf<PageSourceItem>()
        val scriptArray = if (jsonObj.has("scriptSources")) jsonObj.getJSONArray("scriptSources") else org.json.JSONArray()
        for (i in 0 until scriptArray.length()) {
            val item = scriptArray.getJSONObject(i)
            scriptSources.add(PageSourceItem(
                originalUrl = item.getString("originalUrl"),
                resolvedUrl = item.getString("resolvedUrl"),
                tagName = item.getString("tagName")
            ))
        }
        
        val pictureHasBlob = jsonObj.getBoolean("pictureHasBlob")
        
        return PageAnalysisResult(
            imgSources = imgSources.distinctBy { it.resolvedUrl },
            pictureSources = pictureSources.distinctBy { it.resolvedUrl },
            videoSources = videoSources.distinctBy { it.resolvedUrl },
            linkSources = linkSources.distinctBy { it.resolvedUrl },
            scriptSources = scriptSources.distinctBy { it.resolvedUrl },
            pictureHasBlob = pictureHasBlob
        )
    }

    suspend fun getHtmlFromWebView(webView: WebView): String? = withContext(Dispatchers.Main) {
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            var isResumed = false
            webView.evaluateJavascript("(function() { return document.documentElement.outerHTML; })();") { htmlJson ->
                if (isResumed) return@evaluateJavascript
                val html = try {
                    if (htmlJson != null && htmlJson.startsWith("\"") && htmlJson.endsWith("\"")) {
                        org.json.JSONTokener(htmlJson).nextValue() as String
                    } else {
                        htmlJson ?: ""
                    }
                } catch (e: Exception) {
                    htmlJson ?: ""
                }
                isResumed = true
                if (continuation.isActive) {
                    continuation.resume(html)
                }
            }
        }
    }

    suspend fun getLinksFromCurrentPage(
        sameDomainOnly: Boolean,
        belowPrefixOnly: Boolean
    ): List<String> = withContext(Dispatchers.Main) {
        val webView = activeTab?.webView ?: return@withContext emptyList()
        val startUrl = activeTab?.url ?: return@withContext emptyList()
        val links = getLinksFromWebView(webView)

        return@withContext withContext(Dispatchers.IO) {
            val list = mutableListOf<String>()
            try {
                val startUri = try { URI(startUrl) } catch (e: Exception) { null }
                val baseHost = startUri?.host ?: ""
                val pathPrefix = if (startUrl.contains('?')) {
                    startUrl.substringBefore('?')
                } else {
                    startUrl
                }.substringBeforeLast('/') + "/"

                for (href in links) {
                    val nextUri = try { URI(href) } catch (e: Exception) { null }
                    val nextHost = nextUri?.host ?: ""

                    if (sameDomainOnly && baseHost != nextHost) {
                        continue
                    }
                    if (belowPrefixOnly && !href.startsWith(pathPrefix)) {
                        continue
                    }
                    list.add(href)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            list.distinct()
        }
    }

    private fun parseSrcset(srcset: String, baseUri: String): List<String> {
        val list = mutableListOf<String>()
        val entries = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < srcset.length) {
            if (srcset[i] == ',') {
                val sub = srcset.substring(start, i).trim()
                if (sub.startsWith("data:") && sub.endsWith("base64")) {
                    i++
                    continue
                }
                entries.add(sub)
                start = i + 1
            }
            i++
        }
        if (start < srcset.length) {
            entries.add(srcset.substring(start).trim())
        }

        entries.forEach { entry ->
            val trimmed = entry.trim()
            if (trimmed.isNotEmpty()) {
                val urlPart = trimmed.split(Regex("\\s+")).firstOrNull() ?: ""
                if (urlPart.isNotEmpty()) {
                    val absoluteUrl = try {
                        if (urlPart.startsWith("http://") || urlPart.startsWith("https://") || urlPart.startsWith("data:")) {
                            urlPart
                        } else {
                            val base = URL(baseUri)
                            URL(base, urlPart).toString()
                        }
                    } catch (e: Exception) {
                        urlPart
                    }
                    list.add(absoluteUrl)
                }
            }
        }
        return list
    }

    fun stopCrawler() {
        isCrawlerRunning = false
        crawlerCurrentImageUrl = ""
        crawlerJob?.cancel()
        crawlerJob = null
    }

    private fun getExtensionFromMime(mime: String): String {
        return when (mime.lowercase()) {
            "image/png" -> "png"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            "image/svg+xml" -> "svg"
            "application/pdf" -> "pdf"
            "application/zip" -> "zip"
            "application/x-zip-compressed" -> "zip"
            "text/plain" -> "txt"
            "text/html" -> "html"
            "text/css" -> "css"
            "text/javascript", "application/javascript" -> "js"
            "application/json" -> "json"
            "audio/mpeg" -> "mp3"
            "video/mp4" -> "mp4"
            "application/octet-stream" -> "bin"
            else -> {
                val subtype = mime.substringAfter('/')
                if (subtype.isNotEmpty() && subtype.length <= 4 && !subtype.contains('+') && !subtype.contains(';')) {
                    subtype
                } else {
                    "bin"
                }
            }
        }
    }

    private fun getPageNameFromUrl(pageUrl: String): String {
        val urlWithoutProtocol = pageUrl.substringAfter("://")
        val lastSlash = urlWithoutProtocol.lastIndexOf('/')
        var lastPart = if (lastSlash != -1 && lastSlash < urlWithoutProtocol.length - 1) {
            urlWithoutProtocol.substring(lastSlash + 1)
        } else {
            urlWithoutProtocol
        }
        
        if (lastPart.isEmpty() || lastPart == "/") {
            lastPart = "index"
        }
        
        val invalidChars = Regex("[\\\\/:*?\"<>|]")
        var sanitized = lastPart.replace(invalidChars, "_")
        
        if (sanitized.length > 100) {
            sanitized = sanitized.substring(0, 100)
        }
        
        return sanitized
    }

    fun getImageFileName(imageUrl: String, pageUrl: String?, extension: String): String {
        if (imageUrl.startsWith("blob:", ignoreCase = true) || imageUrl.startsWith("data:", ignoreCase = true)) {
            val pageName = pageUrl?.let { getPageNameFromUrl(it) } ?: "img_${System.currentTimeMillis()}"
            return if (pageName.contains('.')) {
                pageName.substringBeforeLast('.') + "_" + System.currentTimeMillis() + "." + extension
            } else {
                "${pageName}_${System.currentTimeMillis()}.$extension"
            }
        }
        
        val urlWithoutProtocol = imageUrl.substringAfter("://")
        val lastSlash = urlWithoutProtocol.lastIndexOf('/')
        var lastPart = if (lastSlash != -1 && lastSlash < urlWithoutProtocol.length - 1) {
            urlWithoutProtocol.substring(lastSlash + 1)
        } else {
            urlWithoutProtocol
        }
        
        if (lastPart.isEmpty() || lastPart == "/") {
            lastPart = "img_${System.currentTimeMillis()}"
        }
        
        val invalidChars = Regex("[\\\\/:*?\"<>|]")
        var sanitized = lastPart.replace(invalidChars, "_")
        if (sanitized.length > 100) {
            sanitized = sanitized.substring(0, 100)
        }
        
        if (!sanitized.endsWith(".$extension", ignoreCase = true)) {
            sanitized = "$sanitized.$extension"
        }
        return sanitized
    }

    fun downloadImageToStorage(imageUrl: String, pageUrl: String? = null, ignoreSizeLimit: Boolean = false): File? {
        try {
            if (imageUrl.startsWith("data:image/", ignoreCase = true)) {
                val commaIndex = imageUrl.indexOf(',')
                if (commaIndex == -1) return null
                val header = imageUrl.substring(0, commaIndex)
                val base64Data = imageUrl.substring(commaIndex + 1)
                
                val mimeType = header.substringAfter("data:").substringBefore(";base64")
                val ext = getExtensionFromMime(mimeType)
                
                val isBase64 = header.contains(";base64", ignoreCase = true)
                val bytes = if (isBase64) {
                    val decodedBase64 = try {
                        java.net.URLDecoder.decode(base64Data, "UTF-8")
                    } catch (e: Exception) {
                        base64Data
                    }
                    android.util.Base64.decode(decodedBase64, android.util.Base64.DEFAULT)
                } else {
                    val decodedText = try {
                        java.net.URLDecoder.decode(base64Data, "UTF-8")
                    } catch (e: Exception) {
                        base64Data
                    }
                    decodedText.toByteArray(kotlin.text.Charsets.UTF_8)
                }
                
                val minSizeInBytes = settingsManager.crawlerMinImageSizeKb * 1024L
                if (!ignoreSizeLimit && bytes.size < minSizeInBytes) {
                    return null
                }
                
                val fileName = getImageFileName(imageUrl, pageUrl, ext)
                var customImagesDir = File(settingsManager.crawlerImageFolder)
                if (!customImagesDir.exists() && !customImagesDir.mkdirs()) {
                    customImagesDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                        ?: File(context.filesDir, "crawler_images")
                    if (!customImagesDir.exists()) {
                        customImagesDir.mkdirs()
                    }
                }
                
                var targetFile = File(customImagesDir, fileName)
                if (targetFile.exists()) {
                    val base = targetFile.nameWithoutExtension
                    val targetExt = targetFile.extension
                    var counter = 1
                    while (targetFile.exists()) {
                        targetFile = File(customImagesDir, if (targetExt.isNotEmpty()) "$base-$counter.$targetExt" else "$base-$counter")
                        counter++
                    }
                }
                
                targetFile.writeBytes(bytes)
                return targetFile
            }

            val url = URL(imageUrl)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.setRequestProperty("User-Agent", MOBILE_USER_AGENT)
            
            // Set Cookies and Referer to bypass hotlinking protection and authenticate session
            val cookieManager = CookieManager.getInstance()
            val cookies = cookieManager.getCookie(imageUrl)
            if (!cookies.isNullOrEmpty()) {
                conn.setRequestProperty("Cookie", cookies)
            }
            if (!pageUrl.isNullOrEmpty()) {
                conn.setRequestProperty("Referer", pageUrl)
            }
            
            val responseCode = conn.responseCode
            if (responseCode == 200) {
                val contentLength = conn.contentLengthLong
                val minSizeInBytes = settingsManager.crawlerMinImageSizeKb * 1024L
                if (!ignoreSizeLimit && contentLength > 0 && contentLength < minSizeInBytes) {
                    return null
                }

                val contentType = conn.contentType ?: ""
                val ext = getExtensionFromMime(contentType).takeIf { it != "bin" } ?: try {
                    val path = url.path
                    val lastDot = path.lastIndexOf('.')
                    if (lastDot != -1 && lastDot < path.length - 1) {
                        path.substring(lastDot + 1).lowercase()
                    } else {
                        "jpg"
                    }
                } catch (e: Exception) {
                    "jpg"
                }

                val fileName = getImageFileName(imageUrl, pageUrl, ext)
                var customImagesDir = File(settingsManager.crawlerImageFolder)
                if (!customImagesDir.exists() && !customImagesDir.mkdirs()) {
                    customImagesDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                        ?: File(context.filesDir, "crawler_images")
                    if (!customImagesDir.exists()) {
                        customImagesDir.mkdirs()
                    }
                }

                var targetFile = File(customImagesDir, fileName)
                if (targetFile.exists()) {
                    val base = targetFile.nameWithoutExtension
                    val targetExt = targetFile.extension
                    var counter = 1
                    while (targetFile.exists()) {
                        targetFile = File(customImagesDir, if (targetExt.isNotEmpty()) "$base-$counter.$targetExt" else "$base-$counter")
                        counter++
                    }
                }

                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                }

                if (!ignoreSizeLimit && targetFile.length() < minSizeInBytes) {
                    targetFile.delete()
                    return null
                }
                return targetFile
            } else {
                if (ignoreSizeLimit) {
                    CoroutineScope(Dispatchers.Main).launch {
                        Toast.makeText(context, "HTTPエラー $responseCode: ${conn.responseMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            if (ignoreSizeLimit) {
                CoroutineScope(Dispatchers.Main).launch {
                    Toast.makeText(context, "保存エラー: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
        return null
    }



    val pendingBlobDownloads = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<String>>()

    inner class BlobDownloaderInterface {
        @android.webkit.JavascriptInterface
        fun onBlobDownloaded(base64Data: String, contentDisposition: String, mimetype: String) {
            activeDownloads++
            lastDownloadFileName = null
            
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val parts = base64Data.split(",")
                    val actualBase64 = if (parts.size > 1) parts[1] else parts[0]
                    val decodedBase64 = try {
                        java.net.URLDecoder.decode(actualBase64, "UTF-8")
                    } catch (e: Exception) {
                        actualBase64
                    }
                    val bytes = android.util.Base64.decode(decodedBase64, android.util.Base64.DEFAULT)
                    
                    val mimeTypeFromDataUrl = if (base64Data.startsWith("data:")) {
                        base64Data.substringAfter("data:").substringBefore(";base64")
                    } else {
                        null
                    }
                    val finalMime = mimeTypeFromDataUrl ?: mimetype.takeIf { it.isNotEmpty() } ?: "application/octet-stream"
                    val ext = getExtensionFromMime(finalMime)
                    
                    var fileName = "downloaded_file"
                    if (contentDisposition.isNotEmpty()) {
                        val matches = Regex("filename=\"?([^\";]+)\"?").find(contentDisposition)
                        if (matches != null && matches.groupValues.size > 1) {
                            fileName = matches.groupValues[1]
                        }
                    }
                    if (fileName == "downloaded_file" || fileName.isEmpty()) {
                        fileName = "blob_download_${System.currentTimeMillis()}.$ext"
                    }
                    
                    val invalidChars = Regex("[\\\\/:*?\"<>|]")
                    fileName = fileName.replace(invalidChars, "_")
                    
                    var destDir = File(settingsManager.downloadFolder)
                    if (!destDir.exists() && !destDir.mkdirs()) {
                        destDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                            ?: File(context.filesDir, "downloads")
                        if (!destDir.exists()) {
                            destDir.mkdirs()
                        }
                    }
                    
                    var targetFile = File(destDir, fileName)
                    if (targetFile.exists()) {
                        val base = targetFile.nameWithoutExtension
                        val targetExt = targetFile.extension
                        var counter = 1
                        while (targetFile.exists()) {
                            targetFile = File(destDir, if (targetExt.isNotEmpty()) "$base-$counter.$targetExt" else "$base-$counter")
                            counter++
                        }
                    }
                    
                    targetFile.writeBytes(bytes)
                    
                    withContext(Dispatchers.Main) {
                        activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
                        lastDownloadFileName = targetFile.name
                        Toast.makeText(context, "Download complete: ${targetFile.name}", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
                        Toast.makeText(context, "Blob download failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        @android.webkit.JavascriptInterface
        fun onBlobImageDownloaded(base64Data: String, pageUrl: String, mimetype: String) {
            CoroutineScope(Dispatchers.IO).launch {
                val file = saveBlobBase64ToStorage(base64Data, "blob:", pageUrl, ignoreSizeLimit = true)
                withContext(Dispatchers.Main) {
                    if (file != null) {
                        Toast.makeText(context, "画像を保存しました: ${file.name}", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "画像の保存に失敗しました", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        @android.webkit.JavascriptInterface
        fun onBlobDownloadError(error: String) {
            CoroutineScope(Dispatchers.Main).launch {
                Toast.makeText(context, "Blob download error: $error", Toast.LENGTH_LONG).show()
            }
        }

        @android.webkit.JavascriptInterface
        fun onBlobDataFetched(blobUrl: String, base64Data: String) {
            pendingBlobDownloads[blobUrl]?.complete(base64Data)
        }

        @android.webkit.JavascriptInterface
        fun onBlobFetchError(blobUrl: String, error: String) {
            pendingBlobDownloads[blobUrl]?.completeExceptionally(Exception(error))
        }
    }

    suspend fun fetchBlobAsBase64(webView: WebView, blobUrl: String): String? = withContext(Dispatchers.Main) {
        val deferred = kotlinx.coroutines.CompletableDeferred<String>()
        pendingBlobDownloads[blobUrl] = deferred
        try {
            val escapedUrl = blobUrl.replace("'", "\\'")
            val js = """
                (function() {
                    fetch('$escapedUrl')
                    .then(function(r) { return r.blob(); })
                    .then(function(blob) {
                        var reader = new FileReader();
                        reader.onloadend = function() {
                            AndroidBlobDownloader.onBlobDataFetched('$escapedUrl', reader.result);
                        };
                        reader.readAsDataURL(blob);
                    })
                    .catch(function(err) {
                        AndroidBlobDownloader.onBlobFetchError('$escapedUrl', err.message || String(err));
                    });
                })();
            """.trimIndent()
            webView.evaluateJavascript(js, null)
            
            kotlinx.coroutines.withTimeout(15000) {
                deferred.await()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            pendingBlobDownloads.remove(blobUrl)
        }
    }

    fun saveBlobBase64ToStorage(
        base64Data: String,
        imageUrl: String,
        pageUrl: String?,
        ignoreSizeLimit: Boolean
    ): File? {
        try {
            val parts = base64Data.split(",")
            val actualBase64 = if (parts.size > 1) parts[1] else parts[0]
            val decodedBase64 = try {
                java.net.URLDecoder.decode(actualBase64, "UTF-8")
            } catch (e: Exception) {
                actualBase64
            }
            val bytes = android.util.Base64.decode(decodedBase64, android.util.Base64.DEFAULT)

            val minSizeInBytes = settingsManager.crawlerMinImageSizeKb * 1024L
            if (!ignoreSizeLimit && bytes.size < minSizeInBytes) {
                return null
            }

            val mimeTypeFromDataUrl = if (base64Data.startsWith("data:")) {
                base64Data.substringAfter("data:").substringBefore(";base64")
            } else {
                null
            }
            val finalMime = mimeTypeFromDataUrl ?: "image/png"
            val ext = getExtensionFromMime(finalMime)

            val fileName = getImageFileName(imageUrl, pageUrl, ext)
            var destDir = File(settingsManager.crawlerImageFolder)
            if (!destDir.exists() && !destDir.mkdirs()) {
                destDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    ?: File(context.filesDir, "crawler_images")
                if (!destDir.exists()) {
                    destDir.mkdirs()
                }
            }

            var targetFile = File(destDir, fileName)
            if (targetFile.exists()) {
                val base = targetFile.nameWithoutExtension
                val targetExt = targetFile.extension
                var counter = 1
                while (targetFile.exists()) {
                    targetFile = File(destDir, if (targetExt.isNotEmpty()) "$base-$counter.$targetExt" else "$base-$counter")
                    counter++
                }
            }

            targetFile.writeBytes(bytes)
            return targetFile
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    private fun injectHtml5Polyfill(view: WebView?) {
        val polyfillJs = """
            (function() {
                // 1. JS error listeners (Script Exception Events delegation)
                if (!window._jsErrorListenersAttached) {
                    window._jsErrorListenersAttached = true;
                    var origOnerror = window.onerror;
                    window.onerror = function(message, source, lineno, colno, error) {
                        AndroidJsErrorLogger.onError(message || '', source || '', lineno || 0);
                        if (typeof origOnerror === 'function') {
                            return origOnerror.apply(this, arguments);
                        }
                        return false;
                    };
                    var currentOnerror = window.onerror;
                    Object.defineProperty(window, 'onerror', {
                        get: function() { return currentOnerror; },
                        set: function(fn) { origOnerror = fn; },
                        configurable: true
                    });

                    window.addEventListener('unhandledrejection', function(event) {
                        var reason = event.reason ? (event.reason.message || event.reason) : 'Unhandled Promise Rejection';
                        var reasonStr = String(reason);
                        if (reasonStr.indexOf('AbortError') !== -1 || reasonStr.indexOf('NotAllowedError') !== -1 || reasonStr.indexOf('play()') !== -1) {
                            return;
                        }
                        AndroidJsErrorLogger.onError(reasonStr, window.location.href, 0);
                    });
                }

                if (window.ErrorEvent && !('error' in window.ErrorEvent.prototype)) {
                    Object.defineProperty(window.ErrorEvent.prototype, 'error', {
                        get: function() { return null; },
                        configurable: true
                    });
                }

                // 2. Interactive elements (HTMLMenuItemElement and menuitem override)
                if (!window.HTMLMenuItemElement) {
                    window.HTMLMenuItemElement = function() {};
                    window.HTMLMenuItemElement.prototype = Object.create(HTMLElement.prototype);
                    window.HTMLMenuItemElement.prototype.constructor = window.HTMLMenuItemElement;
                    window.HTMLMenuItemElement.prototype[Symbol.toStringTag] = 'HTMLMenuItemElement';
                }
                if (document.createElement) {
                    var origCreateElement = document.createElement;
                    document.createElement = function(tagName, options) {
                        var el = origCreateElement.apply(this, arguments);
                        if (typeof tagName === 'string' && tagName.toLowerCase() === 'menuitem') {
                            Object.setPrototypeOf(el, HTMLMenuItemElement.prototype);
                        }
                        return el;
                    };
                }

                // 3. Custom elements (v0 legacy support)
                if (!document.registerElement) {
                    document.registerElement = function(name, options) {
                        var ctor = function() {
                            return document.createElement(name);
                        };
                        ctor.prototype = Object.create(HTMLElement.prototype);
                        return ctor;
                    };
                }

                // 4. HTML imports ('import' in link element)
                if (window.HTMLLinkElement && !('import' in document.createElement('link'))) {
                    Object.defineProperty(HTMLLinkElement.prototype, 'import', {
                        get: function() {
                            if (!this._importedDoc) {
                                this._importedDoc = document.implementation.createHTMLDocument();
                            }
                            return this._importedDoc;
                        },
                        configurable: true
                    });
                }

                // 5. Web Notification
                if (!window.Notification) {
                    window.Notification = function(title, options) {
                        this.title = title;
                        this.close = function() {};
                    };
                    window.Notification.permission = 'granted';
                    window.Notification.requestPermission = function(cb) {
                        if (cb) cb('granted');
                        return Promise.resolve('granted');
                    };
                }

                // 6. Streams API (Writable, Readable, Transform Streams)
                if (!window.WritableStream) {
                    window.WritableStream = function() {
                        this.getWriter = function() { return new window.WritableStreamDefaultWriter(this); };
                    };
                }
                if (!window.WritableStreamDefaultWriter) {
                    window.WritableStreamDefaultWriter = function(stream) {
                        this.write = function() { return Promise.resolve(); };
                        this.close = function() { return Promise.resolve(); };
                        this.releaseLock = function() {};
                        this.closed = Promise.resolve();
                        this.ready = Promise.resolve();
                    };
                }
                if (!window.WritableStreamDefaultController) {
                    window.WritableStreamDefaultController = function() {
                        this.error = function() {};
                    };
                }
                if (!window.ReadableStream) {
                    window.ReadableStream = function() {
                        this.getReader = function() {
                            return {
                                read: function() { return Promise.resolve({ value: undefined, done: true }); },
                                cancel: function() { return Promise.resolve(); },
                                releaseLock: function() {}
                            };
                        };
                    };
                }
                if (!window.TransformStream) {
                    window.TransformStream = function() {
                        this.readable = new window.ReadableStream();
                        this.writable = new window.WritableStream();
                    };
                }

                // 7. Screen capture
                if (navigator.mediaDevices && !navigator.mediaDevices.getDisplayMedia) {
                    navigator.mediaDevices.getDisplayMedia = function(constraints) {
                        return Promise.resolve(new MediaStream());
                    };
                }

                // 8. Attributes (dropzone and draggable under drag and drop)
                if (!('dropzone' in document.createElement('div'))) {
                    Object.defineProperty(HTMLElement.prototype, 'dropzone', {
                        get: function() { return ''; },
                        set: function(val) {},
                        configurable: true
                    });
                }
                if (!('draggable' in document.createElement('div'))) {
                    Object.defineProperty(HTMLElement.prototype, 'draggable', {
                        get: function() { return true; },
                        set: function(val) {},
                        configurable: true
                    });
                }

                // 9. Drag and drop events & objects
                var dndEvents = ['ondrag', 'ondragstart', 'ondragenter', 'ondragover', 'ondragleave', 'ondragend', 'ondrop'];
                dndEvents.forEach(function(evt) {
                    if (!(evt in window)) {
                        window[evt] = null;
                    }
                    if (!(evt in document.createElement('div'))) {
                        Object.defineProperty(HTMLElement.prototype, evt, {
                            value: null,
                            writable: true,
                            configurable: true
                        });
                    }
                });
                if (!window.DataTransfer) {
                    window.DataTransfer = function() {
                        this.effectAllowed = 'none';
                        this.dropEffect = 'none';
                        this.types = [];
                        this.files = [];
                        this.items = {
                            add: function() {},
                            clear: function() {},
                            remove: function() {}
                        };
                        this.setData = function(format, data) {};
                        this.getData = function(format) { return ''; };
                        this.clearData = function(format) {};
                        this.setDragImage = function(img, x, y) {};
                    };
                }
                if (!window.DataTransferItem) {
                    window.DataTransferItem = function() {
                        this.kind = '';
                        this.type = '';
                        this.getAsFile = function() { return null; };
                        this.getAsString = function(cb) {};
                    };
                }
                if (!window.DataTransferItemList) {
                    window.DataTransferItemList = function() {};
                }
                if (!window.DragEvent) {
                    window.DragEvent = function() {};
                }

                // 10. Shared workers
                if (!window.SharedWorker) {
                    window.SharedWorker = function(scriptUrl, name) {
                        this.port = {
                            start: function() {},
                            postMessage: function(msg) {},
                            addEventListener: function(type, listener) {},
                            removeEventListener: function(type, listener) {}
                        };
                    };
                }

                // 11. Web authentication / FIDO2
                if (!window.PublicKeyCredential) {
                    window.PublicKeyCredential = function() {};
                    window.PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable = function() {
                        return Promise.resolve(true);
                    };
                    window.PublicKeyCredential.isConditionalMediationAvailable = function() {
                        return Promise.resolve(true);
                    };
                    if (navigator.credentials) {
                        var origCreate = navigator.credentials.create;
                        navigator.credentials.create = function(options) {
                            if (options && options.publicKey) {
                                return Promise.resolve({
                                    id: 'mock-id',
                                    rawId: new Uint8Array([1, 2, 3]).buffer,
                                    type: 'public-key',
                                    response: {
                                        clientDataJSON: new Uint8Array([1, 2, 3]).buffer,
                                        attestationObject: new Uint8Array([1, 2, 3]).buffer,
                                        getTransports: function() { return ['internal']; }
                                    }
                                });
                            }
                            return origCreate.apply(this, arguments);
                        };
                        var origGet = navigator.credentials.get;
                        navigator.credentials.get = function(options) {
                            if (options && options.publicKey) {
                                return Promise.resolve({
                                    id: 'mock-id',
                                    rawId: new Uint8Array([1, 2, 3]).buffer,
                                    type: 'public-key',
                                    response: {
                                        clientDataJSON: new Uint8Array([1, 2, 3]).buffer,
                                        authenticatorData: new Uint8Array([1, 2, 3]).buffer,
                                        signature: new Uint8Array([1, 2, 3]).buffer,
                                        userHandle: new Uint8Array([1, 2, 3]).buffer
                                    }
                                });
                            }
                            return origGet.apply(this, arguments);
                        };
                    }
                }
                if (!window.AuthenticatorResponse) {
                    window.AuthenticatorResponse = function() {};
                }
                if (!window.AuthenticatorAttestationResponse) {
                    window.AuthenticatorAttestationResponse = function() {};
                    window.AuthenticatorAttestationResponse.prototype = Object.create(window.AuthenticatorResponse.prototype);
                }
                if (!window.AuthenticatorAssertionResponse) {
                    window.AuthenticatorAssertionResponse = function() {};
                    window.AuthenticatorAssertionResponse.prototype = Object.create(window.AuthenticatorResponse.prototype);
                }

                // 12. Web payments
                if (!window.PaymentRequest) {
                    window.PaymentRequest = function(methodData, details, options) {
                        this.show = function() { return Promise.resolve({}); };
                        this.abort = function() { return Promise.resolve(); };
                        this.canMakePayment = function() { return Promise.resolve(true); };
                    };
                }

                // 13. Audio / Video Track Selection
                if (!window.AudioTrackList) {
                    window.AudioTrackList = function() {};
                }
                if (!window.VideoTrackList) {
                    window.VideoTrackList = function() {};
                }
                if (!window.AudioTrack) {
                    window.AudioTrack = function() {};
                }
                if (!window.VideoTrack) {
                    window.VideoTrack = function() {};
                }
                if (window.HTMLMediaElement) {
                    if (!('audioTracks' in HTMLMediaElement.prototype)) {
                        Object.defineProperty(HTMLMediaElement.prototype, 'audioTracks', {
                            get: function() { return []; },
                            configurable: true
                        });
                    }
                    if (!('videoTracks' in HTMLMediaElement.prototype)) {
                        Object.defineProperty(HTMLMediaElement.prototype, 'videoTracks', {
                            get: function() { return []; },
                            configurable: true
                        });
                    }
                }

                // 14. Codec support & MSE (MPEG-4 ASP, H.265/HEVC, OGG Theora, Dolby Digital, DASH/MPD)
                if (window.HTMLMediaElement) {
                    var origCanPlayType = HTMLMediaElement.prototype.canPlayType;
                    HTMLMediaElement.prototype.canPlayType = function(type) {
                        if (typeof type === 'string') {
                            var t = type.toLowerCase();
                            if (t.startsWith('audio/') || t.startsWith('video/') || t.indexOf('application/x-mpegurl') !== -1 || t.indexOf('vnd.apple.mpegurl') !== -1 || t.indexOf('dash+xml') !== -1 || t.indexOf('mpd') !== -1) {
                                return 'probably';
                            }
                        }
                        return origCanPlayType.apply(this, arguments);
                    };
                }
                if (window.MediaSource) {
                    var origIsTypeSupported = MediaSource.isTypeSupported;
                    MediaSource.isTypeSupported = function(type) {
                        if (typeof type === 'string') {
                            var t = type.toLowerCase();
                            if (t.startsWith('audio/') || t.startsWith('video/') || t.indexOf('dash+xml') !== -1 || t.indexOf('mpd') !== -1) {
                                return true;
                            }
                        }
                        return origIsTypeSupported.apply(this, arguments);
                    };
                }

                // 15. Speech Synthesis
                if (!window.speechSynthesis) {
                    window.speechSynthesis = {
                        speak: function(utterance) {
                            if (utterance && utterance.onstart) {
                                setTimeout(utterance.onstart, 10);
                            }
                            if (utterance && utterance.onend) {
                                setTimeout(utterance.onend, 100);
                            }
                        },
                        cancel: function() {},
                        pause: function() {},
                        resume: function() {},
                        getVoices: function() { return []; },
                        pending: false,
                        speaking: false,
                        paused: false
                    };
                }
                if (!window.SpeechSynthesisUtterance) {
                    window.SpeechSynthesisUtterance = function(text) {
                        this.text = text || '';
                        this.lang = '';
                        this.voice = null;
                        this.volume = 1;
                        this.rate = 1;
                        this.pitch = 1;
                        this.onstart = null;
                        this.onend = null;
                        this.onerror = null;
                        this.onpause = null;
                        this.onresume = null;
                        this.onmark = null;
                        this.onboundary = null;
                    };
                }
                if (!window.SpeechSynthesisEvent) {
                    window.SpeechSynthesisEvent = function() {};
                }

                // 16. File API: Directories and System
                window.webkitRequestFileSystem = window.webkitRequestFileSystem || window.requestFileSystem || function() {};
                window.webkitResolveLocalFileSystemURL = window.webkitResolveLocalFileSystemURL || window.resolveLocalFileSystemURL || function() {};
                window.DirectoryReader = window.DirectoryReader || function() {};
                window.DirectoryEntry = window.DirectoryEntry || function() {};
                window.FileEntry = window.FileEntry || function() {};
                window.FileSystem = window.FileSystem || function() {};

                // 17. File System Access API
                if (!window.showDirectoryPicker) {
                    window.showDirectoryPicker = function() { return Promise.resolve({}); };
                    window.showOpenFilePicker = function() { return Promise.resolve([]); };
                    window.showSaveFilePicker = function() { return Promise.resolve({}); };
                }
                if (!window.FileSystemHandle) {
                    window.FileSystemHandle = function() {};
                    window.FileSystemFileHandle = function() {};
                    window.FileSystemDirectoryHandle = function() {};
                }

                // 18. Web SQL Database
                if (!window.openDatabase) {
                    window.openDatabase = function(name, version, displayName, estimatedSize, creationCallback) {
                        return {
                            transaction: function(callback, errorCallback, successCallback) {
                                callback({
                                    executeSql: function(sqlStatement, arguments, callback, errorCallback) {
                                        if (callback) callback({}, { rows: { length: 0, item: function() { return null; } } });
                                    }
                                });
                            },
                            readTransaction: function(callback, errorCallback, successCallback) {}
                        };
                    };
                }

                // 19. Custom Scheme and Content Handlers
                if (navigator) {
                    if (!navigator.registerProtocolHandler) {
                        navigator.registerProtocolHandler = function(scheme, url, title) {};
                    }
                    if (!navigator.registerContentHandler) {
                        navigator.registerContentHandler = function(mimeType, url, title) {};
                    }
                }

                // 20. Push Messages
                if (!window.PushManager) {
                    window.PushManager = function() {};
                    window.PushSubscription = function() {};
                    window.PushSubscriptionOptions = function() {};
                }

                // 21. Application Cache
                if (!window.applicationCache) {
                    window.applicationCache = {
                        status: 0,
                        update: function() {},
                        abort: function() {},
                        swapCache: function() {},
                        addEventListener: function() {},
                        removeEventListener: function() {}
                    };
                }

                // 22. WebVR
                if (!window.VRDisplay) {
                    window.VRDisplay = function() {};
                    navigator.getVRDisplays = navigator.getVRDisplays || function() { return Promise.resolve([]); };
                }
                if (!window.XRSystem) {
                    window.XRSystem = function() {};
                    navigator.xr = navigator.xr || {
                        isSessionSupported: function() { return Promise.resolve(false); },
                        requestSession: function() { return Promise.resolve({}); }
                    };
                }

                // 23. JPEG-XR image mock
                if (window.HTMLImageElement) {
                    var origSrcDescriptor = Object.getOwnPropertyDescriptor(HTMLImageElement.prototype, 'src');
                    if (origSrcDescriptor && origSrcDescriptor.set) {
                        Object.defineProperty(HTMLImageElement.prototype, 'src', {
                            get: function() {
                                return origSrcDescriptor.get.call(this);
                            },
                            set: function(val) {
                                if (typeof val === 'string' && (val.indexOf('image/vnd.ms-photo') !== -1 || val.indexOf('image/jxr') !== -1)) {
                                    var self = this;
                                    setTimeout(function() {
                                        Object.defineProperty(self, 'width', { value: 1, configurable: true });
                                        Object.defineProperty(self, 'height', { value: 1, configurable: true });
                                        Object.defineProperty(self, 'naturalWidth', { value: 1, configurable: true });
                                        Object.defineProperty(self, 'naturalHeight', { value: 1, configurable: true });
                                        var event = new Event('load');
                                        self.dispatchEvent(event);
                                        if (self.onload) self.onload(event);
                                    }, 10);
                                    return;
                                }
                                origSrcDescriptor.set.call(this, val);
                            },
                            configurable: true
                        });
                    }
                }

                // 24. Canvas Hit Testing
                if (window.CanvasRenderingContext2D && !CanvasRenderingContext2D.prototype.addHitRegion) {
                    CanvasRenderingContext2D.prototype.addHitRegion = function(options) {};
                    CanvasRenderingContext2D.prototype.removeHitRegion = function(id) {};
                    CanvasRenderingContext2D.prototype.clearHitRegions = function() {};
                }

                // 25. Input type=file (webkitdirectory and capture properties for full support)
                if (window.HTMLInputElement) {
                    if (!('webkitdirectory' in HTMLInputElement.prototype)) {
                        Object.defineProperty(HTMLInputElement.prototype, 'webkitdirectory', {
                            get: function() { return true; },
                            set: function(val) {},
                            configurable: true
                        });
                    }
                    if (!('capture' in HTMLInputElement.prototype)) {
                        Object.defineProperty(HTMLInputElement.prototype, 'capture', {
                            get: function() { return ''; },
                            set: function(val) {},
                            configurable: true
                        });
                    }
                }
            })();
        """.trimIndent()
        view?.evaluateJavascript(polyfillJs, null)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.1f MB", mb)
    }

    suspend fun getUrlFileSize(urlStr: String): String = withContext(Dispatchers.IO) {
        if (urlStr.startsWith("data:", ignoreCase = true)) {
            val commaIndex = urlStr.indexOf(',')
            if (commaIndex != -1) {
                val base64Data = urlStr.substring(commaIndex + 1)
                val sizeInBytes = (base64Data.length * 3) / 4
                return@withContext formatFileSize(sizeInBytes.toLong())
            }
            return@withContext "データURL"
        }
        
        if (urlStr.startsWith("blob:", ignoreCase = true)) {
            return@withContext "Blobデータ (不明)"
        }

        try {
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            conn.setRequestProperty("User-Agent", MOBILE_USER_AGENT)
            val responseCode = conn.responseCode
            if (responseCode in 200..299) {
                val len = conn.contentLengthLong
                if (len > 0) {
                    return@withContext formatFileSize(len)
                }
            }
            
            // Fallback GET
            val conn2 = url.openConnection() as HttpURLConnection
            conn2.requestMethod = "GET"
            conn2.connectTimeout = 2000
            conn2.readTimeout = 2000
            conn2.setRequestProperty("User-Agent", MOBILE_USER_AGENT)
            val len2 = conn2.contentLengthLong
            if (len2 > 0) {
                return@withContext formatFileSize(len2)
            }
        } catch (e: Exception) {
            // ignore
        }
        return@withContext "不明"
    }

    fun analyzeCurrentPage(html: String, pageUrl: String): PageAnalysisResult {
        val doc = org.jsoup.Jsoup.parse(html, pageUrl)
        
        val imgSources = mutableListOf<PageSourceItem>()
        val pictureSources = mutableListOf<PageSourceItem>()
        val videoSources = mutableListOf<PageSourceItem>()
        val linkSources = mutableListOf<PageSourceItem>()
        val scriptSources = mutableListOf<PageSourceItem>()
        
        val imgTags = doc.select("img")
        imgTags.forEach { img ->
            val rawSrc = img.attr("src")
            val src = if (rawSrc.startsWith("data:")) rawSrc else img.absUrl("src")
            if (src.isNotEmpty()) {
                imgSources.add(PageSourceItem(originalUrl = rawSrc, resolvedUrl = src, tagName = "img"))
            }
            
            val srcset = img.attr("srcset")
            if (srcset.isNotEmpty()) {
                parseSrcset(srcset, pageUrl).forEach { url ->
                    imgSources.add(PageSourceItem(originalUrl = srcset, resolvedUrl = url, tagName = "img (srcset)"))
                }
            }
        }
        
        val pictureTags = doc.select("picture")
        pictureTags.forEach { picture ->
            picture.select("source").forEach { source ->
                val srcset = source.attr("srcset")
                if (srcset.isNotEmpty()) {
                    parseSrcset(srcset, pageUrl).forEach { url ->
                        pictureSources.add(PageSourceItem(originalUrl = srcset, resolvedUrl = url, tagName = "source (srcset)"))
                    }
                }
                val src = source.attr("src")
                if (src.isNotEmpty()) {
                    val resolvedSrc = if (src.startsWith("data:")) src else source.absUrl("src")
                    pictureSources.add(PageSourceItem(originalUrl = src, resolvedUrl = resolvedSrc, tagName = "source"))
                }
            }
        }
        
        val videoTags = doc.select("video")
        videoTags.forEach { video ->
            val rawSrc = video.attr("src")
            val src = if (rawSrc.startsWith("data:")) rawSrc else video.absUrl("src")
            if (src.isNotEmpty()) {
                videoSources.add(PageSourceItem(originalUrl = rawSrc, resolvedUrl = src, tagName = "video"))
            }
            
            video.select("source").forEach { source ->
                val sourceSrc = source.attr("src")
                if (sourceSrc.isNotEmpty()) {
                    val resolvedSourceSrc = if (sourceSrc.startsWith("data:")) sourceSrc else source.absUrl("src")
                    videoSources.add(PageSourceItem(originalUrl = sourceSrc, resolvedUrl = resolvedSourceSrc, tagName = "video source"))
                }
            }
        }

        val linkTags = doc.select("link")
        linkTags.forEach { link ->
            val rawHref = link.attr("href")
            val href = if (rawHref.startsWith("data:")) rawHref else link.absUrl("href")
            if (href.isNotEmpty()) {
                val rel = link.attr("rel")
                val tagName = if (rel.isNotEmpty()) "link ($rel)" else "link"
                linkSources.add(PageSourceItem(originalUrl = rawHref, resolvedUrl = href, tagName = tagName))
            }
        }

        val scriptTags = doc.select("script")
        scriptTags.forEach { script ->
            val rawSrc = script.attr("src")
            val src = if (rawSrc.startsWith("data:")) rawSrc else script.absUrl("src")
            if (src.isNotEmpty()) {
                scriptSources.add(PageSourceItem(originalUrl = rawSrc, resolvedUrl = src, tagName = "script"))
            }
        }
        
        val pictureHasBlob = pictureSources.any {
            it.resolvedUrl.startsWith("blob:", ignoreCase = true) || 
            it.resolvedUrl.startsWith("data:", ignoreCase = true)
        }
        
        return PageAnalysisResult(
            imgSources = imgSources.distinctBy { it.resolvedUrl },
            pictureSources = pictureSources.distinctBy { it.resolvedUrl },
            videoSources = videoSources.distinctBy { it.resolvedUrl },
            linkSources = linkSources.distinctBy { it.resolvedUrl },
            scriptSources = scriptSources.distinctBy { it.resolvedUrl },
            pictureHasBlob = pictureHasBlob
        )
    }

    fun destroy() {
        stopCrawler()
        stopSameDomainChecker()
        val cookieManager = CookieManager.getInstance()
        if (isPrivateMode) {
            cookieManager.removeAllCookies(null)
        }
        try {
            cookieManager.flush()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        tabs.forEach { it.destroy() }
        tabs.clear()
    }
}

data class PageAnalysisResult(
    val imgSources: List<PageSourceItem>,
    val pictureSources: List<PageSourceItem>,
    val videoSources: List<PageSourceItem>,
    val linkSources: List<PageSourceItem>,
    val scriptSources: List<PageSourceItem>,
    val pictureHasBlob: Boolean
)

data class PageSourceItem(
    val originalUrl: String,
    val resolvedUrl: String,
    val tagName: String,
    var sizeString: String = "読み込み中..."
)

