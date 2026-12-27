package com.pingpang.app.ui.battle

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.LocalImage
import kotlinx.coroutines.launch

/**
 * 统一技术档案详情（含置顶 Cue + 进度 + 关联视频 + 一键「动作进化对比」）。
 */
@Composable
fun SkillDetailScreen(
    skillId: Long,
    onBack: () -> Unit,
    onOpenVideo: (Long) -> Unit = {},
    onCompareEvolution: (List<Long>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val skill by db.skillCardDao().observeById(skillId).collectAsState(initial = null)
    val allVideos by db.videoClipDao().observeAll().collectAsState(initial = emptyList())

    var showEdit by remember { mutableStateOf(false) }
    var showAddProblem by remember { mutableStateOf(false) }
    var showVideoLink by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val sc = skill
    if (sc == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            TopBar("技术档案", onBack = onBack)
            Text("档案不存在或已删除")
        }
        return
    }

    val linkedIds = JsonUtils.stringToList(sc.linkedVideoIdsJson).mapNotNull { it.toLongOrNull() }
    val linkedClips = linkedIds
        .mapNotNull { id -> allVideos.find { it.id == id } }
        .sortedWith(compareBy<com.pingpang.app.data.model.VideoClip> { it.date }.thenBy { it.id })
    val problems = JsonUtils.stringToProblems(sc.problemsJson)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar(
            title = sc.name,
            onBack = onBack,
            actions = {
                TextButton(onClick = { showEdit = true }) { Text("编辑") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "删除") }
            },
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TagBadge(TrainingTemplates.roleLabel(sc.role), containerColor = MaterialTheme.colorScheme.primaryContainer)
            TagBadge("阶段：${sc.progress}")
        }

        if (sc.topCue.isNotBlank()) {
            CuePill("置顶练前口诀（同步首页）：${sc.topCue}", modifier = Modifier.fillMaxWidth())
        }

        AppCard {
            Text("动作要点", style = MaterialTheme.typography.titleSmall)
            Text(
                sc.keyPoints.ifBlank { "点击右上角「编辑」补充动作要点与练前口诀" },
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        // 常见毛病与针对解法（系统化沉淀踩坑经验）
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("常见毛病与解法（${problems.size}）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { showAddProblem = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" 记一条")
                }
            }
            if (problems.isEmpty()) {
                Text(
                    "把这项技术反复犯的毛病（如：起下旋易下网）和对应解法记下来，练前看一眼立竿见影",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                problems.forEachIndexed { idx, (q, a) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("毛病：$q", style = MaterialTheme.typography.bodyMedium, color = PingPangColors.BallOrangeLight)
                            if (a.isNotBlank()) {
                                Text("解法：$a", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val rest = problems.filterIndexed { i, _ -> i != idx }
                                    db.skillCardDao().update(
                                        sc.copy(
                                            problemsJson = JsonUtils.problemsToString(rest),
                                            updatedAt = System.currentTimeMillis(),
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除毛病", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // 关联视频与「动作进化对比（最早 vs 最新）」
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("动作成长视频（${linkedClips.size}）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { showVideoLink = true }) { Text("＋ 关联视频") }
            }
            if (linkedClips.size >= 2) {
                Button(
                    onClick = { onCompareEvolution(listOf(linkedClips.first().id, linkedClips.last().id)) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Filled.Compare, contentDescription = null)
                    Text(" 一键动作进化对比（最早 vs 最新）")
                }
            } else {
                Text(
                    "关联至少 2 段不同时期的视频后，可一键并排慢放看自己的动作进化",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            linkedClips.forEachIndexed { idx, v ->
                Row(
                    modifier = Modifier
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
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(v.title.ifBlank { "录像" }, style = MaterialTheme.typography.bodyMedium)
                            if (linkedClips.size >= 2 && idx == 0) {
                                TagBadge("最早")
                            } else if (linkedClips.size >= 2 && idx == linkedClips.lastIndex) {
                                TagBadge("最新", containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                        Text("${v.date} · ${(v.durationMs / 1000).coerceAtLeast(1)}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (showEdit) {
        var role by remember { mutableStateOf(sc.role) }
        var progress by remember { mutableStateOf(sc.progress) }
        var topCue by remember { mutableStateOf(sc.topCue) }
        var keyPoints by remember { mutableStateOf(sc.keyPoints) }
        AlertDialog(
            onDismissRequest = { showEdit = false },
            title = { Text("编辑技术档案") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TrainingTemplates.skillRoles.forEach { (k, label) ->
                            FilterChip(selected = role == k, onClick = { role = k }, label = { Text(label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("入门", "巩固", "熟练", "稳定").forEach { p ->
                            FilterChip(selected = progress == p, onClick = { progress = p }, label = { Text(p) })
                        }
                    }
                    OutlinedTextField(value = topCue, onValueChange = { topCue = it }, label = { Text("置顶练前口诀") }, singleLine = true)
                    OutlinedTextField(value = keyPoints, onValueChange = { keyPoints = it }, label = { Text("动作要点") }, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        db.skillCardDao().update(
                            sc.copy(
                                role = role,
                                progress = progress,
                                topCue = topCue.trim(),
                                keyPoints = keyPoints.trim(),
                                updatedAt = System.currentTimeMillis(),
                            )
                        )
                        showEdit = false
                        Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showEdit = false }) { Text("取消") } },
        )
    }

    if (showVideoLink) {
        var chosen by remember { mutableStateOf(linkedIds.toSet()) }
        AlertDialog(
            onDismissRequest = { showVideoLink = false },
            title = { Text("关联动作视频") },
            text = {
                if (allVideos.isEmpty()) {
                    Text("视频库为空")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(allVideos, key = { it.id }) { v ->
                            FilterChip(
                                selected = v.id in chosen,
                                onClick = { chosen = if (v.id in chosen) chosen - v.id else chosen + v.id },
                                label = { Text("${v.date} · ${v.title.ifBlank { "录像" }}") },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        db.skillCardDao().update(
                            sc.copy(
                                linkedVideoIdsJson = JsonUtils.listToString(chosen.map { it.toString() }),
                                updatedAt = System.currentTimeMillis(),
                            )
                        )
                        showVideoLink = false
                    }
                }) { Text("确定") }
            },
        )
    }

    if (showAddProblem) {
        var problem by remember { mutableStateOf("") }
        var solution by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddProblem = false },
            title = { Text("记录常见毛病与解法") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = problem,
                        onValueChange = { problem = it },
                        label = { Text("容易犯的毛病（如：起下旋下网）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = solution,
                        onValueChange = { solution = it },
                        label = { Text("对应解法（如：拍面略亮多向上摩擦）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val q = problem.trim()
                    if (q.isBlank()) return@TextButton
                    scope.launch {
                        val next = problems + (q to solution.trim())
                        db.skillCardDao().update(
                            sc.copy(
                                problemsJson = JsonUtils.problemsToString(next),
                                updatedAt = System.currentTimeMillis(),
                            )
                        )
                        showAddProblem = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddProblem = false }) { Text("取消") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除技术档案「${sc.name}」？") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { db.skillCardDao().delete(sc); onBack() }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}
