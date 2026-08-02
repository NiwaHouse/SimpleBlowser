package com.jiro.visualbrowser.plugin.crawler

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.webkit.WebView
import android.widget.Toast
import com.jiro.visualbrowser.BrowserTab
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.core.state.closeTab
import com.jiro.visualbrowser.core.state.downloadImageToStorage
import com.jiro.visualbrowser.core.state.saveBlobBase64ToStorage
import com.jiro.visualbrowser.core.state.openTab
import com.jiro.visualbrowser.core.state.fetchBlobAsBase64
import com.jiro.visualbrowser.core.state.openCrawlerTab
import com.jiro.visualbrowser.core.state.getExtensionFromMime
import com.jiro.visualbrowser.plugin.analyzer.getLinksFromWebView
import com.jiro.visualbrowser.plugin.analyzer.loadPageInTabAndAnalyze
import com.jiro.visualbrowser.plugin.analyzer.parseAnalysisJson
import com.jiro.visualbrowser.plugin.analyzer.executePageAnalysisJs
import com.jiro.visualbrowser.plugin.analyzer.PageAnalysisResult
import com.jiro.visualbrowser.data.CrawlerTask
import com.jiro.visualbrowser.data.CrawlerImage
import com.jiro.visualbrowser.data.BrowserDbHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * stopParameterizedCrawler
 *
 * 目的: 実行中のパラメータ巡回タスク（自動巡回）を安全にキャンセルして一時停止状態にします。
 */
fun BrowserStateManager.stopParameterizedCrawler() {
    isCrawlerRunning = false
    crawlerTaskId = null
    crawlerJob?.cancel()
    crawlerJob = null
}

/**
 * startParameterizedCrawler
 *
 * 目的: 指定されたタスクIDに基づいて、データベースからタスクを取得し、パラメータを順次置換しながら自動巡回を実行します。
 *
 * @param taskId 対象のタスクID
 * @param intervalMs 巡回時のページ遷移ウェイト間隔（ミリ秒）
 */
fun BrowserStateManager.startParameterizedCrawler(taskId: Long, intervalMs: Long) {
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
                                        .userAgent(BrowserStateManager.MOBILE_USER_AGENT)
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

/**
 * loadPageInTabOnly
 *
 * 目的: 指定されたクローラー専用タブでURLの読み込みを開始し、ロード完了コールバックが呼び出されるまで非同期に待機します。
 *
 * @param tab 対象のクローラータブ
 * @param url ロード対象のURL
 * @return 読み込み完了成否のブーリアン値
 */
suspend fun BrowserStateManager.loadPageInTabOnly(tab: BrowserTab, url: String): Boolean = withContext(Dispatchers.Main) {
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

/**
 * extractImageUrlsFromWebView
 *
 * 目的: 実行中WebViewに注入したJavaScriptを実行し、画面内にレンダリングされたすべての画像URL（img、picture sourceなど）を抽出します。
 *
 * @param webView 対象のWebView
 * @return 抽出された画像URLのリスト
 */
suspend fun BrowserStateManager.extractImageUrlsFromWebView(webView: WebView): List<String> = withContext(Dispatchers.Main) {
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

/**
 * checkImageSize
 *
 * 目的: クローラーが発見した画像URLのサイズ（Content-Length）が、保存対象の基準（200KB）以上であるかをHEADリクエストなどで確認します。
 *
 * @param imageUrl 画像のURL
 * @param pageUrl 参照元の親ページURL（Referer用）
 * @return 基準サイズ以上であれば true、それ以外は false
 */
suspend fun BrowserStateManager.checkImageSize(imageUrl: String, pageUrl: String?): Boolean = withContext(Dispatchers.IO) {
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
        conn.setRequestProperty("User-Agent", BrowserStateManager.MOBILE_USER_AGENT)
        val cookies = android.webkit.CookieManager.getInstance().getCookie(imageUrl)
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
            connGet.setRequestProperty("User-Agent", BrowserStateManager.MOBILE_USER_AGENT)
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

/**
 * downloadCrawlerImage
 *
 * 目的: クローラーが検出した画像を端末内のDownload/images/タスクIDフォルダに保存し、DBに画像のパス情報などを書き込みます。
 *
 * @param imageUrl 画像のURL
 * @param pageUrl 参照元親ページURL
 * @param taskId 自動巡回タスクID
 * @return 保存されたFileオブジェクト
 */
suspend fun BrowserStateManager.downloadCrawlerImage(imageUrl: String, pageUrl: String, taskId: Long): File? = withContext(Dispatchers.IO) {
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
            conn.setRequestProperty("User-Agent", BrowserStateManager.MOBILE_USER_AGENT)
            val cookies = android.webkit.CookieManager.getInstance().getCookie(imageUrl)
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

/**
 * captureWholePageScreenshot
 *
 * 目的: 自動巡回で画像が一切検出できなかった際、ページ全体の画面キャプチャ（スクリーンショット）を取得し、代替画像として保存します。
 *
 * @param tab クローラーが使用しているタブ
 * @param taskId クローラータスクID
 * @param currentNum 現在のステップ番号
 * @return 保存されたFileオブジェクト
 */
suspend fun BrowserStateManager.captureWholePageScreenshot(tab: BrowserTab, taskId: Long, currentNum: Int): File? = withContext(Dispatchers.Main) {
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

/**
 * saveErrorLogToDesktop
 *
 * 目的: 自動巡回中のエラーログを外部ストレージの Desktop/crawler_error_log.txt にタイムスタンプ付きで追記保存します。
 *
 * @param errorMsg エラーメッセージ
 */
fun BrowserStateManager.saveErrorLogToDesktop(errorMsg: String) {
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

/**
 * startCrawler
 *
 * 目的: 指定されたURLからスタートし、再帰的にリンクをキューに追加して探索・ダウンロード保存を行う通常自動巡回を開始します。
 *
 * @param startUrl 巡回開始URL
 */
fun BrowserStateManager.startCrawler(startUrl: String) {
    if (isCrawlerRunning) return
    isCrawlerRunning = true
    dbHelper.clearCrawlerHistory()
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
                        
                        analysisResult.imgSources.forEach { item ->
                            imageUrls.add(item.resolvedUrl)
                        }
                        
                        analysisResult.pictureSources.forEach { item ->
                            imageUrls.add(item.resolvedUrl)
                        }

                        val currentWebView = if (currentUrl == startUrl && activeWebView != null) {
                            activeWebView
                        } else {
                            crawlerTab.webView
                        }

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
