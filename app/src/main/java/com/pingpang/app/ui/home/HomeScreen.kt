package com.pingpang.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.ui.common.PingPangViewModelFactory
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.HeroActionCard
import com.pingpang.app.ui.components.SectionTitle
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Tab 1 ·「练」首页（极简双层结构）：
 * 唯一视觉主角（行动卡 + 练前 Cue）→ 极简阶段进度 → 14 天热力点阵 → 最近 3 条记录。
 */
@Composable
fun HomeScreen(
    onStartLive: (planId: Long, content: String, cue: String) -> Unit,
    onCheckin: (planId: Long, content: String) -> Unit,
    onOpenPlans: () -> Unit,
    onOpenPlanDetail: (Long) -> Unit,
    onOpenCoach: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSession: (Long) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as PingPangApp
    val db = app.database

    val vm: DashboardViewModel = viewModel(
        factory = PingPangViewModelFactory(
            stagePlanDao = db.stagePlanDao(),
            trainingDao = db.trainingSessionDao(),
            weekPlanDao = db.weekPlanDao(),
            videoClipDao = db.videoClipDao(),
        )
    )
    val month by vm.month.collectAsState()
    val heatmap by vm.heatmap.collectAsState()
    val stage by vm.stage.collectAsState()
    val activeStages by db.stagePlanDao().observeActive().collectAsState(initial = emptyList())
    val allSessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val allSkills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())

    val activeStage = activeStages.firstOrNull()
    val activeWeeks by remember(activeStage?.id) {
        if (activeStage != null) db.weekPlanDao().observeForStage(activeStage.id)
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    // 练前一句话 Cue：优先取最近一次打卡留下的下次提示，否则取技术卡置顶口诀
    val activeCue = remember(allSessions, allSkills) {
        allSessions.firstOrNull { it.cueText.isNotBlank() }?.cueText
            ?: allSkills.firstOrNull { it.topCue.isNotBlank() }?.topCue
            ?: "沉肩盯球，等来球到高点再收前臂摩擦"
    }

    // 推导今日推荐训练课
    val nextLesson = remember(activeStage, activeWeeks, allSessions) {
        if (activeStage == null || activeWeeks.isEmpty()) {
            Triple(-1L, "自由训练 · 专注动作质量", "无进行中计划，随时开练")
        } else {
            val daysElapsed = runCatching {
                java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(activeStage.startDate), LocalDate.now()).toInt()
            }.getOrDefault(0).coerceAtLeast(0)
            val weekNo = (daysElapsed / 7 + 1).coerceIn(1, activeWeeks.size)
            val week = activeWeeks.firstOrNull { it.weekNo == weekNo } ?: activeWeeks.first()
            val lessons = JsonUtils.sessionsFromJson(week.sessionsJson)
            val recentContents = allSessions.take(5).map { it.content }.toSet()
            val pick = lessons.firstOrNull { it.second !in recentContents } ?: lessons.firstOrNull()
            val title = pick?.second ?: week.theme
            val subtitle = "第 ${week.weekNo} 周 · ${week.theme}"
            Triple(activeStage.id, title, subtitle)
        }
    }

    val todayLabel = remember {
        LocalDate.now().format(DateTimeFormatter.ofPattern("M月d日 E", Locale.CHINA))
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 顶栏：标题 + 计划/AI顾问 轻量入口
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("乒乓训练助手", style = MaterialTheme.typography.headlineSmall)
                Text(todayLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onOpenPlans) {
                Icon(Icons.AutoMirrored.Filled.EventNote, contentDescription = "训练计划")
            }
            IconButton(onClick = onOpenCoach) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = "AI 顾问", tint = PingPangColors.BallOrange)
            }
        }

        // 唯一视觉主角：实心球台蓝行动卡
        HeroActionCard {
            CuePill(text = "练前提示：$activeCue", onDark = true)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    nextLesson.third,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.78f),
                )
                Text(
                    nextLesson.second,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onStartLive(nextLesson.first, nextLesson.second, activeCue) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = PingPangColors.TableBlueDark,
                    ),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("开始练", fontWeight = FontWeight.SemiBold)
                }
                Surface(
                    onClick = { onCheckin(nextLesson.first, if (nextLesson.first > 0) nextLesson.second else "") },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.16f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("30 秒打卡", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    }
                }
            }
        }

        // 极简阶段进度条
        if (stage != null && activeStage != null) {
            val s = stage!!
            val pct = if (s.planned > 0) (s.done.toFloat() / s.planned).coerceIn(0f, 1f) else 0f
            AppCard(
                onClick = { onOpenPlanDetail(activeStage.id) },
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        "剩 ${s.daysLeft} 天",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(pct)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Text(
                    "已完成 ${s.done}/${s.planned.coerceAtLeast(1)} 节 · 每周 ${activeStage.weeklyTimes} 次",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 近 14 天极简热力点阵 + 本月精炼一行数字
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("近 14 天节奏", style = MaterialTheme.typography.titleSmall)
                TnumText(
                    text = "本月 ${month.cnt} 次 · ${month.mins / 60}h${month.mins % 60}m · 连续 ${month.streak} 天",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                heatmap.forEach { mins ->
                    val dotColor = when {
                        mins <= 0 -> MaterialTheme.colorScheme.surfaceVariant
                        mins < 30 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                        mins < 60 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Box(
                        Modifier
                            .size(width = 16.dp, height = 22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(dotColor),
                    )
                }
            }
        }

        // 最近训练（3 条）
        SectionTitle(title = "最近训练", actionLabel = "全部 ›", onAction = onOpenHistory)
        if (allSessions.isEmpty()) {
            EmptyStateCard(
                title = "还没有训练记录",
                subtitle = "点上方「开始练」或「30 秒打卡」，记录你的第一堂球馆训练",
                actionLabel = "立即记一条 →",
                onAction = { onCheckin(-1L, "") },
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                allSessions.take(3).forEach { s ->
                    val metricSummary = JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)
                    AppCard(
                        onClick = { onOpenSession(s.id) },
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TagBadge(
                                        text = TrainingTemplates.typeLabel(s.type),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        s.content,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    buildString {
                                        append(s.date)
                                        if (metricSummary.isNotBlank()) append(" · $metricSummary")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
