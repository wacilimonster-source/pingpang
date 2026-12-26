package com.pingpang.app.ui.mine

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pingpang.app.PingPangApp
import com.pingpang.app.ai.AiPlanService
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.TopBar
import kotlinx.coroutines.launch

private val quickQuestions = listOf(
    "结合我最近训练，这周最该主练什么？",
    "我拧拉总是下网，怎么调整动作？",
    "怎么打长胶和削球手更稳？",
    "帮我看看最近比赛暴露的最大短板",
)

/**
 * 对话式 AI 训练顾问（透明可控本地上下文注入，仅发文字摘要，视频照片永不上传）。
 */
@Composable
fun AiCoachScreen(onBack: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = (context.applicationContext as PingPangApp).database

    val plans by db.stagePlanDao().observeActive().collectAsState(initial = emptyList())
    val sessions by db.trainingSessionDao().observeAll().collectAsState(initial = emptyList())
    val skills by db.skillCardDao().observeAll().collectAsState(initial = emptyList())
    val opponents by db.opponentDao().observeAll().collectAsState(initial = emptyList())
    val matches by db.matchRecordDao().observeAll().collectAsState(initial = emptyList())
    val gear by db.gearDao().observeCurrent().collectAsState(initial = null)

    var includeSessions by remember { mutableStateOf(true) }
    var includeSkills by remember { mutableStateOf(true) }
    var includeMatches by remember { mutableStateOf(true) }
    var showContextPreview by remember { mutableStateOf(false) }

    var input by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var messages by remember {
        mutableStateOf(
            listOf(
                AiPlanService.ChatMessage(
                    "assistant",
                    "你好！我已经读取了你允许共享的本地训练摘要（仅文字，视频照片永不上传）。可以直接点下方快捷问题，或问我任何技战术与训练安排问题。",
                )
            )
        )
    }

    val contextText = remember(plans, sessions, skills, opponents, matches, gear, includeSessions, includeSkills, includeMatches) {
        buildString {
            plans.firstOrNull()?.let { p -> append("当前阶段计划：${p.title}（目标：${p.goal}，每周${p.weeklyTimes}次）\n") }
            gear?.let { g -> append("主力器材：${g.blade} / 正手 ${g.fhRubber} / 反手 ${g.bhRubber}\n") }
            if (includeSessions && sessions.isNotEmpty()) {
                append("最近训练（${sessions.take(6).size}次）：\n")
                sessions.take(6).forEach { s ->
                    append("- ${s.date} ${s.content}（${JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)}）")
                    if (s.cueText.isNotBlank()) append(" 提示:${s.cueText}")
                    if (s.notes.isNotBlank()) append(" 备注:${s.notes.take(40)}")
                    append("\n")
                }
            }
            if (includeSkills && skills.isNotEmpty()) {
                append("技术档案：")
                append(skills.take(8).joinToString("；") { "${it.name}(${TrainingTemplates.roleLabel(it.role)}/${it.progress})" })
                append("\n")
            }
            if (includeMatches && matches.isNotEmpty()) {
                append("最近比赛（${matches.take(5).size}场）：")
                append(
                    matches.take(5).joinToString("；") { m ->
                        val tags = JsonUtils.stringToList(m.loseTagsJson).joinToString(",")
                        "${m.date} vs ${m.opponentName} ${if (m.result == "WIN") "胜" else "负"}${if (tags.isNotBlank()) "($tags)" else ""}"
                    }
                )
                append("\n")
            }
        }.ifBlank { "暂无本地训练数据。" }
    }

    fun sendQuestion(q: String) {
        val text = q.trim()
        if (text.isBlank() || loading) return
        val cfg = AiPlanService.configOrNull(context)
        if (cfg == null) {
            Toast.makeText(context, "请先配置你的 AI API Key", Toast.LENGTH_SHORT).show()
            onOpenSettings()
            return
        }
        val nextHistory = messages + AiPlanService.ChatMessage("user", text)
        messages = nextHistory
        input = ""
        loading = true
        scope.launch {
            try {
                val reply = AiPlanService.chatWithCoach(cfg, contextText, nextHistory.filter { it.role == "user" || it.role == "assistant" })
                messages = nextHistory + AiPlanService.ChatMessage("assistant", reply)
            } catch (e: Exception) {
                messages = nextHistory + AiPlanService.ChatMessage("assistant", "请求失败：${e.message ?: "请检查网络与 API 设置"}")
            } finally {
                loading = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TopBar(
            title = "AI 训练顾问",
            onBack = onBack,
            actions = {
                TextButton(onClick = { showContextPreview = !showContextPreview }) {
                    Text(if (showContextPreview) "收起上下文" else "上下文 ⓘ")
                }
            },
        )

        // 透明可控上下文开关
        if (showContextPreview) {
            AppCard(contentPadding = PaddingValues(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = includeSessions, onClick = { includeSessions = !includeSessions }, label = { Text("训练记录") })
                    FilterChip(selected = includeSkills, onClick = { includeSkills = !includeSkills }, label = { Text("技术档案") })
                    FilterChip(selected = includeMatches, onClick = { includeMatches = !includeMatches }, label = { Text("比赛记录") })
                }
                Text(contextText.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages) { msg ->
                val isUser = msg.role == "user"
                AppCard(
                    containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Text(
                        if (isUser) "我" else "AI 教练",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(msg.content, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (loading) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                        CircularProgressIndicator(Modifier.padding(end = 10.dp))
                        Text("教练正在思考…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(quickQuestions) { q ->
                FilterChip(selected = false, onClick = { sendQuestion(q) }, label = { Text(q) })
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("问问你的私人乒乓教练…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { sendQuestion(input) }, enabled = !loading && input.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
