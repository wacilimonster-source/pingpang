package com.pingpang.app

import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.LanTransfer
import com.pingpang.app.data.ReferenceVideoSeeder
import com.pingpang.app.data.TrainingTemplates
import com.pingpang.app.update.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 覆盖互传协议、预置参考库、单球推荐与新版 JSON 编解码的核心回归测试 */
class CoreFeaturesTest {

    @Test
    fun lanTransferQrRoundTrip() {
        val ep = LanTransfer.EndpointInfo(host = "192.168.1.28", port = 45678, pin = "0842")
        val payload = ep.toQrPayload()
        assertEquals("pp://192.168.1.28:45678?pin=0842&v=2", payload)

        val parsed = LanTransfer.parseQrPayload("  $payload  ")
        assertNotNull(parsed)
        assertEquals(ep, parsed)
    }

    @Test
    fun lanTransferQrRejectsMalformedInputs() {
        assertNull(LanTransfer.parseQrPayload("https://192.168.1.2:8080?pin=1234"))
        assertNull(LanTransfer.parseQrPayload("pp://192.168.1.2:8080?pin=123"))      // 3 位 PIN
        assertNull(LanTransfer.parseQrPayload("pp://192.168.1.2:8080?pin=abcd"))     // 非数字 PIN
        assertNull(LanTransfer.parseQrPayload("pp://192.168.1.2?pin=1234"))          // 缺端口
        assertNull(LanTransfer.parseQrPayload("pp://192.168.1.2:99999?pin=1234"))    // 端口越界
        assertNull(LanTransfer.parseQrPayload(""))
    }

    @Test
    fun bundledReferenceVideosConsistent() {
        val refs = ReferenceVideoSeeder.bundledRefs
        assertEquals(4, refs.size)
        assertEquals(4, refs.map { it.syncUuid }.distinct().size)
        assertEquals(4, refs.map { it.assetFileName }.distinct().size)
        // 按 id DESC 排布确保 2×2 网格上排正/反手上旋、下排正/反手拉下旋
        assertEquals(
            listOf("ref_bh_backspin.mp4", "ref_fh_backspin.mp4", "ref_bh_topspin.mp4", "ref_fh_topspin.mp4"),
            refs.map { it.assetFileName },
        )
    }

    @Test
    fun starterDrillsExistAndSingleBall() {
        val byId = TrainingTemplates.fundamentalDrills.associateBy { it.id }
        assertTrue(TrainingTemplates.starterDrillIds.size >= 4)
        TrainingTemplates.starterDrillIds.forEach { id ->
            val drill = byId[id]
            assertNotNull("缺失推荐科目: $id", drill)
            assertEquals("SINGLE_BALL", drill!!.type)
        }
    }

    @Test
    fun jsonGamesAnchorsAnnotationsRoundTrip() {
        val games = listOf(JsonUtils.GameScore(11, 8), JsonUtils.GameScore(9, 11), JsonUtils.GameScore(12, 10))
        assertEquals(games, JsonUtils.gamesFromJson(JsonUtils.gamesToJson(games)))

        val anchors = listOf(JsonUtils.VideoAnchor("触球", 1234L))
        assertEquals(anchors, JsonUtils.anchorsFromJson(JsonUtils.anchorsToJson(anchors)))

        val strokes = listOf(
            JsonUtils.AnnotationStroke("LINE", listOf(0.1f to 0.2f, 0.8f to 0.9f)),
            JsonUtils.AnnotationStroke("ANGLE", listOf(0.2f to 0.3f, 0.5f to 0.5f, 0.8f to 0.4f)),
        )
        val decoded = JsonUtils.annotationsFromJson(JsonUtils.annotationsToJson(strokes))
        assertEquals(2, decoded.size)
        assertEquals("LINE", decoded[0].kind)
        assertEquals("ANGLE", decoded[1].kind)
        assertEquals(3, decoded[1].points.size)
    }

    @Test
    fun lanTransferManualAddressValidation() {
        assertEquals("192.168.1.8" to 8765, LanTransfer.parseManualAddress("192.168.1.8:8765"))
        assertEquals("127.0.0.1" to 1, LanTransfer.parseManualAddress("  127.0.0.1:1  "))
        assertEquals("10.0.2.15" to 65535, LanTransfer.parseManualAddress("10.0.2.15:65535"))

        assertNull(LanTransfer.parseManualAddress("bad:1"))
        assertNull(LanTransfer.parseManualAddress("192.168.1:8765"))
        assertNull(LanTransfer.parseManualAddress("999.1.1.1:8765"))
        assertNull(LanTransfer.parseManualAddress("192.168.01.8:8765"))
        assertNull(LanTransfer.parseManualAddress("192.168.1.8:0"))
        assertNull(LanTransfer.parseManualAddress("192.168.1.8:70000"))
        assertNull(LanTransfer.parseManualAddress("http://192.168.1.8:8765"))
        assertNull(LanTransfer.parseManualAddress(""))
    }

    @Test
    fun sanitizeLegacyRatingTextCleansOldSummaries() {
        val sample1 = "近30天小结：正手拉下旋更稳，自评分从1600走到1648（C2 弧圈稳定）。下阶段重点：反手拧拉。"
        assertEquals("近30天小结：正手拉下旋更稳。下阶段重点：反手拧拉。", JsonUtils.sanitizeLegacyRatingText(sample1))

        val sample2 = "近30天小结：自评分从1600走到1632（C1），摆短成功率提升。"
        assertEquals("近30天小结：摆短成功率提升。", JsonUtils.sanitizeLegacyRatingText(sample2))

        val sample3 = "自评分从1600走到1632。继续保持多球稳定度。"
        assertEquals("继续保持多球稳定度。", JsonUtils.sanitizeLegacyRatingText(sample3))

        val clean = "本周完成 5 次单球与 2 场实战，摆短更贴网。"
        assertEquals(clean, JsonUtils.sanitizeLegacyRatingText(clean))
    }

    @Test
    fun updateSourcesPreferChinaAndFallbackToGithub() {
        assertTrue(UpdateChecker.SOURCES.size >= 5)
        // 所有前置源均为国内/CDN 加速源，最后一个才是 GitHub 官方兜底源
        assertTrue(UpdateChecker.SOURCES.dropLast(1).all { it.isChinaMirror })
        assertFalse(UpdateChecker.SOURCES.last().isChinaMirror)
        assertTrue(UpdateChecker.SOURCES.last().buildUrl("version.txt").startsWith("https://raw.githubusercontent.com/"))

        val rawUrl = "https://raw.githubusercontent.com/wacilimonster-source/pingpang/main/0.08/pingpang_v0.08.apk"
        val proxyUrl = "https://gh-proxy.com/$rawUrl"
        val jsdUrl = "https://gcore.jsdelivr.net/gh/wacilimonster-source/pingpang@main/0.08/pingpang_v0.08.apk"
        assertEquals("0.08/pingpang_v0.08.apk", UpdateChecker.extractRepoRelativePath(rawUrl))
        assertEquals("0.08/pingpang_v0.08.apk", UpdateChecker.extractRepoRelativePath(proxyUrl))
        assertEquals("0.08/pingpang_v0.08.apk", UpdateChecker.extractRepoRelativePath(jsdUrl))

        val candidates = UpdateChecker.buildCandidateDownloadUrls(rawUrl, preferredSourceIndex = 2)
        assertEquals(UpdateChecker.SOURCES.size, candidates.size)
        assertEquals(UpdateChecker.SOURCES[2].name, candidates.first().first)
        assertEquals(rawUrl, candidates.last().second)
    }

    @Test
    fun formatStatsChineseCoversAllModes() {
        val single = JsonUtils.formatStatsChinese(35, JsonUtils.statsToString(mapOf("hitRate" to 85, "bestRally" to 34)))
        assertEquals("35分钟 · 最高连打34板 · 稳定度 85%", single)

        val multi = JsonUtils.formatStatsChinese(30, JsonUtils.statsToString(mapOf("buckets" to 4, "hitRate" to 75)))
        assertEquals("30分钟 · 4筐 · 稳定度 75%", multi)

        val serve = JsonUtils.formatStatsChinese(25, JsonUtils.statsToString(mapOf("hitCount" to 16, "totalCount" to 20, "hitRate" to 80)))
        assertEquals("25分钟 · 达标 16/20 · 稳定度 80%", serve)
    }
}
