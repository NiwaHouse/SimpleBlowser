package com.jiro.visualbrowser.plugin.analyzer

import android.webkit.WebView
import com.jiro.visualbrowser.BrowserTab
import com.jiro.visualbrowser.core.state.BrowserStateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.coroutines.resume

/**
 * PageAnalysisResult
 *
 * 目的: ページ内の各種リソース（画像、動画、リンク、スクリプト）の解析結果およびBlob参照有無を格納するデータクラスです。
 */
data class PageAnalysisResult(
    val imgSources: List<PageSourceItem>,
    val pictureSources: List<PageSourceItem>,
    val videoSources: List<PageSourceItem>,
    val linkSources: List<PageSourceItem>,
    val scriptSources: List<PageSourceItem>,
    val pictureHasBlob: Boolean
)

/**
 * PageSourceItem
 *
 * 目的: 抽出された個々のリソースURL、元の属性名、タグ名、およびコンテンツのファイルサイズ情報を格納するデータクラスです。
 */
data class PageSourceItem(
    val originalUrl: String,
    val resolvedUrl: String,
    val tagName: String,
    var sizeString: String = "読み込み中..."
)

/**
 * parseAnalysisJson
 *
 * 目的: JSから返されたJSON文字列を解析し、PageAnalysisResultデータクラスへデコードします。
 *
 * @param json JSON文字列
 * @return デコードされた PageAnalysisResult オブジェクト
 */
fun BrowserStateManager.parseAnalysisJson(json: String): PageAnalysisResult {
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

/**
 * getHtmlFromWebView
 *
 * 目的: WebViewでレンダリングされた現在のDOMツリー全体のHTMLを文字列として非同期で取得します。
 *
 * @param webView 対象のWebView
 * @return DOMのHTML文字列（取得失敗時は null）
 */
suspend fun BrowserStateManager.getHtmlFromWebView(webView: WebView): String? = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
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

/**
 * getLinksFromWebView
 *
 * 目的: WebView内のすべてのハイパーリンク（Aタグの href）を抽出し、ユニークなURLリストとして返します。
 *
 * @param webView 対象のWebView
 * @return 抽出されたリンク文字列のリスト
 */
suspend fun BrowserStateManager.getLinksFromWebView(webView: WebView): List<String> = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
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

/**
 * executePageAnalysisJs
 *
 * 目的: 指定された WebView でページ全体の静的・動的画像/メディア要素を走査・検出する分析スクリプトを実行し、JSONで結果を返します。
 *
 * @param webView 分析対象のWebView
 * @return JSからの実行結果JSON文字列
 */
suspend fun BrowserStateManager.executePageAnalysisJs(webView: WebView): String? = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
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

/**
 * getLinksFromCurrentPage
 *
 * 目的: 現在表示されているアクティブタブのページからリンク（href）を全て抽出し、ドメイン制限などのフィルタリングを適用した上で返します。
 *
 * @param sameDomainOnly 同一ドメインのみを抽出対象とするか
 * @param belowPrefixOnly 親パス配下のリンクのみを抽出対象とするか
 * @return 条件に合致するリンクのリスト
 */
suspend fun BrowserStateManager.getLinksFromCurrentPage(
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

/**
 * parseSrcset
 *
 * 目的: imgやsourceタグの srcset 属性に指定されたカンマ区切りの複数URLを解析し、それぞれの絶対URLのリストに復元します。
 *
 * @param srcset srcset属性の文字列
 * @param baseUri 相対パス解決のためのベースURI
 * @return 解析・復元された絶対URLのリスト
 */
fun BrowserStateManager.parseSrcset(srcset: String, baseUri: String): List<String> {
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

/**
 * formatFileSize
 *
 * 目的: バイトサイズを適切な単位（B, KB, MB）の読みやすい文字列にフォーマットします。
 *
 * @param bytes バイトサイズ
 * @return フォーマットされたサイズ文字列
 */
fun BrowserStateManager.formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}

/**
 * getUrlFileSize
 *
 * 目的: 指定されたURLリソースのファイルサイズをHEAD/GETリクエストなどによって取得し、適切なサイズ表記の文字列で返します。
 *
 * @param urlStr リソースのURL
 * @return サイズの文字列（"1.2 MB", "不明" など）
 */
suspend fun BrowserStateManager.getUrlFileSize(urlStr: String): String = withContext(Dispatchers.IO) {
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
        conn.setRequestProperty("User-Agent", BrowserStateManager.MOBILE_USER_AGENT)
        val responseCode = conn.responseCode
        if (responseCode in 200..299) {
            val len = conn.contentLengthLong
            if (len > 0) {
                return@withContext formatFileSize(len)
            }
        }
        
        val conn2 = url.openConnection() as HttpURLConnection
        conn2.requestMethod = "GET"
        conn2.connectTimeout = 2000
        conn2.readTimeout = 2000
        conn2.setRequestProperty("User-Agent", BrowserStateManager.MOBILE_USER_AGENT)
        val len2 = conn2.contentLengthLong
        if (len2 > 0) {
            return@withContext formatFileSize(len2)
        }
    } catch (e: Exception) {
        // ignore
    }
    return@withContext "不明"
}

/**
 * analyzeCurrentPage
 *
 * 目的: JSoup を用いて指定された HTML テキストをパースし、タグ構成（img, picture source, video, link, script）に基づいてメディアリソースを抽出します。
 *
 * @param html DOMのHTML
 * @param pageUrl リファレンス解決用ページURL
 * @return パースされた PageAnalysisResult オブジェクト
 */
fun BrowserStateManager.analyzeCurrentPage(html: String, pageUrl: String): PageAnalysisResult {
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

/**
 * loadPageInTabAndAnalyze
 *
 * 目的: 指定されたクローラー専用タブでURL読み込みとページ解析を統合実行し、解析完了結果を返します。
 * 影響を受ける状態: 指定したタブの `onPageFinishedCallback` が一時的に上書きされ、読み込み終了後に解除されます。
 * 想定されるエラー/例外: ページのロードに失敗、またはJavaScriptの解析処理中にエラーが発生した場合、nullが返されます。
 *
 * @param tab クローラータブ
 * @param url ロードURL
 * @return ページ解析結果
 */
suspend fun BrowserStateManager.loadPageInTabAndAnalyze(tab: BrowserTab, url: String): PageAnalysisResult? {
    return suspendCancellableCoroutine { continuation ->
        var isResumed = false

        tab.onPageFinishedCallback = { finishedUrl ->
            if (finishedUrl == url && !isResumed) {
                isResumed = true
                tab.onPageFinishedCallback = null
                
                tab.webView.post {
                    CoroutineScope(Dispatchers.IO).launch {
                        val jsonResult = executePageAnalysisJs(tab.webView)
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
