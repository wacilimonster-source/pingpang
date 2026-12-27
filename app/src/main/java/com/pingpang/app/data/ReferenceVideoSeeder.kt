package com.pingpang.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import com.pingpang.app.data.db.AppDatabase
import com.pingpang.app.data.model.VideoClip
import java.io.File
import java.time.LocalDate

/**
 * 预置基础动作框架参考视频初始化器（v2）：
 * - 仅内置 4 段单一动作、固定机位、无切镜无字幕的基础框架慢动作短片：
 *   正手上旋 / 反手上旋 / 正手拉下旋 / 反手拉下旋
 * - 升级自旧版时自动清理早期 v1 预置参考视频（不触碰用户自行拍摄或导入的视频）
 * - 按 syncUuid 幂等校验（用户手动删除后不会反复复活），离线即开即用，支持直接进比对工作台
 */
object ReferenceVideoSeeder {

    data class BundledRef(
        val assetFileName: String,
        val syncUuid: String,
        val title: String,
        val tags: List<String>,
    )

    private val deprecatedUuids: Set<String> = setOf(
        "bundled-ref-malong-fh-v1",
        "bundled-ref-fanzhendong-fh-v1",
        "bundled-ref-fanzhendong-bh-v1",
        "bundled-ref-harimoto-bh-v1",
        "bundled-ref-miwa-training-v1",
        "bundled-ref-bh-backspin-v2",
        "bundled-ref-fh-backspin-v2",
        "bundled-ref-bh-topspin-v2",
        "bundled-ref-fh-topspin-v2",
        "bundled-ref-fh-topspin-v3",
    )

    private val deprecatedV1FileNames: Set<String> = setOf(
        "ref_malong_fh.mp4",
        "ref_fanzhendong_fh.mp4",
        "ref_fanzhendong_bh.mp4",
        "ref_harimoto_bh.mp4",
        "ref_miwa_training.mp4",
    )

    /**
     * 按数据库倒序展示（id DESC）的逆序插入，保证 2×2 网格最终排列为：
     * 上排：正手上旋 | 反手上旋
     * 下排：正手拉下旋 | 反手拉下旋
     */
    val bundledRefs: List<BundledRef> = listOf(
        BundledRef(
            assetFileName = "ref_bh_backspin.mp4",
            syncUuid = "bundled-ref-bh-backspin-v3",
            title = "反手拉下旋 · 基础框架",
            tags = listOf("反手", "下旋"),
        ),
        BundledRef(
            assetFileName = "ref_fh_backspin.mp4",
            syncUuid = "bundled-ref-fh-backspin-v3",
            title = "正手拉下旋 · 基础框架",
            tags = listOf("正手", "下旋"),
        ),
        BundledRef(
            assetFileName = "ref_bh_topspin.mp4",
            syncUuid = "bundled-ref-bh-topspin-v3",
            title = "反手上旋 · 基础框架",
            tags = listOf("反手", "上旋"),
        ),
        BundledRef(
            assetFileName = "ref_fh_topspin.mp4",
            syncUuid = "bundled-ref-fh-topspin-v4",
            title = "正手上旋 · 基础框架",
            tags = listOf("正手", "上旋"),
        ),
    )

    suspend fun seedIfNeeded(context: Context, db: AppDatabase) {
        val sp = context.getSharedPreferences("pingpang_prefs", Context.MODE_PRIVATE)
        val seededSet = sp.getStringSet("seeded_bundled_refs", emptySet())?.toMutableSet() ?: mutableSetOf()
        val videosDir = File(context.filesDir, "videos").apply { mkdirs() }
        var prefsDirty = false

        // 一次性清理旧版预置参考视频（绝不触碰用户自拍或手动导入的视频）
        if (!sp.getBoolean("bundled_refs_cleaned_v4", false)) {
            val allClips = db.videoClipDao().all()
            val toRemove = allClips.filter { it.syncUuid in deprecatedUuids }
            toRemove.forEach { clip ->
                runCatching {
                    DataCleaner.removeVideoRefs(db, clip.id)
                    db.rallyClipDao().deleteForVideo(clip.id)
                    File(clip.filePath).delete()
                    clip.thumbPath?.let { File(it).delete() }
                    db.videoClipDao().delete(clip)
                }
            }
            val remainingPaths = db.videoClipDao().all().map { it.filePath }.toHashSet()
            deprecatedV1FileNames.forEach { fname ->
                val f = File(videosDir, fname)
                if (f.exists() && f.absolutePath !in remainingPaths) {
                    runCatching { f.delete() }
                }
            }
            seededSet.removeAll(deprecatedUuids)
            sp.edit()
                .putBoolean("bundled_refs_cleaned_v4", true)
                .putStringSet("seeded_bundled_refs", seededSet)
                .apply()
        }

        val existingUuids = db.videoClipDao().all().map { it.syncUuid }.toHashSet()
        val availableAssets = runCatching { context.assets.list("refs")?.toSet() ?: emptySet() }.getOrDefault(emptySet())

        for (ref in bundledRefs) {
            if (ref.assetFileName !in availableAssets) continue
            if (ref.syncUuid in existingUuids || ref.syncUuid in seededSet) continue

            val outFile = File(videosDir, ref.assetFileName)
            runCatching {
                context.assets.open("refs/${ref.assetFileName}").use { input ->
                    outFile.outputStream().use { input.copyTo(it) }
                }
                var durationMs = 0L
                var fps = 30f
                runCatching {
                    val r = MediaMetadataRetriever()
                    r.setDataSource(outFile.absolutePath)
                    durationMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toFloatOrNull()
                    if (frames != null && durationMs > 0) fps = (frames * 1000f / durationMs).coerceIn(15f, 240f)
                    r.release()
                }
                val thumb = VideoThumbnailer.generate(context, outFile.absolutePath)
                db.videoClipDao().insert(
                    VideoClip(
                        filePath = outFile.absolutePath,
                        date = LocalDate.now().toString(),
                        source = "IMPORTED",
                        tagsJson = JsonUtils.listToString(ref.tags),
                        durationMs = durationMs,
                        thumbPath = thumb,
                        syncUuid = ref.syncUuid,
                        title = ref.title,
                        isReference = true,
                        fps = fps,
                    )
                )
                seededSet.add(ref.syncUuid)
                prefsDirty = true
            }
        }
        if (prefsDirty) {
            sp.edit().putStringSet("seeded_bundled_refs", seededSet).apply()
        }
    }
}
