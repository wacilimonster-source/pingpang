package com.pingpang.app.ui.plan

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.pingpang.app.ai.AiPlan
import com.pingpang.app.ai.AiPlanService
import com.pingpang.app.ai.PlanParser
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.model.StagePlan
import com.pingpang.app.data.model.WeekPlan
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.StepperField
import com.pingpang.app.ui.components.TopBar
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

private val typeOptions = listOf("多球", "单球", "发接发")

/**
 * 新建/编辑阶段计划：
 * 修复 v0.04 严重 Bug——总周数按 startDate..endDate 计算，不再错误使用 weeklyTimes 截断既有周计划。
 */
@Composable
fun PlanEditScreen(
    stageId: Long,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    var title by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)) }
    var endDate by remember { mutableStateOf(LocalDate.now().plusWeeks(6).format(DateTimeFormatter.ISO_LOCAL_DATE)) }
    var weeklyTimes by remember { mutableIntStateOf(3) }
    var level by remember { mutableStateOf("进阶提高") }
    var selectedTypes by remember { mutableStateOf(setOf("多球", "单球")) }
    var loaded by remember { mutableStateOf(false) }

    var aiLoading by remember { mutableStateOf(false) }
    var aiPlan by remember { mutableStateOf<AiPlan?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(stageId) {
        if (stageId > 0 && !loaded) {
            db.stagePlanDao().getById(stageId)?.let { plan ->
                title = plan.title
                goal = plan.goal
                startDate = plan.startDate
                endDate = plan.endDate
                weeklyTimes = plan.weeklyTimes.coerceIn(1, 7)
            }
            loaded = true
        }
    }

    fun calcTotalWeeks(): Int {
        return runCatching {
            val s = LocalDate.parse(startDate)
            val e = LocalDate.parse(endDate)
            val days = ChronoUnit.DAYS.between(s, e).coerceAtLeast(7)
            ceil(days / 7.0).toInt().coerceIn(1, 24)
        }.getOrDefault(6)
    }

    fun save(plan: StagePlan, weeks: List<WeekPlan>, replaceWeeks: Boolean = false) {
        scope.launch {
            if (stageId > 0) {
                val existingPlan = db.stagePlanDao().getById(stageId)
                db.stagePlanDao().update(
                    plan.copy(
                        syncUuid = existingPlan?.syncUuid ?: plan.syncUuid,
                        status = existingPlan?.status ?: plan.status,
                    )
                )
                val existingWeeks = if (replaceWeeks) emptyList() else db.weekPlanDao().forStage(stageId)
                val targetWeekCount = maxOf(
                    weeks.size,
                    if (replaceWeeks) weeks.size else maxOf(existingWeeks.size, calcTotalWeeks()),
                ).coerceAtLeast(1)
                db.weekPlanDao().deleteByStage(stageId)
                val merged = (1..targetWeekCount).map { weekNo ->
                    existingWeeks.find { it.weekNo == weekNo }?.copy(id = 0, stageId = stageId)
                        ?: weeks.find { it.weekNo == weekNo }?.copy(id = 0, stageId = stageId)
                        ?: WeekPlan(stageId = stageId, weekNo = weekNo, theme = "第 $weekNo 周")
                }
                db.weekPlanDao().insertAll(merged)
            } else {
                val id = db.stagePlanDao().insert(plan)
                weeks.forEach { w -> db.weekPlanDao().insert(w.copy(stageId = id)) }
            }
            onDone()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar(title = if (stageId > 0) "编辑阶段计划" else "新建阶段计划", onBack = onDone)

        AppCard {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("计划名称") },
                placeholder = { Text("如：反手拧拉专项突破") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = goal,
                onValueChange = { goal = it },
                label = { Text("阶段目标") },
                placeholder = { Text("如：两个月内比赛接发球敢稳定起拧") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("周期快选（当前共 ${calcTotalWeeks()} 周）", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(4, 6, 8, 12).forEach { w ->
                    FilterChip(
                        selected = calcTotalWeeks() == w,
                        onClick = {
                            val s = runCatching { LocalDate.parse(startDate) }.getOrDefault(LocalDate.now())
                            endDate = s.plusWeeks(w.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
                        },
                        label = { Text("${w}周") },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = startDate,
                    onValueChange = { startDate = it },
                    label = { Text("开始日期") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = endDate,
                    onValueChange = { endDate = it },
                    label = { Text("结束日期") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            StepperField(
                label = "每周训练次数",
                value = weeklyTimes,
                unit = "次",
                min = 1,
                max = 7,
                onValueChange = { weeklyTimes = it },
            )
            OutlinedTextField(
                value = level,
                onValueChange = { level = it },
                label = { Text("当前水平描述") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                typeOptions.forEach { t ->
                    FilterChip(
                        selected = t in selectedTypes,
                        onClick = {
                            selectedTypes = if (t in selectedTypes) selectedTypes - t else selectedTypes + t
                        },
                        label = { Text(t) },
                    )
                }
            }
        }

        if (aiLoading) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                CircularProgressIndicator(Modifier.padding(end = 10.dp))
                Text("AI 正在生成 ${calcTotalWeeks()} 周计划草稿…")
            }
        } else {
            OutlinedButton(
                onClick = {
                    if (title.isBlank() || goal.isBlank()) {
                        Toast.makeText(context, "请先填写名称和目标", Toast.LENGTH_SHORT).show()
                        return@OutlinedButton
                    }
                    val config = AiPlanService.configOrNull(context)
                    if (config == null) {
                        aiError = "尚未配置 AI，请先在「我 → AI 设置」填入你自己的 API Key"
                        return@OutlinedButton
                    }
                    aiLoading = true
                    scope.launch {
                        try {
                            val raw = AiPlanService.generateStagePlan(
                                config,
                                goal = goal,
                                weeklyTimes = weeklyTimes,
                                types = selectedTypes.joinToString("、"),
                                level = level,
                                totalWeeks = calcTotalWeeks(),
                            )
                            val parsed = PlanParser.parse(raw)
                            if (parsed == null || parsed.weeks.isEmpty()) {
                                aiError = "AI 返回格式异常，请重试"
                            } else {
                                aiPlan = parsed
                            }
                        } catch (e: Exception) {
                            aiError = "AI 请求失败：${e.message ?: "网络错误"}"
                        } finally {
                            aiLoading = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("✨ 让 AI 生成周计划草稿")
            }
        }

        Button(
            onClick = {
                if (title.isBlank() || goal.isBlank()) {
                    Toast.makeText(context, "请填写名称和目标", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                val totalWeeks = calcTotalWeeks()
                val stage = StagePlan(
                    id = if (stageId > 0) stageId else 0,
                    title = title.trim(),
                    goal = goal.trim(),
                    startDate = startDate.trim(),
                    endDate = endDate.trim(),
                    weeklyTimes = weeklyTimes,
                    source = if (aiPlan != null) "AI" else "MANUAL",
                    status = "ACTIVE",
                )
                val weeks = (1..totalWeeks).map { weekNo ->
                    WeekPlan(stageId = stageId, weekNo = weekNo, theme = "第 $weekNo 周")
                }
                save(stage, weeks)
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("保存计划（共 ${calcTotalWeeks()} 周）")
        }
        Spacer(Modifier.height(16.dp))
    }

    aiPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = { aiPlan = null },
            title = { Text("AI 计划草稿（共 ${plan.weeks.size} 周）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(plan.title, style = MaterialTheme.typography.titleMedium)
                    plan.weeks.take(6).forEach { w ->
                        Column {
                            Text("第 ${w.weekNo} 周 · ${w.theme}", style = MaterialTheme.typography.titleSmall)
                            w.sessions.take(3).forEach { s ->
                                Text(" · ${s.type}：${s.content}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val stage = StagePlan(
                        id = if (stageId > 0) stageId else 0,
                        title = plan.title,
                        goal = goal.trim(),
                        startDate = startDate.trim(),
                        endDate = endDate.trim(),
                        weeklyTimes = weeklyTimes,
                        source = "AI",
                        status = "ACTIVE",
                    )
                    val weeks = plan.weeks.map { w ->
                        WeekPlan(
                            stageId = stageId,
                            weekNo = w.weekNo,
                            theme = w.theme,
                            sessionsJson = JsonUtils.sessionsToJson(w.sessions.map { it.type to it.content }),
                        )
                    }
                    save(stage, weeks, replaceWeeks = true)
                    aiPlan = null
                }) { Text("确认启用") }
            },
            dismissButton = { TextButton(onClick = { aiPlan = null }) { Text("返回修改") } },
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
