package com.jiro.visualbrowser.plugin.gallery

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.data.CrawlerImage
import com.jiro.visualbrowser.data.CrawlerTask
import com.jiro.visualbrowser.core.ui.CardDarkBlue
import com.jiro.visualbrowser.core.ui.DeepDarkBlue
import com.jiro.visualbrowser.core.ui.NeonIndigo
import kotlinx.coroutines.delay

/**
 * ImageGalleryScreen
 *
 * 目的: 保存済み自動巡回画像のライブラリ（ギャラリー）画面のコンテナを構成する Composable です。
 * タスク履歴リスト、特定タスクの画像グリッド、全画面スライドショービューアーの間のモード切り替え（GalleryMode）や、
 * スライドショーのオートプレイインターバルタイマー、および再生設定ダイアログのポップアップを管理します。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageGalleryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dbHelper = remember { BrowserDbHelper(context) }

    var currentMode by remember { mutableStateOf(GalleryMode.TaskList) }
    var taskList by remember { mutableStateOf<List<CrawlerTask>>(emptyList()) }
    var selectedTask by remember { mutableStateOf<CrawlerTask?>(null) }
    var imageList by remember { mutableStateOf<List<CrawlerImage>>(emptyList()) }
    var currentImageIndex by remember { mutableIntStateOf(0) }

    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    var isSlideShowRunning by remember { mutableStateOf(false) }
    var slideShowIntervalSeconds by remember { mutableStateOf(3.0f) } // 0.5s 〜 15s
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showMetadata by remember { mutableStateOf(true) }
    var slideShowEndBehavior by remember { mutableStateOf("LOOP_CURRENT") } // "LOOP_CURRENT", "NEXT_TASK", "PREV_TASK", "RANDOM_TASK"

    fun getNextTask(currentId: Long?): CrawlerTask? {
        if (currentId == null || taskList.isEmpty()) return null
        val currentIndex = taskList.indexOfFirst { it.id == currentId }
        if (currentIndex == -1) return null
        val nextIndex = (currentIndex + 1) % taskList.size
        return taskList[nextIndex]
    }

    fun getPrevTask(currentId: Long?): CrawlerTask? {
        if (currentId == null || taskList.isEmpty()) return null
        val currentIndex = taskList.indexOfFirst { it.id == currentId }
        if (currentIndex == -1) return null
        val prevIndex = if (currentIndex - 1 < 0) taskList.size - 1 else currentIndex - 1
        return taskList[prevIndex]
    }

    fun getRandomTask(currentId: Long?): CrawlerTask? {
        if (taskList.isEmpty()) return null
        if (taskList.size == 1) return taskList[0]
        val otherTasks = taskList.filter { it.id != currentId }
        if (otherTasks.isEmpty()) return null
        return otherTasks.random()
    }

    fun moveToNextValidTask(currentId: Long, direction: String): Boolean {
        var tempId = currentId
        val visitedIds = mutableSetOf<Long>()
        while (visitedIds.size < taskList.size) {
            val targetTask = when (direction) {
                "NEXT" -> getNextTask(tempId)
                "PREV" -> getPrevTask(tempId)
                "RANDOM" -> getRandomTask(tempId)
                else -> null
            }
            if (targetTask == null) return false
            visitedIds.add(targetTask.id)
            val images = dbHelper.getCrawlerImages(targetTask.id)
            if (images.isNotEmpty()) {
                selectedTask = targetTask
                imageList = images
                currentImageIndex = 0
                scale = 1f
                offset = Offset.Zero
                return true
            }
            tempId = targetTask.id
        }
        return false
    }

    fun refreshTasks() {
        taskList = dbHelper.getCrawlerTasks()
    }

    fun loadImagesForTask(taskId: Long) {
        imageList = dbHelper.getCrawlerImages(taskId)
    }

    fun advanceToNextImage() {
        if (imageList.isEmpty()) return
        if (currentImageIndex < imageList.size - 1) {
            currentImageIndex++
        } else {
            val currentTaskId = selectedTask?.id
            if (currentTaskId != null) {
                when (slideShowEndBehavior) {
                    "LOOP_CURRENT" -> {
                        currentImageIndex = 0
                    }
                    "NEXT_TASK" -> {
                        val success = moveToNextValidTask(currentTaskId, "NEXT")
                        if (!success) {
                            currentImageIndex = 0
                        }
                    }
                    "PREV_TASK" -> {
                        val success = moveToNextValidTask(currentTaskId, "PREV")
                        if (!success) {
                            currentImageIndex = 0
                        }
                    }
                    "RANDOM_TASK" -> {
                        val success = moveToNextValidTask(currentTaskId, "RANDOM")
                        if (!success) {
                            currentImageIndex = 0
                        }
                    }
                }
            } else {
                currentImageIndex = 0
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshTasks()
    }

    if (isSlideShowRunning && imageList.isNotEmpty()) {
        LaunchedEffect(currentImageIndex, slideShowIntervalSeconds, slideShowEndBehavior) {
            delay((slideShowIntervalSeconds * 1000).toLong())
            if (isSlideShowRunning) {
                advanceToNextImage()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (currentMode) {
                            GalleryMode.TaskList -> "自動巡回画像ライブラリ"
                            GalleryMode.TaskDetail -> selectedTask?.urlPattern ?: "タスク詳細"
                            GalleryMode.FullScreen -> "全画面表示 (${currentImageIndex + 1}/${imageList.size})"
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        when (currentMode) {
                            GalleryMode.TaskList -> onBack()
                            GalleryMode.TaskDetail -> currentMode = GalleryMode.TaskList
                            GalleryMode.FullScreen -> {
                                isSlideShowRunning = false
                                currentMode = GalleryMode.TaskDetail
                            }
                        }
                    }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "戻る", tint = Color.White)
                    }
                },
                actions = {
                    if (currentMode == GalleryMode.FullScreen) {
                        IconButton(onClick = { isSlideShowRunning = !isSlideShowRunning }) {
                            Icon(
                                imageVector = if (isSlideShowRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "スライドショー",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = { showSettingsDialog = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "詳細設定", tint = Color.White)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DeepDarkBlue)
            )
        },
        containerColor = DeepDarkBlue,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentMode) {
                GalleryMode.TaskList -> {
                    TaskListScreen(
                        taskList = taskList,
                        dbHelper = dbHelper,
                        onTaskClick = { task ->
                            selectedTask = task
                            loadImagesForTask(task.id)
                            currentMode = GalleryMode.TaskDetail
                        },
                        onDeleteTask = { task ->
                            dbHelper.deleteCrawlerTask(task.id)
                            refreshTasks()
                        }
                    )
                }
                GalleryMode.TaskDetail -> {
                    TaskDetailScreen(
                        imageList = imageList,
                        onImageClick = { index ->
                            currentImageIndex = index
                            currentMode = GalleryMode.FullScreen
                        }
                    )
                }
                GalleryMode.FullScreen -> {
                    if (imageList.isNotEmpty()) {
                        val image = imageList[currentImageIndex]
                        FullScreenImageViewer(
                            image = image,
                            scale = scale,
                            offset = offset,
                            onScaleChange = { scale = it },
                            onOffsetChange = { offset = it },
                            showMetadata = showMetadata,
                            onNextImage = {
                                advanceToNextImage()
                            }
                        )
                    }
                }
            }

            if (showSettingsDialog) {
                Dialog(onDismissRequest = { showSettingsDialog = false }) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CardDarkBlue),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "スライドショー詳細設定",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                "次の画像へ移動する時間: ${String.format("%.1f", slideShowIntervalSeconds)}秒",
                                color = Color.LightGray,
                                fontSize = 13.sp
                            )
                            Slider(
                                value = slideShowIntervalSeconds,
                                onValueChange = { slideShowIntervalSeconds = it },
                                valueRange = 0.5f..15.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = NeonIndigo,
                                    activeTrackColor = NeonIndigo
                                )
                            )

                            HorizontalDivider(color = Color.Gray.copy(alpha = 0.3f))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showMetadata = !showMetadata }
                                    .padding(vertical = 4.dp)
                            ) {
                                androidx.compose.material3.Checkbox(
                                    checked = showMetadata,
                                    onCheckedChange = { showMetadata = it },
                                    colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = NeonIndigo)
                                )
                                Text("画像メタデータをオーバーレイ表示する", color = Color.White, fontSize = 13.sp)
                            }

                            HorizontalDivider(color = Color.Gray.copy(alpha = 0.3f))

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("スライドショー終了時の移行動作", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                
                                listOf(
                                    "LOOP_CURRENT" to "現在のタスクをループ",
                                    "NEXT_TASK" to "次のIDのスライドショーを開始",
                                    "PREV_TASK" to "前のIDのスライドショーを開始",
                                    "RANDOM_TASK" to "ランダムなIDのスライドショーを開始"
                                ).forEach { (key, label) ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { slideShowEndBehavior = key }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        androidx.compose.material3.RadioButton(
                                            selected = slideShowEndBehavior == key,
                                            onClick = { slideShowEndBehavior = key },
                                            colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = NeonIndigo)
                                        )
                                        Text(label, color = Color.LightGray, fontSize = 12.sp)
                                    }
                                }
                            }

                            Button(
                                onClick = { showSettingsDialog = false },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonIndigo),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("決定", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}
