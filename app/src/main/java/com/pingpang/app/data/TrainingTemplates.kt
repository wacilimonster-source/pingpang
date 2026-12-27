package com.pingpang.app.data

/** 乒乓球基本功教程训练体系 & 原生标签常量 */
object TrainingTemplates {

    data class Template(
        val type: String,          // MULTI_BALL / SINGLE_BALL / SERVE_RECEIVE
        val content: String,       // 训练内容
        val defaultGroups: Int = 0,// 默认组数（0 表示不预设）
    )

    /** 乒乓球标准基本功科目（业余球馆单球对练为主，打卡抽屉内可一键切多球/发接发） */
    data class FundamentalDrill(
        val id: String,
        val category: String,      // 正手 / 反手 / 衔接 / 发球 / 接发
        val name: String,
        val type: String,          // SINGLE_BALL / MULTI_BALL / SERVE_RECEIVE
        val cue: String,           // 标准动作口诀
        val targetHint: String,    // 建议达标参考
        val defaultBuckets: Int = 4,
    )

    val trainingTypeOrder: List<String> = listOf("SINGLE_BALL", "MULTI_BALL", "SERVE_RECEIVE")

    val fundamentalCategories: List<String> = listOf("正手", "反手", "衔接", "发球", "接发")

    /** 首次使用无历史记录时的 5 个高频单球推荐入口 */
    val starterDrillIds: List<String> = listOf(
        "fh_drive",
        "bh_drive",
        "fh_backspin",
        "bh_backspin",
        "tr_push_fh",
    )

    val fundamentalDrills: List<FundamentalDrill> = listOf(
        // 1. 正手基本功（单球对练默认）
        FundamentalDrill("fh_drive", "正手", "正手对攻", "SINGLE_BALL", "沉肩收前臂，迎前借力不抬肘", "单球连续 50+ 板"),
        FundamentalDrill("fh_topspin", "正手", "正手对拉上旋", "SINGLE_BALL", "先转腰引拍，蹬地向前上方摩擦", "单球连续 20+ 板"),
        FundamentalDrill("fh_backspin", "正手", "正手拉下旋（搓球起板）", "SINGLE_BALL", "重心压低，拍面略亮先提拉再前冲", "搓球连续起板不下网"),
        FundamentalDrill("fh_two_point", "正手", "正手两点摆速（一点打两点）", "SINGLE_BALL", "步法先到位再挥拍，还原快重心稳", "单球连续 15+ 板"),
        FundamentalDrill("fh_block", "正手", "正手快带 / 防弧圈", "SINGLE_BALL", "迎前压拍形，借力控弧线不退台", "连续防回 15+ 板"),

        // 2. 反手基本功（单球对练默认）
        FundamentalDrill("bh_drive", "反手", "反手对拨", "SINGLE_BALL", "肘部微前顶，手腕固定小动作快收", "单球连续 50+ 板"),
        FundamentalDrill("bh_topspin", "反手", "反手快撕 / 相持上旋", "SINGLE_BALL", "收腹蓄力，上升后期迎前摩擦压弧线", "单球连续 20+ 板"),
        FundamentalDrill("bh_backspin", "反手", "反手拉下旋（搓球起板）", "SINGLE_BALL", "沉腕引拍至腹前，由下向上摩擦过网", "搓球连续起板摩擦充分"),
        FundamentalDrill("bh_flick", "反手", "反手台内拧拉", "SINGLE_BALL", "右脚插台下，手腕充分内收摩擦侧上部", "短球/搓球直接拧起"),
        FundamentalDrill("bh_block", "反手", "反手贴防 / 借力变线", "SINGLE_BALL", "板形前倾护台，借力稳控落点不乱抡", "连续防回 15+ 板"),

        // 3. 正反手衔接与步法（单球对练默认）
        FundamentalDrill("tr_push_fh", "衔接", "左推右攻（反手转正手）", "SINGLE_BALL", "转换时先转腰再调拍形，别只甩手", "单球连续 20+ 板"),
        FundamentalDrill("tr_bh_fh_loop", "衔接", "正反手两点摆速对练", "SINGLE_BALL", "反手打完立刻转髋让位，正手不抢点", "连续转换 15+ 板"),
        FundamentalDrill("tr_push_loop", "衔接", "搓转拉（搓一板起一板）", "SINGLE_BALL", "搓完立刻退半步降重心，准备起板", "连贯起板不犹豫"),
        FundamentalDrill("tr_three_point", "衔接", "三点位步法对练", "SINGLE_BALL", "小碎步微调，击球瞬间脚下站稳", "反手-中路-正手连贯"),
        FundamentalDrill("tr_pivot", "衔接", "侧身拉后扑正手", "SINGLE_BALL", "侧身要早，打完立刻交叉步还原扑正手", "侧身衔接还原到位"),

        // 4. 发球专项
        FundamentalDrill("sv_backspin", "发球", "正手下旋 / 不转短球", "SERVE_RECEIVE", "同一引拍动作，靠触球部位刹那变转", "20 球 16 个二跳不出台"),
        FundamentalDrill("sv_hook", "发球", "勾手侧旋发球（短/急长）", "SERVE_RECEIVE", "身体侧向蓄力，内勾摩擦球左侧中下部", "落点与旋转可控"),
        FundamentalDrill("sv_reverse", "发球", "逆旋转发球", "SERVE_RECEIVE", "手腕由内向外抖动，一跳落点近网", "20 球 15 个低平过网"),
        FundamentalDrill("sv_bh", "发球", "反手发球（下旋/侧上）", "SERVE_RECEIVE", "隐蔽抛球，控制弧线低且二跳不出台", "落点左右结合"),
        FundamentalDrill("sv_fast_long", "发球", "偷袭急长球（底线追身）", "SERVE_RECEIVE", "第一落点靠近本方端线，快而顶", "20 球 16 个顶到底线"),

        // 5. 接发球与台内小球
        FundamentalDrill("rc_short", "接发", "台内摆短（正/反手）", "SERVE_RECEIVE", "上步抢上升前期，卸力轻托二跳不出台", "20 球 16 个不冒高"),
        FundamentalDrill("rc_long", "接发", "劈长（底线斜线/直线）", "SERVE_RECEIVE", "抢高点加转推送，落点顶住对方底线", "20 球 15 个落底线"),
        FundamentalDrill("rc_flick", "接发", "台内挑打 / 拧拉接发", "SERVE_RECEIVE", "右脚深插台底，手腕短促发力击中上部", "敢出手不犹豫"),
        FundamentalDrill("rc_sidespin", "接发", "接侧旋发球专项", "SERVE_RECEIVE", "盯对方拍面判旋转，顺着旋转控落点", "减少直接吃发球"),
        FundamentalDrill("rc_third_ball", "接发", "发抢前三板对练", "SINGLE_BALL", "发完立刻还原盯拍形，提前预判回球", "单球完整前三板衔接"),
    )

    val all: List<Template> = listOf(
        // 单球（业余球馆核心）
        Template("SINGLE_BALL", "正手对攻", 0),
        Template("SINGLE_BALL", "正手对拉上旋", 0),
        Template("SINGLE_BALL", "正手拉下旋（搓球起板）", 0),
        Template("SINGLE_BALL", "反手对拨", 0),
        Template("SINGLE_BALL", "反手快撕 / 相持上旋", 0),
        Template("SINGLE_BALL", "反手拉下旋（搓球起板）", 0),
        Template("SINGLE_BALL", "左推右攻（反手转正手）", 0),
        Template("SINGLE_BALL", "正反手两点摆速对练", 0),
        Template("SINGLE_BALL", "搓转拉（搓一板起一板）", 0),
        Template("SINGLE_BALL", "发抢前三板对练", 0),
        // 多球
        Template("MULTI_BALL", "正手定点拉球", 8),
        Template("MULTI_BALL", "反手定点拨球", 8),
        Template("MULTI_BALL", "正手两点摆速", 8),
        Template("MULTI_BALL", "正反手衔接多球", 8),
        Template("MULTI_BALL", "三点位步法多球", 8),
        Template("MULTI_BALL", "反手拧拉定点", 8),
        // 发接发
        Template("SERVE_RECEIVE", "发球落点变化（左中右）", 0),
        Template("SERVE_RECEIVE", "发球旋转变化（上下侧旋）", 0),
        Template("SERVE_RECEIVE", "接发球摆短", 0),
        Template("SERVE_RECEIVE", "接发球劈长 / 拧拉", 0),
    )

    /** 乒乓球 5 档稳定度快选（一秒点选，免键盘） */
    val stabilityTiers: List<Pair<String, Int>> = listOf(
        "散 50%" to 50,
        "一般 65%" to 65,
        "较稳 75%" to 75,
        "很稳 85%" to 85,
        "拉满 95%" to 95,
    )

    val opponentStyleTags: List<String> = listOf(
        "左撇子", "横板弧圈", "直板快攻", "削球", "长胶", "生胶", "正胶", "发球怪", "防守反击"
    )

    val matchReasonTags: List<String> = listOf(
        "发抢奏效", "发抢失误", "接发吃转", "台内冒高", "正手拉丢",
        "反手扛不住", "相持占优", "关键分手紧", "不适应颗粒/削球", "步法跟不上"
    )

    val videoQuickTags: List<String> = listOf(
        "正手弧圈", "反手拧拉", "反手拨/拉", "发球", "接发摆短", "步法摆速", "比赛实战"
    )

    val skillCategories: List<String> = listOf("正手", "反手", "发球", "接发球", "台内", "步法", "特长")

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
