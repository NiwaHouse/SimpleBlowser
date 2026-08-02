package com.jiro.visualbrowser.core.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiro.visualbrowser.BrowserTab
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.core.state.openTab
import com.jiro.visualbrowser.core.state.closeTab
import com.jiro.visualbrowser.core.state.toggleDesktopMode

/**
 * TopBrowserBar
 *
 * 目的: 画面上部のアドレスバー（URLの入力とロード状態、リロード/JSトグル/ブックマーク）と、
 * PCエミュレーション/ミニマムモード/自動巡回/解析/フルスクリーン/タブ管理/お気に入りなどの制御ボタンツールバーを構成します。
 */
@Composable
fun TopBrowserBar(
    stateManager: BrowserStateManager,
    primaryColor: Color,
    secondaryColor: Color,
    cardColor: Color,
    onOpenLibrary: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenCrawler: () -> Unit,
    onAnalyzePage: () -> Unit,
    isAnalyzingPage: Boolean
) {
    val activeTab = stateManager.activeTab
    val currentUrl = activeTab?.url ?: ""
    var inputUrl by remember { mutableStateOf(currentUrl) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current

    LaunchedEffect(currentUrl) {
        inputUrl = currentUrl
    }

    val isBookmarked = activeTab?.let { stateManager.dbHelper.isBookmarked(it.url) } ?: false

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardColor.copy(alpha = 0.95f))
            .padding(top = 10.dp, bottom = 4.dp, start = 12.dp, end = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = inputUrl,
                onValueChange = { inputUrl = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        1.dp,
                        Brush.horizontalGradient(listOf(primaryColor, secondaryColor)),
                        RoundedCornerShape(26.dp)
                    ),
                placeholder = {
                    Text(
                        "Search or enter URL",
                        color = Color.Gray,
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    if (activeTab?.isLoading == true) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = primaryColor,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = primaryColor
                        )
                    }
                },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (inputUrl.isNotEmpty()) {
                            IconButton(onClick = { inputUrl = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear",
                                    tint = Color.Gray
                                )
                            }
                        }

                        activeTab?.let { tab ->
                            IconButton(onClick = {
                                val newJs = !tab.isJsEnabled
                                tab.isJsEnabled = newJs
                                tab.webView.settings.javaScriptEnabled = newJs
                                tab.webView.reload()
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Code,
                                    contentDescription = "JavaScript",
                                    tint = if (tab.isJsEnabled) primaryColor else Color.Gray
                                )
                            }
                        }

                        activeTab?.let { tab ->
                            IconButton(onClick = {
                                if (isBookmarked) {
                                    stateManager.dbHelper.deleteBookmark(tab.url)
                                } else {
                                    stateManager.dbHelper.addBookmark(tab.title, tab.url)
                                }
                                inputUrl = tab.url
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "Bookmark",
                                    tint = if (isBookmarked) Color.Yellow else Color.Gray
                                )
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (inputUrl.trim().isNotEmpty()) {
                        activeTab?.let { tab ->
                            val urlToLoad = resolveUrl(inputUrl.trim())
                            tab.webView.loadUrl(urlToLoad)
                        } ?: run {
                            stateManager.openTab(resolveUrl(inputUrl.trim()))
                        }
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }
                }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = cardColor.copy(alpha = 0.6f),
                    unfocusedContainerColor = cardColor.copy(alpha = 0.6f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                singleLine = true
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeTab?.let { tab ->
                    IconButton(onClick = { stateManager.toggleDesktopMode(tab) }) {
                        Icon(
                            imageVector = Icons.Default.Computer,
                            contentDescription = "Desktop Mode",
                            tint = if (tab.isDesktopMode) primaryColor else Color.Gray
                        )
                    }
                }

                IconButton(onClick = { stateManager.isMinimumMode = !stateManager.isMinimumMode }) {
                    Icon(
                        imageVector = if (stateManager.isMinimumMode) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                        contentDescription = "Minimum Mode Toggle",
                        tint = if (stateManager.isMinimumMode) primaryColor else Color.Gray
                    )
                }

                DownloadStatusIcon(
                    activeDownloads = stateManager.activeDownloads,
                    lastDownloadFileName = stateManager.lastDownloadFileName,
                    onClearCompleted = { stateManager.lastDownloadFileName = null }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onOpenCrawler) {
                    Icon(
                        imageVector = if (stateManager.isCrawlerRunning) Icons.Default.StopCircle else Icons.Default.TravelExplore,
                        contentDescription = "自動巡回",
                        tint = if (stateManager.isCrawlerRunning) primaryColor else Color.White
                    )
                }

                if (stateManager.isCrawlerRunning) {
                    IconButton(onClick = {
                        (context as? com.jiro.visualbrowser.MainActivity)?.enterPip()
                    }) {
                        Icon(
                            imageVector = Icons.Default.PictureInPicture,
                            contentDescription = "PIP",
                            tint = Color.White
                        )
                    }
                }

                IconButton(
                    onClick = onAnalyzePage,
                    enabled = !isAnalyzingPage
                ) {
                    if (isAnalyzingPage) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = primaryColor,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = "ページ解析",
                            tint = Color.White
                        )
                    }
                }

                IconButton(onClick = { stateManager.isFullscreen = true }) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = Color.White
                    )
                }

                IconButton(onClick = onOpenTabs) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.List,
                            contentDescription = "Tabs Manager",
                            tint = Color.White
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(primaryColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stateManager.tabs.count { !it.isCrawlerTab }.toString(),
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                              )
                        }
                    }
                }

                IconButton(onClick = onOpenLibrary) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = "Library",
                        tint = Color.White
                    )
                }
            }
        }

        if (stateManager.sameDomainOnlyEnabled && !stateManager.sameDomainTargetHost.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(primaryColor.copy(alpha = 0.15f))
                    .padding(vertical = 6.dp, horizontal = 12.dp)
            ) {
                Text(
                    text = "同一ドメインモード中: ${stateManager.sameDomainTargetHost}",
                    color = primaryColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        activeTab?.let { tab ->
            AnimatedVisibility(
                visible = tab.isLoading,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LinearProgressIndicator(
                    progress = { tab.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = primaryColor,
                    trackColor = Color.Transparent
                )
            }
        }
    }
}

/**
 * TabBar
 *
 * 目的: TopBrowserBar のすぐ下に配置される、開かれているタブの一覧をスクロール表示するタブ選択バーです。
 */
@Composable
fun TabBar(
    stateManager: BrowserStateManager,
    activeColor: Color,
    cardColor: Color
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardColor.copy(alpha = 0.5f))
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        items(stateManager.tabs.filter { !it.isCrawlerTab }, key = { it.id }) { tab ->
            val isActive = stateManager.activeTabId == tab.id
            val tabBgColor = if (isActive) activeColor else cardColor
            val tabContentColor = if (isActive) Color.White else Color.Gray

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(tabBgColor)
                    .clickable { stateManager.activeTabId = tab.id }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tab.title,
                    color = tabContentColor,
                    fontSize = 11.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 100.dp)
                )
                if (stateManager.tabs.count { !it.isCrawlerTab } > 1) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close tab",
                        tint = tabContentColor.copy(alpha = 0.6f),
                        modifier = Modifier
                            .size(12.dp)
                            .clickable { stateManager.closeTab(tab) }
                    )
                }
            }
        }
    }
}

/**
 * resolveUrl
 *
 * 目的: 入力された文字列が正しいURL（http/httpsで始まる）であるか判定し、そうでない場合はGoogle検索クエリURLに補完して返します。
 */
fun resolveUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }
    if (trimmed.contains('.') && !trimmed.contains(' ')) {
        return "https://$trimmed"
    }
    return "https://www.google.com/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
}

/**
 * DownloadStatusIcon
 *
 * 目的: ファイルダウンロードの状態を進行中インジケータ、または完了時の緑色バッジで表示し、タップで完了クリアを行います。
 * 影響を受ける状態: アニメーションの回転角度角度や、表示するアイコン（ダウンロード中、完了）が変更されます。
 * 想定されるエラー/例外: 特になし。
 */
@Composable
fun DownloadStatusIcon(
    activeDownloads: Int,
    lastDownloadFileName: String?,
    onClearCompleted: () -> Unit
) {
    if (activeDownloads > 0) {
        val infiniteTransition = rememberInfiniteTransition(label = "download")
        val angle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rotation"
        )
        Icon(
            imageVector = Icons.Default.Download,
            contentDescription = "Downloading",
            tint = Color.Yellow,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { rotationZ = angle }
        )
    } else if (lastDownloadFileName != null) {
        Icon(
            imageVector = Icons.Default.DownloadDone,
            contentDescription = "Download complete",
            tint = Color.Green,
            modifier = Modifier
                .size(24.dp)
                .clickable { onClearCompleted() }
        )
    }
}
