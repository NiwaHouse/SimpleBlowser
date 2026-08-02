package com.jiro.visualbrowser.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jiro.visualbrowser.core.state.BrowserStateManager

/**
 * BottomNavigationBar
 *
 * 目的: 画面下部に配置されるコントロールバーです。
 * 戻る、進む、リロード（または読み込み停止）、新しいタブでリンクを開く、同一ドメイン制限、および設定画面遷移ボタンを提供します。
 */
@Composable
fun BottomNavigationBar(
    stateManager: BrowserStateManager,
    primaryColor: Color,
    onOpenSettings: () -> Unit
) {
    val activeTab = stateManager.activeTab

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.9f))
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { activeTab?.webView?.goBack() },
            enabled = activeTab?.canGoBack == true
        ) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Back",
                tint = if (activeTab?.canGoBack == true) Color.White else Color.DarkGray
            )
        }

        IconButton(
            onClick = { activeTab?.webView?.goForward() },
            enabled = activeTab?.canGoForward == true
        ) {
            Icon(
                imageVector = Icons.Default.ArrowForward,
                contentDescription = "Forward",
                tint = if (activeTab?.canGoForward == true) Color.White else Color.DarkGray
            )
        }

        IconButton(onClick = {
            activeTab?.let { tab ->
                if (tab.isLoading) {
                    tab.webView.stopLoading()
                } else {
                    tab.webView.reload()
                }
            }
        }) {
            Icon(
                imageVector = if (activeTab?.isLoading == true) Icons.Default.Close else Icons.Default.Refresh,
                contentDescription = "Reload",
                tint = Color.White
            )
        }

        IconButton(onClick = { stateManager.openInNewTabEnabled = !stateManager.openInNewTabEnabled }) {
            Icon(
                imageVector = Icons.Default.AddBox,
                contentDescription = "New Tab Toggle",
                tint = if (stateManager.openInNewTabEnabled) primaryColor else Color.Gray
            )
        }

        IconButton(onClick = { stateManager.sameDomainOnlyEnabled = !stateManager.sameDomainOnlyEnabled }) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = "Same Domain Toggle",
                tint = if (stateManager.sameDomainOnlyEnabled) primaryColor else Color.Gray
            )
        }

        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Settings",
                tint = Color.White
            )
        }
    }
}
