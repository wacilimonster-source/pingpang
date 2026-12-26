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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.model.StagePlan
import com.pingpang.app.ui.common.PingPangViewModelFactory
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.EmptyStateCard
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TopBar

/** 阶段计划列表（极简设计） */
@Composable
fun PlanScreen(
    onNew: () -> Unit,
    onOpen: (Long) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val dao = (context.applicationContext as PingPangApp).database.stagePlanDao()
    val vm: PlanViewModel = viewModel(factory = PingPangViewModelFactory(stagePlanDao = dao))
    val plans by vm.plans.collectAsState(initial = emptyList())

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TopBar(
                title = "训练计划",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onNew) { Icon(Icons.Filled.Add, contentDescription = "新建计划") }
                },
            )
        }
        if (plans.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "还没有进行中的阶段计划",
                    subtitle = "创建一个阶段计划（支持 AI 生成），把技术目标拆解到每周",
                    actionLabel = "＋ 创建第一个阶段计划",
                    onAction = onNew,
                )
            }
        }
        items(plans, key = { it.id }) { plan: StagePlan ->
            AppCard(onClick = { onOpen(plan.id) }, contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(plan.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TagBadge(if (plan.source == "AI") "AI" else "手动")
                }
                Text(plan.goal, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${plan.startDate} ~ ${plan.endDate} · 每周 ${plan.weeklyTimes} 次",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
