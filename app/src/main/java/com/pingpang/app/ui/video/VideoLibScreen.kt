package com.pingpang.app.ui.video

import android.media.MediaMetadataRetriever
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.DataCleaner
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.VideoThumbnailer
import com.pingpang.app.data.model.VideoClip
import com.pingpang.app.ui.common.PingPangViewModelFactory
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.SegmentedPill
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.LocalImage
import com.pingpang.app.util.MediaHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tab 2 ·「影」视频库（我的/参考分区 + 易读标题/标签编辑 + 悬浮进入比对工作台）。
 */
@Composable
fun VideoLibScreen(
    onOpenVideo: (Long) -> Unit,
    onRecord: (mode: String) -> Unit,
    onCompare: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val dao = db.videoClipDao()

    val vm: VideoViewModel = viewModel(factory = PingPangViewModelFactory(videoClipDao = dao))
    val clips by vm.clips.collectAsState(initial = emptyList())

    var tabIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = 我的, 1 = 参考
    var importing by remember { mutableStateOf(false) }
    var tagFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<VideoClip?>(null) }
    var editTarget by remember { mutableStateOf<VideoClip?>(null) }

    val myCount = remember(clips) { clips.count { !it.isReference } }
    val refCount = remember(clips) { clips.count { it.isReference } }

    val tabClips = remember(clips, tabIndex) {
        clips.filter { if (tabIndex == 0) !it.isReference else it.isReference }
    }
    val allTags = remember(tabClips) {
        tabClips.flatMap { JsonUtils.stringToList(it.tagsJson) }.distinct().sorted()
    }
    val visibleClips = remember(tabClips, tagFilter) {
        tabClips.filter { c -> tagFilter == null || tagFilter in JsonUtils.stringToList(c.tagsJson) }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true
        val asReference = (tabIndex == 1)
        scope.launch {
            try {
                val skip = withContext(Dispatchers.IO) {
                    if (!MediaHelper.ensureStorage(context, 100L * 1024 * 1024)) {
                        throw IllegalStateException("存储空间不足")
                    }
                    val existing = dao.all()
                    var skipped = 0
                    uris.forEach { uri ->
                        val path = MediaHelper.copyToInternal(context, uri, "videos") ?: return@forEach
                        val isDup = existing.any { e ->
                            MediaHelper.copiedName(e.filePath) == MediaHelper.copiedName(path) &&
                                File(e.filePath).length() == File(path).length()
                        }
                        if (isDup) {
                            File(path).delete()
                            skipped++
                            return@forEach
                        }
                        var duration = 0L
                        var fps = 30f
                        runCatching {
                            val r = MediaMetadataRetriever()
                            r.setDataSource(path)
                            duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                            val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull()
                            if (frames != null && duration > 0) fps = (frames * 1000f / duration).coerceIn(15f, 240f)
                            r.release()
                        }
                        val thumb = VideoThumbnailer.generate(context, path)
                        val cleanTitle = MediaHelper.copiedName(path).substringBeforeLast('.')
                        dao.insert(
                            VideoClip(
                                filePath = path,
                                date = java.time.LocalDate.now().toString(),
                                source = "IMPORTED",
                                tagsJson = if (asReference) JsonUtils.listToString(listOf("参考标准")) else "[]",
                                durationMs = duration,
                                thumbPath = thumb,
                                title = cleanTitle,
                                isReference = asReference,
                                fps = fps,
                            )
                        )
                    }
                    skipped
                }
                Toast.makeText(
                    context,
                    if (skip > 0) "导入完成（跳过 $skip 个重复）" else "导入完成",
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "导入失败：${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                importing = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("动作影像", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { importer.launch("video/*") }, enabled = !importing) {
                    Icon(Icons.Filled.FileUpload, contentDescription = "导入视频")
                }
                IconButton(onClick = { onRecord("record") }) {
                    Icon(Icons.Filled.Videocam, contentDescription = "拍摄/延迟回看", tint = PingPangColors.BallOrange)
                }
            }

            SegmentedPill(
                options = listOf("我的 ($myCount)", "参考 ($refCount)"),
                selectedIndex = tabIndex,
                onSelect = { tabIndex = it; tagFilter = null },
            )

            if (allTags.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = tagFilter == null, onClick = { tagFilter = null }, label = { Text("全部") })
                    }
                    items(allTags) { tag ->
                        FilterChip(selected = tagFilter == tag, onClick = { tagFilter = tag }, label = { Text(tag) })
                    }
                }
            }

            if (visibleClips.isEmpty()) {
                EmptyStateCard(
                    title = if (tabIndex == 0) "还没有训练视频" else "还没有参考视频",
                    subtitle = if (tabIndex == 0) "点右上角拍摄或导入，支持 60fps 录像、延迟回看与动作并排比对"
                    else "导入职业选手或教学视频到「参考」区，方便与自己的动作并排逐帧对照",
                    actionLabel = if (tabIndex == 0) "去拍摄 / 延迟回看 →" else "从相册导入参考视频 →",
                    onAction = { if (tabIndex == 0) onRecord("record") else importer.launch("video/*") },
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 84.dp),
                ) {
                    items(visibleClips, key = { it.id }) { clip ->
                        VideoGridItem(
                            clip = clip,
                            onClick = { onOpenVideo(clip.id) },
                            onEdit = { editTarget = clip },
                            onToggleReference = {
                                scope.launch { dao.update(clip.copy(isReference = !clip.isReference)) }
                            },
                            onDelete = { deleteTarget = clip },
                        )
                    }
                }
            }
        }

        // 悬浮主按钮：直达沉浸动作比对工作台
        FloatingActionButton(
            onClick = onCompare,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
        ) {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Compare, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("动作比对", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    // 标题与标签编辑对话框
    editTarget?.let { clip ->
        var title by remember(clip.id) { mutableStateOf(clip.title) }
        var tags by remember(clip.id) { mutableStateOf(JsonUtils.stringToList(clip.tagsJson).toSet()) }
        var isRef by remember(clip.id) { mutableStateOf(clip.isReference) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("整理视频信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("动作名称（如：反手拧拉）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("标签", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(TrainingTemplates.videoQuickTags) { t ->
                            FilterChip(
                                selected = t in tags,
                                onClick = { tags = if (t in tags) tags - t else tags + t },
                                label = { Text(t) },
                            )
                        }
                    }
                    FilterChip(
                        selected = isRef,
                        onClick = { isRef = !isRef },
                        label = { Text(if (isRef) "✓ 归类为参考/教学视频" else "归类为参考/教学视频") },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        dao.update(
                            clip.copy(
                                title = title.trim(),
                                tagsJson = JsonUtils.listToString(tags.toList()),
                                isReference = isRef,
                            )
                        )
                        editTarget = null
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editTarget = null }) { Text("取消") } },
        )
    }

    deleteTarget?.let { clip ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除视频？") },
            text = { Text("选择删除方式：") },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                dao.delete(clip)
                                deleteTarget = null
                                Toast.makeText(context, "已从记录删除（文件保留）", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("仅从记录删除") }
                    Button(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    DataCleaner.removeVideoRefs(db, clip.id)
                                    db.rallyClipDao().deleteForVideo(clip.id)
                                    File(clip.filePath).delete()
                                    clip.thumbPath?.let { File(it).delete() }
                                }
                                dao.delete(clip)
                                deleteTarget = null
                                Toast.makeText(context, "已删除记录与本地文件", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("连同原始文件一起删除") }
                    TextButton(onClick = { deleteTarget = null }, modifier = Modifier.fillMaxWidth()) { Text("取消") }
                }
            },
        )
    }
}

@Composable
private fun VideoGridItem(
    clip: VideoClip,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleReference: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val firstTag = JsonUtils.stringToList(clip.tagsJson).firstOrNull()
    val displayTitle = clip.title.ifBlank { firstTag ?: "${clip.date} 录像" }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.aspectRatio(1.25f),
    ) {
        Box(Modifier.fillMaxSize().background(Color(0xFF111827))) {
            if (clip.thumbPath != null) {
                LocalImage(
                    path = clip.thumbPath,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // 左上角磨砂时长徽标（亮/暗背景均高对比清晰可读）
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                TnumText(
                    text = "${(clip.durationMs / 1000).coerceAtLeast(1)}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
            // 底部柔和渐变保证标题绝对可读
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(78.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))))
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    clip.date,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
            // 右上角精致 26dp 磨砂圆底菜单按钮（规避 IconButton 48dp 撑大圆底）
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.50f))
                        .clickable { menuExpanded = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "更多", tint = Color.White, modifier = Modifier.size(15.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(text = { Text("编辑标题与标签") }, onClick = { menuExpanded = false; onEdit() })
                    DropdownMenuItem(
                        text = { Text(if (clip.isReference) "移回「我的」" else "移至「参考」") },
                        onClick = { menuExpanded = false; onToggleReference() },
                    )
                    DropdownMenuItem(text = { Text("删除") }, onClick = { menuExpanded = false; onDelete() })
                }
            }
        }
    }
}
