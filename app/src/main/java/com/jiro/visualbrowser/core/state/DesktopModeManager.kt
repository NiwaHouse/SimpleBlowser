package com.jiro.visualbrowser.core.state

import com.jiro.visualbrowser.BrowserTab

/**
 * toggleDesktopMode
 *
 * 目的: 指定されたタブの表示モード（モバイル/デスクトップ）をトグル切り替えし、再読み込みします。
 *
 * @param tab 対象の BrowserTab オブジェクト
 */
fun BrowserStateManager.toggleDesktopMode(tab: BrowserTab) {
    tab.isDesktopMode = !tab.isDesktopMode
    tab.webView.tag = tab.isDesktopMode
    configureUserAgent(tab)
    tab.webView.reload()
}

/**
 * configureUserAgent
 *
 * 目的: 指定されたタブの表示モード（モバイル/デスクトップ）に合わせてUser-Agent文字列およびズーム表示の設定を適用します。
 *
 * @param tab 設定対象の BrowserTab オブジェクト
 */
fun BrowserStateManager.configureUserAgent(tab: BrowserTab) {
    tab.webView.settings.apply {
        userAgentString = if (tab.isDesktopMode) BrowserStateManager.DESKTOP_USER_AGENT else BrowserStateManager.MOBILE_USER_AGENT
        useWideViewPort = true
        loadWithOverviewMode = true
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
    }
}

/**
 * getDomain
 *
 * 目的: URL文字列からドメイン名（ホスト名）を抽出します。（例: https://www.google.com -> google.com）
 *
 * @param url パース対象のURL文字列
 * @return 抽出されたドメイン名（パース失敗時は null）
 */
fun BrowserStateManager.getDomain(url: String): String? {
    return try {
        val uri = java.net.URI(url)
        val host = uri.host?.lowercase() ?: ""
        if (host.startsWith("www.")) host.substring(4) else host
    } catch (e: Exception) {
        null
    }
}
