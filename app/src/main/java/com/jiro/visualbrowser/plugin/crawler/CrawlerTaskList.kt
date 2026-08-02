package com.jiro.visualbrowser.plugin.crawler

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.data.CrawlerTask
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.plugin.crawler.startParameterizedCrawler

/**
 * CrawlerTaskList
 *
 * 目的: 自動巡回で実行された（または実行中の）過去のタスク一覧を表示し、一時停止・途中再開・最初から再開・削除といったタスク制御オプションをリスト形式で提供します。
 */
@Composable
fun CrawlerTaskList(
    stateManager: BrowserStateManager,
    dbHelper: BrowserDbHelper,
    tasks: List<CrawlerTask>,
    speedSeconds: Float,
    primaryColor: Color,
    refreshTasks: () -> Unit,
    onEditTask: (CrawlerTask) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    if (tasks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("登録されている巡回タスクはありません", color = Color.Gray, fontSize = 14.sp)
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tasks) { task ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = task.urlPattern,
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val statusColor = when (task.status) {
                                "COMPLETED" -> Color.Green
                                "RUNNING" -> primaryColor
                                "PAUSED" -> Color.Yellow
                                else -> Color.Gray
                            }
                            Text(
                                text = task.status,
                                color = statusColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = "パラメータ: ${task.currentNum} / ${task.endNum}",
                            color = Color.LightGray,
                            fontSize = 11.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (task.status == "RUNNING") {
                                TextButton(
                                    onClick = {
                                        dbHelper.updateCrawlerTaskStatus(task.id, "PAUSED")
                                        refreshTasks()
                                        Toast.makeText(context, "一時停止をリクエストしました", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text("一時停止", color = Color.Yellow)
                                }
                            } else if (task.status == "PENDING") {
                                TextButton(
                                    onClick = {
                                        dbHelper.updateCrawlerTaskStatus(task.id, "PAUSED")
                                        refreshTasks()
                                        Toast.makeText(context, "キューから除外しました", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text("一時停止", color = Color.Yellow)
                                }
                            } else {
                                val isCompleted = task.status == "COMPLETED"
                                val buttonText = if (stateManager.isCrawlerRunning) {
                                    if (isCompleted) "最初からキューに追加" else "途中からキューに追加"
                                } else {
                                    if (isCompleted) "最初から再開" else "途中から再開"
                                }
                                TextButton(
                                    onClick = {
                                        if (isCompleted) {
                                            dbHelper.updateCrawlerTaskProgress(task.id, task.startNum, "PENDING")
                                        } else {
                                            dbHelper.updateCrawlerTaskStatus(task.id, "PENDING")
                                        }
                                        stateManager.startParameterizedCrawler(task.id, (speedSeconds * 1000).toLong())
                                        if (stateManager.isCrawlerRunning) {
                                            Toast.makeText(context, "キューに追加しました", Toast.LENGTH_SHORT).show()
                                            refreshTasks()
                                        } else {
                                            onDismiss()
                                        }
                                    }
                                ) {
                                    Text(buttonText, color = primaryColor)
                                }
                            }
                            if (task.status != "RUNNING" && task.status != "PENDING") {
                                TextButton(
                                    onClick = { onEditTask(task) }
                                ) {
                                    Text("編集", color = primaryColor)
                                }
                            }
                            TextButton(
                                onClick = {
                                    dbHelper.deleteCrawlerTask(task.id)
                                    refreshTasks()
                                }
                            ) {
                                Text("削除", color = Color.Red)
                            }
                        }
                    }
                }
            }
        }
    }
}
