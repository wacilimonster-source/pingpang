package com.pingpang.app.ui.battle

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.pingpang.app.data.JsonUtils
import com.pingpang.app.data.model.Gear
import com.pingpang.app.data.model.MatchRecord
import com.pingpang.app.data.model.TrainingSession
import com.pingpang.app.ui.components.AppCard
import com.pingpang.app.ui.components.CuePill
import com.pingpang.app.ui.components.TagBadge
import com.pingpang.app.ui.components.TnumText
import com.pingpang.app.ui.theme.PingPangColors
import com.pingpang.app.util.FullscreenPhotoPreview
import com.pingpang.app.util.LocalImage
import com.pingpang.app.util.MediaHelper
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

enum class RubberSide { FOREHAND, BACKHAND }

private data class RubberServiceStat(
    val sinceDate: String,
    val hours: Double,
    val days: Long,
    val lifeHours: Int,
    val usedRatio: Float,
    val remainingPct: Int,
    val needsAttention: Boolean,
)

private val lifeHourOptions = listOf(40, 60, 80, 100, 120)

private fun calcRubberService(
    gear: Gear,
    sinceRaw: String,
    lifeHoursRaw: Int,
    sessions: List<TrainingSession>,
    matches: List<MatchRecord>,
): RubberServiceStat {
    val since = sinceRaw.ifBlank { gear.installedAt }.ifBlank { LocalDate.now().toString() }
    val life = lifeHoursRaw.coerceIn(10, 500)
    val trainMin = sessions.filter {
        (it.gearId == gear.id || it.gearId == null) && it.date >= since
    }.sumOf { it.durationMin }
    val matchMin = matches.filter {
        (it.gearId == gear.id || it.gearId == null) && it.date >= since
    }.size * 25
    val hours = (trainMin + matchMin) / 60.0
    val days = runCatching {
        ChronoUnit.DAYS.between(LocalDate.parse(since), LocalDate.now()).coerceAtLeast(0L)
    }.getOrDefault(0L)
    val usedRatio = (hours / life.toDouble()).toFloat().coerceIn(0f, 1f)
    val remainingPct = ((1.0 - hours / life.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    val needsAttention = hours >= life * 0.85 || days >= 90L
    return RubberServiceStat(
        sinceDate = since,
        hours = hours,
        days = days,
        lifeHours = life,
        usedRatio = usedRatio,
        remainingPct = remainingPct,
        needsAttention = needsAttention,
    )
}

/** 统一拍照 + 相册选图辅助：自动处理运行时相机权限与私有目录落盘 */
@Composable
private fun rememberRubberPhotoPicker(
    onPhotoAdded: (String) -> Unit,
): Pair<() -> Unit, () -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingFile by remember { mutableStateOf<File?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingFile
        pendingFile = null
        if (success && file != null && file.exists() && file.length() > 0L) {
            onPhotoAdded(file.absolutePath)
        } else {
            runCatching { file?.delete() }
        }
    }

    fun launchCameraInternal() {
        runCatching {
            val dir = File(context.filesDir, "photos").apply { mkdirs() }
            val out = File(dir, "gear_${System.currentTimeMillis()}.jpg")
            pendingFile = out
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
            takePictureLauncher.launch(uri)
        }.onFailure {
            runCatching { pendingFile?.delete() }
            pendingFile = null
            Toast.makeText(context, "无法打开相机，可改用相册选图", Toast.LENGTH_SHORT).show()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCameraInternal()
        else Toast.makeText(context, "未授予相机权限，可使用相册选图留档", Toast.LENGTH_SHORT).show()
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = MediaHelper.copyToInternal(context, uri, "photos")
                if (copied != null) onPhotoAdded(copied)
                else Toast.makeText(context, "读取图片失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val triggerCamera: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) launchCameraInternal() else permLauncher.launch(Manifest.permission.CAMERA)
    }
    val triggerGallery: () -> Unit = { galleryLauncher.launch("image/*") }

    return triggerCamera to triggerGallery
}

/**
 * 主力球拍与正反手胶皮独立寿命管理卡片：
 * - 底板独立展示与修改
 * - 正手 / 反手上下分区，各自计算服役小时数、天数与剩余寿命进度条
 * - 每面均支持一键拍照留档 / 相册选图 / 大图对比 / 单独换胶编辑
 */
@Composable
fun MainGearCard(
    gear: Gear,
    totalGearCount: Int,
    sessions: List<TrainingSession>,
    matches: List<MatchRecord>,
    onUpdateGear: (Gear) -> Unit,
    onEditSide: (RubberSide) -> Unit,
    onPreviewPhoto: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var showEditBlade by remember { mutableStateOf(false) }
    var quickPhotoSide by remember { mutableStateOf<RubberSide?>(null) }

    val fhStat = remember(gear, sessions, matches) {
        calcRubberService(gear, gear.fhInstalledAt, gear.fhLifeHours, sessions, matches)
    }
    val bhStat = remember(gear, sessions, matches) {
        calcRubberService(gear, gear.bhInstalledAt, gear.bhLifeHours, sessions, matches)
    }
    val fhPhotos = remember(gear.fhPhotosJson) { JsonUtils.stringToList(gear.fhPhotosJson) }
    val bhPhotos = remember(gear.bhPhotosJson) { JsonUtils.stringToList(gear.bhPhotosJson) }

    val (launchCamera, launchGallery) = rememberRubberPhotoPicker { path ->
        val side = quickPhotoSide ?: return@rememberRubberPhotoPicker
        quickPhotoSide = null
        val updated = if (side == RubberSide.FOREHAND) {
            val next = (fhPhotos + path).takeLast(6)
            gear.copy(fhPhotosJson = JsonUtils.listToString(next))
        } else {
            val next = (bhPhotos + path).takeLast(6)
            gear.copy(bhPhotosJson = JsonUtils.listToString(next))
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onUpdateGear(updated)
    }

    AppCard(contentPadding = PaddingValues(0.dp)) {
        // 顶部：底板行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TagBadge(
                text = "底板",
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    gear.blade.ifBlank { gear.name },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (totalGearCount > 1) {
                    Text(
                        "历史已登记 $totalGearCount 套球拍",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TextButton(
                onClick = { showEditBlade = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) { Text("改底板", style = MaterialTheme.typography.labelMedium) }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

        // 正手胶皮独立区
        RubberSideBlock(
            sideLabel = "正手",
            sideBadgeBg = MaterialTheme.colorScheme.tertiaryContainer,
            sideBadgeFg = MaterialTheme.colorScheme.onTertiaryContainer,
            rubberName = gear.fhRubber.ifBlank { "未填写正手胶皮" },
            stat = fhStat,
            photos = fhPhotos,
            onEdit = { onEditSide(RubberSide.FOREHAND) },
            onTakePhoto = {
                quickPhotoSide = RubberSide.FOREHAND
                launchCamera()
            },
            onPickGallery = {
                quickPhotoSide = RubberSide.FOREHAND
                launchGallery()
            },
            onPreviewPhoto = onPreviewPhoto,
            onRemovePhoto = { path ->
                runCatching { File(path).delete() }
                onUpdateGear(gear.copy(fhPhotosJson = JsonUtils.listToString(fhPhotos.filterNot { it == path })))
            },
        )

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

        // 反手胶皮独立区
        RubberSideBlock(
            sideLabel = "反手",
            sideBadgeBg = MaterialTheme.colorScheme.primaryContainer,
            sideBadgeFg = MaterialTheme.colorScheme.onPrimaryContainer,
            rubberName = gear.bhRubber.ifBlank { "未填写反手胶皮" },
            stat = bhStat,
            photos = bhPhotos,
            onEdit = { onEditSide(RubberSide.BACKHAND) },
            onTakePhoto = {
                quickPhotoSide = RubberSide.BACKHAND
                launchCamera()
            },
            onPickGallery = {
                quickPhotoSide = RubberSide.BACKHAND
                launchGallery()
            },
            onPreviewPhoto = onPreviewPhoto,
            onRemovePhoto = { path ->
                runCatching { File(path).delete() }
                onUpdateGear(gear.copy(bhPhotosJson = JsonUtils.listToString(bhPhotos.filterNot { it == path })))
            },
        )
    }

    if (showEditBlade) {
        var blade by remember(gear.id) { mutableStateOf(gear.blade) }
        AlertDialog(
            onDismissRequest = { showEditBlade = false },
            title = { Text("修改底板名称") },
            text = {
                OutlinedTextField(
                    value = blade,
                    onValueChange = { blade = it },
                    label = { Text("底板型号（不动正反手胶皮）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = blade.trim()
                    if (trimmed.isNotEmpty()) {
                        onUpdateGear(gear.copy(blade = trimmed, name = trimmed))
                    }
                    showEditBlade = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showEditBlade = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun RubberSideBlock(
    sideLabel: String,
    sideBadgeBg: Color,
    sideBadgeFg: Color,
    rubberName: String,
    stat: RubberServiceStat,
    photos: List<String>,
    onEdit: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onPreviewPhoto: (String) -> Unit,
    onRemovePhoto: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 标题行：正/反手徽章 + 胶皮名 + 单独编辑/换胶
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TagBadge(text = sideLabel, containerColor = sideBadgeBg, contentColor = sideBadgeFg)
            Text(
                rubberName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onEdit,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("编辑 / 换胶", style = MaterialTheme.typography.labelMedium) }
        }

        // 寿命数值行
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "上胶 ${stat.sinceDate} · 已用 ${stat.days} 天",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TnumText(
                text = String.format(Locale.US, "%.1f / %dh · 剩 %d%%", stat.hours, stat.lifeHours, stat.remainingPct),
                style = MaterialTheme.typography.labelMedium,
                color = if (stat.needsAttention) PingPangColors.BallOrange else MaterialTheme.colorScheme.primary,
            )
        }

        // 寿命进度条（与「剩 X%」语义保持一致：满条=新胶，越用越短）
        LinearProgressIndicator(
            progress = { (1f - stat.usedRatio).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (stat.needsAttention) PingPangColors.BallOrange else PingPangColors.JadeGreen,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
        )

        if (stat.needsAttention) {
            CuePill("${sideLabel}胶皮已服役较久，建议检查胶面粘性与海绵弹性")
        }

        // 拍照留档与缩略图条
        RubberPhotoStrip(
            photos = photos,
            onTakePhoto = onTakePhoto,
            onPickGallery = onPickGallery,
            onPreview = onPreviewPhoto,
            onRemove = onRemovePhoto,
        )
    }
}

@Composable
private fun RubberPhotoStrip(
    photos: List<String>,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onPreview: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            Surface(
                onClick = onTakePhoto,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Filled.CameraAlt,
                        contentDescription = "拍照留档",
                        tint = PingPangColors.BallOrange,
                        modifier = Modifier.size(16.dp),
                    )
                    Text("拍照留档", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item {
            Surface(
                onClick = onPickGallery,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Filled.PhotoLibrary,
                        contentDescription = "相册选图",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Text("相册", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(photos, key = { it }) { path ->
            Box(modifier = Modifier.size(54.dp)) {
                LocalImage(
                    path = path,
                    contentScale = ContentScale.Crop,
                    targetMaxSize = 360,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onPreview(path) },
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable { onRemove(path) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "删除照片", tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }
    }
}

/** 单面胶皮（正手或反手）独立编辑与换胶抽屉 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditRubberSheet(
    gear: Gear,
    side: RubberSide,
    onSave: (Gear) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isFh = side == RubberSide.FOREHAND
    val sideLabel = if (isFh) "正手" else "反手"
    val today = remember { LocalDate.now() }

    var rubber by remember(gear.id, side) { mutableStateOf(if (isFh) gear.fhRubber else gear.bhRubber) }
    var installedAt by remember(gear.id, side) {
        mutableStateOf((if (isFh) gear.fhInstalledAt else gear.bhInstalledAt).ifBlank { gear.installedAt }.ifBlank { today.toString() })
    }
    var lifeHours by remember(gear.id, side) {
        mutableIntStateOf((if (isFh) gear.fhLifeHours else gear.bhLifeHours).coerceIn(10, 500))
    }
    var photos by remember(gear.id, side) {
        mutableStateOf(JsonUtils.stringToList(if (isFh) gear.fhPhotosJson else gear.bhPhotosJson))
    }
    var previewPhoto by remember { mutableStateOf<String?>(null) }

    val (launchCamera, launchGallery) = rememberRubberPhotoPicker { path ->
        photos = (photos + path).takeLast(6)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("${sideLabel}胶皮 · 编辑与换胶", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = rubber,
                onValueChange = { rubber = it },
                label = { Text("${sideLabel}胶皮型号") },
                placeholder = { Text(if (isFh) "如：狂飙3 39度 蓝海绵" else "如：蝴蝶 D05 / 岸度锐煞") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = installedAt,
                onValueChange = { installedAt = it },
                label = { Text("上胶日期（yyyy-MM-dd，影响${sideLabel}寿命起算）") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val quickDates = listOf(
                    "今天（换新胶）" to today.toString(),
                    "30天前" to today.minusDays(30).toString(),
                    "60天前" to today.minusDays(60).toString(),
                )
                items(quickDates) { (label, d) ->
                    FilterChip(
                        selected = installedAt == d,
                        onClick = { installedAt = d },
                        label = { Text(label) },
                    )
                }
            }

            Text("${sideLabel}预期寿命（小时）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LifeHourSelectorRow(selected = lifeHours, onSelect = { lifeHours = it })

            Text("${sideLabel}胶面拍照留档（最多 6 张，对比新旧磨损）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            RubberPhotoStrip(
                photos = photos,
                onTakePhoto = launchCamera,
                onPickGallery = launchGallery,
                onPreview = { previewPhoto = it },
                onRemove = { p ->
                    runCatching { File(p).delete() }
                    photos = photos.filterNot { it == p }
                },
            )

            Button(
                onClick = {
                    val trimmedDate = installedAt.trim()
                    val validDate = runCatching { LocalDate.parse(trimmedDate).toString() }.getOrNull()
                    if (validDate == null) {
                        Toast.makeText(context, "日期格式请填 yyyy-MM-dd（如 ${today}）", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val updated = if (isFh) {
                        gear.copy(
                            fhRubber = rubber.trim().ifBlank { "未填" },
                            fhInstalledAt = validDate,
                            fhLifeHours = lifeHours,
                            fhPhotosJson = JsonUtils.listToString(photos),
                        )
                    } else {
                        gear.copy(
                            bhRubber = rubber.trim().ifBlank { "未填" },
                            bhInstalledAt = validDate,
                            bhLifeHours = lifeHours,
                            bhPhotosJson = JsonUtils.listToString(photos),
                        )
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSave(updated)
                    Toast.makeText(context, "已更新${sideLabel}胶皮", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("保存${sideLabel}胶皮", style = MaterialTheme.typography.titleMedium) }
        }
    }

    previewPhoto?.let { path ->
        FullscreenPhotoPreview(path = path, onDismiss = { previewPhoto = null })
    }
}

/** 登记新球拍 / 换整拍抽屉（底板 + 正手胶皮 + 反手胶皮清晰分开填写） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewFullGearSheet(
    onSave: (Gear) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val today = remember { LocalDate.now().toString() }

    var blade by remember { mutableStateOf("") }
    var fhRubber by remember { mutableStateOf("") }
    var fhDate by remember { mutableStateOf(today) }
    var fhLife by remember { mutableIntStateOf(60) }
    var fhPhotos by remember { mutableStateOf<List<String>>(emptyList()) }

    var bhRubber by remember { mutableStateOf("") }
    var bhDate by remember { mutableStateOf(today) }
    var bhLife by remember { mutableIntStateOf(80) }
    var bhPhotos by remember { mutableStateOf<List<String>>(emptyList()) }

    var activePhotoSide by remember { mutableStateOf(RubberSide.FOREHAND) }
    var previewPhoto by remember { mutableStateOf<String?>(null) }

    val (launchCamera, launchGallery) = rememberRubberPhotoPicker { path ->
        if (activePhotoSide == RubberSide.FOREHAND) fhPhotos = (fhPhotos + path).takeLast(6)
        else bhPhotos = (bhPhotos + path).takeLast(6)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("登记 / 更换主力球拍", style = MaterialTheme.typography.titleLarge)

            // 1. 底板
            OutlinedTextField(
                value = blade,
                onValueChange = { blade = it },
                label = { Text("底板（如：蝴蝶 Viscaria / 超级张继科）") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // 2. 正手胶皮独立块
            AppCard(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TagBadge("正手胶皮", containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("独立计算正手寿命", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = fhRubber,
                    onValueChange = { fhRubber = it },
                    label = { Text("正手型号（如：狂飙3 39度）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fhDate,
                    onValueChange = { fhDate = it },
                    label = { Text("正手上胶日期（yyyy-MM-dd）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("正手预期寿命（小时）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LifeHourSelectorRow(selected = fhLife, onSelect = { fhLife = it })
                RubberPhotoStrip(
                    photos = fhPhotos,
                    onTakePhoto = { activePhotoSide = RubberSide.FOREHAND; launchCamera() },
                    onPickGallery = { activePhotoSide = RubberSide.FOREHAND; launchGallery() },
                    onPreview = { previewPhoto = it },
                    onRemove = { p -> runCatching { File(p).delete() }; fhPhotos = fhPhotos.filterNot { it == p } },
                )
            }

            // 3. 反手胶皮独立块
            AppCard(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TagBadge("反手胶皮", containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("独立计算反手寿命", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = bhRubber,
                    onValueChange = { bhRubber = it },
                    label = { Text("反手型号（如：蝴蝶 D05 / 岸度锐煞）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = bhDate,
                    onValueChange = { bhDate = it },
                    label = { Text("反手上胶日期（yyyy-MM-dd）") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("反手预期寿命（小时）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LifeHourSelectorRow(selected = bhLife, onSelect = { bhLife = it })
                RubberPhotoStrip(
                    photos = bhPhotos,
                    onTakePhoto = { activePhotoSide = RubberSide.BACKHAND; launchCamera() },
                    onPickGallery = { activePhotoSide = RubberSide.BACKHAND; launchGallery() },
                    onPreview = { previewPhoto = it },
                    onRemove = { p -> runCatching { File(p).delete() }; bhPhotos = bhPhotos.filterNot { it == p } },
                )
            }

            Button(
                onClick = {
                    if (blade.isBlank()) {
                        Toast.makeText(context, "请填写底板名称", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val validFh = runCatching { LocalDate.parse(fhDate.trim()).toString() }.getOrNull() ?: today
                    val validBh = runCatching { LocalDate.parse(bhDate.trim()).toString() }.getOrNull() ?: today
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSave(
                        Gear(
                            name = blade.trim(),
                            blade = blade.trim(),
                            fhRubber = fhRubber.trim().ifBlank { "未填" },
                            bhRubber = bhRubber.trim().ifBlank { "未填" },
                            installedAt = today,
                            fhInstalledAt = validFh,
                            bhInstalledAt = validBh,
                            isCurrent = true,
                            fhLifeHours = fhLife,
                            bhLifeHours = bhLife,
                            fhPhotosJson = JsonUtils.listToString(fhPhotos),
                            bhPhotosJson = JsonUtils.listToString(bhPhotos),
                        )
                    )
                    Toast.makeText(context, "已设为主力配置，正反手胶皮分别开始计时", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("保存为主力球拍", style = MaterialTheme.typography.titleMedium) }
        }
    }

    previewPhoto?.let { path ->
        FullscreenPhotoPreview(path = path, onDismiss = { previewPhoto = null })
    }
}

/** 5 档胶皮寿命等宽单排选择条（40h~120h 完整显示零裁切） */
@Composable
private fun LifeHourSelectorRow(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        lifeHourOptions.forEach { h ->
            val active = selected == h
            Surface(
                onClick = { onSelect(h) },
                shape = RoundedCornerShape(10.dp),
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(
                    0.5.dp,
                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    TnumText(
                        text = "${h}h",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
