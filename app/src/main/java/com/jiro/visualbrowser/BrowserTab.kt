package com.jiro.visualbrowser

import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val webView: WebView,
    initialUrl: String
) {
    var title by mutableStateOf("New Tab")
    var url by mutableStateOf(initialUrl)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var isDesktopMode by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var isPinned by mutableStateOf(false)
    var isCrawlerTab by mutableStateOf(false)
    var isJsEnabled by mutableStateOf(true)
    var displayMode by mutableStateOf("MOBILE")
    var viewportWidth by androidx.compose.runtime.mutableIntStateOf(1920)
    var viewportHeight by androidx.compose.runtime.mutableIntStateOf(1080)
    var openedFromLink by mutableStateOf(false)
    var originDomain by mutableStateOf<String?>(null)
    var onPageFinishedCallback: ((String) -> Unit)? = null

    fun destroy() {
        webView.stopLoading()
        webView.clearHistory()
        webView.removeAllViews()
        webView.destroy()
    }
}
