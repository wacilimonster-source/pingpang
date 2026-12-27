package com.pingpang.app.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.ui.common.HomeViewModel
import com.pingpang.app.ui.common.PingPangViewModelFactory
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TopBar

/** 全部训练记录（单球优先筛选 + 备注全文搜索 + 中文原生指标展示） */
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val context = LocalContext.current
    val dao = (context.applicationContext as PingPangApp).database.trainingSessionDao()
    val vm: HomeViewModel = viewModel(factory = PingPangViewModelFactory(trainingDao = dao))
    val sessions by vm.sessions.collectAsState(initial = emptyList())
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    val visible = remember(sessions, typeFilter, query) {
        val q = query.trim()
        sessions.filter { s ->
            val typeOk = typeFilter == null || s.type == typeFilter
            val queryOk = q.isBlank() ||
                s.content.contains(q, ignoreCase = true) ||
                s.notes.contains(q, ignoreCase = true) ||
                s.date.contains(q, ignoreCase = true)
            typeOk && queryOk
        }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item { TopBar("全部训练记录（${visible.size}）", onBack = onBack) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索科目、备注关键词或日期…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "清空")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "全部", "SINGLE_BALL" to "单球", "MULTI_BALL" to "多球", "SERVE_RECEIVE" to "发接发").forEach { (k, label) ->
                    FilterChip(selected = typeFilter == k, onClick = { typeFilter = k }, label = { Text(label) })
                }
            }
        }
        if (visible.isEmpty()) {
            item { EmptyStateCard("暂无匹配训练记录", "换个关键词或筛选条件，或回「练」页记一条新训练") }
        }
        items(visible, key = { it.id }) { s: TrainingSession ->
            val metrics = JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)
            AppCard(onClick = { onOpen(s.id) }, contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagBadge(
                        TrainingTemplates.typeLabel(s.type),
                        containerColor = if (s.type == "SINGLE_BALL") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (s.type == "SINGLE_BALL") MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        s.content,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(s.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (s.notes.isNotBlank()) {
                    Text(
                        s.notes,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (metrics.isNotBlank()) {
                    Text(metrics, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
