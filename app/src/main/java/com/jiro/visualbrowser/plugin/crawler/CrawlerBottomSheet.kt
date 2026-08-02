package com.jiro.visualbrowser.plugin.crawler

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.jiro.visualbrowser.plugin.crawler.startParameterizedCrawler
import com.jiro.visualbrowser.plugin.crawler.stopParameterizedCrawler

/**
 * CrawlerBottomSheet
 *
 * 目的: パラメータ巡回（自動巡回）の構成設定と開始トリガー、履歴閲覧を行うハーフシートです。
 * 開始後の進捗表示（現在読み込み中のURLやダウンロード数）と一時停止ボタンを提供します。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrawlerBottomSheet(
    stateManager: BrowserStateManager,
    cardColor: Color,
    primaryColor: Color,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dbHelper = stateManager.dbHelper
    
    val currentUrl = stateManager.activeTab?.url ?: ""
    val analyzed = remember(currentUrl) {
        val regex = Regex("(\\d+)([^\\d]*)$")
        val matchResult = regex.find(currentUrl)
        if (matchResult != null) {
            val numberGroup = matchResult.groups[1]
            if (numberGroup != null) {
                val numberStr = numberGroup.value
                val number = numberStr.toIntOrNull() ?: 1
                val index = numberGroup.range.first
                val pattern = currentUrl.substring(0, index) + "$1" + currentUrl.substring(numberGroup.range.last + 1)
                Triple(pattern, 1, number)
            } else {
                Triple(currentUrl + "/$1", 1, 1)
            }
        } else {
            Triple(currentUrl + "/$1", 1, 1)
        }
    }

    var tabIndex by remember { mutableIntStateOf(0) }
    var editingTask by remember { mutableStateOf<com.jiro.visualbrowser.data.CrawlerTask?>(null) }

    var urlPattern by remember { mutableStateOf(analyzed.first) }
    var startNumStr by remember { mutableStateOf(analyzed.second.toString()) }
    var endNumStr by remember { mutableStateOf(analyzed.third.toString()) }
    var speedSeconds by remember { mutableStateOf(0.5f) }
    var jsEnabled by remember { mutableStateOf(true) }
    var showTab by remember { mutableStateOf(false) }
    var displayMode by remember { mutableStateOf("MOBILE") }
    var viewportWidthStr by remember { mutableStateOf("1920") }
    var viewportHeightStr by remember { mutableStateOf("1080") }

    LaunchedEffect(editingTask, analyzed) {
        val task = editingTask
        if (task != null) {
            urlPattern = task.urlPattern
            startNumStr = task.startNum.toString()
            endNumStr = task.endNum.toString()
            jsEnabled = task.jsEnabled
            showTab = task.showTab
            displayMode = task.displayMode
            viewportWidthStr = task.viewportWidth.toString()
            viewportHeightStr = task.viewportHeight.toString()
        } else {
            urlPattern = analyzed.first
            startNumStr = analyzed.second.toString()
            endNumStr = analyzed.third.toString()
        }
    }

    var tasks by remember { mutableStateOf<List<com.jiro.visualbrowser.data.CrawlerTask>>(emptyList()) }

    fun refreshTasks() {
        tasks = dbHelper.getCrawlerTasks()
    }

    LaunchedEffect(tabIndex) {
        if (tabIndex == 1) {
            refreshTasks()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = cardColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "自動巡回（パラメータ巡回）",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            if (tabIndex == 0) {
                if (editingTask != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val task = editingTask ?: return@Button
                                val start = startNumStr.toIntOrNull() ?: 1
                                val end = endNumStr.toIntOrNull() ?: 1
                                if (!urlPattern.contains("$1")) {
                                    Toast.makeText(context, "URLパターンに $1 を含めてください", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val viewportW = viewportWidthStr.toIntOrNull() ?: 1920
                                val viewportH = viewportHeightStr.toIntOrNull() ?: 1080
                                val success = dbHelper.updateCrawlerTaskSettings(
                                    task.id,
                                    urlPattern,
                                    start,
                                    end,
                                    jsEnabled,
                                    showTab,
                                    displayMode,
                                    viewportW,
                                    viewportH
                                )
                                if (success) {
                                    Toast.makeText(context, "設定を更新しました", Toast.LENGTH_SHORT).show()
                                    editingTask = null
                                    tabIndex = 1
                                    refreshTasks()
                                } else {
                                    Toast.makeText(context, "更新に失敗しました", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "設定を保存する",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            onClick = {
                                editingTask = null
                                tabIndex = 1
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "キャンセル",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            val start = startNumStr.toIntOrNull() ?: 1
                            val end = endNumStr.toIntOrNull() ?: 1
                            if (!urlPattern.contains("$1")) {
                                Toast.makeText(context, "URLパターンに $1 を含めてください", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val taskName = "Task_${System.currentTimeMillis()}"
                            val viewportW = viewportWidthStr.toIntOrNull() ?: 1920
                            val viewportH = viewportHeightStr.toIntOrNull() ?: 1080
                            val newId = dbHelper.addCrawlerTask(taskName, urlPattern, start, end, jsEnabled, showTab, displayMode, viewportW, viewportH)
                            if (newId != -1L) {
                                stateManager.startParameterizedCrawler(newId, (speedSeconds * 1000).toLong())
                                onDismiss()
                            } else {
                                Toast.makeText(context, "タスク登録に失敗しました", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (stateManager.isCrawlerRunning) "巡回キューに追加する" else "巡回タスクを開始する",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            TabRow(
                selectedTabIndex = tabIndex,
                containerColor = Color.Transparent,
                contentColor = primaryColor
            ) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text(if (editingTask != null) "設定編集" else "新規作成", color = if (tabIndex == 0) primaryColor else Color.Gray) }
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    text = { Text("タスク管理", color = if (tabIndex == 1) primaryColor else Color.Gray) }
                )
            }

            if (tabIndex == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = urlPattern,
                        onValueChange = { urlPattern = it },
                        label = { Text("URLパターン (数字の部分を $1 にしてください)") },
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primaryColor,
                            focusedLabelColor = primaryColor
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = startNumStr,
                            onValueChange = { startNumStr = it },
                            label = { Text("開始数値") },
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = primaryColor,
                                focusedLabelColor = primaryColor
                            )
                        )
                        OutlinedTextField(
                            value = endNumStr,
                            onValueChange = { endNumStr = it },
                            label = { Text("終了数値") },
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = primaryColor,
                                focusedLabelColor = primaryColor
                            )
                        )
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "画像巡回スピード（インターバル）: ${String.format("%.1f", speedSeconds)}秒",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )
                        Slider(
                            value = speedSeconds,
                            onValueChange = { speedSeconds = it },
                            valueRange = 0.5f..10.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = primaryColor,
                                activeTrackColor = primaryColor
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = jsEnabled,
                                onCheckedChange = { jsEnabled = it },
                                colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                            )
                            Text("JavaScript有効", color = Color.White, fontSize = 12.sp)
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = showTab,
                                onCheckedChange = { showTab = it },
                                colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                            )
                            Text("巡回画面を表示する", color = Color.White, fontSize = 12.sp)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.15f))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "デバイス解像度設定",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (displayMode == "MOBILE") primaryColor else Color.Transparent)
                                    .clickable { displayMode = "MOBILE" }
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("スマホ", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (displayMode == "PC") primaryColor else Color.Transparent)
                                    .clickable { displayMode = "PC" }
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("PC", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (displayMode == "PC") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = viewportWidthStr,
                                onValueChange = { viewportWidthStr = it },
                                label = { Text("幅 (px)") },
                                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = primaryColor,
                                    focusedLabelColor = primaryColor
                                )
                            )
                            OutlinedTextField(
                                value = viewportHeightStr,
                                onValueChange = { viewportHeightStr = it },
                                label = { Text("高さ (px)") },
                                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = primaryColor,
                                    focusedLabelColor = primaryColor
                                )
                            )
                        }
                    }
                }
            } else {
                CrawlerTaskList(
                    stateManager = stateManager,
                    dbHelper = dbHelper,
                    tasks = tasks,
                    speedSeconds = speedSeconds,
                    primaryColor = primaryColor,
                    refreshTasks = { refreshTasks() },
                    onEditTask = { task ->
                        editingTask = task
                        tabIndex = 0
                    },
                    onDismiss = onDismiss
                )
            }

            if (stateManager.isCrawlerRunning) {
                val runningTaskId = stateManager.crawlerTaskId
                val runningTask = remember(runningTaskId, stateManager.crawlerVisitedCount) {
                    runningTaskId?.let { dbHelper.getCrawlerTask(it) }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("巡回を実行中...", color = primaryColor, fontWeight = FontWeight.Bold)
                        if (runningTask != null) {
                            Text("現在のパラメータ $1: ${runningTask.currentNum} / ${runningTask.endNum}", color = Color.LightGray)
                        }
                        Text("ロード中URL: ${stateManager.crawlerCurrentUrl}", color = Color.LightGray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("処理中画像: ${if (stateManager.crawlerCurrentImageUrl.isNotEmpty()) stateManager.crawlerCurrentImageUrl else "なし"}", color = Color.LightGray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("巡回済みページ数: ${stateManager.crawlerVisitedCount} | 保存画像数: ${stateManager.crawlerDownloadedCount}", color = Color.White, fontSize = 12.sp)
                        
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("巡回画面を表示する", color = Color.White, fontSize = 12.sp)
                            Switch(
                                checked = stateManager.showCrawlerTabRealtime,
                                onCheckedChange = { isChecked ->
                                    stateManager.showCrawlerTabRealtime = isChecked
                                    if (isChecked) {
                                        stateManager.tabs.find { it.isCrawlerTab }?.let { crawlerTab ->
                                            stateManager.activeTabId = crawlerTab.id
                                        }
                                    } else {
                                        stateManager.tabs.find { !it.isCrawlerTab }?.let { normalTab ->
                                            stateManager.activeTabId = normalTab.id
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = primaryColor,
                                    checkedTrackColor = primaryColor.copy(alpha = 0.5f)
                                )
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        stateManager.stopParameterizedCrawler()
                        runningTaskId?.let { dbHelper.updateCrawlerTaskStatus(it, "PAUSED") }
                        refreshTasks()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red),
                    modifier = Modifier.fillMaxWidth().height(36.dp)
                ) {
                    Text("巡回をすべて一時停止", color = Color.White)
                }
            }
        }
    }
}
