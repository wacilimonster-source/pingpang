package com.pingpang.app.ui.battle

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.ai.AiPlanService
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.RatingScale
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.MatchRecord
import com.pingpang.app.data.model.RatingHistory
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 30 秒极速记比赛（选对手 + 点局分 + 定性失分标签 + 实时 Elo 胜率预测 + 赛后 AI 战术总结）。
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
    val latestRating by db.ratingHistoryDao().observeLatest().collectAsState(initial = null)
    val myScore = latestRating?.scoreAfter ?: 1400

    var selectedOppId by remember { mutableStateOf<Long?>(null) }
    var oppName by remember { mutableStateOf("") }
    var oppEstRating by remember { mutableIntStateOf(1400) }
    var games by remember { mutableStateOf(listOf(JsonUtils.GameScore(11, 8), JsonUtils.GameScore(11, 9))) }
    var selectedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var summary by remember { mutableStateOf("") }

    val myWonGames = games.count { it.me > it.opp }
    val oppWonGames = games.count { it.opp > it.me }
    val won = myWonGames >= oppWonGames
    val expectedPct = (RatingScale.expectedWinRate(myScore, oppEstRating) * 100).roundToInt()
    val predictedDelta = RatingScale.calcDelta(myScore, oppEstRating, won)
    val isUpset = RatingScale.isUpsetWin(myScore, oppEstRating, won)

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
                                o.estRating?.let { oppEstRating = it }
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("对手估分：", style = MaterialTheme.typography.bodySmall)
                listOf(1200, 1400, 1600, 1800, 2000).forEach { r ->
                    FilterChip(selected = oppEstRating == r, onClick = { oppEstRating = r }, label = { Text("$r") })
                }
            }
            Text(
                "赛前预期胜率 $expectedPct% · 预计自评分变化 ${if (predictedDelta >= 0) "+$predictedDelta" else "$predictedDelta"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // 局分快录
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("逐局比分（当前 $myWonGames:$oppWonGames ${if (won) "胜" else "负"}）", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    if (games.size < 7) games = games + JsonUtils.GameScore(11, 9)
                }) { Text("＋ 加一局") }
            }
            games.forEachIndexed { idx, g ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("第${idx + 1}局", style = MaterialTheme.typography.labelMedium)
                    OutlinedButton(
                        onClick = {
                            games = games.mapIndexed { i, x -> if (i == idx) x.copy(me = (x.me - 1).coerceAtLeast(0)) else x }
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("-") }
                    TnumText("${g.me}", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = {
                            games = games.mapIndexed { i, x -> if (i == idx) x.copy(me = x.me + 1) else x }
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("+") }
                    Text(":", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = {
                            games = games.mapIndexed { i, x -> if (i == idx) x.copy(opp = (x.opp - 1).coerceAtLeast(0)) else x }
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("-") }
                    TnumText("${g.opp}", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        onClick = {
                            games = games.mapIndexed { i, x -> if (i == idx) x.copy(opp = x.opp + 1) else x }
                        },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("+") }
                    if (games.size > 1) {
                        IconButton(onClick = { games = games.filterIndexed { i, _ -> i != idx } }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删局")
                        }
                    }
                }
            }
        }

        if (isUpset) {
            CuePill("爆冷获胜！击败高出自己 ${oppEstRating - myScore} 分的对手！")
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
                label = { Text("赛后一句复盘（可选）") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Button(
            onClick = {
                if (oppName.isBlank()) {
                    Toast.makeText(context, "请填写或选择对手", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                scope.launch {
                    val afterScore = (myScore + predictedDelta).coerceIn(400, 3200)
                    val today = LocalDate.now().toString()
                    val matchId = db.matchRecordDao().insert(
                        MatchRecord(
                            date = today,
                            opponentId = selectedOppId,
                            opponentName = oppName.trim(),
                            gamesJson = JsonUtils.gamesToJson(games),
                            result = if (won) "WIN" else "LOSE",
                            loseTagsJson = JsonUtils.listToString(selectedTags.toList()),
                            gearId = currentGear?.id,
                            ratingDelta = predictedDelta,
                            ratingAfter = afterScore,
                            summary = summary.trim(),
                        )
                    )
                    db.ratingHistoryDao().insert(
                        RatingHistory(
                            date = today,
                            matchId = matchId,
                            delta = predictedDelta,
                            scoreAfter = afterScore,
                            note = "${if (won) "胜" else "负"} ${oppName.trim()}",
                        )
                    )
                    Toast.makeText(context, "比赛已记录（自评分 $afterScore）", Toast.LENGTH_SHORT).show()
                    onDone()
                }
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(14.dp),
        ) { Text("保存比赛记录") }
        Spacer(Modifier.height(16.dp))
    }
}

/** 比赛详情与 AI 战术总结 */
@Composable
fun MatchDetailScreen(
    matchId: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database
    val match by db.matchRecordDao().observeById(matchId).collectAsState(initial = null)

    var aiLoading by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }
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
                Spacer(Modifier.weight(1f))
                TnumText(
                    "自评 ${m.ratingAfter} (${if (m.ratingDelta >= 0) "+${m.ratingDelta}" else "${m.ratingDelta}"})",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (m.ratingDelta >= 0) PingPangColors.JadeGreen else PingPangColors.BallOrange,
                )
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

        AppCard {
            Text("AI 战术复盘", style = MaterialTheme.typography.titleSmall)
            when {
                aiLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(end = 8.dp))
                    Text("AI 正在生成战术总结…")
                }
                m.aiSummaryJson.isNotBlank() -> Text(m.aiSummaryJson, style = MaterialTheme.typography.bodyMedium)
                else -> Button(
                    onClick = {
                        val cfg = AiPlanService.configOrNull(context)
                        if (cfg == null) {
                            aiError = "尚未配置 AI，请先在「我 → AI 设置」填入你自己的 API Key"
                            return@Button
                        }
                        aiLoading = true
                        scope.launch {
                            try {
                                val info = buildString {
                                    append("对手：${m.opponentName}\n结果：${if (m.result == "WIN") "胜" else "负"}\n")
                                    append("各局比分：${games.joinToString(", ") { "${it.me}:${it.opp}" }}\n")
                                    if (tags.isNotEmpty()) append("核心胜负标签：${tags.joinToString("、")}\n")
                                    if (m.summary.isNotBlank()) append("我的复盘：${m.summary}")
                                }
                                val res = AiPlanService.generateMatchSummary(cfg, info)
                                db.matchRecordDao().update(m.copy(aiSummaryJson = res))
                            } catch (e: Exception) {
                                aiError = "AI 请求失败：${e.message}"
                            } finally {
                                aiLoading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("✨ 生成本场 AI 战术总结") }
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

    aiError?.let { err ->
        AlertDialog(
            onDismissRequest = { aiError = null },
            title = { Text("提示") },
            text = { Text(err) },
            confirmButton = { TextButton(onClick = { aiError = null }) { Text("知道了") } },
        )
    }
}
