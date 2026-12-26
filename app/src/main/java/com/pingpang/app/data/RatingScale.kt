package com.pingpang.app.data

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 离线自评水平标尺（参考开球网 14 档能力描述）+ 简化 Elo 计算。
 * 明确标注为本地自评分，非官方联网积分。
 */
object RatingScale {

    data class LevelTier(
        val score: Int,
        val code: String,
        val title: String,
        val desc: String,
    )

    val tiers: List<LevelTier> = listOf(
        LevelTier(400, "E1", "初学入门", "刚接触球拍，能把球打过网"),
        LevelTier(600, "E2", "基础对打", "正手慢速对攻可连续 5~10 板"),
        LevelTier(800, "D1", "初步控球", "正反手能基本挡回中速来球，旋转判断尚浅"),
        LevelTier(1000, "D2", "常规搓推", "能搓下旋、反手推挡/拨球较稳，有基本发球"),
        LevelTier(1200, "C4", "业余入门进阶", "能起下旋拉球，开始有意识控制落点"),
        LevelTier(1400, "C3", "旋转控制", "掌握 2 套以上发球，能连续拉 3~5 板弧圈"),
        LevelTier(1600, "C2", "弧圈稳定", "正反手较稳定，区分前冲与高吊，发接发判断较好"),
        LevelTier(1800, "C1", "特点鲜明", "有明确得分套路，台内控制与摆速衔接流畅"),
        LevelTier(2000, "B2", "业余高手", "战术灵活多变，相持质量与步法覆盖面强"),
        LevelTier(2200, "B1", "准专业水平", "受过系统体校/俱乐部训练，前三板压迫感极强"),
        LevelTier(2400, "A3", "专业基层", "发抢与反拉质量高，极少无谓失误"),
        LevelTier(2600, "A2", "省市队水准", "全面均衡，高强度对抗下线路与节奏控制精准"),
        LevelTier(2800, "A1", "国家二级以上", "高水平专业对抗能力"),
        LevelTier(3000, "S", "顶级专业", "国内顶尖专业竞技水平"),
    )

    fun tierFor(score: Int): LevelTier =
        tiers.lastOrNull { score >= it.score } ?: tiers.first()

    /** 期望胜率 (0.0 ~ 1.0) */
    fun expectedWinRate(myScore: Int, oppScore: Int): Double =
        1.0 / (1.0 + 10.0.pow((oppScore - myScore) / 400.0))

    /** 计算单场简化 Elo 变化（K = 24） */
    fun calcDelta(myScore: Int, oppScore: Int, won: Boolean, k: Double = 24.0): Int {
        val expected = expectedWinRate(myScore, oppScore)
        val actual = if (won) 1.0 else 0.0
        return (k * (actual - expected)).roundToInt()
    }

    /** 是否属于“爆冷胜”（战胜高 150 分以上对手） */
    fun isUpsetWin(myScore: Int, oppScore: Int, won: Boolean): Boolean =
        won && (oppScore - myScore >= 150)
}
