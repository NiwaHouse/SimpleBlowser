package com.jiro.visualbrowser.core.ui

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation3.runtime.NavKey
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.plugin.analyzer.PageAnalysisResult
import com.jiro.visualbrowser.core.state.downloadImageToStorage
import com.jiro.visualbrowser.plugin.analyzer.executePageAnalysisJs
import com.jiro.visualbrowser.core.state.fetchBlobAsBase64
import com.jiro.visualbrowser.plugin.analyzer.getUrlFileSize
import com.jiro.visualbrowser.core.state.openTab
import com.jiro.visualbrowser.plugin.analyzer.parseAnalysisJson
import com.jiro.visualbrowser.core.state.saveBlobBase64ToStorage
import com.jiro.visualbrowser.plugin.crawler.stopParameterizedCrawler
import com.jiro.visualbrowser.plugin.analyzer.PageAnalysisSheet
import com.jiro.visualbrowser.plugin.crawler.CrawlerBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MainScreen
 *
 * 目的: アプリケーションのメイン画面全体を構成する Composable です。
 * TopBrowserBar、TabBar、WebView ビューポート、BottomNavigationBar、およびダイアログや各種ボトムシートのトグル表示を管理します。
 * システム戻るボタンによる「ひとつ上のディレクトリ（親階層）に戻る」挙動、および WebView 関連（ファイル選択・パーミッション要求など）のランチャーバインドも含みます。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    stateManager: BrowserStateManager,
    isInPipMode: Boolean,
    onItemClick: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isInPipMode) {
        val primaryColor = if (stateManager.isPrivateMode) NeonPink else NeonPurple
        PipCrawlerStatusScreen(stateManager, primaryColor)
        return
    }

    val isPrivate = stateManager.isPrivateMode
    val bgColors = if (isPrivate) {
        listOf(IncognitoBlack, Color(0xFF020617))
    } else {
        listOf(DeepDarkBlue, Color(0xFF1E1E38))
    }

    val primaryColor = if (isPrivate) NeonPink else NeonPurple
    val secondaryColor = if (isPrivate) CyberCyan else NeonIndigo
    val cardColor = if (isPrivate) IncognitoCard else CardDarkBlue

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showCrawlerSheet by remember { mutableStateOf(false) }
    var showAnalysisSheet by remember { mutableStateOf(false) }
    var pageAnalysisResult by remember { mutableStateOf<PageAnalysisResult?>(null) }
    var isAnalyzingPage by remember { mutableStateOf(false) }

    val activeTab = stateManager.activeTab
    val currentUrl = activeTab?.url ?: ""
    val hasParentUrl = remember(currentUrl) { getParentUrl(currentUrl) != null }
    val canGoBack = hasParentUrl || activeTab?.canGoBack == true

    BackHandler(enabled = canGoBack) {
        val parent = getParentUrl(currentUrl)
        if (parent != null) {
            activeTab?.webView?.loadUrl(parent)
        } else {
            activeTab?.webView?.goBack()
        }
    }

    var filePathCallbackRef by remember { mutableStateOf<android.webkit.ValueCallback<Array<android.net.Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallbackRef
        if (callback != null) {
            val data = if (result.resultCode == Activity.RESULT_OK) result.data else null
            val results = android.webkit.WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
            callback.onReceiveValue(results)
            filePathCallbackRef = null
        }
    }

    var pendingLocationCallback by remember { mutableStateOf<android.webkit.GeolocationPermissions.Callback?>(null) }
    var pendingLocationOrigin by remember { mutableStateOf<String?>(null) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                      permissions[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        pendingLocationCallback?.invoke(pendingLocationOrigin, granted, false)
        pendingLocationCallback = null
        pendingLocationOrigin = null
    }

    var pendingWebRtcRequest by remember { mutableStateOf<android.webkit.PermissionRequest?>(null) }
    val webRtcPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val request = pendingWebRtcRequest
        if (request != null) {
            val grantedResources = mutableListOf<String>()
            if (permissions[android.Manifest.permission.CAMERA] == true &&
                request.resources.contains(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                grantedResources.add(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)
            }
            if (permissions[android.Manifest.permission.RECORD_AUDIO] == true &&
                request.resources.contains(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                grantedResources.add(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            }
            for (res in request.resources) {
                if (res != android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE &&
                    res != android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE) {
                    grantedResources.add(res)
                }
            }
            if (grantedResources.isNotEmpty()) {
                request.grant(grantedResources.toTypedArray())
            } else {
                request.deny()
            }
            pendingWebRtcRequest = null
        }
    }

    LaunchedEffect(stateManager) {
        stateManager.fileChooserCallback = { filePathCallback, fileChooserParams ->
            filePathCallbackRef?.onReceiveValue(null)
            filePathCallbackRef = filePathCallback
            try {
                val intent = fileChooserParams?.createIntent()
                if (intent != null) {
                    fileChooserLauncher.launch(intent)
                    true
                } else {
                    filePathCallback?.onReceiveValue(null)
                    filePathCallbackRef = null
                    false
                }
            } catch (e: Exception) {
                filePathCallback?.onReceiveValue(null)
                filePathCallbackRef = null
                false
            }
        }

        stateManager.geolocationPermissionCallback = { origin, callback ->
            pendingLocationCallback = callback
            pendingLocationOrigin = origin
            locationPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        stateManager.webRtcPermissionCallback = { request ->
            pendingWebRtcRequest = request
            val neededPermissions = mutableListOf<String>()
            if (request?.resources?.contains(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE) == true) {
                neededPermissions.add(android.Manifest.permission.CAMERA)
            }
            if (request?.resources?.contains(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE) == true) {
                neededPermissions.add(android.Manifest.permission.RECORD_AUDIO)
            }

            if (neededPermissions.isNotEmpty()) {
                webRtcPermissionLauncher.launch(neededPermissions.toTypedArray())
            } else {
                request?.grant(request.resources)
                pendingWebRtcRequest = null
            }
        }
    }

    DisposableEffect(stateManager) {
        onDispose {
            stateManager.fileChooserCallback = null
            stateManager.geolocationPermissionCallback = null
            stateManager.webRtcPermissionCallback = null
            filePathCallbackRef?.onReceiveValue(null)
            filePathCallbackRef = null
            pendingLocationCallback = null
            pendingWebRtcRequest = null
        }
    }

    var showLibrarySheet by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(bgColors))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!stateManager.isFullscreen) {
                if (stateManager.isMinimumMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardColor.copy(alpha = 0.95f))
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            TabBar(
                                stateManager = stateManager,
                                activeColor = primaryColor,
                                cardColor = cardColor
                            )
                        }
                        
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, primaryColor, RoundedCornerShape(8.dp))
                                .background(primaryColor.copy(alpha = 0.2f))
                                .clickable { stateManager.isMinimumMode = false }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "ミニマム",
                                color = primaryColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Switch(
                                checked = true,
                                onCheckedChange = { stateManager.isMinimumMode = it },
                                modifier = Modifier.scale(0.6f).height(16.dp).width(28.dp),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = primaryColor
                                )
                            )
                        }
                    }
                } else {
                    TopBrowserBar(
                        stateManager = stateManager,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                        cardColor = cardColor,
                        onOpenLibrary = { showLibrarySheet = true },
                        onOpenTabs = { showTabsSheet = true },
                        onOpenCrawler = { showCrawlerSheet = true },
                        onAnalyzePage = {
                            val activeWebView = stateManager.activeTab?.webView
                            if (activeWebView != null) {
                                isAnalyzingPage = true
                                coroutineScope.launch {
                                    val jsonResult = stateManager.executePageAnalysisJs(activeWebView)
                                    if (jsonResult != null) {
                                        val decodedJson = try {
                                            if (jsonResult.startsWith("\"") && jsonResult.endsWith("\"")) {
                                                org.json.JSONTokener(jsonResult).nextValue() as String
                                            } else {
                                                jsonResult
                                            }
                                        } catch (e: Exception) {
                                            jsonResult
                                        }
                                        
                                        val result = stateManager.parseAnalysisJson(decodedJson)
                                        pageAnalysisResult = result
                                        showAnalysisSheet = true
                                        isAnalyzingPage = false
                                        
                                        withContext(Dispatchers.IO) {
                                            val allItems = result.imgSources + result.pictureSources + result.videoSources + result.linkSources + result.scriptSources
                                            allItems.forEach { item ->
                                                val sizeStr = stateManager.getUrlFileSize(item.resolvedUrl)
                                                item.sizeString = sizeStr
                                                withContext(Dispatchers.Main) {
                                                    pageAnalysisResult = PageAnalysisResult(
                                                        imgSources = result.imgSources.toList(),
                                                        pictureSources = result.pictureSources.toList(),
                                                        videoSources = result.videoSources.toList(),
                                                        linkSources = result.linkSources.toList(),
                                                        scriptSources = result.scriptSources.toList(),
                                                        pictureHasBlob = result.pictureHasBlob
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        isAnalyzingPage = false
                                        Toast.makeText(context, "解析に失敗しました", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                Toast.makeText(context, "解析するアクティブページがありません", Toast.LENGTH_SHORT).show()
                            }
                        },
                        isAnalyzingPage = isAnalyzingPage
                    )

                    TabBar(
                        stateManager = stateManager,
                        activeColor = primaryColor,
                        cardColor = cardColor
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black)
            ) {
                val tabsToAttach = stateManager.tabs.filter { it.id == stateManager.activeTabId || it.isPinned || it.isCrawlerTab }

                if (tabsToAttach.isNotEmpty()) {
                    tabsToAttach.forEach { tab ->
                        val isActive = tab.id == stateManager.activeTabId
                        key(tab.id) {
                            AndroidView(
                                factory = {
                                    tab.webView.apply {
                                        (parent as? android.view.ViewGroup)?.removeView(this)
                                        val isVisible = isActive || (tab.isCrawlerTab && stateManager.showCrawlerTabRealtime)
                                        visibility = if (isVisible) android.view.View.VISIBLE else android.view.View.GONE
                                    }
                                },
                                update = { webView ->
                                    val isVisible = isActive || (tab.isCrawlerTab && stateManager.showCrawlerTabRealtime)
                                    webView.visibility = if (isVisible) android.view.View.VISIBLE else android.view.View.GONE
                                },
                                modifier = if (tab.isCrawlerTab) {
                                    if (stateManager.showCrawlerTabRealtime) {
                                        if (tab.displayMode == "PC") {
                                            Modifier.size((tab.viewportWidth / 2).dp, (tab.viewportHeight / 2).dp)
                                        } else {
                                            Modifier.fillMaxSize()
                                        }
                                    } else {
                                        Modifier.size(1.dp).alpha(0.01f)
                                    }
                                } else if (isActive) {
                                    if (tab.displayMode == "PC") {
                                        Modifier.size(tab.viewportWidth.dp, tab.viewportHeight.dp)
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                } else {
                                    Modifier.size(0.dp)
                                }
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No open tabs.\nTap + to open a tab.",
                            color = Color.LightGray,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (!stateManager.isFullscreen && !stateManager.isMinimumMode) {
                BottomNavigationBar(
                    stateManager = stateManager,
                    primaryColor = primaryColor,
                    onOpenSettings = {
                        onItemClick(com.jiro.visualbrowser.Settings)
                    }
                )
            }
        }

        if (stateManager.isFullscreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .size(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { stateManager.isFullscreen = false },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.FullscreenExit,
                    contentDescription = "Exit Fullscreen",
                    tint = Color.White.copy(alpha = 0.8f)
                )
            }
        }

        stateManager.longPressedImageInfo?.let { info ->
            AlertDialog(
                onDismissRequest = { stateManager.longPressedImageInfo = null },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = "Image and Link Info",
                        tint = primaryColor,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = {
                    Text(
                        text = "画像オプション",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (info.imageUrl.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "画像URL (タップして開く):",
                                    color = Color.Gray,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .border(1.dp, primaryColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                        .padding(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = info.imageUrl,
                                            color = primaryColor,
                                            fontSize = 12.sp,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    stateManager.openTab(info.imageUrl)
                                                    stateManager.longPressedImageInfo = null
                                                }
                                        )
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Image URL", info.imageUrl))
                                                Toast.makeText(context, "コピーしました", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy Image URL",
                                                tint = Color.Gray,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!info.linkUrl.isNullOrEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "リンクURL (タップして開く):",
                                    color = Color.Gray,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .border(1.dp, secondaryColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                        .padding(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = info.linkUrl,
                                            color = secondaryColor,
                                            fontSize = 12.sp,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    stateManager.openTab(info.linkUrl)
                                                    stateManager.longPressedImageInfo = null
                                                }
                                        )
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Link URL", info.linkUrl))
                                                Toast.makeText(context, "コピーしました", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy Link URL",
                                                tint = Color.Gray,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { stateManager.longPressedImageInfo = null },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray)
                    ) {
                        Text("閉じる", color = Color.White)
                    }
                },
                containerColor = cardColor,
                titleContentColor = Color.White,
                textContentColor = Color.LightGray
            )
        }

        if (showLibrarySheet) {
            LibraryBottomSheet(
                stateManager = stateManager,
                cardColor = cardColor,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                onDismiss = { showLibrarySheet = false }
            )
        }

        if (showTabsSheet) {
            TabsBottomSheet(
                stateManager = stateManager,
                cardColor = cardColor,
                primaryColor = primaryColor,
                onDismiss = { showTabsSheet = false }
            )
        }

        if (showCrawlerSheet) {
            CrawlerBottomSheet(
                stateManager = stateManager,
                cardColor = cardColor,
                primaryColor = primaryColor,
                onDismiss = { showCrawlerSheet = false }
            )
        }

        if (showAnalysisSheet) {
            pageAnalysisResult?.let { result ->
                PageAnalysisSheet(
                    result = result,
                    primaryColor = primaryColor,
                    cardColor = cardColor,
                    onDismiss = { showAnalysisSheet = false },
                    onDownloadImage = { imageUrl ->
                        val currentUrl = stateManager.activeTab?.url ?: ""
                        val activeWebView = stateManager.activeTab?.webView
                        if (imageUrl.startsWith("blob:", ignoreCase = true) && activeWebView != null) {
                            coroutineScope.launch {
                                Toast.makeText(context, "Blob画像をダウンロード中...", Toast.LENGTH_SHORT).show()
                                val base64 = stateManager.fetchBlobAsBase64(activeWebView, imageUrl)
                                if (base64 != null) {
                                    val file = withContext(Dispatchers.IO) {
                                        stateManager.saveBlobBase64ToStorage(base64, imageUrl, currentUrl, ignoreSizeLimit = true)
                                    }
                                    if (file != null) {
                                        Toast.makeText(context, "画像を保存しました: ${file.name}", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "画像の保存に失敗しました", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Blobデータの取得に失敗しました", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            coroutineScope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    stateManager.downloadImageToStorage(imageUrl, currentUrl, ignoreSizeLimit = true)
                                }
                                if (file != null) {
                                    Toast.makeText(context, "画像を保存しました: ${file.name}", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "画像の保存に失敗しました", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

/**
 * PipCrawlerStatusScreen
 *
 * 目的: Picture-in-Picture (PiP) モード時に、進行状況（現在の巡回ページパラメータ、取得画像数）のみを表示する専用正方形UIです。
 */
@Composable
fun PipCrawlerStatusScreen(stateManager: BrowserStateManager, primaryColor: Color) {
    val dbHelper = stateManager.dbHelper
    val runningTaskId = stateManager.crawlerTaskId
    val runningTask = remember(runningTaskId, stateManager.crawlerVisitedCount) {
        runningTaskId?.let { dbHelper.getCrawlerTask(it) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F1A))
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (stateManager.isCrawlerRunning && runningTask != null) {
                Text(
                    text = "自動巡回中",
                    color = primaryColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${runningTask.currentNum}/${runningTask.endNum}",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "画像:${stateManager.crawlerDownloadedCount}枚",
                    color = Color.LightGray,
                    fontSize = 10.sp
                )
                Button(
                    onClick = {
                        stateManager.stopParameterizedCrawler()
                        dbHelper.updateCrawlerTaskStatus(runningTask.id, "PAUSED")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 1.dp),
                    modifier = Modifier.height(22.dp)
                ) {
                    Text("停止", color = Color.White, fontSize = 9.sp)
                }
            } else {
                Text("巡回停止中", color = Color.Gray, fontSize = 11.sp)
            }
        }
    }
}

/**
 * getParentUrl
 *
 * 目的: 与えられたURLのパス末尾のディレクトリを取り除くことで、階層上の親フォルダURLを生成して返します。
 * （例：http://example.com/dir/sub/index.html -> http://example.com/dir/）
 *
 * @param currentUrl 現在のURL文字列
 * @return 親ディレクトリURL（親階層が存在しない、またはパースエラー時は null）
 */
fun getParentUrl(currentUrl: String): String? {
    if (currentUrl.isEmpty()) return null
    return try {
        val uri = java.net.URI(currentUrl)
        val path = uri.path ?: ""
        if (path.isEmpty() || path == "/") return null
        
        val cleanPath = if (path.endsWith("/")) path.substring(0, path.length - 1) else path
        val lastSlashIndex = cleanPath.lastIndexOf('/')
        if (lastSlashIndex == -1) return null
        
        val parentPath = cleanPath.substring(0, lastSlashIndex + 1)
        val newUri = java.net.URI(uri.scheme, uri.authority, parentPath, uri.query, uri.fragment)
        newUri.toString()
    } catch (e: Exception) {
        null
    }
}
