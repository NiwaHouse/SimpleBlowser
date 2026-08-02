package com.jiro.visualbrowser.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.data.SettingsManager
import com.jiro.visualbrowser.core.ui.CardDarkBlue
import com.jiro.visualbrowser.core.ui.DeepDarkBlue
import com.jiro.visualbrowser.core.ui.NeonIndigo
import com.jiro.visualbrowser.core.ui.NeonPurple
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToCacheViewer: () -> Unit,
    onNavigateToImageGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dbHelper = remember { BrowserDbHelper(context) }
    val settingsManager = remember { SettingsManager(context) }

    // Settings States
    var downloadPath by remember { mutableStateOf(settingsManager.downloadFolder) }
    var dbPath by remember { mutableStateOf(settingsManager.databaseFolder) }
    var crawlerImagePath by remember { mutableStateOf(settingsManager.crawlerImageFolder) }
    var crawlerMinImageSizeKb by remember { mutableFloatStateOf(settingsManager.crawlerMinImageSizeKb.toFloat()) }
    var tabRule by remember { mutableStateOf(settingsManager.tabCloseActiveRule) }
    var expandedTabRule by remember { mutableStateOf(false) }

    // Dialog Toggle States
    var showDownloadPicker by remember { mutableStateOf(false) }
    var showCrawlerImagePicker by remember { mutableStateOf(false) }

    // Clear Data States
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(false) }
    
    // Time period options
    var selectedPeriodIndex by remember { mutableIntStateOf(4) }
    val periodLabels = listOf("1時間", "24時間", "7日間", "4週間", "全期間")
    val periodOffsets = listOf(
        3600_000L,
        24 * 3600_000L,
        7 * 24 * 3600_000L,
        28 * 24 * 3600_000L,
        0L
    )

    // Download Directory Picker Dialog
    if (showDownloadPicker) {
        FolderPickerDialog(
            initialDir = downloadPath,
            onDismiss = { showDownloadPicker = false },
            onSelect = { selectedPath ->
                downloadPath = selectedPath
                showDownloadPicker = false
            }
        )
    }

    // Crawler Image Directory Picker Dialog
    if (showCrawlerImagePicker) {
        FolderPickerDialog(
            initialDir = crawlerImagePath,
            onDismiss = { showCrawlerImagePicker = false },
            onSelect = { selectedPath ->
                crawlerImagePath = selectedPath
                showCrawlerImagePicker = false
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ブラウザ設定", fontWeight = FontWeight.Bold, color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "戻る", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DeepDarkBlue,
                    titleContentColor = Color.White
                )
            )
        },
        containerColor = DeepDarkBlue,
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(Brush.verticalGradient(listOf(DeepDarkBlue, Color(0xFF1E1E38))))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // General Settings Card
            Card(
                colors = CardDefaults.cardColors(containerColor = CardDarkBlue),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("全般設定", color = NeonIndigo, fontWeight = FontWeight.Bold, fontSize = 16.sp)

                    Text("ダウンロードフォルダのパス", color = Color.LightGray, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = downloadPath,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.Gray,
                                unfocusedBorderColor = Color.Gray
                            ),
                            singleLine = true
                        )
                        IconButton(
                            onClick = { showDownloadPicker = true },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = NeonPurple)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = "選択", tint = Color.White)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            downloadPath = settingsManager.getDefaultDownloadFolder()
                        }) {
                            Text("デフォルトに戻す", color = NeonPurple)
                        }
                    }

                    HorizontalDivider(color = Color.DarkGray.copy(alpha = 0.5f))

                    Text("データベース保存先フォルダのパス", color = Color.LightGray, fontSize = 13.sp)
                    OutlinedTextField(
                        value = dbPath,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.Gray,
                            unfocusedTextColor = Color.Gray,
                            focusedBorderColor = Color.DarkGray,
                            unfocusedBorderColor = Color.DarkGray,
                            disabledTextColor = Color.Gray,
                            disabledBorderColor = Color.DarkGray
                        ),
                        singleLine = true,
                        enabled = false
                    )
                    Text(
                        "※データベースはセキュリティと安定性のため、内部ストレージに固定されています",
                        color = Color.Gray,
                        fontSize = 11.sp
                    )

                    HorizontalDivider(color = Color.DarkGray.copy(alpha = 0.5f))

                    Text("クローラー画像保存フォルダのパス", color = Color.LightGray, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = crawlerImagePath,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.Gray,
                                unfocusedBorderColor = Color.Gray
                            ),
                            singleLine = true
                        )
                        IconButton(
                            onClick = { showCrawlerImagePicker = true },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = NeonPurple)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = "選択", tint = Color.White)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onNavigateToImageGallery,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple.copy(alpha = 0.2f))
                        ) {
                            Text("画像一覧を表示", color = Color.White)
                        }
                        TextButton(onClick = {
                            crawlerImagePath = settingsManager.getDefaultCrawlerImageFolder()
                        }) {
                            Text("デフォルトに戻す", color = NeonPurple)
                        }
                    }



                    HorizontalDivider(color = Color.DarkGray.copy(alpha = 0.5f))

                    Text(
                        text = "自動巡回画像の最小サイズ: ${formatSize(crawlerMinImageSizeKb.toInt())}",
                        color = Color.LightGray,
                        fontSize = 13.sp
                    )
                    Slider(
                        value = crawlerMinImageSizeKb,
                        onValueChange = { crawlerMinImageSizeKb = it },
                        valueRange = 50f..500f,
                        colors = SliderDefaults.colors(
                            thumbColor = NeonPurple,
                            activeTrackColor = NeonPurple,
                            inactiveTrackColor = Color.Gray
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(color = Color.DarkGray.copy(alpha = 0.5f))

                    Text("タブを閉じたときのアクティブ化ルール", color = Color.LightGray, fontSize = 13.sp)
                    val tabRuleLabels = mapOf(
                        "LEFT" to "閉じたタブの左のタブをアクティブに",
                        "RIGHT" to "閉じたタブの右のタブをアクティブに",
                        "FAR_RIGHT" to "全タブの右端のタブをアクティブに",
                        "FAR_LEFT" to "全タブの左端のタブをアクティブに"
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { expandedTabRule = true },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple.copy(alpha = 0.2f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tabRuleLabels[tabRule] ?: "閉じたタブ의 左のタブをアクティブに", color = Color.White)
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "展開", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = expandedTabRule,
                            onDismissRequest = { expandedTabRule = false },
                            modifier = Modifier.background(CardDarkBlue)
                        ) {
                            tabRuleLabels.forEach { (ruleKey, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = Color.White, fontSize = 12.sp) },
                                    onClick = {
                                        tabRule = ruleKey
                                        expandedTabRule = false
                                    }
                                )
                            }
                        }
                    }
                }
            }



            // Clear Data Card
            Card(
                colors = CardDefaults.cardColors(containerColor = CardDarkBlue),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("閲覧データの削除", color = Color.Red, fontWeight = FontWeight.Bold, fontSize = 16.sp)

                    // Checkboxes
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = clearHistory,
                                onCheckedChange = { clearHistory = it },
                                colors = CheckboxDefaults.colors(checkedColor = NeonPurple)
                            )
                            Text("閲覧履歴", color = Color.White)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = clearCookies,
                                onCheckedChange = { clearCookies = it },
                                colors = CheckboxDefaults.colors(checkedColor = NeonPurple)
                            )
                            Column {
                                Text("クッキー (Cookies)", color = Color.White)
                                Text("※Androidシステムの制限により、クッキーは期間指定にかかわらず全削除されます", color = Color.Gray, fontSize = 11.sp)
                            }
                        }


                    }

                    // Period Selection
                    Text("削除対象の期間", color = Color.LightGray, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        periodLabels.forEachIndexed { index, label ->
                            val isSelected = selectedPeriodIndex == index
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        1.dp,
                                        if (isSelected) NeonPurple else Color.Gray,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .background(if (isSelected) NeonPurple.copy(alpha = 0.2f) else Color.Transparent)
                                    .clickable { selectedPeriodIndex = index }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) NeonPurple else Color.LightGray,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Execute Clear Button
                    Button(
                        onClick = {
                            val timeOffset = periodOffsets[selectedPeriodIndex]
                            val sinceMillis = if (timeOffset == 0L) 0L else System.currentTimeMillis() - timeOffset
                            
                            deleteSelectedData(
                                context = context,
                                dbHelper = dbHelper,
                                clearHistory = clearHistory,
                                clearCookies = clearCookies,
                                sinceMillis = sinceMillis
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = clearHistory || clearCookies
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "削除")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("選択データを削除する", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Save Configurations Button
            Button(
                onClick = {

                    
                    val oldDbFolder = settingsManager.databaseFolder
                    val newDbFolder = dbPath.trim()

                    // If DB folder changed, relocate existing database files
                    if (oldDbFolder != newDbFolder) {
                        dbHelper.close()
                        val moved = moveDatabaseFolder(context, oldDbFolder, newDbFolder)
                        if (moved) {
                            settingsManager.databaseFolder = newDbFolder
                        } else {
                            Toast.makeText(context, "データベースの移動に失敗しました", Toast.LENGTH_LONG).show()
                        }
                    }

                    // Save values
                    settingsManager.downloadFolder = downloadPath.trim()
                    settingsManager.crawlerImageFolder = crawlerImagePath.trim()
                    settingsManager.crawlerMinImageSizeKb = crawlerMinImageSizeKb.toInt()
                    settingsManager.tabCloseActiveRule = tabRule

                    Toast.makeText(context, "設定を保存しました", Toast.LENGTH_SHORT).show()
                    onBack()
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("設定を保存する", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

@Composable
fun FolderPickerDialog(
    initialDir: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    var currentDir by remember { mutableStateOf(File(initialDir)) }

    LaunchedEffect(Unit) {
        if (!currentDir.exists() || !currentDir.isDirectory) {
            val defaultRoot = File("/storage/emulated/0")
            currentDir = if (defaultRoot.exists() && defaultRoot.isDirectory) {
                defaultRoot
            } else {
                context.getExternalFilesDir(null) ?: context.filesDir
            }
        }
    }

    val storageRoots = remember { getStorageRoots(context) }
    var expandedRoots by remember { mutableStateOf(false) }

    val subDirs = remember(currentDir) {
        try {
            currentDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("フォルダを選択", fontWeight = FontWeight.Bold, color = Color.White)
                
                // Storage Selector Dropdown
                Box {
                    val currentLabel = if (currentDir.absolutePath.startsWith("/storage/emulated/0")) {
                        "内蔵ストレージ"
                    } else {
                        "外部ストレージ (${currentDir.name})"
                    }
                    Button(
                        onClick = { expandedRoots = true },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple.copy(alpha = 0.2f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = "ストレージ選択")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(currentLabel, color = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "展開")
                    }
                    
                    DropdownMenu(
                        expanded = expandedRoots,
                        onDismissRequest = { expandedRoots = false },
                        modifier = Modifier.background(CardDarkBlue)
                    ) {
                        storageRoots.forEach { root ->
                            val label = if (root.absolutePath == "/storage/emulated/0") {
                                "内蔵ストレージ"
                            } else {
                                "外部ストレージ (${root.name})"
                            }
                            DropdownMenuItem(
                                text = { Text(label, color = Color.White) },
                                onClick = {
                                    currentDir = root
                                    expandedRoots = false
                                }
                            )
                        }
                    }
                }

                Text(
                    text = currentDir.absolutePath,
                    fontSize = 11.sp,
                    color = Color.LightGray,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
            ) {
                // Up Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = currentDir.parentFile != null) {
                            currentDir.parentFile?.let { currentDir = it }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "上へ",
                        tint = if (currentDir.parentFile != null) NeonPurple else Color.Gray
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "親フォルダへ",
                        color = if (currentDir.parentFile != null) Color.White else Color.Gray
                    )
                }

                HorizontalDivider(color = Color.DarkGray)

                // Subdirectories List
                if (subDirs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("サブフォルダはありません", color = Color.Gray)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f)
                    ) {
                        items(subDirs) { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { currentDir = dir }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = "フォルダ",
                                    tint = NeonIndigo
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = dir.name,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val path = currentDir.absolutePath
                    val isRestrictedPath = !path.startsWith(context.filesDir.absolutePath) &&
                            (context.getExternalFilesDir(null)?.let { !path.startsWith(it.absolutePath) } ?: true) &&
                            (context.externalCacheDir?.let { !path.startsWith(it.absolutePath) } ?: true)
                    
                    if (isRestrictedPath && !hasAllFilesAccess(context)) {
                        requestAllFilesAccess(context)
                    } else {
                        onSelect(path)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
            ) {
                Text("このフォルダを選択")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル", color = Color.LightGray)
            }
        },
        containerColor = CardDarkBlue
    )
}

private fun hasAllFilesAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

private fun requestAllFilesAccess(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Toast.makeText(context, "「すべてのファイルの管理」権限を許可してください", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

private fun getStorageRoots(context: Context): List<File> {
    val roots = mutableListOf<File>()
    val primary = File("/storage/emulated/0")
    if (primary.exists() && primary.isDirectory) {
        roots.add(primary)
    } else {
        roots.add(context.getExternalFilesDir(null) ?: context.filesDir)
    }

    val externalDirs = androidx.core.content.ContextCompat.getExternalFilesDirs(context, null)
    for (dir in externalDirs) {
        if (dir != null) {
            val path = dir.absolutePath
            val androidIndex = path.indexOf("/Android/data")
            if (androidIndex != -1) {
                val rootFile = File(path.substring(0, androidIndex))
                if (rootFile.exists() && rootFile.isDirectory && rootFile != primary) {
                    roots.add(rootFile)
                }
            }
        }
    }

    // Fallback: list /storage for mount points
    val storageDir = File("/storage")
    if (storageDir.exists() && storageDir.isDirectory) {
        storageDir.listFiles()?.forEach { file ->
            if (file.isDirectory && file.name != "self" && file.name != "emulated" && !file.name.startsWith(".")) {
                roots.add(file)
            }
        }
    }

    return roots.distinct()
}

private fun deleteSelectedData(
    context: Context,
    dbHelper: BrowserDbHelper,
    clearHistory: Boolean,
    clearCookies: Boolean,
    sinceMillis: Long
) {
    if (clearHistory) {
        if (sinceMillis == 0L) {
            dbHelper.clearHistory()
        } else {
            dbHelper.deleteHistorySince(sinceMillis)
        }
    }

    if (clearCookies) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies(null)
        cookieManager.flush()
    }

    Toast.makeText(context, "選択されたデータを削除しました", Toast.LENGTH_SHORT).show()
}


private fun moveDatabaseFolder(context: Context, oldPath: String, newPath: String): Boolean {
    val oldDir = File(oldPath)
    val newDir = File(newPath)
    if (!oldDir.exists() || oldPath == newPath) return true
    if (!newDir.exists()) {
        newDir.mkdirs()
    }

    val filesToMove = listOf("browser.db", "browser.db-journal", "browser.db-wal", "browser.db-shm")
    var allMoved = true
    for (fileName in filesToMove) {
        val oldFile = File(oldDir, fileName)
        if (oldFile.exists()) {
            val newFile = File(newDir, fileName)
            if (newFile.exists()) {
                newFile.delete()
            }
            val success = oldFile.renameTo(newFile)
            if (!success) {
                try {
                    oldFile.inputStream().use { input ->
                        newFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    oldFile.delete()
                } catch (e: Exception) {
                    e.printStackTrace()
                    allMoved = false
                }
            }
        }
    }
    return allMoved
}

private fun formatSize(sizeKb: Int): String {
    return if (sizeKb >= 1024) {
        val mb = sizeKb / 1024f
        String.format(java.util.Locale.US, "%.1f MB", mb)
    } else {
        "$sizeKb KB"
    }
}
