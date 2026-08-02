package com.jiro.visualbrowser.core.state

import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import com.jiro.visualbrowser.ImageLongClickInfo

/**
 * createWebView
 *
 * 目的: 新規 WebView インスタンスを生成し、Cookie マネージャ、WebSettings、JavascriptInterface、
 * および長押し画像ハンドラーなどを構成します。また、分割定義された WebViewClient と WebChromeClient を適用します。
 *
 * @param url ロード対象のURL
 * @param isDesktop デスクトップ表示モードで起動するかどうかのフラグ
 * @return 構成済みの WebView オブジェクト
 */
fun BrowserStateManager.createWebView(url: String, isDesktop: Boolean = false): WebView {
    return WebView(context).apply {
        tag = isDesktop
        layoutParams = android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        )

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

            userAgentString = if (isDesktop) BrowserStateManager.DESKTOP_USER_AGENT else BrowserStateManager.MOBILE_USER_AGENT
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
        }

        addJavascriptInterface(BlobDownloaderInterface(this@createWebView), "AndroidBlobDownloader")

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

        webViewClient = createCustomWebViewClient()
        webChromeClient = createCustomWebChromeClient()

        setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
            if (downloadUrl.startsWith("blob:", ignoreCase = true)) {
                val js = """
                    (function() {
                        var xhr = new XMLHttpRequest();
                        xhr.open('GET', '$downloadUrl', true);
                        xhr.responseType = 'blob';
                        xhr.onload = function(e) {
                            if (this.status == 200) {
                                var blob = this.response;
                                var reader = new FileReader();
                                reader.onloadend = function() {
                                    AndroidBlobDownloader.onBlobDownloaded(reader.result, '$contentDisposition', '$mimetype');
                                };
                                reader.readAsDataURL(blob);
                            }
                        };
                        xhr.onerror = function(err) {
                            AndroidBlobDownloader.onBlobDownloadError(err.message || String(err));
                        };
                        xhr.send();
                    })();
                """.trimIndent()
                evaluateJavascript(js, null)
            } else {
                downloadFile(
                    context = context,
                    url = downloadUrl,
                    userAgent = userAgent,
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
