package com.pingpang.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import com.pingpang.app.PingPangApp
import com.pingpang.app.data.db.AppDatabase
import com.pingpang.app.util.MediaHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 完整本地备份、旧版兼容恢复与跨机智能合并引擎：
 * - 打包：pingpang.db（WAL 合并后）+ videos/ + photos/ + screenshots/ + manifest.json
 * - 绝不包含 SharedPreferences 与 API Key
 * - 恢复兼容：支持 v0.01~v0.04 旧版无 schemaVersion 备份包，自动跑完 v1→v4 迁移并重映射绝对路径
 * - 合并模式：按 syncUuid 与视频名+大小智能去重，维护完整外键映射，不丢任何一端数据
 */
object BackupManager {

    enum class RestoreMode { MERGE, OVERWRITE }

    data class BundleSummary(
        val deviceName: String,
        val schemaVersion: Int,
        val formatVersion: Int,
        val sessionCount: Int,
        val matchCount: Int,
        val videoCount: Int,
        val photoCount: Int,
        val totalBytes: Long,
    )

    data class ImportResult(
        val sessionsAdded: Int = 0,
        val matchesAdded: Int = 0,
        val skillsAdded: Int = 0,
        val opponentsAdded: Int = 0,
        val videosAdded: Int = 0,
        val gearsAdded: Int = 0,
        val plansAdded: Int = 0,
        val mode: RestoreMode = RestoreMode.MERGE,
    )

    fun suggestFileName(prefix: String = "pingpang_backup"): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${prefix}_$ts.zip"
    }

    /** 估算导出包大小与统计（供发送页/备份页展示） */
    suspend fun computeLocalSummary(context: Context, includeVideos: Boolean = true): BundleSummary =
        withContext(Dispatchers.IO) {
            val db = (context.applicationContext as PingPangApp).database
            val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
            val videos = if (includeVideos) listFilesIn(File(context.filesDir, "videos")) else emptyList()
            val photos = listFilesIn(File(context.filesDir, "photos"))
            val shots = listFilesIn(File(context.filesDir, "screenshots"))
            val bytes = (if (dbFile.exists()) dbFile.length() else 0L) +
                videos.sumOf { it.length() } +
                photos.sumOf { it.length() } +
                shots.sumOf { it.length() }
            BundleSummary(
                deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                schemaVersion = AppDatabase.CURRENT_SCHEMA_VERSION,
                formatVersion = 2,
                sessionCount = db.trainingSessionDao().all().size,
                matchCount = db.matchRecordDao().all().size,
                videoCount = if (includeVideos) db.videoClipDao().all().size else 0,
                photoCount = photos.size,
                totalBytes = bytes,
            )
        }

    /** 导出到 SAF Uri */
    suspend fun export(
        context: Context,
        uri: Uri,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        versionName: String = "",
        versionCode: Int = 0,
        includeVideos: Boolean = true,
    ): Int = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { os ->
            writeZipToStream(context, os, includeVideos, versionName, versionCode, onProgress)
        } ?: error("无法写入目标文件")
    }

    /** 导出为内部临时换机包文件（供系统分享面板传给另一台手机） */
    suspend fun exportTransferFile(
        context: Context,
        includeVideos: Boolean,
        versionName: String,
        versionCode: Int,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "transfers").apply { mkdirs() }
        // 清理上次遗留换机包避免占空间
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        val target = File(dir, suggestFileName("pingpang_transfer"))
        target.outputStream().use { os ->
            writeZipToStream(context, os, includeVideos, versionName, versionCode, onProgress)
        }
        target
    }

    /** 直接流式写出完整 zip 到任意 OutputStream（局域网直传复用此方法，零双倍存储占用） */
    fun writeZipToStream(
        context: Context,
        outputStream: OutputStream,
        includeVideos: Boolean = true,
        versionName: String = "",
        versionCode: Int = 0,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int {
        val dbSnapshot = createConsistentDbSnapshot(context)
        val videos = if (includeVideos) listFilesIn(File(context.filesDir, "videos")) else emptyList()
        val photos = listFilesIn(File(context.filesDir, "photos"))
        val shots = listFilesIn(File(context.filesDir, "screenshots"))
        val thumbs = if (includeVideos) listFilesIn(File(context.filesDir, "thumbs")) else emptyList()

        val total = (if (dbSnapshot != null) 1 else 0) + videos.size + photos.size + shots.size + thumbs.size + 1
        var done = 0

        val manifest = JSONObject().apply {
            put("app", "pingpang")
            put("formatVersion", 2)
            put("schemaVersion", AppDatabase.CURRENT_SCHEMA_VERSION)
            put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            put("exportedAt", System.currentTimeMillis())
            put("versionName", versionName)
            put("versionCode", versionCode)
            put("includeVideos", includeVideos)
            put("hasDb", dbSnapshot != null)
            put("videoCount", videos.size)
            put("photoCount", photos.size)
            put("screenshotCount", shots.size)
        }

        try {
            ZipOutputStream(outputStream).use { zip ->
                fun addEntry(entryName: String, file: File) {
                    if (!file.exists() || !file.isFile) return
                    zip.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    done++
                    onProgress(done, total)
                }

                dbSnapshot?.let { addEntry(AppDatabase.DB_NAME, it) }
                videos.forEach { addEntry("videos/${it.name}", it) }
                thumbs.forEach { addEntry("thumbs/${it.name}", it) }
                photos.forEach { addEntry("photos/${it.name}", it) }
                shots.forEach { addEntry("screenshots/${it.name}", it) }

                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                done++
                onProgress(done, total)
            }
        } finally {
            runCatching { dbSnapshot?.delete() }
        }
        return total
    }

    /** 从 SAF Uri 导入恢复或合并（兼容旧版 v0.01~v0.04 与新版 v3.0 备份/换机包） */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        mode: RestoreMode,
        onStatus: (String) -> Unit = {},
    ): ImportResult = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            importFromStream(context, input, mode, onStatus)
        } ?: error("无法读取备份文件")
    }

    /** 从本地文件导入恢复或合并（局域网接收完成后调用） */
    suspend fun importFromFile(
        context: Context,
        zipFile: File,
        mode: RestoreMode,
        onStatus: (String) -> Unit = {},
    ): ImportResult = withContext(Dispatchers.IO) {
        zipFile.inputStream().use { input ->
            importFromStream(context, input, mode, onStatus)
        }
    }

    private suspend fun importFromStream(
        context: Context,
        inputStream: InputStream,
        mode: RestoreMode,
        onStatus: (String) -> Unit,
    ): ImportResult {
        val staging = File(context.cacheDir, "import_stage_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            onStatus("正在解压数据包…")
            unzipSafely(inputStream, staging)

            val importedDbFile = File(staging, AppDatabase.DB_NAME)
            if (!importedDbFile.exists()) {
                error("数据包中未找到数据库文件（pingpang.db）")
            }
            // SQLite 体检
            val healthy = runCatching {
                SQLiteDatabase.openDatabase(importedDbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                    db.rawQuery("PRAGMA quick_check(1)", null).use { c ->
                        c.moveToFirst() && c.getString(0) == "ok"
                    }
                }
            }.getOrDefault(false)
            if (!healthy) error("数据包内数据库已损坏")

            // 拷贝所有媒体文件到当前手机目录（同名不重复覆盖，记录旧文件名→新路径）
            onStatus("正在导入媒体文件…")
            val mediaMap = HashMap<String, String>()
            listOf("videos", "thumbs", "photos", "screenshots").forEach { sub ->
                val srcDir = File(staging, sub)
                if (srcDir.exists()) {
                    val dstDir = File(context.filesDir, sub).apply { mkdirs() }
                    srcDir.listFiles()?.filter { it.isFile }?.forEach { f ->
                        val dst = File(dstDir, f.name)
                        if (!dst.exists() || dst.length() != f.length()) {
                            f.copyTo(dst, overwrite = true)
                        }
                        mediaMap["$sub/${f.name}"] = dst.absolutePath
                        mediaMap[f.name] = dst.absolutePath
                    }
                }
            }

            fun remapPath(oldPath: String?, preferredSub: String): String? {
                if (oldPath.isNullOrBlank()) return oldPath
                val name = File(oldPath).name
                return mediaMap["$preferredSub/$name"]
                    ?: mediaMap[name]
                    ?: File(File(context.filesDir, preferredSub), name).takeIf { it.exists() }?.absolutePath
                    ?: oldPath
            }

            fun remapJsonList(json: String, preferredSub: String): String {
                val list = JsonUtils.stringToList(json)
                if (list.isEmpty()) return json
                return JsonUtils.listToString(list.map { remapPath(it, preferredSub) ?: it })
            }

            // 用 Room 打开临时库：自动触发低版本 MIGRATION_1_2 → 2_3 → 3_4！
            onStatus("正在校验并升级低版本数据结构…")
            val srcDb = AppDatabase.openAtPath(context, importedDbFile)
            return try {
                if (mode == RestoreMode.OVERWRITE) {
                    onStatus("正在保存本机快照并覆盖恢复…")
                    // 先把临时库内所有媒体路径重映射为当前手机路径
                    srcDb.videoClipDao().all().forEach { v ->
                        val np = remapPath(v.filePath, "videos") ?: v.filePath
                        val nt = remapPath(v.thumbPath, "thumbs")
                        if (np != v.filePath || nt != v.thumbPath) {
                            srcDb.videoClipDao().update(v.copy(filePath = np, thumbPath = nt))
                        }
                    }
                    srcDb.trainingSessionDao().all().forEach { s ->
                        val np = remapJsonList(s.photosJson, "photos")
                        if (np != s.photosJson) srcDb.trainingSessionDao().update(s.copy(photosJson = np))
                    }
                    srcDb.skillCardDao().all().forEach { sc ->
                        val np = remapJsonList(sc.photosJson, "photos")
                        if (np != sc.photosJson) srcDb.skillCardDao().update(sc.copy(photosJson = np))
                    }
                    srcDb.gearDao().all().forEach { g ->
                        val nfh = remapJsonList(g.fhPhotosJson, "photos")
                        val nbh = remapJsonList(g.bhPhotosJson, "photos")
                        if (nfh != g.fhPhotosJson || nbh != g.bhPhotosJson) {
                            srcDb.gearDao().update(g.copy(fhPhotosJson = nfh, bhPhotosJson = nbh))
                        }
                    }
                    val counts = ImportResult(
                        sessionsAdded = srcDb.trainingSessionDao().all().size,
                        matchesAdded = srcDb.matchRecordDao().all().size,
                        skillsAdded = srcDb.skillCardDao().all().size,
                        opponentsAdded = srcDb.opponentDao().all().size,
                        videosAdded = srcDb.videoClipDao().all().size,
                        gearsAdded = srcDb.gearDao().all().size,
                        plansAdded = srcDb.stagePlanDao().all().size,
                        mode = RestoreMode.OVERWRITE,
                    )
                    srcDb.close()
                    // 合并临时库 WAL
                    runCatching {
                        SQLiteDatabase.openDatabase(importedDbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
                            .use { it.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c -> c.moveToFirst() } }
                    }
                    // 备份当前手机数据库再替换
                    val app = context.applicationContext as PingPangApp
                    val currentDbFile = context.getDatabasePath(AppDatabase.DB_NAME)
                    createConsistentDbSnapshot(context)?.let { snap ->
                        val bakDir = File(context.filesDir, "backups").apply { mkdirs() }
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                        snap.copyTo(File(bakDir, "pre_overwrite_$stamp.db.bak"), overwrite = true)
                        snap.delete()
                    }
                    runCatching { app.database.close() }
                    File(currentDbFile.absolutePath + "-wal").delete()
                    File(currentDbFile.absolutePath + "-shm").delete()
                    importedDbFile.copyTo(currentDbFile, overwrite = true)
                    app.reloadDatabase()
                    counts
                } else {
                    onStatus("正在智能去重合并数据…")
                    val dstDb = (context.applicationContext as PingPangApp).database
                    mergeDatabases(srcDb, dstDb, ::remapPath, ::remapJsonList)
                }
            } finally {
                runCatching { srcDb.close() }
            }
        } finally {
            runCatching { staging.deleteRecursively() }
        }
    }

    /** 逐表智能去重合并，完整维护外键 ID 重映射 */
    private suspend fun mergeDatabases(
        src: AppDatabase,
        dst: AppDatabase,
        remapPath: (String?, String) -> String?,
        remapJsonList: (String, String) -> String,
    ): ImportResult {
        var plansAdded = 0
        var sessionsAdded = 0
        var videosAdded = 0
        var skillsAdded = 0
        var opponentsAdded = 0
        var matchesAdded = 0
        var gearsAdded = 0

        // 1. Gear
        val gearIdMap = HashMap<Long, Long>()
        val dstGearsByUuid = dst.gearDao().all().associateBy { it.syncUuid }
        src.gearDao().all().forEach { g ->
            val existing = dstGearsByUuid[g.syncUuid]
            if (existing != null) {
                gearIdMap[g.id] = existing.id
            } else {
                val newId = dst.gearDao().insert(
                    g.copy(
                        id = 0,
                        isCurrent = dstGearsByUuid.isEmpty() && g.isCurrent,
                        fhPhotosJson = remapJsonList(g.fhPhotosJson, "photos"),
                        bhPhotosJson = remapJsonList(g.bhPhotosJson, "photos"),
                    )
                )
                gearIdMap[g.id] = newId
                gearsAdded++
            }
        }

        // 2. StagePlan + WeekPlan
        val stageIdMap = HashMap<Long, Long>()
        val dstStagesByUuid = dst.stagePlanDao().all().associateBy { it.syncUuid }
        src.stagePlanDao().all().forEach { sp ->
            val existing = dstStagesByUuid[sp.syncUuid]
            if (existing != null) {
                stageIdMap[sp.id] = existing.id
            } else {
                val newId = dst.stagePlanDao().insert(sp.copy(id = 0))
                stageIdMap[sp.id] = newId
                plansAdded++
            }
        }
        val dstWeeksByUuid = dst.weekPlanDao().all().map { it.syncUuid }.toHashSet()
        src.weekPlanDao().all().forEach { wp ->
            val mappedStage = stageIdMap[wp.stageId] ?: return@forEach
            if (wp.syncUuid !in dstWeeksByUuid) {
                dst.weekPlanDao().insert(wp.copy(id = 0, stageId = mappedStage))
            }
        }

        // 3. VideoClip（按 syncUuid 或 文件名+大小 去重）
        val videoIdMap = HashMap<Long, Long>()
        val dstVideos = dst.videoClipDao().all()
        val dstVideosByUuid = dstVideos.associateBy { it.syncUuid }
        src.videoClipDao().all().forEach { v ->
            val remappedPath = remapPath(v.filePath, "videos") ?: v.filePath
            val remappedThumb = remapPath(v.thumbPath, "thumbs")
            val byUuid = dstVideosByUuid[v.syncUuid]
            val byFile = dstVideos.firstOrNull {
                MediaHelper.copiedName(it.filePath) == MediaHelper.copiedName(remappedPath) &&
                    File(it.filePath).length() == File(remappedPath).length() &&
                    File(remappedPath).exists()
            }
            val existing = byUuid ?: byFile
            if (existing != null) {
                videoIdMap[v.id] = existing.id
            } else if (File(remappedPath).exists()) {
                val newId = dst.videoClipDao().insert(
                    v.copy(id = 0, filePath = remappedPath, thumbPath = remappedThumb)
                )
                videoIdMap[v.id] = newId
                videosAdded++
            }
        }

        // 3b. RallyClip
        val dstRalliesByUuid = dst.rallyClipDao().all().map { it.syncUuid }.toHashSet()
        src.rallyClipDao().all().forEach { rc ->
            val mappedVid = videoIdMap[rc.videoId] ?: return@forEach
            if (rc.syncUuid !in dstRalliesByUuid) {
                dst.rallyClipDao().insert(rc.copy(id = 0, videoId = mappedVid))
            }
        }

        // 4. SkillCard（按 syncUuid 或名称去重）
        val dstSkills = dst.skillCardDao().all()
        val dstSkillsByUuid = dstSkills.associateBy { it.syncUuid }
        val dstSkillsByName = dstSkills.associateBy { it.name }
        src.skillCardDao().all().forEach { sc ->
            if (dstSkillsByUuid[sc.syncUuid] == null && dstSkillsByName[sc.name] == null) {
                val remappedVids = JsonUtils.stringToList(sc.linkedVideoIdsJson)
                    .mapNotNull { it.toLongOrNull()?.let { oid -> videoIdMap[oid]?.toString() } }
                dst.skillCardDao().insert(
                    sc.copy(
                        id = 0,
                        photosJson = remapJsonList(sc.photosJson, "photos"),
                        linkedVideoIdsJson = JsonUtils.listToString(remappedVids),
                    )
                )
                skillsAdded++
            }
        }

        // 5. Opponent（按 syncUuid 或称呼去重）
        val oppIdMap = HashMap<Long, Long>()
        val dstOpps = dst.opponentDao().all()
        val dstOppsByUuid = dstOpps.associateBy { it.syncUuid }
        val dstOppsByName = dstOpps.associateBy { it.name }
        src.opponentDao().all().forEach { op ->
            val existing = dstOppsByUuid[op.syncUuid] ?: dstOppsByName[op.name]
            if (existing != null) {
                oppIdMap[op.id] = existing.id
            } else {
                val newId = dst.opponentDao().insert(op.copy(id = 0))
                oppIdMap[op.id] = newId
                opponentsAdded++
            }
        }

        // 6. TrainingSession
        val dstSessionsByUuid = dst.trainingSessionDao().all().map { it.syncUuid }.toHashSet()
        src.trainingSessionDao().all().forEach { ts ->
            if (ts.syncUuid !in dstSessionsByUuid) {
                val remappedVids = JsonUtils.stringToList(ts.videosJson)
                    .mapNotNull { it.toLongOrNull()?.let { oid -> videoIdMap[oid]?.toString() } }
                dst.trainingSessionDao().insert(
                    ts.copy(
                        id = 0,
                        planId = ts.planId?.let { stageIdMap[it] },
                        gearId = ts.gearId?.let { gearIdMap[it] },
                        photosJson = remapJsonList(ts.photosJson, "photos"),
                        videosJson = JsonUtils.listToString(remappedVids),
                    )
                )
                sessionsAdded++
            }
        }

        // 7. MatchRecord + RatingHistory
        val matchIdMap = HashMap<Long, Long>()
        val dstMatchesByUuid = dst.matchRecordDao().all().map { it.syncUuid }.toHashSet()
        src.matchRecordDao().all().forEach { mr ->
            if (mr.syncUuid !in dstMatchesByUuid) {
                val remappedVids = JsonUtils.stringToList(mr.videosJson)
                    .mapNotNull { it.toLongOrNull()?.let { oid -> videoIdMap[oid]?.toString() } }
                val newId = dst.matchRecordDao().insert(
                    mr.copy(
                        id = 0,
                        opponentId = mr.opponentId?.let { oppIdMap[it] },
                        gearId = mr.gearId?.let { gearIdMap[it] },
                        videosJson = JsonUtils.listToString(remappedVids),
                    )
                )
                matchIdMap[mr.id] = newId
                matchesAdded++
            }
        }
        val dstRatingsByUuid = dst.ratingHistoryDao().all().map { it.syncUuid }.toHashSet()
        src.ratingHistoryDao().all().forEach { rh ->
            if (rh.syncUuid !in dstRatingsByUuid) {
                dst.ratingHistoryDao().insert(
                    rh.copy(id = 0, matchId = rh.matchId?.let { matchIdMap[it] })
                )
            }
        }

        // 8. PersonalSummary（个人完整汇总历史留档）
        val dstSummariesByUuid = dst.personalSummaryDao().all().map { it.syncUuid }.toHashSet()
        src.personalSummaryDao().all().forEach { ps ->
            if (ps.syncUuid !in dstSummariesByUuid) {
                dst.personalSummaryDao().insert(ps.copy(id = 0))
            }
        }

        return ImportResult(
            sessionsAdded = sessionsAdded,
            matchesAdded = matchesAdded,
            skillsAdded = skillsAdded,
            opponentsAdded = opponentsAdded,
            videosAdded = videosAdded,
            gearsAdded = gearsAdded,
            plansAdded = plansAdded,
            mode = RestoreMode.MERGE,
        )
    }

    /** 合并 WAL 并复制出一份只读一致性数据库快照文件 */
    private fun createConsistentDbSnapshot(context: Context): File? {
        val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
        if (!dbFile.exists()) return null
        runCatching {
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
                .use { it.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c -> c.moveToFirst() } }
        }
        val snap = File(context.cacheDir, "db_snap_${System.currentTimeMillis()}.db")
        dbFile.copyTo(snap, overwrite = true)
        return snap
    }

    private fun unzipSafely(inputStream: InputStream, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val outFile = File(destDir, entry.name)
                if (!outFile.canonicalPath.startsWith(canonicalDest + File.separator)) {
                    zis.closeEntry()
                    continue // 防止 Zip Slip 路径穿越
                }
                outFile.parentFile?.mkdirs()
                outFile.outputStream().use { zis.copyTo(it) }
                zis.closeEntry()
            }
        }
    }

    private fun listFilesIn(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile } ?: emptyList()

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "${bytes} B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
