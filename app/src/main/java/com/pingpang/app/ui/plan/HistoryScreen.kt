package com.pingpang.app.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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

/** 全部训练记录（支持按类型筛选 + 中文原生指标展示） */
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

    val visible = remember(sessions, typeFilter) {
        sessions.filter { typeFilter == null || it.type == typeFilter }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { TopBar("全部训练记录", onBack = onBack) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "全部", "MULTI_BALL" to "多球", "SINGLE_BALL" to "单球", "SERVE_RECEIVE" to "发接发").forEach { (k, label) ->
                    FilterChip(selected = typeFilter == k, onClick = { typeFilter = k }, label = { Text(label) })
                }
            }
        }
        if (visible.isEmpty()) {
            item { EmptyStateCard("暂无训练记录", "换个筛选条件或去记一条新训练吧") }
        }
        items(visible, key = { it.id }) { s: TrainingSession ->
            val metrics = JsonUtils.formatStatsChinese(s.durationMin, s.statsJson)
            AppCard(onClick = { onOpen(s.id) }, contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagBadge(
                        TrainingTemplates.typeLabel(s.type),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(s.content, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(s.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (metrics.isNotBlank()) {
                    Text(metrics, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
