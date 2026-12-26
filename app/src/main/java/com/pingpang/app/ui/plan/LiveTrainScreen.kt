package com.pingpang.app.ui.plan

import android.app.Activity
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.components.TopBar
import com.pingpang.app.ui.theme.PingPangColors
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * 免手场边伴侣（P1-LIVE）：
 * - 基于 SystemClock.elapsedRealtime() 精准计时（锁屏/后台不丢秒）
 * - 语音自动间歇循环（练 N 分钟 → 叮！捡球 1 分钟），手机放球包/三脚架全程免湿手触屏
 * - 常亮防休眠 + 顶部置顶练前 Cue + 直达延迟回看/拍一段 + 结束一键带入时长打卡
 */
@Composable
fun LiveTrainScreen(
    planId: Long,
    content: String,
    cue: String,
    onOpenDelayReplay: () -> Unit,
    onOpenRecord: () -> Unit,
    onFinishToCheckin: (planId: Long, content: String, durationMin: Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current

    var running by remember { mutableStateOf(true) }
    var baseElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var accumulatedMs by remember { mutableLongStateOf(0L) }
    var displayMs by remember { mutableLongStateOf(0L) }

    // 免手语音间歇循环配置
    var intervalEnabled by remember { mutableStateOf(false) }
    var workMin by remember { mutableIntStateOf(3) }
    var restMin by remember { mutableIntStateOf(1) }
    var intervalPhase by remember { mutableStateOf("TRAIN") } // TRAIN / PICKUP
    var phaseStartMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var roundIndex by remember { mutableIntStateOf(1) }
    var phaseRemainSec by remember { mutableIntStateOf(workMin * 60) }
    var showExitConfirm by remember { mutableStateOf(false) }

    // TTS 语音播报 + 提示音
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        TextToSpeech(context) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
        }
    }
    LaunchedEffect(ttsReady) {
        if (ttsReady) {
            runCatching { tts.language = Locale.CHINA }
        }
    }

    fun announce(msg: String) {
        runCatching {
            ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        }
        if (ttsReady) {
            runCatching { tts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "pp_live") }
        }
    }

    // 保持屏幕常亮
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching { tts.stop(); tts.shutdown() }
        }
    }

    // 主时钟 + 间歇状态机
    LaunchedEffect(running, intervalEnabled, workMin, restMin) {
        while (running) {
            val now = SystemClock.elapsedRealtime()
            displayMs = accumulatedMs + (now - baseElapsedMs)
            if (intervalEnabled) {
                val targetSec = if (intervalPhase == "TRAIN") workMin * 60 else restMin * 60
                val elapsedSec = ((now - phaseStartMs) / 1000L).toInt()
                val rem = (targetSec - elapsedSec).coerceAtLeast(0)
                phaseRemainSec = rem
                if (rem <= 0) {
                    if (intervalPhase == "TRAIN") {
                        intervalPhase = "PICKUP"
                        phaseStartMs = now
                        announce("第 $roundIndex 轮结束，捡球休息 $restMin 分钟")
                    } else {
                        roundIndex++
                        intervalPhase = "TRAIN"
                        phaseStartMs = now
                        announce("第 $roundIndex 轮训练开始")
                    }
                }
            }
            delay(250)
        }
    }

    BackHandler { showExitConfirm = true }

    val totalSec = (displayMs / 1000L).toInt()
    val hh = totalSec / 3600
    val mm = (totalSec % 3600) / 60
    val ss = totalSec % 60
    val timeText = if (hh > 0) String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss)
    else String.format(Locale.US, "%02d:%02d", mm, ss)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TopBar(title = "现场训练", onBack = { showExitConfirm = true })

        if (cue.isNotBlank()) {
            CuePill(text = "动作口诀：$cue", modifier = Modifier.fillMaxWidth())
        }

        // 核心计时区
        AppCard(contentPadding = PaddingValues(24.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    content.ifBlank { "自由训练" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TnumText(
                    text = timeText,
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 52.sp, lineHeight = 58.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (running) {
                                accumulatedMs += SystemClock.elapsedRealtime() - baseElapsedMs
                                running = false
                            } else {
                                baseElapsedMs = SystemClock.elapsedRealtime()
                                running = true
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (running) "暂停" else "继续")
                    }
                }
            }
        }

        // 免手语音自动间歇（多球/发球机神器）
        AppCard(contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("免手语音间歇", style = MaterialTheme.typography.titleMedium)
                    Text("放球包自动播报练/捡球，湿手零触屏", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = intervalEnabled,
                    onCheckedChange = { enabled ->
                        intervalEnabled = enabled
                        if (enabled) {
                            roundIndex = 1
                            intervalPhase = "TRAIN"
                            phaseStartMs = SystemClock.elapsedRealtime()
                            announce("免手间歇已开启，第 1 轮开始")
                        }
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("2+1分", 2, 1), Triple("3+1分", 3, 1), Triple("5+1分", 5, 1)).forEach { (label, w, r) ->
                    FilterChip(
                        selected = workMin == w && restMin == r,
                        onClick = {
                            workMin = w
                            restMin = r
                            phaseStartMs = SystemClock.elapsedRealtime()
                            phaseRemainSec = w * 60
                        },
                        label = { Text(label) },
                    )
                }
            }
            if (intervalEnabled) {
                val pMin = phaseRemainSec / 60
                val pSec = phaseRemainSec % 60
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (intervalPhase == "TRAIN") MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.tertiaryContainer,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (intervalPhase == "TRAIN") "第 $roundIndex 轮 · 训练中" else "第 $roundIndex 轮 · 捡球休息",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        TnumText(
                            text = String.format(Locale.US, "%02d:%02d", pMin, pSec),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }
            }
        }

        // 场边快捷工具
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onOpenDelayReplay,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Filled.Timer, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("延迟回看")
            }
            OutlinedButton(
                onClick = onOpenRecord,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("拍一段")
            }
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = {
                val mins = (totalSec / 60).coerceAtLeast(1)
                onFinishToCheckin(planId, content, mins)
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PingPangColors.TableBlue),
        ) {
            Text("结束训练并 30 秒打卡", style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White)
        }
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("正在训练中") },
            text = { Text("已计时 $timeText，要结束并去打卡，还是直接放弃本次计时？") },
            confirmButton = {
                TextButton(onClick = {
                    showExitConfirm = false
                    onFinishToCheckin(planId, content, (totalSec / 60).coerceAtLeast(1))
                }) { Text("结束并打卡") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showExitConfirm = false; onBack() }) { Text("放弃") }
                    TextButton(onClick = { showExitConfirm = false }) { Text("继续练") }
                }
            },
        )
    }
}
