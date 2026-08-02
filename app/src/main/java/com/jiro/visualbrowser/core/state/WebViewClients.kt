package com.jiro.visualbrowser.core.state

import android.graphics.Bitmap
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.jiro.visualbrowser.BrowserTab

/**
 * findTabForWebView
 *
 * 目的: 与えられた WebView インスタンスを保持している BrowserTab を tabs リストから検索して返します。
 *
 * @param webView 検索キーとなる WebView オブジェクト
 * @return 合致する BrowserTab（見つからない場合は null）
 */
fun BrowserStateManager.findTabForWebView(webView: WebView): BrowserTab? {
    return tabs.find { it.webView === webView }
}

/**
 * injectHtml5Polyfill
 *
 * 目的: WebView内にHTML5メディア要素（video）を自動再生・自動一時停止するための JS ポリフィルスクリプトを注入します。
 *
 * @param view 注入対象の WebView
 */
fun BrowserStateManager.injectHtml5Polyfill(view: WebView?) {
    val polyfillJs = """
        (function() {
            const originalPlay = HTMLMediaElement.prototype.play;
            HTMLMediaElement.prototype.play = function() {
                this.muted = true;
                this.setAttribute('playsinline', 'true');
                this.setAttribute('webkit-playsinline', 'true');
                return originalPlay.apply(this, arguments);
            };
            
            function processVideos() {
                const videos = document.querySelectorAll('video');
                videos.forEach(function(video) {
                    video.muted = true;
                    video.setAttribute('playsinline', 'true');
                    video.setAttribute('webkit-playsinline', 'true');
                    
                    const observer = new IntersectionObserver(function(entries) {
                        entries.forEach(function(entry) {
                            if (entry.isIntersecting) {
                                if (video.paused && video.dataset.autoPaused) {
                                    video.play().catch(function(e){});
                                    delete video.dataset.autoPaused;
                                }
                            } else {
                                if (!video.paused) {
                                    video.pause();
                                    video.dataset.autoPaused = 'true';
                                }
                            }
                        });
                    }, { threshold: 0.1 });
                    
                    if (!video.dataset.observerBound) {
                        observer.observe(video);
                        video.dataset.observerBound = 'true';
                    }
                    
                    if (video.paused && !video.dataset.autoPaused) {
                        video.play().catch(function(e){});
                    }
                });
            }
            
            const observer = new MutationObserver(function(mutations) {
                processVideos();
            });
            observer.observe(document.body, { childList: true, subtree: true });
            
            document.addEventListener('visibilitychange', function() {
                const videos = document.querySelectorAll('video');
                videos.forEach(function(video) {
                    if (document.hidden) {
                        if (!video.paused) {
                            video.pause();
                            video.dataset.autoPaused = 'true';
                        }
                    } else {
                        if (video.paused && video.dataset.autoPaused) {
                            video.play().catch(function(e){});
                            delete video.dataset.autoPaused;
                        }
                    }
                });
            });
            setInterval(processVideos, 1000);
            processVideos();
        })();
    """.trimIndent()
    view?.evaluateJavascript(polyfillJs, null)
}

/**
 * createCustomWebViewClient
 *
 * 目的: ブラウザ独自の WebViewClient 匿名インスタンスを作成します。
 * ページ読込の開始/終了フック、User-Agent 永続化のための JS 注入、および新タブ転送フック等を含みます。
 *
 * @return カスタム WebViewClient オブジェクト
 */
fun BrowserStateManager.createCustomWebViewClient(): WebViewClient {
    return object : WebViewClient() {
        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            findTabForWebView(view ?: return)?.let { tab ->
                tab.canGoBack = view.canGoBack()
                tab.canGoForward = view.canGoForward()
            }
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            url?.let {
                findTabForWebView(view ?: return)?.let { tab ->
                    tab.url = it
                    tab.isLoading = true
                    tab.canGoBack = view.canGoBack()
                    tab.canGoForward = view.canGoForward()
                }
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            url?.let {
                findTabForWebView(view ?: return)?.let { tab ->
                    tab.url = it
                    tab.isLoading = false
                    tab.canGoBack = view.canGoBack()
                    tab.canGoForward = view.canGoForward()

                    val pageTitle = view.title ?: "Web Page"
                    tab.title = if (pageTitle.isNotEmpty()) pageTitle else it

                    if (!isPrivateMode && !tab.isCrawlerTab) {
                        dbHelper.addHistory(tab.title, it)
                    }

                    val currentUA = view.settings?.userAgentString ?: (if (tab.isDesktopMode) BrowserStateManager.DESKTOP_USER_AGENT else BrowserStateManager.MOBILE_USER_AGENT)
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
                                            { brand: 'Not A(Brand', version: '99' },
                                            { brand: 'Google Chrome', version: '120' },
                                            { brand: 'Chromium', version: '120' }
                                        ],
                                        mobile: false,
                                        platform: 'Windows'
                                    };
                                    
                                    navigator.userAgentData = {
                                        brands: mockUAData.brands,
                                        mobile: false,
                                        platform: 'Windows',
                                        getHighEntropyValues: function(hints) {
                                            return new Promise(function(resolve) {
                                                resolve({
                                                    brands: mockUAData.brands,
                                                    mobile: false,
                                                    platform: 'Windows',
                                                    platformVersion: '10.0.0',
                                                    architecture: 'x86',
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
                                } catch(e) {}
                            })();
                        """.trimIndent()
                        view.evaluateJavascript(spoofJs, null)
                    }

                    injectHtml5Polyfill(view)
                    tab.onPageFinishedCallback?.invoke(it)
                }
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url?.toString() ?: ""
            val currentTab = findTabForWebView(view ?: return false)
            if (url.isNotEmpty() && currentTab != null) {
                if (openInNewTabEnabled && request?.hasGesture() == true && request.isForMainFrame) {
                    val originDomainStr = getDomain(currentTab.url)
                    openTab(
                        url = url,
                        parentIsDesktop = currentTab.isDesktopMode,
                        selectTab = false,
                        openedFromLink = true,
                        originDomain = originDomainStr
                    )
                    return true
                }
            }
            return false
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            return null
        }
    }
}

/**
 * createCustomWebChromeClient
 *
 * 目的: ブラウザ独自の WebChromeClient 匿名インスタンスを作成します。
 * プログレス更新、タイトル受信、JSログ出力、位置情報、WebRTCカメラ許可、ファイル選択、および window.open ポップアップ転送を含みます。
 *
 * @return カスタム WebChromeClient オブジェクト
 */
fun BrowserStateManager.createCustomWebChromeClient(): WebChromeClient {
    return object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            findTabForWebView(view ?: return)?.let { tab ->
                tab.progress = newProgress
            }
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            title?.let {
                findTabForWebView(view ?: return)?.let { tab ->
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

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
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
}
