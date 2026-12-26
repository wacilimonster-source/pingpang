package com.pingpang.app.ui.mine

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pingpang.app.ai.AiPlanService
import com.pingpang.app.ai.AppPrefs
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.TopBar
import kotlinx.coroutines.launch

/**
 * AI 设置（Keystore 加密存储 + 一键服务商预设 + 测试连接，零明文密钥）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseUrl by remember { mutableStateOf(AppPrefs.getAiBaseUrl(context)) }
    var apiKey by remember { mutableStateOf(AppPrefs.getAiApiKey(context)) }
    var model by remember { mutableStateOf(AppPrefs.getAiModel(context)) }
    var hasSavedConfig by remember { mutableStateOf(AppPrefs.isAiConfigured(context)) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TopBar("AI 设置", onBack = onBack)

        AppCard(contentPadding = PaddingValues(14.dp)) {
            Text("隐私与密钥安全", style = MaterialTheme.typography.titleSmall)
            Text(
                "本应用已彻底取消内置明文密钥。你填入的 API Key 仅通过本机 Android Keystore (AES-256-GCM) 加密保存，" +
                    "备份与手机互传均绝不包含密钥；AI 请求只发送文字摘要，视频与照片永不上传。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        AppCard(contentPadding = PaddingValues(16.dp)) {
            Text("一键填充常用服务商（OpenAI 兼容）", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AppPrefs.AI_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = baseUrl.trim() == preset.baseUrl,
                        onClick = {
                            baseUrl = preset.baseUrl
                            model = preset.defaultModel
                        },
                        label = { Text(preset.label) },
                    )
                }
            }

            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("接口地址（chat/completions）") },
                placeholder = { Text("https://api.deepseek.com/v1/chat/completions") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key（本机加密存储）") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showKey = !showKey }) {
                        Text(if (showKey) "隐藏" else "显示")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("模型名") },
                placeholder = { Text("deepseek-chat") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            testResult?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    val u = baseUrl.trim()
                    val k = apiKey.trim()
                    val m = model.trim()
                    if (u.isBlank() || k.isBlank() || m.isBlank()) {
                        Toast.makeText(context, "请先填齐地址、Key 和模型名", Toast.LENGTH_SHORT).show()
                        return@OutlinedButton
                    }
                    testing = true
                    testResult = null
                    scope.launch {
                        try {
                            val reply = AiPlanService.testConnection(AiPlanService.Config(u, k, m))
                            testResult = "✓ 连接成功：${reply.take(40)}"
                        } catch (e: Exception) {
                            testResult = "✗ 连接失败：${e.message}"
                        } finally {
                            testing = false
                        }
                    }
                },
                enabled = !testing,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (testing) CircularProgressIndicator(Modifier.size(18.dp))
                else Text("测试连接")
            }

            Button(
                onClick = {
                    val cleanUrl = baseUrl.trim()
                    val cleanKey = apiKey.trim()
                    val cleanModel = model.trim()
                    if (cleanUrl.isBlank() || cleanKey.isBlank() || cleanModel.isBlank()) {
                        Toast.makeText(context, "接口地址、API Key 和模型名均不能为空", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    if (AppPrefs.setAiConfig(context, cleanUrl, cleanKey, cleanModel)) {
                        hasSavedConfig = true
                        Toast.makeText(context, "已加密保存 AI 配置", Toast.LENGTH_SHORT).show()
                        onBack()
                    } else {
                        Toast.makeText(context, "加密存储失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.weight(1.4f).height(50.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text("加密保存") }
        }

        if (hasSavedConfig) {
            TextButton(
                onClick = {
                    AppPrefs.clearAiConfig(context)
                    hasSavedConfig = false
                    baseUrl = ""
                    apiKey = ""
                    model = ""
                    testResult = null
                    Toast.makeText(context, "已清除本地 AI 配置", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text("清除已保存配置") }
        }
    }
}
