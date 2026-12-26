package com.pingpang.app.ui.plan

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.ai.AiPlanService
import com.pingpang.app.data.DataCleaner
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.VideoClip
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.util.LocalImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 训练记录详情（修复：中文化指标、渲染关联视频直跳比对、展示 Cue、四段式 AI 复盘）。
 */
@Composable
fun SessionDetailScreen(
    sessionId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onOpenCompare: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var reviewText by remember { mutableStateOf<String?>(null) }
    var reviewLoading by remember { mutableStateOf(false) }
    var reviewError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var previewPhoto by remember { mutableStateOf<String?>(null) }

    val session by db.trainingSessionDao().observeById(sessionId).collectAsState(initial = null)
    val allVideos by db.videoClipDao().observeAll().collectAsState(initial = emptyList())
    val allGears by db.gearDao().observeAll().collectAsState(initial = emptyList())

    LaunchedEffect(session?.id, session?.aiReviewJson) {
        reviewText = JsonUtils.aiReviewContent(session?.aiReviewJson)
    }

    val s = session
    if (s == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            TopBar("训练记录", onBack = onBack)
            Text("记录不存在或已删除")
        }
        return
    }

    val metricSummary = JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)
    val photos = JsonUtils.stringToList(s.photosJson)
    val linkedVideoIds = JsonUtils.stringToList(s.videosJson).mapNotNull { it.toLongOrNull() }
    val linkedVideos: List<VideoClip> = linkedVideoIds.mapNotNull { vid -> allVideos.find { it.id == vid } }
    val gearName = allGears.firstOrNull { it.id == s.gearId }?.let { "${it.blade} · ${it.fhRubber}/${it.bhRubber}" }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TopBar(
                title = "训练记录",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { onEdit(sessionId) }) { Icon(Icons.Filled.Edit, contentDescription = "编辑") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "删除") }
                },
            )
        }
        item {
            AppCard(contentPadding = PaddingValues(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TagBadge(
                        TrainingTemplates.typeLabel(s.type),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    TagBadge(TrainingTemplates.completedLabel(s.completed))
                    Text(s.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(s.content, style = MaterialTheme.typography.titleLarge)
                if (metricSummary.isNotBlank()) {
                    Text(metricSummary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (gearName != null) {
                    Text("器材：$gearName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (s.cueText.isNotBlank()) {
            item {
                CuePill(text = "留给下次提示：${s.cueText}", modifier = Modifier.fillMaxWidth())
            }
        }
        if (s.notes.isNotBlank()) {
            item {
                AppCard {
                    Text("问题与收获", style = MaterialTheme.typography.titleSmall)
                    Text(s.notes, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (linkedVideos.isNotEmpty()) {
            item {
                AppCard {
                    Text("关联视频（${linkedVideos.size}）", style = MaterialTheme.typography.titleSmall)
                    linkedVideos.forEach { v ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (v.thumbPath != null) {
                                LocalImage(
                                    path = v.thumbPath,
                                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(v.title.ifBlank { "${v.date} 训练视频" }, style = MaterialTheme.typography.bodyMedium)
                                Text("${v.durationMs / 1000}秒", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { onOpenCompare(v.id) }) {
                                Icon(Icons.Filled.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" 比对")
                            }
                        }
                    }
                }
            }
        }
        if (photos.isNotEmpty()) {
            item {
                Text("照片", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(photos.size) { i ->
                        LocalImage(
                            path = photos[i],
                            modifier = Modifier
                                .size(92.dp)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { previewPhoto = photos[i] },
                        )
                    }
                }
            }
        }
        item {
            AppCard {
                Text("AI 复盘（四维建议）", style = MaterialTheme.typography.titleSmall)
                when {
                    reviewLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Text("AI 正在分析…", Modifier.padding(start = 8.dp))
                    }
                    reviewText != null -> {
                        Text(reviewText!!, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                scope.launch {
                                    db.trainingSessionDao().update(s.copy(notes = (s.notes + "\n\n【AI 复盘】\n" + reviewText!!).trim()))
                                    Toast.makeText(context, "已采纳到笔记", Toast.LENGTH_SHORT).show()
                                }
                            }) { Text("采纳为笔记") }
                            OutlinedButton(onClick = { reviewText = null }) { Text("收起") }
                        }
                    }
                    else -> Button(
                        onClick = {
                            val config = AiPlanService.configOrNull(context)
                            if (config == null) {
                                reviewError = "尚未配置 AI，请先在「我 → AI 设置」填入你自己的 API Key"
                                return@Button
                            }
                            reviewLoading = true
                            scope.launch {
                                try {
                                    val info = buildString {
                                        append("日期：${s.date}\n内容：${s.content}\n完成：${TrainingTemplates.completedLabel(s.completed)}\n")
                                        if (metricSummary.isNotBlank()) append("数据：$metricSummary\n")
                                        if (s.cueText.isNotBlank()) append("下次提示：${s.cueText}\n")
                                        if (s.notes.isNotBlank()) append("问题与收获：${s.notes}")
                                    }
                                    val text = AiPlanService.generateReview(config, info)
                                    reviewText = text
                                    db.trainingSessionDao().update(s.copy(aiReviewJson = JsonUtils.aiReviewToJson(text)))
                                } catch (e: Exception) {
                                    reviewError = "AI 请求失败：${e.message ?: "网络错误"}"
                                } finally {
                                    reviewLoading = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("✨ 生成四维 AI 复盘") }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除记录？") },
            text = { Text("删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { DataCleaner.deleteSessionPhotos(s) }
                        db.trainingSessionDao().deleteById(sessionId)
                        onBack()
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }

    reviewError?.let { err ->
        AlertDialog(
            onDismissRequest = { reviewError = null },
            title = { Text("提示") },
            text = { Text(err) },
            confirmButton = { TextButton(onClick = { reviewError = null }) { Text("知道了") } },
        )
    }

    previewPhoto?.let { path ->
        com.pingpang.app.util.FullscreenPhotoPreview(path = path, onDismiss = { previewPhoto = null })
    }
}
