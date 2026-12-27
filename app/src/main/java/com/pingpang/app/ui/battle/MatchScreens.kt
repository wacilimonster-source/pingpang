package com.pingpang.app.ui.battle

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.MatchRecord
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * 30 秒极速记比赛（选对手 + 点局分 + 定性失分标签 + 赛后复盘笔记）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchEditScreen(
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    val opponents by db.opponentDao().observeAll().collectAsState(initial = emptyList())
    val currentGear by db.gearDao().observeCurrent().collectAsState(initial = null)

    var selectedOppId by remember { mutableStateOf<Long?>(null) }
    var oppName by remember { mutableStateOf("") }
    var games by remember { mutableStateOf(listOf(JsonUtils.GameScore(11, 8), JsonUtils.GameScore(11, 9))) }
    var selectedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var summary by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    val myWonGames = games.count { it.me > it.opp }
    val oppWonGames = games.count { it.opp > it.me }
    val won = myWonGames >= oppWonGames

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar("30 秒记一场比赛", onBack = onDone)

        // 对手选择
        AppCard {
            Text("对手", style = MaterialTheme.typography.titleSmall)
            if (opponents.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(opponents, key = { it.id }) { o ->
                        FilterChip(
                            selected = selectedOppId == o.id,
                            onClick = {
                                selectedOppId = o.id
                                oppName = o.name
                            },
                            label = { Text(o.name) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = oppName,
                onValueChange = { oppName = it; selectedOppId = null },
                label = { Text("对手称呼（可选档案或手填）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 局分快录（圆形紧凑步进器 + 常见局分 1 键添加）
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("逐局比分（$myWonGames:$oppWonGames ${if (won) "胜" else "负"}）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    if (games.size < 7) games = games + JsonUtils.GameScore(11, 9)
                }) { Text("＋ 加一局") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val presets = listOf("11:7" to (11 to 7), "11:9" to (11 to 9), "9:11" to (9 to 11), "7:11" to (7 to 11), "12:10" to (12 to 10))
                items(presets) { (label, pair) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            if (games.size < 7) games = games + JsonUtils.GameScore(pair.first, pair.second)
                        },
                        label = { Text("＋ $label") },
                    )
                }
            }
            games.forEachIndexed { idx, g ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("第${idx + 1}局", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(42.dp))
                    ScoreCircleBtn(isAdd = false) {
                        games = games.mapIndexed { i, x -> if (i == idx) x.copy(me = (x.me - 1).coerceAtLeast(0)) else x }
                    }
                    Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                        TnumText("${g.me}", style = MaterialTheme.typography.titleMedium)
                    }
                    ScoreCircleBtn(isAdd = true) {
                        games = games.mapIndexed { i, x -> if (i == idx) x.copy(me = x.me + 1) else x }
                    }
                    Text(":", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ScoreCircleBtn(isAdd = false) {
                        games = games.mapIndexed { i, x -> if (i == idx) x.copy(opp = (x.opp - 1).coerceAtLeast(0)) else x }
                    }
                    Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
                        TnumText("${g.opp}", style = MaterialTheme.typography.titleMedium)
                    }
                    ScoreCircleBtn(isAdd = true) {
                        games = games.mapIndexed { i, x -> if (i == idx) x.copy(opp = x.opp + 1) else x }
                    }
                    Spacer(Modifier.weight(1f))
                    if (games.size > 1) {
                        IconButton(onClick = { games = games.filterIndexed { i, _ -> i != idx } }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = "删局", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // 定性失分/制胜标签（拒绝拍脑袋编 9 个精确数字）
        AppCard {
            Text("核心胜负原因（点选 1~3 个标签）", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TrainingTemplates.matchReasonTags.forEach { tag ->
                    FilterChip(
                        selected = tag in selectedTags,
                        onClick = { selectedTags = if (tag in selectedTags) selectedTags - tag else selectedTags + tag },
                        label = { Text(tag) },
                    )
                }
            }
            OutlinedTextField(
                value = summary,
                onValueChange = { summary = it },
                label = { Text("赛后复盘笔记（自动汇入个人完整汇总）") },
                placeholder = { Text("赢在什么战术？输在哪个环节？下次再打他怎么调整…") },
                minLines = 4,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Button(
            onClick = {
                if (saving) return@Button
                if (oppName.isBlank()) {
                    Toast.makeText(context, "请填写或选择对手", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                saving = true
                scope.launch {
                    try {
                        val today = LocalDate.now().toString()
                        db.matchRecordDao().insert(
                            MatchRecord(
                                date = today,
                                opponentId = selectedOppId,
                                opponentName = oppName.trim(),
                                gamesJson = JsonUtils.gamesToJson(games),
                                result = if (won) "WIN" else "LOSE",
                                loseTagsJson = JsonUtils.listToString(selectedTags.toList()),
                                gearId = currentGear?.id,
                                summary = summary.trim(),
                            )
                        )
                        Toast.makeText(context, "比赛已记录", Toast.LENGTH_SHORT).show()
                        onDone()
                    } catch (e: Exception) {
                        saving = false
                        Toast.makeText(context, "保存失败：${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(14.dp),
        ) { Text(if (saving) "保存中…" else "保存比赛记录") }
        Spacer(Modifier.height(16.dp))
    }
}

/** 比赛详情与赛后复盘 */
@Composable
fun MatchDetailScreen(
    matchId: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val match by db.matchRecordDao().observeById(matchId).collectAsState(initial = null)
    var confirmDelete by remember { mutableStateOf(false) }

    val m = match
    if (m == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            TopBar("比赛详情", onBack = onBack)
            Text("记录不存在或已删除")
        }
        return
    }
    val games = JsonUtils.gamesFromJson(m.gamesJson)
    val tags = JsonUtils.stringToList(m.loseTagsJson)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopBar(
            title = "vs ${m.opponentName.ifBlank { "对手" }}",
            onBack = onBack,
            actions = {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "删除") }
            },
        )
        AppCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TagBadge(
                    if (m.result == "WIN") "获胜" else "惜败",
                    containerColor = if (m.result == "WIN") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                )
                Text(m.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (games.isNotEmpty()) {
                TnumText(
                    games.joinToString("   ") { "${it.me}:${it.opp}" },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            if (tags.isNotEmpty()) {
                Text("标签：${tags.joinToString(" · ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (m.summary.isNotBlank()) {
                Text(m.summary, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (m.aiSummaryJson.isNotBlank()) {
            AppCard {
                Text("历史战术复盘", style = MaterialTheme.typography.titleSmall)
                Text(m.aiSummaryJson, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除比赛记录？") },
            text = { Text("删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { db.matchRecordDao().delete(m); onBack() }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun ScoreCircleBtn(
    isAdd: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(32.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (isAdd) Icons.Filled.Add else Icons.Filled.Remove,
                contentDescription = if (isAdd) "加分" else "减分",
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
