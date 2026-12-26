package com.pingpang.app.ui.mine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.RatingScale
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 精简数据洞察页：近 8 周训练柱状图 + 个人最高纪录 + 离线自评分曲线 + 对手类型胜率 */
@Composable
fun InsightsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = (context.applicationContext as PingPangApp).database
    val sessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val matches by db.matchRecordDao().observeAll().collectAsState(initial = emptyList())
    val opponents by db.opponentDao().observeAll().collectAsState(initial = emptyList())
    val ratings by db.ratingHistoryDao().observeAll().collectAsState(initial = emptyList())

    val weeklyCounts = remember(sessions) {
        val today = LocalDate.now()
        (7 downTo 0).map { weeksAgo ->
            val end = today.minusWeeks(weeksAgo.toLong())
            val start = end.minusDays(6)
            sessions.count { s ->
                runCatching {
                    val d = LocalDate.parse(s.date)
                    !d.isBefore(start) && !d.isAfter(end)
                }.getOrDefault(false)
            }
        }
    }

    val bestRally = remember(sessions) {
        sessions.mapNotNull { JsonUtils.stringToStats(it.statsJson)["bestRally"] }.maxOrNull() ?: 0
    }
    val bestHitRate = remember(sessions) {
        sessions.mapNotNull { JsonUtils.stringToStats(it.statsJson)["hitRate"] }.maxOrNull() ?: 0
    }
    val totalHours = remember(sessions) { sessions.sumOf { it.durationMin } / 60.0 }

    val styleWinRates = remember(matches, opponents) {
        val oppMap = opponents.associateBy { it.id }
        val stat = LinkedHashMap<String, Pair<Int, Int>>() // tag -> (win, total)
        matches.forEach { m ->
            val tags = m.opponentId?.let { oppMap[it] }?.let { JsonUtils.stringToList(it.tagsJson) }.orEmpty()
            tags.forEach { t ->
                val cur = stat[t] ?: (0 to 0)
                stat[t] = (cur.first + if (m.result == "WIN") 1 else 0) to (cur.second + 1)
            }
        }
        stat.entries.toList().sortedByDescending { it.value.second }
    }

    val currentRating = ratings.lastOrNull()?.scoreAfter ?: 1400
    val tier = RatingScale.tierFor(currentRating)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar("数据洞察", onBack = onBack)

        // 核心 PR 卡片行
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            AppCard(Modifier.weight(1f), contentPadding = PaddingValues(14.dp)) {
                Text("累计训练", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TnumText(String.format("%.1f h", totalHours), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Text("${sessions.size} 次打卡", style = MaterialTheme.typography.labelSmall)
            }
            AppCard(Modifier.weight(1f), contentPadding = PaddingValues(14.dp)) {
                Text("最高连打", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TnumText(if (bestRally > 0) "${bestRally} 板" else "—", style = MaterialTheme.typography.titleLarge, color = PingPangColors.BallOrange)
                Text("稳定峰值 ${if (bestHitRate > 0) "$bestHitRate%" else "—"}", style = MaterialTheme.typography.labelSmall)
            }
        }

        // 近 8 周训练频次柱状图
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Text("近 8 周训练频次", style = MaterialTheme.typography.titleSmall)
            val maxC = (weeklyCounts.maxOrNull() ?: 3).coerceAtLeast(3)
            Canvas(Modifier.fillMaxWidth().height(110.dp).padding(top = 8.dp)) {
                val n = weeklyCounts.size
                val slotW = size.width / n
                val barW = slotW * 0.48f
                weeklyCounts.forEachIndexed { i, c ->
                    val barH = if (c == 0) 6f else (c.toFloat() / maxC) * (size.height - 12f)
                    val left = i * slotW + (slotW - barW) / 2f
                    drawRoundRect(
                        color = if (c >= 3) PingPangColors.TableBlue else PingPangColors.TableBlueLight.copy(alpha = 0.55f),
                        topLeft = Offset(left, size.height - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                }
            }
            Text("深蓝 = 达成每周 ≥3 次目标", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // 离线自评分曲线
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("本地自评分趋势", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TagBadge("$currentRating · ${tier.code}")
            }
            if (ratings.size < 2) {
                Text("记录 2 场以上比赛后展示实力成长曲线", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val pts = ratings.takeLast(20).map { it.scoreAfter.toFloat() }
                val minV = (pts.minOrNull() ?: 1200f) - 25f
                val maxV = (pts.maxOrNull() ?: 1600f) + 25f
                val span = (maxV - minV).coerceAtLeast(10f)
                Canvas(Modifier.fillMaxWidth().height(90.dp).padding(top = 6.dp)) {
                    val path = Path()
                    pts.forEachIndexed { idx, v ->
                        val x = idx * size.width / (pts.size - 1)
                        val y = size.height - ((v - minV) / span) * size.height
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        drawCircle(PingPangColors.BallOrange, radius = 5f, center = Offset(x, y))
                    }
                    drawPath(path, PingPangColors.TableBlue, style = Stroke(width = 4f, cap = StrokeCap.Round))
                }
            }
        }

        // 对手打法类型胜率
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Text("对不同打法胜率", style = MaterialTheme.typography.titleSmall)
            if (styleWinRates.isEmpty()) {
                Text("给对手打上打法标签并记录比赛后，自动聚合你的克星与优势打法", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                styleWinRates.forEach { (tag, pair) ->
                    val pct = (pair.first * 100 / pair.second.coerceAtLeast(1))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(tag, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TnumText("${pair.first}胜/${pair.second}场 · $pct%", style = MaterialTheme.typography.labelLarge, color = if (pct >= 50) PingPangColors.JadeGreen else PingPangColors.BallOrange)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
