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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.imgzip.compressor.AppViewModel
import com.imgzip.compressor.data.TimeAuditItem
import com.imgzip.compressor.data.TimeRestoreScope
import com.imgzip.compressor.data.TimeRestoreUiState
import com.imgzip.compressor.data.TimeScanUiState
import com.imgzip.compressor.ui.components.KeepsakeCard
import com.imgzip.compressor.ui.components.KeepsakeControlCircle
import com.imgzip.compressor.ui.components.KeepsakeDoneDisc
import com.imgzip.compressor.ui.components.KeepsakeGround
import com.imgzip.compressor.ui.components.KeepsakeHairline
import com.imgzip.compressor.ui.components.KeepsakeHaloSuggestionCard
import com.imgzip.compressor.ui.components.KeepsakeIrisButton
import com.imgzip.compressor.ui.components.KeepsakeSecondaryCapsule
import com.imgzip.compressor.ui.components.KeepsakeSectionLabel
import com.imgzip.compressor.ui.components.KeepsakeSegmentedPills
import com.imgzip.compressor.ui.components.KeepsakeSummaryWashCard
import com.imgzip.compressor.ui.components.WashSideStat
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeSpacing
import com.imgzip.compressor.ui.theme.KeepsakeTheme
import com.imgzip.compressor.util.formatDate

/**
 * 独立页：批量时间检测与无痕还原（Iris Keepsake 视觉规范）
 * 检测已处理图片（或全库照片）三层时间一致性：EXIF 最原始时间 / 物理 mtime / MediaStore 索引，
 * 一键抹除其余修改时间干扰，并借助 ForegroundService + WakeLock 后台保活执行。
 */
@Composable
fun TimeRestoreScreen(vm: AppViewModel) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val album by vm.timeRestoreAlbum.collectAsState()
    val onlyCurrent by vm.timeOnlyCurrentAlbum.collectAsState()
    val scope by vm.timeRestoreScope.collectAsState()
    val scanUi by vm.timeScanUi.collectAsState()
    val restoreUi by vm.timeRestoreUi.collectAsState()

    val scanning = scanUi as? TimeScanUiState.Scanning
    val ready = scanUi as? TimeScanUiState.Ready
    val summary = ready?.summary

    KeepsakeGround {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(
                start = KeepsakeSpacing.Side,
                end = KeepsakeSpacing.Side,
                top = 8.dp,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(KeepsakeSpacing.CardGap),
        ) {
            /* —— 顶栏：返回圆钮 + 右上角重扫圆钮 —— */
            item(key = "header") {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KeepsakeControlCircle(
                            icon = Icons.Rounded.ChevronLeft,
                            contentDescription = "返回",
                            onClick = { vm.closeTimeRestore() },
                        )
                        Spacer(Modifier.weight(1f))
                        KeepsakeControlCircle(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "重新检测",
                            enabled = scanning == null,
                            onClick = { vm.scanTimeIssues() },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "时间检测与还原",
                        style = KeepsakeTheme.type.screenTitle,
                        color = c.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (onlyCurrent && album != null) {
                            "相册 · ${album!!.name} · 仅保留 EXIF 最原始时间"
                        } else {
                            "全局相册 · 抹除多余修改时间，还原系统排序"
                        },
                        style = KeepsakeTheme.type.subtitle,
                        color = c.grey,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            /* —— 若从单个相册进入，支持在当前相册与全设备之间切换 —— */
            if (album != null) {
                item(key = "albumSwitch") {
                    KeepsakeSegmentedPills(
                        labels = listOf("仅当前相册", "全设备相册"),
                        selectedIndex = if (onlyCurrent) 0 else 1,
                        onSelect = { idx -> vm.setTimeOnlyCurrentAlbum(idx == 0) },
                    )
                }
            }

            /* —— Tier 2 摘要渐变卡 —— */
            item(key = "wash") {
                val hero = when {
                    scanning != null -> scanning.issuesFound.toString()
                    summary != null -> summary.issueItems.size.toString()
                    else -> "0"
                }
                val unitPrimary = if (scanning != null) "张异常（扫描中）" else "张待还原"
                val unitSecondary = when {
                    scanning != null && scanning.total > 0 -> "已检测 ${scanning.done}/${scanning.total} 张"
                    scanning != null -> "正在读取照片列表…"
                    summary != null -> "共检测 ${summary.totalCandidates} 张 · 跳过无原始时间 ${summary.noOriginalExifCount} 张"
                    else -> "点击下方按钮开始扫描"
                }
                val progressRatio = scanning?.let {
                    if (it.total > 0) it.done.toFloat() / it.total else 0.1f
                }
                KeepsakeSummaryWashCard(
                    label = scope.label,
                    heroFigure = hero,
                    unitPrimary = unitPrimary,
                    unitSecondary = unitSecondary,
                    sideStats = listOf(
                        WashSideStat(
                            icon = Icons.Rounded.CheckCircle,
                            figure = (summary?.cleanCount ?: 0).toString(),
                            label = "时间完全一致",
                        ),
                        WashSideStat(
                            icon = Icons.Rounded.History,
                            figure = (summary?.exifMismatchCount ?: 0).toString(),
                            label = "EXIF 修改时间偏差",
                        ),
                    ),
                    progressRatio = progressRatio,
                    isLoading = scanning != null,
                )
            }

            /* —— 检测范围选择卡片 —— */
            item(key = "scopeCard") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KeepsakeSectionLabel(title = "检测范围")
                    KeepsakeCard(contentPadding = PaddingValues(0.dp)) {
                        TimeRestoreScope.entries.forEachIndexed { idx, s ->
                            val iconTint = if (s == TimeRestoreScope.PROCESSED_ONLY) c.hueIris else c.hueDustyBlue
                            val glyph = if (s == TimeRestoreScope.PROCESSED_ONLY) Icons.Rounded.AutoAwesome else Icons.Rounded.PhotoLibrary
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = scanning == null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        vm.setTimeRestoreScope(s)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = glyph,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.label, style = KeepsakeTheme.type.cardTitle, color = c.ink)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        s.desc,
                                        style = KeepsakeTheme.type.note,
                                        color = c.grey,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                KeepsakeDoneDisc(selected = scope == s)
                            }
                            if (idx < TimeRestoreScope.entries.lastIndex) {
                                KeepsakeHairline(Modifier.padding(start = 48.dp))
                            }
                        }
                    }
                }
            }

            /* —— 扫描中进度条或扫描结果详情 —— */
            if (scanning != null) {
                item(key = "scanningCard") {
                    KeepsakeCard {
                        Text(
                            text = if (scanning.total > 0) {
                                "正在检测三层时间标记 (${scanning.done}/${scanning.total})"
                            } else {
                                "正在索引媒体库照片…"
                            },
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                        )
                        Spacer(Modifier.height(10.dp))
                        val barProgress = if (scanning.total > 0) {
                            (scanning.done.toFloat() / scanning.total).coerceIn(0.02f, 1f)
                        } else null
                        if (barProgress != null) {
                            LinearProgressIndicator(
                                progress = { barProgress },
                                color = c.paleIris,
                                trackColor = c.chip,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(KeepsakeRadii.Full),
                            )
                        } else {
                            LinearProgressIndicator(
                                color = c.paleIris,
                                trackColor = c.chip,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(KeepsakeRadii.Full),
                            )
                        }
                    }
                }
            } else if (summary != null) {
                /* —— 三层时间偏差统计 —— */
                item(key = "breakdown") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        KeepsakeSectionLabel(title = "三层时间戳体检")
                        KeepsakeCard {
                            AuditFactRow("已检测照片总数", "${summary.totalCandidates} 张")
                            KeepsakeHairline()
                            AuditFactRow("EXIF 原始/ModifyDate 偏差", "${summary.exifMismatchCount} 张")
                            KeepsakeHairline()
                            AuditFactRow("文件物理修改时间 (mtime) 偏差", "${summary.physicalMismatchCount} 张")
                            KeepsakeHairline()
                            AuditFactRow("系统媒体库 (DATE_TAKEN / MODIFIED) 偏差", "${summary.mediaStoreMismatchCount} 张")
                            if (summary.noOriginalExifCount > 0) {
                                KeepsakeHairline()
                                AuditFactRow("无原始 EXIF 时间（已跳过）", "${summary.noOriginalExifCount} 张")
                            }
                        }
                    }
                }

                /* —— 无异常时显示 Pastel Halo 说明卡 —— */
                if (summary.issueItems.isEmpty()) {
                    item(key = "allClean") {
                        KeepsakeHaloSuggestionCard(
                            text = if (summary.totalCandidates == 0) {
                                "当前范围内未发现符合条件的目标图片；如果照片使用覆盖模式压缩，可切换到“全量 EXIF 异常检测”。"
                            } else {
                                "全部 ${summary.cleanCount} 张有效照片的 EXIF 拍摄时间、ModifyDate、物理文件 mtime 与媒体库时间均完全一致。"
                            },
                            caption = "系统相册、微信及小红书将严格按原拍摄时间排序",
                        )
                    }
                } else {
                    /* —— 操作按钮（唯一鸢尾紫主按钮） —— */
                    item(key = "actionButtons") {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KeepsakeSecondaryCapsule(
                                label = "重新检测",
                                onClick = { vm.scanTimeIssues() },
                                onCard = false,
                                modifier = Modifier.weight(0.85f),
                            )
                            KeepsakeIrisButton(
                                label = "一键还原 (${summary.issueItems.size})",
                                onClick = { vm.runTimeRestore() },
                                modifier = Modifier.weight(1.35f),
                            )
                        }
                    }

                    /* —— 异常明细列表（最多预览前 50 张以防列表过长） —— */
                    val previewLimit = 50
                    val previewList = summary.issueItems.take(previewLimit)
                    item(key = "previewHeader") {
                        KeepsakeSectionLabel(
                            title = "待还原明细",
                            trailing = {
                                Text(
                                    text = if (summary.issueItems.size > previewLimit) {
                                        "前 $previewLimit / 共 ${summary.issueItems.size} 张"
                                    } else {
                                        "共 ${summary.issueItems.size} 张"
                                    },
                                    style = KeepsakeTheme.type.note,
                                    color = c.grey,
                                )
                            },
                        )
                    }
                    itemsIndexed(previewList, key = { _, it -> it.photo.id }) { _, audit ->
                        TimeAuditItemCard(audit = audit)
                    }
                }
            }
        }
    }

    if (restoreUi is TimeRestoreUiState.Running || restoreUi is TimeRestoreUiState.Done) {
        TimeRestoreProgressDialog(
            state = restoreUi,
            onConfirm = { vm.finishTimeRestoreDialog() },
        )
    }
}

@Composable
private fun AuditFactRow(label: String, value: String) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = KeepsakeTheme.type.rowLabel,
            color = c.ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = KeepsakeTheme.type.rowValue,
            color = c.grey,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun TimeAuditItemCard(audit: TimeAuditItem) {
    val c = KeepsakeTheme.colors
    val context = LocalContext.current
    val thumbReq = remember(audit.photo.uri) {
        ImageRequest.Builder(context)
            .data(audit.photo.uri)
            .size(200)
            .crossfade(false)
            .build()
    }
    val placeholder = remember(c.photoPlaceholder) { ColorPainter(c.photoPlaceholder) }

    KeepsakeCard(contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = thumbReq,
                contentDescription = audit.photo.name,
                contentScale = ContentScale.Crop,
                placeholder = placeholder,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.photoPlaceholder),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = audit.photo.name,
                    style = KeepsakeTheme.type.cardTitle,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "还原至 ${audit.targetExifDateTime} (${audit.targetOffset})",
                    style = KeepsakeTheme.type.note,
                    color = c.iris,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (audit.currentDiskMtimeMillis > 0L) {
                    Text(
                        text = "当前文件 ${formatDate(audit.currentDiskMtimeMillis)}${if (audit.fromSiblingOriginal) " · 继承原图" else ""}",
                        style = KeepsakeTheme.type.micro,
                        color = c.grey,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (audit.needsExifFix) IssuePill("EXIF")
                    if (audit.needsPhysicalFix) IssuePill("物理 mtime")
                    if (audit.needsMediaStoreFix) IssuePill("媒体库")
                }
            }
        }
    }
}

@Composable
private fun IssuePill(text: String) {
    val c = KeepsakeTheme.colors
    Box(
        modifier = Modifier
            .clip(KeepsakeRadii.Full)
            .background(c.chip)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text = text, style = KeepsakeTheme.type.micro, color = c.body)
    }
}
