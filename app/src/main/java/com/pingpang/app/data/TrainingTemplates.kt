package com.pingpang.app.data

/** 训练模板库 & 乒乓球原生标签常量 */
object TrainingTemplates {

    data class Template(
        val type: String,          // MULTI_BALL / SINGLE_BALL / SERVE_RECEIVE
        val content: String,       // 训练内容
        val defaultGroups: Int = 0,// 默认组数（0 表示不预设）
    )

    val all: List<Template> = listOf(
        // 多球
        Template("MULTI_BALL", "正手定点拉球 10 组", 10),
        Template("MULTI_BALL", "反手定点拨球 10 组", 10),
        Template("MULTI_BALL", "正手两点摆速 10 组", 10),
        Template("MULTI_BALL", "反手两点摆速 10 组", 10),
        Template("MULTI_BALL", "两点正反手衔接 8 组", 8),
        Template("MULTI_BALL", "三点位步法衔接 8 组", 8),
        Template("MULTI_BALL", "反手拧拉定点 8 组", 8),
        // 单球
        Template("SINGLE_BALL", "发球抢攻（发抢衔接）6 组", 6),
        Template("SINGLE_BALL", "正手对拉/相持 8 组", 8),
        Template("SINGLE_BALL", "反手相持 8 组", 8),
        Template("SINGLE_BALL", "左右摆速对练 6 组", 6),
        Template("SINGLE_BALL", "搓攻套路（搓转拉）6 组", 6),
        // 发接发
        Template("SERVE_RECEIVE", "发球落点变化（左中右）", 0),
        Template("SERVE_RECEIVE", "发球旋转变化（上下侧旋）", 0),
        Template("SERVE_RECEIVE", "接发球摆短", 0),
        Template("SERVE_RECEIVE", "接发球挑打/拧拉", 0),
    )

    /** 乒乓球 5 档稳定度快选（一秒点选，免键盘） */
    val stabilityTiers: List<Pair<String, Int>> = listOf(
        "散 50%" to 50,
        "一般 65%" to 65,
        "较稳 75%" to 75,
        "很稳 85%" to 85,
        "拉满 95%" to 95,
    )

    /** 常用对手打法类型标签（多选） */
    val opponentStyleTags: List<String> = listOf(
        "左撇子", "横板弧圈", "直板快攻", "削球", "长胶", "生胶", "正胶", "发球怪", "防守反击"
    )

    /** 比赛定性复盘标签（30 秒极速点选） */
    val matchReasonTags: List<String> = listOf(
        "发抢奏效", "发抢失误", "接发吃转", "台内冒高", "正手拉丢",
        "反手扛不住", "相持占优", "关键分手紧", "不适应颗粒/削球", "步法跟不上"
    )

    /** 常用视频动作标签 */
    val videoQuickTags: List<String> = listOf(
        "正手弧圈", "反手拧拉", "反手拨/拉", "发球", "接发摆短", "步法摆速", "比赛实战"
    )

    /** 技术档案分类 */
    val skillCategories: List<String> = listOf("正手", "反手", "发球", "接发球", "台内", "步法", "特长")

    /** 技术档案角色 */
    val skillRoles: List<Pair<String, String>> = listOf(
        "STRENGTH" to "特长武器",
        "PRACTICE" to "当前主练",
        "WEAKNESS" to "明显短板",
    )

    fun roleLabel(role: String): String = when (role) {
        "STRENGTH" -> "武器"
        "WEAKNESS" -> "短板"
        else -> "主练"
    }

    fun typeLabel(type: String): String = when (type) {
        "MULTI_BALL" -> "多球"
        "SINGLE_BALL" -> "单球"
        "SERVE_RECEIVE" -> "发接发"
        else -> type
    }

    fun completedLabel(completed: String): String = when (completed) {
        "DONE" -> "已完成"
        "PARTIAL" -> "部分完成"
        "SKIPPED" -> "跳过"
        else -> "未完成"
    }
}
