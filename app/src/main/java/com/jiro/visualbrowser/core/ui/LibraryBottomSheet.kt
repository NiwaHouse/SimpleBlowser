package com.jiro.visualbrowser.core.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiro.visualbrowser.data.Bookmark
import com.jiro.visualbrowser.data.HistoryEntry
import com.jiro.visualbrowser.core.state.BrowserStateManager

/**
 * webViewContext
 *
 * 目的: stateManager 内の context に安全にアクセスするための拡張プロパティ/関数です。
 */
fun BrowserStateManager.webViewContext(): Context {
    return context
}

/**
 * LibraryBottomSheet
 *
 * 目的: お気に入り（ブックマーク）一覧、履歴一覧、よく使うページ一覧の3カテゴリをハーフシート表示で管理します。
 * タップでのページ遷移、削除、およびトースト通知機能を提供します。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryBottomSheet(
    stateManager: BrowserStateManager,
    cardColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Bookmarks, 1: History, 2: Frequently Visited
    val bookmarksList = remember { mutableStateListOf<Bookmark>().apply { addAll(stateManager.dbHelper.getBookmarks()) } }
    val historyList = remember { mutableStateListOf<HistoryEntry>().apply { addAll(stateManager.dbHelper.getHistory()) } }
    val frequentList = remember { mutableStateListOf<HistoryEntry>().apply { addAll(stateManager.dbHelper.getFrequentlyVisited()) } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = cardColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp)
                .padding(16.dp)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = primaryColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Bookmarks", color = Color.White) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("History", color = Color.White) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Frequently", color = Color.White) }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (selectedTab == 0) {
                if (bookmarksList.isEmpty()) {
                    Text(
                        "No Bookmarks yet.",
                        color = Color.Gray,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(bookmarksList) { bookmark ->
                            BookmarkRow(
                                bookmark = bookmark,
                                onSelect = {
                                    stateManager.activeTab?.webView?.loadUrl(bookmark.url)
                                    onDismiss()
                                },
                                onDelete = {
                                    stateManager.dbHelper.deleteBookmark(bookmark.url)
                                    bookmarksList.remove(bookmark)
                                    Toast.makeText(stateManager.webViewContext(), "Bookmark deleted", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            } else if (selectedTab == 1) {
                if (historyList.isEmpty()) {
                    Text(
                        "No History entries.",
                        color = Color.Gray,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(historyList) { entry ->
                            HistoryRow(
                                entry = entry,
                                onSelect = {
                                    stateManager.activeTab?.webView?.loadUrl(entry.url)
                                    onDismiss()
                                },
                                onDelete = {
                                    stateManager.dbHelper.deleteHistoryEntry(entry.id)
                                    historyList.remove(entry)
                                    frequentList.clear()
                                    frequentList.addAll(stateManager.dbHelper.getFrequentlyVisited())
                                    Toast.makeText(stateManager.webViewContext(), "History deleted", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            } else if (selectedTab == 2) {
                if (frequentList.isEmpty()) {
                    Text(
                        "No Frequently visited pages.",
                        color = Color.Gray,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(frequentList) { entry ->
                            val mappedBookmark = Bookmark(entry.id, entry.title, entry.url, 0L)
                            BookmarkRow(
                                bookmark = mappedBookmark,
                                onSelect = {
                                    stateManager.activeTab?.webView?.loadUrl(entry.url)
                                    onDismiss()
                                },
                                onDelete = {
                                    stateManager.dbHelper.deleteHistoryByUrl(entry.url)
                                    frequentList.remove(entry)
                                    historyList.removeAll { it.url == entry.url }
                                    Toast.makeText(stateManager.webViewContext(), "Frequently visited page removed", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * BookmarkRow
 *
 * 目的: ブックマーク（またはよく使うページ）を表示する一行分のUIで、タップ時の選択ロードおよび削除ボタンを提供します。
 */
@Composable
fun BookmarkRow(bookmark: Bookmark, onSelect: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.3f))
            .clickable { onSelect() }
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                bookmark.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                bookmark.url,
                color = Color.Gray,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Delete",
                tint = Color.Red
            )
        }
    }
}

/**
 * HistoryRow
 *
 * 目的: 閲覧履歴のエントリを一行分で表示するUIで、タップ時の選択ロードおよび削除ボタンを提供します。
 */
@Composable
fun HistoryRow(entry: HistoryEntry, onSelect: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.3f))
            .clickable { onSelect() }
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                entry.url,
                color = Color.Gray,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Delete",
                tint = Color.Red
            )
        }
    }
}
