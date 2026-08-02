package com.jiro.visualbrowser.core.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * startSameDomainChecker
 *
 * 目的: 同一ドメイン制限モード用のバックグラウンド監視スレッド（コルーチン）を起動します。
 * 2秒ごとに全タブのURLドメインを監視し、対象ホスト名と異なるドメインのタブを自動クローズします。
 */
fun BrowserStateManager.startSameDomainChecker() {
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

/**
 * stopSameDomainChecker
 *
 * 目的: 同一ドメイン制限用のバックグラウンド監視スレッドを停止（キャンセル）します。
 */
fun BrowserStateManager.stopSameDomainChecker() {
    sameDomainCheckerJob?.cancel()
    sameDomainCheckerJob = null
}
