package com.pingpang.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pingpang.app.ui.battle.BattleHubScreen
import com.pingpang.app.ui.battle.MatchDetailScreen
import com.pingpang.app.ui.battle.MatchEditScreen
import com.pingpang.app.ui.battle.SkillDetailScreen
import com.pingpang.app.ui.home.HomeScreen
import com.pingpang.app.ui.mine.AiCoachScreen
import com.pingpang.app.ui.mine.InsightsScreen
import com.pingpang.app.ui.mine.MineScreen
import com.pingpang.app.ui.mine.SettingsScreen
import com.pingpang.app.ui.mine.TransferScreen
import com.pingpang.app.ui.opponent.OpponentDetailScreen
import com.pingpang.app.ui.plan.CheckinScreen
import com.pingpang.app.ui.plan.HistoryScreen
import com.pingpang.app.ui.plan.LiveTrainScreen
import com.pingpang.app.ui.plan.PlanDetailScreen
import com.pingpang.app.ui.plan.PlanEditScreen
import com.pingpang.app.ui.plan.PlanScreen
import com.pingpang.app.ui.plan.SessionDetailScreen
import com.pingpang.app.ui.theme.PingPangTheme
import com.pingpang.app.ui.video.CompareScreen
import com.pingpang.app.ui.video.RecordScreen
import com.pingpang.app.ui.video.VideoDetailScreen
import com.pingpang.app.ui.video.VideoLibScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PingPangTheme {
                PingPangAppRoot()
            }
        }
    }
}

private data class NavItem(val route: String, val label: String, val icon: ImageVector)

/** 极简 4 Tab 底部导航：练 / 影 / 战 / 我 */
private val navItems = listOf(
    NavItem("home", "练", Icons.Filled.FitnessCenter),
    NavItem("video", "影", Icons.Filled.VideoLibrary),
    NavItem("battle", "战", Icons.Filled.EmojiEvents),
    NavItem("mine", "我", Icons.Filled.Person),
)

private val topLevelRoutes = setOf("home", "video", "battle", "mine")

@Composable
fun PingPangAppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = currentDestination?.route in topLevelRoutes

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    navItems.forEach { item ->
                        val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(innerPadding),
        ) {
            // ---------- Tab 1: 练 ----------
            composable("home") {
                HomeScreen(
                    onStartLive = { planId, content, cue ->
                        navController.navigate("live/$planId?content=${Uri.encode(content)}&cue=${Uri.encode(cue)}")
                    },
                    onCheckin = { planId, content ->
                        navController.navigate("checkin/$planId?prefill=${Uri.encode(content)}")
                    },
                    onOpenPlans = { navController.navigate("plan") },
                    onOpenPlanDetail = { id -> navController.navigate("plan_detail/$id") },
                    onOpenCoach = { navController.navigate("coach") },
                    onOpenHistory = { navController.navigate("history") },
                    onOpenSession = { id -> navController.navigate("session_detail/$id") },
                )
            }

            // ---------- Tab 2: 影 ----------
            composable("video") {
                VideoLibScreen(
                    onOpenVideo = { id -> navController.navigate("video_detail/$id") },
                    onRecord = { mode -> navController.navigate("record?mode=$mode") },
                    onCompare = { navController.navigate("compare") },
                )
            }

            // ---------- Tab 3: 战 ----------
            composable("battle") {
                BattleHubScreen(
                    onNewMatch = { navController.navigate("match_new") },
                    onOpenMatch = { id -> navController.navigate("match_detail/$id") },
                    onOpenOpponent = { id -> navController.navigate("opponent_detail/$id") },
                    onOpenSkill = { id -> navController.navigate("skill_detail/$id") },
                    onCompareVideos = { ids -> navController.navigate("compare?ids=${ids.joinToString(",")}") },
                )
            }

            // ---------- Tab 4: 我 ----------
            composable("mine") {
                MineScreen(
                    onOpenInsights = { navController.navigate("insights") },
                    onOpenCoach = { navController.navigate("coach") },
                    onOpenTransfer = { navController.navigate("transfer") },
                    onOpenSettings = { navController.navigate("settings") },
                )
            }

            // ---------- 二级聚焦页面 ----------
            composable(
                "live/{planId}?content={content}&cue={cue}",
                arguments = listOf(
                    navArgument("planId") { type = NavType.LongType },
                    navArgument("content") { type = NavType.StringType; defaultValue = "" },
                    navArgument("cue") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                LiveTrainScreen(
                    planId = entry.arguments?.getLong("planId") ?: -1L,
                    content = entry.arguments?.getString("content") ?: "",
                    cue = entry.arguments?.getString("cue") ?: "",
                    onOpenDelayReplay = { navController.navigate("record?mode=delay") },
                    onOpenRecord = { navController.navigate("record?mode=record") },
                    onFinishToCheckin = { pid, c, mins ->
                        navController.popBackStack()
                        navController.navigate("checkin/$pid?prefill=${Uri.encode(c)}&duration=$mins")
                    },
                    onBack = { navController.popBackStack() },
                )
            }

            composable("plan") {
                PlanScreen(
                    onNew = { navController.navigate("plan_edit/-1") },
                    onOpen = { id -> navController.navigate("plan_detail/$id") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                "plan_edit/{stageId}",
                arguments = listOf(navArgument("stageId") { type = NavType.LongType }),
            ) { entry ->
                PlanEditScreen(
                    stageId = entry.arguments?.getLong("stageId") ?: -1L,
                    onDone = { navController.popBackStack() },
                )
            }
            composable(
                "plan_detail/{stageId}",
                arguments = listOf(navArgument("stageId") { type = NavType.LongType }),
            ) { entry ->
                val stageId = entry.arguments?.getLong("stageId") ?: -1L
                PlanDetailScreen(
                    stageId = stageId,
                    onEdit = { navController.navigate("plan_edit/$stageId") },
                    onCheckin = { pid, c -> navController.navigate("checkin/$pid?prefill=${Uri.encode(c)}") },
                    onStartLive = { pid, c -> navController.navigate("live/$pid?content=${Uri.encode(c)}") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                "checkin/{planId}?prefill={prefill}&duration={duration}&sessionId={sessionId}",
                arguments = listOf(
                    navArgument("planId") { type = NavType.LongType },
                    navArgument("prefill") { type = NavType.StringType; defaultValue = "" },
                    navArgument("duration") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("sessionId") { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { entry ->
                CheckinScreen(
                    planId = entry.arguments?.getLong("planId") ?: -1L,
                    prefillContent = entry.arguments?.getString("prefill") ?: "",
                    prefillDurationMin = entry.arguments?.getInt("duration") ?: 0,
                    editSessionId = entry.arguments?.getLong("sessionId") ?: -1L,
                    onDone = { navController.popBackStack() },
                )
            }
            composable(
                "session_detail/{sessionId}",
                arguments = listOf(navArgument("sessionId") { type = NavType.LongType }),
            ) { entry ->
                SessionDetailScreen(
                    sessionId = entry.arguments?.getLong("sessionId") ?: -1L,
                    onBack = { navController.popBackStack() },
                    onEdit = { id -> navController.navigate("checkin/0?sessionId=$id") },
                    onOpenCompare = { vid -> navController.navigate("compare?ids=$vid") },
                )
            }
            composable("history") {
                HistoryScreen(
                    onBack = { navController.popBackStack() },
                    onOpen = { id -> navController.navigate("session_detail/$id") },
                )
            }
            composable(
                "record?mode={mode}",
                arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "record" }),
            ) { entry ->
                RecordScreen(
                    initialMode = entry.arguments?.getString("mode") ?: "record",
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() },
                )
            }
            composable(
                "video_detail/{videoId}",
                arguments = listOf(navArgument("videoId") { type = NavType.LongType }),
            ) { entry ->
                VideoDetailScreen(
                    videoId = entry.arguments?.getLong("videoId") ?: -1L,
                    onBack = { navController.popBackStack() },
                    onAddToCompare = { id -> navController.navigate("compare?ids=$id") },
                )
            }
            composable(
                "compare?ids={ids}",
                arguments = listOf(navArgument("ids") { type = NavType.StringType; defaultValue = "" }),
            ) { entry ->
                val ids = (entry.arguments?.getString("ids") ?: "")
                    .split(",")
                    .mapNotNull { it.toLongOrNull() }
                    .filter { it > 0 }
                CompareScreen(
                    initialIds = ids,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("match_new") {
                MatchEditScreen(onDone = { navController.popBackStack() })
            }
            composable(
                "match_detail/{matchId}",
                arguments = listOf(navArgument("matchId") { type = NavType.LongType }),
            ) { entry ->
                MatchDetailScreen(
                    matchId = entry.arguments?.getLong("matchId") ?: -1L,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                "opponent_detail/{opponentId}",
                arguments = listOf(navArgument("opponentId") { type = NavType.LongType }),
            ) { entry ->
                OpponentDetailScreen(
                    opponentId = entry.arguments?.getLong("opponentId") ?: -1L,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                "skill_detail/{skillId}",
                arguments = listOf(navArgument("skillId") { type = NavType.LongType }),
            ) { entry ->
                SkillDetailScreen(
                    skillId = entry.arguments?.getLong("skillId") ?: -1L,
                    onBack = { navController.popBackStack() },
                    onCompareEvolution = { ids -> navController.navigate("compare?ids=${ids.joinToString(",")}") },
                )
            }
            composable("insights") {
                InsightsScreen(onBack = { navController.popBackStack() })
            }
            composable("coach") {
                AiCoachScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate("settings") },
                )
            }
            composable("transfer") {
                TransferScreen(onBack = { navController.popBackStack() })
            }
            composable("settings") {
                SettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
