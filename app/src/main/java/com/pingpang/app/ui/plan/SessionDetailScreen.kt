package com.pingpang.app.ui.plan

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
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
 * 训练记录详情（纯本地版：中文指标、备注正文、关联视频直跳比对、照片预览，兼容展示历史复盘文本）。
 */
@Composable
fun SessionDetailScreen(
    sessionId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onOpenVideo: (Long) -> Unit = {},
    onOpenCompare: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var confirmDelete by remember { mutableStateOf(false) }
    var previewPhoto by remember { mutableStateOf<String?>(null) }

    val session by db.trainingSessionDao().observeById(sessionId).collectAsState(initial = null)
    val allVideos by db.videoClipDao().observeAll().collectAsState(initial = emptyList())
    val allGears by db.gearDao().observeAll().collectAsState(initial = emptyList())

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
    val legacyReview = JsonUtils.aiReviewContent(s.aiReviewJson)

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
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
        if (s.notes.isNotBlank()) {
            item {
                AppCard {
                    Text("训练备注与心得", style = MaterialTheme.typography.titleSmall)
                    Text(s.notes, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        val cueNormalized = s.cueText.trim()
        val notesNormalized = s.notes.trim()
        if (cueNormalized.isNotBlank() && !notesNormalized.startsWith(cueNormalized)) {
            item {
                CuePill(text = "动作要点提示：$cueNormalized", modifier = Modifier.fillMaxWidth())
            }
        }
        if (linkedVideos.isNotEmpty()) {
            item {
                AppCard {
                    Text("关联视频（${linkedVideos.size}）", style = MaterialTheme.typography.titleSmall)
                    linkedVideos.forEach { v ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenVideo(v.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (v.thumbPath != null) {
                                LocalImage(
                                    path = v.thumbPath,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(v.title.ifBlank { "${v.date} 训练视频" }, style = MaterialTheme.typography.bodyMedium)
                                Text("${(v.durationMs / 1000).coerceAtLeast(1)}秒 · 点击精看", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            contentScale = ContentScale.Crop,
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
        // 兼容旧版本已保存的历史复盘文本（只读留存，不丢老数据）
        if (!legacyReview.isNullOrBlank()) {
            item {
                AppCard {
                    Text("历史复盘记录", style = MaterialTheme.typography.titleSmall)
                    Text(legacyReview, style = MaterialTheme.typography.bodyMedium)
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

    previewPhoto?.let { path ->
        com.pingpang.app.util.FullscreenPhotoPreview(path = path, onDismiss = { previewPhoto = null })
    }
}
