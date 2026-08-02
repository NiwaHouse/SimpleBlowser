package com.jiro.visualbrowser.plugin.gallery

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.data.CrawlerTask
import com.jiro.visualbrowser.core.ui.CardDarkBlue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * TaskListScreen
 *
 * 目的: 保存された自動巡回タスク履歴の一覧を表示する画面です。
 * 各タスクカードには、タスクで保存された最初の画像をサムネイルとして表示し、URLパターン、画像枚数、データ容量、実行日時が表示されます。
 * タップでそのタスクの画像一覧詳細に遷移でき、ゴミ箱ボタンからタスクと画像を削除できます。
 */
@Composable
fun TaskListScreen(
    taskList: List<CrawlerTask>,
    dbHelper: BrowserDbHelper,
    onTaskClick: (CrawlerTask) -> Unit,
    onDeleteTask: (CrawlerTask) -> Unit
) {
    if (taskList.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("自動巡回タスクの履歴はありません", color = Color.Gray, fontSize = 14.sp)
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(taskList) { task ->
                val images = remember(task.id) { dbHelper.getCrawlerImages(task.id) }
                val totalSize = remember(images) { images.sumOf { it.fileSize } }
                val thumbnailFile = remember(images) { images.firstOrNull()?.let { File(it.filePath) } }
                val dateStr = remember(task.createdAt) {
                    SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(task.createdAt))
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = CardDarkBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTaskClick(task) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbnailFile != null && thumbnailFile.exists()) {
                                val bitmap = remember(thumbnailFile) {
                                    try {
                                        BitmapFactory.decodeFile(thumbnailFile.absolutePath)
                                    } catch (e: Exception) {
                                        null
                                    }
                                }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            } else {
                                  Text("No Img", color = Color.Gray, fontSize = 10.sp)
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = task.urlPattern,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${images.size} 枚の画像 · ${formatBytes(totalSize)}",
                                color = Color.LightGray,
                                fontSize = 12.sp
                            )
                            Text(
                                text = dateStr,
                                color = Color.Gray,
                                fontSize = 11.sp
                            )
                        }

                        IconButton(onClick = { onDeleteTask(task) }) {
                            Icon(Icons.Default.Delete, contentDescription = "削除", tint = Color.Red)
                        }
                    }
                }
            }
        }
    }
}
