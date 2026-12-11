package com.imgzip.compressor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PublishedWithChanges
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.imgzip.compressor.AppViewModel
import com.imgzip.compressor.data.CompressAlgo
import com.imgzip.compressor.data.CompressSettings
import com.imgzip.compressor.data.CompressUiState
import com.imgzip.compressor.data.CompressionEngine
import com.imgzip.compressor.data.DimAxis
import com.imgzip.compressor.data.HdrMode
import com.imgzip.compressor.data.SaveMode
import com.imgzip.compressor.data.hdr.UltraHdrWriter
import com.imgzip.compressor.ui.components.KeepsakeCapsuleToggle
import com.imgzip.compressor.ui.components.KeepsakeCard
import com.imgzip.compressor.ui.components.KeepsakeControlCircle
import com.imgzip.compressor.ui.components.KeepsakeDoneDisc
import com.imgzip.compressor.ui.components.KeepsakeGround
import com.imgzip.compressor.ui.components.KeepsakeHairline
import com.imgzip.compressor.ui.components.KeepsakeHaloSuggestionCard
import com.imgzip.compressor.ui.components.KeepsakeIrisCircle
import com.imgzip.compressor.ui.components.KeepsakeSecondaryCapsule
import com.imgzip.compressor.ui.components.KeepsakeSectionLabel
import com.imgzip.compressor.ui.components.KeepsakeSegmentedPills
import com.imgzip.compressor.ui.components.KeepsakeSummaryWashCard
import com.imgzip.compressor.ui.components.KeepsakeTickSlider
import com.imgzip.compressor.ui.components.RollingNumberText
import com.imgzip.compressor.ui.components.WashSideStat
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeSpacing
import com.imgzip.compressor.ui.theme.KeepsakeTheme
import com.imgzip.compressor.util.formatBytes
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 压缩设置页（Iris Keepsake Editing / Insights 原型）：
 * - 顶栏：左侧 38dp 白色返回圆钮 + 右侧本屏唯一 38dp 鸢尾紫确认圆钮
 * - 顶部：一张长春花紫→柔藕粉摘要渐变卡（实时滚筒显示节省比例、原体积与预估合计）
 * - 主体：纯白 20dp 无边框参数卡片（质量柔感滑轨 / 尺寸档位与不放大开关 / 多彩单色列表行）
 * - 底部：全屏唯一 Pastel Halo 柔光采样说明卡 + 纯白微影操作胶囊
 */
@Composable
fun CompressScreen(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    val selection by vm.selection.collectAsState()
    val estimate by vm.estimate.collectAsState()
    val estLoading by vm.estimateLoading.collectAsState()
    val uiState by vm.compressUi.collectAsState()
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current

    val estTotal = estimate?.let { it * selection.count }
    val savedPct = if (estTotal != null && selection.bytes > 0) {
        ((selection.bytes - estTotal).toDouble() / selection.bytes * 100.0).roundToInt()
    } else null
    val ratio = if (estTotal != null && selection.bytes > 0) {
        (estTotal.toFloat() / selection.bytes.toFloat()).coerceIn(0.06f, 1f)
    } else null

    KeepsakeGround {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            /* —— 顶栏：38dp 白色返回圆钮 + 右侧本屏唯一 38dp 鸢尾紫确认圆钮 —— */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KeepsakeControlCircle(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "返回相册",
                    onClick = { vm.closeCompress() },
                )
                Spacer(Modifier.weight(1f))
                KeepsakeIrisCircle(
                    icon = Icons.Rounded.Check,
                    contentDescription = "确认压缩",
                    size = KeepsakeSpacing.Control,
                    enabled = selection.count > 0,
                    onClick = { vm.requestConfirm() },
                )
            }

            /* —— 可滚动 Iris Keepsake 白卡流 —— */
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = KeepsakeSpacing.Side)
                    .padding(top = 6.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(KeepsakeSpacing.CardGap),
            ) {
                /* —— 左对齐 31sp 粗体标题 —— */
                Column(Modifier.padding(bottom = 2.dp)) {
                    Text(
                        text = "图片压缩",
                        style = KeepsakeTheme.type.screenTitle,
                        color = c.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (settings.effectiveUltraHdr) {
                            "已选 ${selection.count} 张 · ${settings.hdrMode.badge} · 保留 EXIF"
                        } else {
                            "已选 ${selection.count} 张照片 · 完整保留原始 EXIF"
                        },
                        style = KeepsakeTheme.type.subtitle,
                        color = c.grey,
                    )
                }

                /* —— Tier 2 长春花紫→柔藕粉摘要渐变卡（每屏唯一一张彩色卡） —— */
                val heroText = when {
                    savedPct != null -> "${max(0, savedPct)}%"
                    estLoading -> "…"
                    else -> "—"
                }
                val unitTop = when {
                    savedPct != null && savedPct > 0 -> "预计节省"
                    savedPct != null -> "接近最优"
                    estLoading -> "采样预估中"
                    else -> "等待采样"
                }
                val unitBottom = if (estimate != null) {
                    "单张约 ${formatBytes(estimate!!)}"
                } else {
                    "首张实测编码"
                }
                KeepsakeSummaryWashCard(
                    label = "预估压缩体积",
                    heroFigure = heroText,
                    unitPrimary = unitTop,
                    unitSecondary = unitBottom,
                    sideStats = listOf(
                        WashSideStat(
                            icon = null,
                            figure = formatBytes(selection.bytes),
                            label = "原总体积",
                        ),
                        WashSideStat(
                            icon = null,
                            figure = if (estTotal != null) "≈ ${formatBytes(estTotal)}" else "—",
                            label = "压缩后合计",
                        ),
                    ),
                    progressRatio = ratio ?: 0.55f,
                    isLoading = estLoading,
                )

                /* —— 图片质量白卡 —— */
                val effectiveQ = CompressionEngine.effectiveQuality(settings)
                val qualityNote = if (settings.algo == CompressAlgo.EFFICIENT) {
                    "高效模式实效 $effectiveQ"
                } else {
                    qualityBandNote(settings.quality)
                }
                KeepsakeCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "图片质量",
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = qualityNote,
                            style = KeepsakeTheme.type.note,
                            color = c.grey,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingNumberText(
                            text = settings.quality.toString(),
                            style = KeepsakeTheme.type.screenTitle,
                            color = c.ink,
                        )
                        Text(
                            text = " / 95",
                            style = KeepsakeTheme.type.subtitle,
                            color = c.grey,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val qualityAxis = remember {
                        mapOf(0 to "60", 10 to "70", 20 to "80", 30 to "90", 35 to "95")
                    }
                    KeepsakeTickSlider(
                        stepCount = 36,
                        selectedIndex = settings.quality - 60,
                        onSelectIndex = { idx ->
                            val q = (60 + idx).coerceIn(60, 95)
                            if (q != settings.quality) vm.updateSettings(settings.copy(quality = q))
                        },
                        axisLabels = qualityAxis,
                        subTicksPerStep = 1,
                        referenceIndex = 20,
                        referenceLabel = "平衡点 80",
                    )
                }

                /* —— 输出尺寸白卡 —— */
                val isLongAxis = settings.dimAxis == DimAxis.LONG
                val tierList = if (isLongAxis) CompressSettings.LONG_TIERS else CompressSettings.SHORT_TIERS
                val tierLabels = if (isLongAxis) CompressSettings.LONG_TIER_LABELS else CompressSettings.SHORT_TIER_LABELS
                val tierIndex = if (isLongAxis) settings.dimTier else settings.dimTierShort
                val tierValue = tierList[tierIndex]
                val dimNote = if (tierValue > 0) "${settings.dimAxis.label} ≤ $tierValue px" else "保持原尺寸"

                KeepsakeCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "输出尺寸",
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = dimNote,
                            style = KeepsakeTheme.type.note,
                            color = c.grey,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    KeepsakeSegmentedPills(
                        labels = DimAxis.entries.map { "以${it.label}为准" },
                        selectedIndex = DimAxis.entries.indexOf(settings.dimAxis),
                        onSelect = { idx -> vm.updateSettings(settings.copy(dimAxis = DimAxis.entries[idx])) },
                    )
                    Spacer(Modifier.height(12.dp))
                    val dimAxisLabels = remember(tierLabels) {
                        val picks = if (tierLabels.size <= 8) {
                            listOf(0, 2, 4, 5, tierLabels.lastIndex)
                        } else {
                            listOf(0, 3, 8, 10, tierLabels.lastIndex)
                        }
                        picks.filter { it in tierLabels.indices }.associateWith { tierLabels[it] }
                    }
                    KeepsakeTickSlider(
                        stepCount = tierList.size,
                        selectedIndex = tierIndex,
                        onSelectIndex = { idx ->
                            vm.updateSettings(
                                if (isLongAxis) settings.copy(dimTier = idx)
                                else settings.copy(dimTierShort = idx)
                            )
                        },
                        axisLabels = dimAxisLabels,
                        subTicksPerStep = 3,
                    )
                    Spacer(Modifier.height(8.dp))
                    KeepsakeHairline()
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("不放大压缩", style = KeepsakeTheme.type.rowLabel, color = c.ink)
                            Text(
                                text = "原图小于设定档位时保持原始像素",
                                style = KeepsakeTheme.type.note,
                                color = c.grey,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        KeepsakeCapsuleToggle(
                            checked = settings.noUpscale,
                            onCheckedChange = { vm.updateSettings(settings.copy(noUpscale = it)) },
                        )
                    }
                }

                /* —— Ultra HDR 增强（仅 Android 14+ 显示，支持本地 GMNet AI 模型与纯摄影算法） —— */
                if (UltraHdrWriter.isUltraHdrSupported()) {
                    KeepsakeSectionLabel(
                        title = "Ultra HDR 增强",
                        modifier = Modifier.padding(top = 4.dp),
                        trailing = {
                            Text(
                                text = "Android 14+ Gainmap",
                                style = KeepsakeTheme.type.note,
                                color = c.grey,
                            )
                        },
                    )
                    KeepsakeCard(contentPadding = PaddingValues(0.dp)) {
                        HdrMode.entries.forEachIndexed { idx, mode ->
                            val (glyph, hue) = when (mode) {
                                HdrMode.OFF -> Icons.Rounded.Image to c.hueNeutral
                                HdrMode.AI_GMNET -> Icons.Rounded.Flare to c.hueIris
                                HdrMode.ALGO_FAST -> Icons.Rounded.BrightnessHigh to c.hueApricot
                            }
                            KeepsakeChoiceListRow(
                                icon = glyph,
                                iconTint = hue,
                                title = mode.label,
                                subtitle = mode.desc,
                                tag = if (mode == HdrMode.OFF) null else mode.badge,
                                selected = settings.hdrMode == mode,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    vm.updateSettings(settings.copy(hdrMode = mode))
                                },
                            )
                            if (idx < HdrMode.entries.lastIndex) {
                                KeepsakeHairline(Modifier.padding(start = 56.dp))
                            }
                        }
                    }
                }

                /* —— 压缩算法 List Card（Tier 3 多彩柔和单色图标 + 56dp 缩进细分隔线） —— */
                KeepsakeSectionLabel(
                    title = "压缩算法",
                    modifier = Modifier.padding(top = 4.dp),
                    trailing = if (settings.effectiveUltraHdr) {
                        {
                            Text(
                                text = "HDR 导出自动封装为 JPEG",
                                style = KeepsakeTheme.type.note,
                                color = c.grey,
                            )
                        }
                    } else null,
                )
                KeepsakeCard(contentPadding = PaddingValues(0.dp)) {
                    CompressAlgo.entries.forEachIndexed { idx, algo ->
                        val (glyph, hue) = when (algo) {
                            CompressAlgo.QUALITY -> Icons.Rounded.HighQuality to c.hueIris
                            CompressAlgo.BALANCED -> Icons.Rounded.Tune to c.hueDustyBlue
                            CompressAlgo.EFFICIENT -> Icons.Rounded.Bolt to c.hueApricot
                        }
                        KeepsakeChoiceListRow(
                            icon = glyph,
                            iconTint = hue,
                            title = algo.label,
                            subtitle = algo.desc,
                            tag = algo.badge,
                            selected = settings.algo == algo,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.updateSettings(settings.copy(algo = algo))
                            },
                        )
                        if (idx < CompressAlgo.entries.lastIndex) {
                            KeepsakeHairline(Modifier.padding(start = 56.dp))
                        }
                    }
                }

                /* —— 保存方式 List Card —— */
                KeepsakeSectionLabel(
                    title = "保存方式",
                    modifier = Modifier.padding(top = 4.dp),
                )
                KeepsakeCard(contentPadding = PaddingValues(0.dp)) {
                    SaveMode.entries.forEachIndexed { idx, mode ->
                        val (glyph, hue) = when (mode) {
                            SaveMode.COPY -> Icons.Rounded.FileCopy to c.hueTeal
                            SaveMode.OVERWRITE -> Icons.Rounded.PublishedWithChanges to c.hueRose
                        }
                        KeepsakeChoiceListRow(
                            icon = glyph,
                            iconTint = hue,
                            title = mode.label,
                            subtitle = mode.desc.removeSuffix("（需系统授权）"),
                            tag = if (mode == SaveMode.OVERWRITE) "需授权" else null,
                            selected = settings.saveMode == mode,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.updateSettings(settings.copy(saveMode = mode))
                            },
                        )
                        if (idx < SaveMode.entries.lastIndex) {
                            KeepsakeHairline(Modifier.padding(start = 56.dp))
                        }
                    }
                }

                /* —— 本屏唯一 Pastel Halo 柔光说明卡（DESIGN.md §4） —— */
                Spacer(Modifier.height(2.dp))
                KeepsakeHaloSuggestionCard(
                    text = if (settings.effectiveUltraHdr) {
                        "已启用端侧 ${settings.hdrMode.label} Ultra HDR，将在缩图导出时写入 ISO 21496-1 Gainmap，并经 MPF 补丁完整保留 EXIF。"
                    } else {
                        "基于首张照片真实编码采样估算体积（误差 ±20%），自动回写拍摄时间与 GPS 等完整 EXIF。"
                    },
                    caption = if (settings.effectiveUltraHdr) {
                        "系统相册打开即可激发高光，暗部零泛灰"
                    } else {
                        "质量 80–85 兼顾清晰度与压缩率"
                    },
                )

                /* —— 底部静默白色微影操作胶囊（不重复摆放第二颗鸢尾紫钮） —— */
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KeepsakeSecondaryCapsule(
                        label = "返回",
                        onClick = { vm.closeCompress() },
                        onCard = false,
                        modifier = Modifier.weight(1f),
                    )
                    KeepsakeSecondaryCapsule(
                        label = "预览并确认",
                        onClick = { vm.requestConfirm() },
                        onCard = false,
                        modifier = Modifier.weight(1.3f),
                    )
                }
            }
        }
    }

    /* —— 确认与进度弹窗 —— */
    val state = uiState
    if (state is CompressUiState.Confirm) {
        ConfirmDialog(
            state = state,
            settings = settings,
            onConfirm = { vm.runCompression() },
            onCancel = { vm.dismissConfirm() },
        )
    }
    if (state is CompressUiState.Running || state is CompressUiState.Done) {
        CompressionProgressDialog(
            state = state,
            onConfirm = { vm.finishCompression() },
        )
    }
}

private fun qualityBandNote(q: Int): String = when {
    q >= 88 -> "高画质保留"
    q in 78..87 -> "画质甜点区"
    else -> "高压缩率"
}

/** DESIGN.md §4 List Card 规范行：30dp 柔和彩色单色图标槽 + 标题/说明 + 右侧选择圆盘 */
@Composable
private fun KeepsakeChoiceListRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    tag: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.width(30.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = KeepsakeTheme.type.cardTitle,
                    color = c.ink,
                    maxLines = 1,
                )
                if (!tag.isNullOrEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(KeepsakeRadii.Full)
                            .background(c.chip)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tag,
                            style = KeepsakeTheme.type.micro,
                            color = c.grey,
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = KeepsakeTheme.type.note,
                color = c.grey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        KeepsakeDoneDisc(selected = selected)
    }
}
