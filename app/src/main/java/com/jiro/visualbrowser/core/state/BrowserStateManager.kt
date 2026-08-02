package com.jiro.visualbrowser.core.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf
import com.jiro.visualbrowser.BrowserTab
import com.jiro.visualbrowser.ImageLongClickInfo
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.data.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * BrowserStateManager
 *
 * 目的: アプリ全体のブラウザタブ、同一ドメイン制限、自動巡回などの状態を一元管理し、制御するための中心クラスです。
 *
 * @property context アプリケーションコンテキスト
 * @property dbHelper データベース操作用ヘルパークラス
 */
class BrowserStateManager(
    val context: Context,
    val dbHelper: BrowserDbHelper
) {
    /**
     * pendingBlobDownloads
     * 目的: WebView 経由で取得中の Blob ダウンロード非同期タスクを管理するためのマップです。
     */
    val pendingBlobDownloads = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<String>>()

    /**
     * settingsManager
     * 目的: アプリケーションの設定の読み書きを管理します。
     */
    val settingsManager = SettingsManager(context)

    /**
     * tabs
     * 目的: 現在ブラウザで開いているすべてのタブのリストを保持します。
     */
    var tabs = mutableStateListOf<BrowserTab>()

    /**
     * _activeTabId
     * 目的: 現在選択されているアクティブタブのIDを保持するバッキングフィールドです。
     */
    private var _activeTabId by mutableStateOf<String?>(null)

    /**
     * activeTabId
     * 目的: 現在のアクティブタブIDのゲッターおよびセッターです。巡回表示中は他タブへの切り替えをロックします。
     */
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

    /**
     * isPrivateMode
     * 目的: プライバシーモードが有効であるかどうかのフラグです。
     */
    var isPrivateMode by mutableStateOf(false)

    /**
     * isFullscreen
     * 目的: 全画面表示モードであるかどうかのフラグです。
     */
    var isFullscreen by mutableStateOf(false)

    /**
     * activeDownloads
     * 目的: 現在進行中のファイルダウンロードの数を追跡します。
     */
    var activeDownloads by mutableIntStateOf(0)

    /**
     * lastDownloadFileName
     * 目的: 最後にダウンロードが完了したファイルのファイル名を保持します。
     */
    var lastDownloadFileName by mutableStateOf<String?>(null)

    /**
     * isCrawlerRunning
     * 目的: 自動巡回エンジンが現在実行中であるかどうかのフラグです。
     */
    var isCrawlerRunning by mutableStateOf(false)

    /**
     * crawlerVisitedCount
     * 目的: 現在の巡回タスクで巡回完了（訪問済み）したページ数を保持します。
     */
    var crawlerVisitedCount by mutableIntStateOf(0)

    /**
     * crawlerDownloadedCount
     * 目的: 現在の巡回タスクでダウンロード保存した画像数を保持します。
     */
    var crawlerDownloadedCount by mutableIntStateOf(0)

    /**
     * crawlerCurrentUrl
     * 目的: クローラーが現在読み込み処理を行っているURLの文字列です。
     */
    var crawlerCurrentUrl by mutableStateOf("")

    /**
     * crawlerCurrentImageUrl
     * 目的: クローラーが現在抽出・保存処理を行っている画像のURL文字列です。
     */
    var crawlerCurrentImageUrl by mutableStateOf("")

    /**
     * crawlerTaskId
     * 目的: 現在実行されている自動巡回タスクのデータベース上のタスクIDを保持します。
     */
    var crawlerTaskId by mutableStateOf<Long?>(null)

    /**
     * crawlerIntervalMs
     * 目的: 各ページ間でのクロール待機時間（ミリ秒）です。
     */
    var crawlerIntervalMs by mutableLongStateOf(2000L)

    /**
     * isCrawlerCompletedAlertTriggered
     * 目的: クローラー完了時の通知ダイアログが表示されたかどうかを管理します。
     */
    var isCrawlerCompletedAlertTriggered by mutableStateOf(false)

    /**
     * showCrawlerTabRealtime
     * 目的: 自動巡回中のタブを画面上にプレビュー（表示）するか、それとも非表示（バックグラウンド）にするかを制御します。
     */
    var showCrawlerTabRealtime by mutableStateOf(false)

    /**
     * crawlerJob
     * 目的: バックグラウンドの自動巡回コルーチンJobです。一時停止時にキャンセルされます。
     */
    var crawlerJob: kotlinx.coroutines.Job? = null

    /**
     * longPressedImageInfo
     * 目的: WebView上で画像が長押しされた際に対象画像の情報を保持します。
     */
    var longPressedImageInfo by mutableStateOf<ImageLongClickInfo?>(null)

    /**
     * _openInNewTabEnabled
     * 目的: 「新しいタブでリンクを開く」設定を保持する Compose 状態変数です。
     */
    private var _openInNewTabEnabled by mutableStateOf(settingsManager.openInNewTab)

    /**
     * openInNewTabEnabled
     * 目的: 「新しいタブでリンクを開く」トグル設定のゲッターおよびセッターです。設定マネージャと連動します。
     */
    var openInNewTabEnabled: Boolean
        get() = _openInNewTabEnabled
        set(value) {
            _openInNewTabEnabled = value
            settingsManager.openInNewTab = value
        }

    /**
     * _sameDomainOnlyEnabled
     * 目的: 「同一ドメイン制限」設定を保持する Compose 状態変数です。
     */
    private var _sameDomainOnlyEnabled by mutableStateOf(settingsManager.sameDomainOnly)

    /**
     * sameDomainOnlyEnabled
     * 目的: 「同一ドメイン制限」トグル設定のゲッターおよびセッターです。有効化時はドメイン監視タスクを起動します。
     */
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

    /**
     * sameDomainTargetHost
     * 目的: 同一ドメイン制限で許可される対象ホスト名の文字列です。
     */
    var sameDomainTargetHost by mutableStateOf<String?>(null)

    /**
     * sameDomainCheckerJob
     * 目的: 同一ドメイン制限の監視スレッドを表すコルーチンJobです。
     */
    var sameDomainCheckerJob: kotlinx.coroutines.Job? = null

    /**
     * _isMinimumMode
     * 目的: 「ミニマムモード（アドレスバー等の非表示）」設定を保持する Compose 状態変数です。
     */
    private var _isMinimumMode by mutableStateOf(settingsManager.isMinimumMode)

    /**
     * isMinimumMode
     * 目的: 「ミニマムモード」トグル設定のゲッターおよびセッターです。
     */
    var isMinimumMode: Boolean
        get() = _isMinimumMode
        set(value) {
            _isMinimumMode = value
            settingsManager.isMinimumMode = value
        }

    /**
     * fileChooserCallback
     * 目的: WebViewでファイル選択ダイアログを表示する要求を受けた際のコールバックです。
     */
    var fileChooserCallback: ((android.webkit.ValueCallback<Array<android.net.Uri>>?, android.webkit.WebChromeClient.FileChooserParams?) -> Boolean)? = null

    /**
     * geolocationPermissionCallback
     * 目的: 位置情報の許可を要求された際のコールバックです。
     */
    var geolocationPermissionCallback: ((String?, android.webkit.GeolocationPermissions.Callback?) -> Unit)? = null

    /**
     * webRtcPermissionCallback
     * 目的: カメラ・マイク（WebRTC）の権限を要求された際のコールバックです。
     */
    var webRtcPermissionCallback: ((android.webkit.PermissionRequest?) -> Unit)? = null

    /**
     * activeTab
     * 目的: 現在アクティブ（表示中）なタブの BrowserTab オブジェクトを返します。
     */
    val activeTab: BrowserTab?
        get() = tabs.find { it.id == activeTabId }

    companion object {
        /**
         * MOBILE_USER_AGENT
         * 目的: スマートフォン用のUser-Agent偽装文字列です。
         */
        const val MOBILE_USER_AGENT = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/605.1.15"

        /**
         * DESKTOP_USER_AGENT
         * 目的: デスクトップ用のUser-Agent偽装文字列です。
         */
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

    /**
     * destroy
     *
     * 目的: stateManagerのインスタンス破棄時に各非同期処理やタブのWebViewリソースを解放します。
     */
    fun destroy() {
        stopSameDomainChecker()
        crawlerJob?.cancel()
        tabs.forEach { it.destroy() }
        tabs.clear()
    }
}
