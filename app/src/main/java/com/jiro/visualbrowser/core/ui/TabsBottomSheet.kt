package com.jiro.visualbrowser.core.ui

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.core.state.closeTab
import com.jiro.visualbrowser.core.state.openTab

/**
 * TabsBottomSheet
 *
 * 目的: 現在開かれているすべてのブラウザタブの一覧を表示・管理するハーフシートです。
 * タブの切り替え、ピン留め（ピン留めタブ表示順優先等）、タブ削除、新規タブオープン機能を含みます。
 * また、自動巡回表示中は他タブへの切り替えを警告ロックする安全ガードが実装されています。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TabsBottomSheet(
    stateManager: BrowserStateManager,
    cardColor: Color,
    primaryColor: Color,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = cardColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "Tabs Manager",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(stateManager.tabs.filter { !it.isCrawlerTab }) { tab ->
                    val isActive = tab.id == stateManager.activeTabId
                    val rowBg = if (isActive) primaryColor.copy(alpha = 0.2f) else Color.Black.copy(alpha = 0.3f)
                    val borderColor = if (isActive) primaryColor else Color.Transparent

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(rowBg)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = {
                                    if (stateManager.isCrawlerRunning && stateManager.showCrawlerTabRealtime) {
                                        Toast.makeText(context, "巡回表示中は他タブへの切り替えができません。非表示モードにするか一時停止してください。", Toast.LENGTH_SHORT).show()
                                    } else {
                                        stateManager.activeTabId = tab.id
                                        onDismiss()
                                    }
                                }
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tab.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                tab.url,
                                color = Color.Gray,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { tab.isPinned = !tab.isPinned }
                        ) {
                            Icon(
                                imageVector = if (tab.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                contentDescription = "Pin Tab",
                                tint = if (tab.isPinned) primaryColor else Color.Gray
                            )
                        }

                        if (!tab.isCrawlerTab) {
                            IconButton(onClick = { stateManager.closeTab(tab) }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Tab",
                                    tint = Color.Gray
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            stateManager.openTab("https://www.google.com")
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open New Tab")
                    }
                }
            }
        }
    }
}
