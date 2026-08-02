package com.jiro.visualbrowser.core.state

import android.content.Context
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred

/**
 * downloadFile
 *
 * 目的: 一般ファイルのバックグラウンドダウンロードを行い、進捗Toastを表示して保存先フォルダに書き込みます。
 *
 * @param context コンテキスト
 * @param url ダウンロード対象のURL文字列
 * @param userAgent User-Agent情報
 * @param contentDisposition Content-Dispositionヘッダー情報
 * @param mimetype MIMEタイプ情報
 * @param contentLength コンテンツサイズ
 * @param destinationFolder 保存先の絶対パス
 */
fun BrowserStateManager.downloadFile(
    context: Context,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimetype: String?,
    contentLength: Long,
    destinationFolder: String
) {
    activeDownloads++
    lastDownloadFileName = null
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
                    val targetExt = targetFile.extension
                    var counter = 1
                    while (targetFile.exists()) {
                        targetFile = File(destDir, if (targetExt.isNotEmpty()) "$base-$counter.$targetExt" else "$base-$counter")
                        counter++
                    }
                }
                
                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(4096)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                        }
                    }
                }
                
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

/**
 * getExtensionFromMime
 *
 * 目的: 指定されたMIMEタイプに対応する適切なファイル拡張子（小文字）を返します。
 *
 * @param mime MIMEタイプ文字列（例: image/png）
 * @return 拡張子（例: png）
 */
fun BrowserStateManager.getExtensionFromMime(mime: String): String {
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

/**
 * getPageNameFromUrl
 *
 * 目的: URL文字列から保存用ファイル名に使える安全なページ名にサニタイズした文字列を生成します。
 *
 * @param pageUrl 対象のURL
 * @return サニタイズされたページ名文字列
 */
fun BrowserStateManager.getPageNameFromUrl(pageUrl: String): String {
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

/**
 * getImageFileName
 *
 * 目的: 発見された画像URL、参照元URLおよび指定拡張子を結合した、安全な画像ファイル名を生成します。
 *
 * @param imageUrl 画像のURL
 * @param pageUrl 親ページのURL
 * @param extension 拡張子
 * @return 生成されたファイル名
 */
fun BrowserStateManager.getImageFileName(imageUrl: String, pageUrl: String?, extension: String): String {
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

/**
 * downloadImageToStorage
 *
 * 目的: 画像のダウンロードまたはdataスキームデコードを行い、設定フォルダへ保存します。サイズが規定値（MinImageSize）未満の場合は保存をスキップします。
 *
 * @param imageUrl 画像URL
 * @param pageUrl 参照元親URL
 * @param ignoreSizeLimit サイズ制限を無視してダウンロードするか
 * @return 保存されたFileオブジェクト
 */
fun BrowserStateManager.downloadImageToStorage(imageUrl: String, pageUrl: String? = null, ignoreSizeLimit: Boolean = false): File? {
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
                    URLDecoder.decode(base64Data, "UTF-8")
                } catch (e: Exception) {
                    base64Data
                }
                android.util.Base64.decode(decodedBase64, android.util.Base64.DEFAULT)
            } else {
                val decodedText = try {
                    URLDecoder.decode(base64Data, "UTF-8")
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
        conn.setRequestProperty("User-Agent", BrowserStateManager.MOBILE_USER_AGENT)
        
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

/**
 * BlobDownloaderInterface
 *
 * 目的: WebViewでBlobスキームのデータをダウンロード・取得するためにJS側からデータを受け取る JavascriptInterface です。
 */
class BlobDownloaderInterface(private val stateManager: BrowserStateManager) {
    @android.webkit.JavascriptInterface
    fun onBlobDownloaded(base64Data: String, contentDisposition: String, mimetype: String) {
        stateManager.activeDownloads++
        stateManager.lastDownloadFileName = null
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val parts = base64Data.split(",")
                val actualBase64 = if (parts.size > 1) parts[1] else parts[0]
                val decodedBase64 = try {
                    URLDecoder.decode(actualBase64, "UTF-8")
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
                val ext = stateManager.getExtensionFromMime(finalMime)
                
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
                
                var destDir = File(stateManager.settingsManager.downloadFolder)
                if (!destDir.exists() && !destDir.mkdirs()) {
                    destDir = stateManager.context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: File(stateManager.context.filesDir, "downloads")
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
                    stateManager.activeDownloads = (stateManager.activeDownloads - 1).coerceAtLeast(0)
                    stateManager.lastDownloadFileName = targetFile.name
                    Toast.makeText(stateManager.context, "Download complete: ${targetFile.name}", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    stateManager.activeDownloads = (stateManager.activeDownloads - 1).coerceAtLeast(0)
                    Toast.makeText(stateManager.context, "Blob download failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    @android.webkit.JavascriptInterface
    fun onBlobImageDownloaded(base64Data: String, pageUrl: String, mimetype: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val file = stateManager.saveBlobBase64ToStorage(base64Data, "blob:", pageUrl, ignoreSizeLimit = true)
            withContext(Dispatchers.Main) {
                if (file != null) {
                    Toast.makeText(stateManager.context, "画像を保存しました: ${file.name}", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(stateManager.context, "画像の保存に失敗しました", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    @android.webkit.JavascriptInterface
    fun onBlobDownloadError(error: String) {
        CoroutineScope(Dispatchers.Main).launch {
            Toast.makeText(stateManager.context, "Blob download error: $error", Toast.LENGTH_LONG).show()
        }
    }

    @android.webkit.JavascriptInterface
    fun onBlobDataFetched(blobUrl: String, base64Data: String) {
        stateManager.pendingBlobDownloads[blobUrl]?.complete(base64Data)
    }

    @android.webkit.JavascriptInterface
    fun onBlobFetchError(blobUrl: String, error: String) {
        stateManager.pendingBlobDownloads[blobUrl]?.completeExceptionally(Exception(error))
    }
}

/**
 * fetchBlobAsBase64
 *
 * 目的: JS経由でWebView内の指定されたBlob URLのデータをfetchし、Base64形式のDataURLとして非同期で取得します。
 *
 * @param webView 対象のWebView
 * @param blobUrl 読み込みたいBlob URL
 * @return 取得したBase64文字列（失敗時は null）
 */
suspend fun BrowserStateManager.fetchBlobAsBase64(webView: WebView, blobUrl: String): String? = withContext(Dispatchers.Main) {
    val deferred = CompletableDeferred<String>()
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

/**
 * saveBlobBase64ToStorage
 *
 * 目的: Base64形式のBlobデータをデコードし、サイズ判定を行った上でクローラー設定内の画像フォルダーへ保存します。
 *
 * @param base64Data Base64データ
 * @param imageUrl 画像URL
 * @param pageUrl 参照元の親ページURL
 * @param ignoreSizeLimit サイズ判定を無視するかどうか
 * @return 保存されたFileオブジェクト
 */
fun BrowserStateManager.saveBlobBase64ToStorage(
    base64Data: String,
    imageUrl: String,
    pageUrl: String?,
    ignoreSizeLimit: Boolean
): File? {
    try {
        val parts = base64Data.split(",")
        val actualBase64 = if (parts.size > 1) parts[1] else parts[0]
        val decodedBase64 = try {
            URLDecoder.decode(actualBase64, "UTF-8")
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
