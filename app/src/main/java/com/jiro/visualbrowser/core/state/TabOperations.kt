package com.jiro.visualbrowser.core.state

import com.jiro.visualbrowser.BrowserTab

/**
 * openTab
 *
 * 目的: 新しいブラウザタブを作成し、指定されたURLをロードします。
 *
 * @param url 初期ロード対象のURL文字列
 * @param parentIsDesktop デスクトップ表示モードを引き継ぐかどうかのフラグ
 * @param selectTab オープンしたタブを直ちにアクティブ選択するかどうかのフラグ
 * @param openedFromLink リンクから開かれたタブであるかどうかのフラグ
 * @param originDomain リンク元のドメイン情報
 */
fun BrowserStateManager.openTab(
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

/**
 * closeTab
 *
 * 目的: 指定されたブラウザタブをクローズし、WebViewなどのリソースを解放します。
 * 巡回用タブは閉じられず、アクティブタブが閉じられた場合は設定ルールに基づき他のタブをアクティブ化します。
 *
 * @param tab クローズ対象の BrowserTab オブジェクト
 */
fun BrowserStateManager.closeTab(tab: BrowserTab) {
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

/**
 * openCrawlerTab
 *
 * 目的: 自動巡回エンジン専用のタブを開き、指定されたURLをロードします。
 *
 * @param url 初期ロードURL
 * @return 新しく作成されたクローラー専用の BrowserTab オブジェクト
 */
fun BrowserStateManager.openCrawlerTab(url: String): BrowserTab {
    val webView = createWebView(url, false)
    val tab = BrowserTab(webView = webView, initialUrl = url)
    tab.isCrawlerTab = true
    tabs.add(tab)
    return tab
}
