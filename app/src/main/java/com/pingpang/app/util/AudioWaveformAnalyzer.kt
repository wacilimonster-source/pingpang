package com.pingpang.app.util

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max

/**
 * 纯本地乒乓球声波波形 & 击球声峰 / 静音段跳过分析器（零三方依赖、零云端 AI）：
 * - 利用 MediaExtractor + MediaCodec 解码视频音轨 PCM，提取 ~120 个归一化能量柱
 * - 乒乓球撞击球拍/球台的清脆脉冲体现为能量尖峰，支持 1 秒跳到触球点与自动跳过静音捡球段
 */
object AudioWaveformAnalyzer {

    data class WaveformResult(
        val buckets: List<Float>,              // 0f..1f 归一化能量柱
        val durationMs: Long,
        val peakTimesMs: List<Long>,           // 疑似击球声尖峰时间点
        val activeRangesMs: List<LongRange>,   // 非静音有效回合区间（跳过捡球静音期）
    )

    private val cache = ConcurrentHashMap<String, WaveformResult>()

    suspend fun analyze(filePath: String, bucketCount: Int = 100): WaveformResult =
        withContext(Dispatchers.IO) {
            cache[filePath]?.let { return@withContext it }

            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(filePath)
                var audioTrack = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrack = i
                        format = f
                        break
                    }
                }
                if (audioTrack < 0 || format == null) {
                    return@withContext emptyFallback()
                }
                val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION)
                } else 0L
                val durationMs = (durationUs / 1000L).coerceAtLeast(1000L)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext emptyFallback()

                extractor.selectTrack(audioTrack)
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }

                val bucketMax = FloatArray(bucketCount)
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                val startWall = System.currentTimeMillis()
                // 最长分析 4 秒防止超长视频阻塞 UI 体验（覆盖中短视频全量分析）
                val maxWallMs = 4000L

                while (!outputDone && System.currentTimeMillis() - startWall < maxWallMs) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(5_000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                // 超长视频（>90s）适当跳跃采样加快分析
                                extractor.advance()
                                if (durationMs > 90_000L) {
                                    extractor.advance()
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 5_000)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 1) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            var peak = 0
                            var i = 0
                            val count = shorts.remaining()
                            // 步长 4 降采样加速
                            while (i < count) {
                                val v = abs(shorts.get(i).toInt())
                                if (v > peak) peak = v
                                i += 4
                            }
                            val amp = (peak / 32768f).coerceIn(0f, 1f)
                            val ptsMs = (info.presentationTimeUs / 1000L).coerceIn(0L, durationMs)
                            val bIdx = ((ptsMs * bucketCount) / durationMs).toInt().coerceIn(0, bucketCount - 1)
                            bucketMax[bIdx] = max(bucketMax[bIdx], amp)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }

                val globalMax = bucketMax.maxOrNull()?.takeIf { it > 0.01f } ?: 1f
                val normalized = bucketMax.map { (it / globalMax).coerceIn(0.04f, 1f) }

                // 尖峰识别（显著高于邻域且超过 0.55 阈值 → 疑似触球/落台声）
                val peaks = mutableListOf<Long>()
                for (i in 1 until normalized.size - 1) {
                    val cur = normalized[i]
                    if (cur >= 0.55f && cur >= normalized[i - 1] && cur >= normalized[i + 1]) {
                        peaks += (i * durationMs) / bucketCount
                    }
                }

                // 有效非静音回合区间（连续低能量 > 3s 视为捡球静音期）
                val activeRanges = mutableListOf<LongRange>()
                val bucketMs = (durationMs / bucketCount).coerceAtLeast(100L)
                var rangeStart: Long? = null
                var silentCount = 0
                val silentThresholdBuckets = (3000L / bucketMs).toInt().coerceAtLeast(2)
                normalized.forEachIndexed { idx, v ->
                    val t = idx * bucketMs
                    if (v >= 0.25f) {
                        if (rangeStart == null) rangeStart = (t - 600L).coerceAtLeast(0L)
                        silentCount = 0
                    } else if (rangeStart != null) {
                        silentCount++
                        if (silentCount >= silentThresholdBuckets) {
                            val end = (t - (silentCount - 1) * bucketMs + 500L).coerceAtMost(durationMs)
                            if (end - rangeStart!! >= 800L) activeRanges += rangeStart!!..end
                            rangeStart = null
                            silentCount = 0
                        }
                    }
                }
                if (rangeStart != null) {
                    activeRanges += rangeStart!!..durationMs
                }

                WaveformResult(normalized, durationMs, peaks, activeRanges).also {
                    cache[filePath] = it
                }
            } catch (_: Exception) {
                emptyFallback()
            } finally {
                runCatching { codec?.stop(); codec?.release() }
                runCatching { extractor.release() }
            }
        }

    private fun emptyFallback() = WaveformResult(
        buckets = List(60) { 0.12f },
        durationMs = 0L,
        peakTimesMs = emptyList(),
        activeRangesMs = emptyList(),
    )
}
