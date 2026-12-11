package com.imgzip.compressor.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.imgzip.compressor.data.Album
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
import com.imgzip.compressor.ui.theme.TimeRestoreThemeOverride
import com.imgzip.compressor.util.formatDateTime

/**
 * 独立页：批量时间检测与无痕还原（独立青瓷色系，与主压缩界面鸢尾紫区隔）
 * 支持扫描前多选目标相册、扫描后分相册批量勾选及单张精细勾选，
 * 借助 ForegroundService + WakeLock 后台保活执行三层时间无痕还原。
 */
@Composable
fun TimeRestoreScreen(vm: AppViewModel) {
    TimeRestoreThemeOverride {
        TimeRestoreScreenContent(vm)
    }
}

@Composable
private fun TimeRestoreScreenContent(vm: AppViewModel) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val albums by vm.albums.collectAsState()
    val allAlbums by vm.timeAllAlbums.collectAsState()
    val selectedBucketIds by vm.timeSelectedBucketIds.collectAsState()
    val scopeDirty by vm.timeScopeDirty.collectAsState()
    val scope by vm.timeRestoreScope.collectAsState()
    val scanUi by vm.timeScanUi.collectAsState()
    val restoreUi by vm.timeRestoreUi.collectAsState()
    val selectedIssueIds by vm.selectedTimeIssueIds.collectAsState()

    val scanning = scanUi as? TimeScanUiState.Scanning
    val ready = scanUi as? TimeScanUiState.Ready
    val summary = ready?.summary

    val albumMap = remember(albums) { albums.associateBy { it.bucketId } }
    var albumPickerExpanded by rememberSaveable { mutableStateOf(true) }

    val selectedIssueCount = remember(summary, selectedIssueIds) {
        summary?.issueItems?.count { it.photo.id in selectedIssueIds } ?: 0
    }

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
                            enabled = scanning == null && (allAlbums || selectedBucketIds.isNotEmpty()),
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
                    val subtitleText = when {
                        allAlbums -> "全设备相册 · 抹除多余修改时间，还原系统排序"
                        selectedBucketIds.isEmpty() -> "自选相册 · 请勾选至少一个相册进行检测"
                        selectedBucketIds.size == 1 -> {
                            val name = albumMap[selectedBucketIds.first()]?.name ?: "当前相册"
                            "相册 · $name · 仅保留 EXIF 最原始时间"
                        }
                        else -> "已选 ${selectedBucketIds.size} 个相册 · 仅保留 EXIF 最原始时间"
                    }
                    Text(
                        text = subtitleText,
                        style = KeepsakeTheme.type.subtitle,
                        color = c.grey,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            /* —— 全设备相册 / 自选相册切换 —— */
            if (albums.isNotEmpty()) {
                item(key = "albumSwitch") {
                    KeepsakeSegmentedPills(
                        labels = listOf("全设备相册", "自选相册"),
                        selectedIndex = if (allAlbums) 0 else 1,
                        onSelect = { idx ->
                            val nextAll = idx == 0
                            vm.setTimeAllAlbums(nextAll)
                            if (!nextAll) albumPickerExpanded = true
                        },
                    )
                }
            }

            /* —— 自选相册多选面板 —— */
            if (!allAlbums && albums.isNotEmpty()) {
                item(key = "albumPicker") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        KeepsakeSectionLabel(
                            title = "目标相册",
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = "全选",
                                        style = KeepsakeTheme.type.note,
                                        color = c.iris,
                                        modifier = Modifier.clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.selectAllTimeAlbums()
                                        },
                                    )
                                    Text(
                                        text = "清空",
                                        style = KeepsakeTheme.type.note,
                                        color = c.grey,
                                        modifier = Modifier.clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.clearTimeAlbums()
                                        },
                                    )
                                }
                            },
                        )

                        KeepsakeCard(contentPadding = PaddingValues(0.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        albumPickerExpanded = !albumPickerExpanded
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "已选 ${selectedBucketIds.size} / ${albums.size} 个相册",
                                    style = KeepsakeTheme.type.cardTitle,
                                    color = c.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (albumPickerExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (albumPickerExpanded) "收起" else "展开",
                                    tint = c.grey,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            AnimatedVisibility(visible = albumPickerExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 264.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    KeepsakeHairline()
                                    albums.forEachIndexed { idx, a ->
                                        AlbumSelectRow(
                                            album = a,
                                            selected = a.bucketId in selectedBucketIds,
                                            enabled = true,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                vm.toggleTimeAlbum(a.bucketId)
                                            },
                                        )
                                        if (idx < albums.lastIndex) {
                                            KeepsakeHairline(Modifier.padding(start = 62.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            /* —— Tier 2 摘要渐变卡 —— */
            item(key = "wash") {
                val hero = when {
                    scanning != null -> scanning.issuesFound.toString()
                    summary != null -> summary.issueItems.size.toString()
                    else -> "0"
                }
                val unitPrimary = when {
                    scanning != null -> "张异常（扫描中）"
                    summary != null -> "张待还原"
                    else -> "待检测"
                }
                val unitSecondary = when {
                    scanning != null && scanning.total > 0 -> "已检测 ${scanning.done}/${scanning.total} 张"
                    scanning != null -> "正在读取照片列表…"
                    summary != null -> buildString {
                        append("已选 $selectedIssueCount 张 · 正常 ${summary.cleanCount} 张")
                        if (summary.noOriginalExifCount > 0) {
                            append(" · 无EXIF跳过 ${summary.noOriginalExifCount} 张")
                        }
                    }
                    else -> "选定范围后点击下方「开始检测」"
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
                            label = "时间正常",
                        ),
                        WashSideStat(
                            icon = Icons.Rounded.PhotoLibrary,
                            figure = (summary?.totalCandidates ?: 0).toString(),
                            label = "已检测总数",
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
                                    .clickable {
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

            /* —— 开始检测 / 范围变更重新检测按钮（仅在用户主动点击时触发扫描） —— */
            if (scanning == null && (summary == null || scopeDirty)) {
                item(key = "startScanBtn") {
                    val canScan = allAlbums || selectedBucketIds.isNotEmpty()
                    val scanLabel = when {
                        !canScan -> "请先勾选至少 1 个相册"
                        scopeDirty && allAlbums -> "范围已变更 · 重新全设备检测"
                        scopeDirty -> "范围已变更 · 重新检测 (${selectedBucketIds.size} 个相册)"
                        allAlbums -> "开始全设备检测"
                        else -> "开始检测 (${selectedBucketIds.size} 个相册)"
                    }
                    KeepsakeIrisButton(
                        label = scanLabel,
                        enabled = canScan,
                        onClick = {
                            albumPickerExpanded = false
                            vm.scanTimeIssues()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                        Spacer(Modifier.height(12.dp))
                        KeepsakeSecondaryCapsule(
                            label = "取消检测",
                            onClick = { vm.cancelTimeScan() },
                            onCard = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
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
                            AuditFactRow("时间正常（无需还原）", "${summary.cleanCount} 张")
                            KeepsakeHairline()
                            AuditFactRow("异常待还原", "${summary.issueItems.size} 张")
                            if (summary.noOriginalExifCount > 0) {
                                KeepsakeHairline()
                                AuditFactRow("无原始 EXIF 时间（已跳过）", "${summary.noOriginalExifCount} 张")
                            }
                            if (summary.issueItems.isNotEmpty()) {
                                KeepsakeHairline()
                                Text(
                                    text = "异常分项（单张照片可能同时存在多项偏差）",
                                    style = KeepsakeTheme.type.micro,
                                    color = c.grey,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                )
                                AuditFactRow("EXIF 拍摄/修改时间偏差", "${summary.exifMismatchCount} 张")
                                KeepsakeHairline()
                                AuditFactRow("文件物理修改时间 (mtime) 偏差", "${summary.physicalMismatchCount} 张")
                                KeepsakeHairline()
                                AuditFactRow("系统媒体库时间偏差", "${summary.mediaStoreMismatchCount} 张")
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
                    /* —— 分相册批量勾选（可按相册整组勾选/取消） —— */
                    val groupedIssues = summary.issueItems.groupBy { it.photo.bucketId }.entries.toList()
                    item(key = "albumIssuesGroup") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            KeepsakeSectionLabel(
                                title = "按相册勾选待还原照片",
                                trailing = {
                                    Text(
                                        text = "已选 $selectedIssueCount / ${summary.issueItems.size} 张",
                                        style = KeepsakeTheme.type.note,
                                        color = c.grey,
                                    )
                                },
                            )
                            KeepsakeCard(contentPadding = PaddingValues(0.dp)) {
                                groupedIssues.forEachIndexed { idx, (bucketId, items) ->
                                    val albumInfo = albumMap[bucketId]
                                    val selInGroup = items.count { it.photo.id in selectedIssueIds }
                                    val allGroupSelected = selInGroup == items.size && items.isNotEmpty()
                                    AlbumIssueGroupRow(
                                        albumName = albumInfo?.name ?: "相册",
                                        coverUri = albumInfo?.coverUri ?: items.first().photo.uri,
                                        totalIssues = items.size,
                                        selectedIssues = selInGroup,
                                        checked = allGroupSelected,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.toggleTimeIssueAlbum(bucketId)
                                        },
                                    )
                                    if (idx < groupedIssues.lastIndex) {
                                        KeepsakeHairline(Modifier.padding(start = 62.dp))
                                    }
                                }
                            }
                        }
                    }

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
                                label = if (selectedIssueCount > 0) "还原所选 ($selectedIssueCount)" else "请先选择照片",
                                enabled = selectedIssueCount > 0,
                                onClick = { vm.runTimeRestore() },
                                modifier = Modifier.weight(1.35f),
                            )
                        }
                    }

                    /* —— 异常明细列表（支持单张勾选，最多预览前 80 张以防列表过长） —— */
                    val previewLimit = 80
                    val previewList = summary.issueItems.take(previewLimit)
                    item(key = "previewHeader") {
                        KeepsakeSectionLabel(
                            title = "待还原明细",
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = if (summary.issueItems.size > previewLimit) {
                                            "前 $previewLimit / 共 ${summary.issueItems.size} 张"
                                        } else {
                                            "共 ${summary.issueItems.size} 张"
                                        },
                                        style = KeepsakeTheme.type.note,
                                        color = c.grey,
                                    )
                                    Text(
                                        text = "全选",
                                        style = KeepsakeTheme.type.note,
                                        color = c.iris,
                                        modifier = Modifier.clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.selectAllTimeIssues()
                                        },
                                    )
                                    Text(
                                        text = "清空",
                                        style = KeepsakeTheme.type.note,
                                        color = c.grey,
                                        modifier = Modifier.clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.clearTimeIssues()
                                        },
                                    )
                                }
                            },
                        )
                    }
                    itemsIndexed(previewList, key = { _, it -> it.photo.id }) { _, audit ->
                        TimeAuditItemCard(
                            audit = audit,
                            albumName = albumMap[audit.photo.bucketId]?.name,
                            selected = audit.photo.id in selectedIssueIds,
                            onToggle = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.toggleTimeIssue(audit.photo.id)
                            },
                        )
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
private fun AlbumSelectRow(
    album: Album,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val context = LocalContext.current
    val thumbReq = remember(album.coverUri) {
        ImageRequest.Builder(context)
            .data(album.coverUri)
            .size(140)
            .crossfade(false)
            .build()
    }
    val placeholder = remember(c.photoPlaceholder) { ColorPainter(c.photoPlaceholder) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = thumbReq,
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            placeholder = placeholder,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.photoPlaceholder),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = album.name,
                style = KeepsakeTheme.type.cardTitle,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${album.count} 张照片",
                style = KeepsakeTheme.type.micro,
                color = c.grey,
            )
        }
        Spacer(Modifier.width(10.dp))
        KeepsakeDoneDisc(selected = selected)
    }
}

@Composable
private fun AlbumIssueGroupRow(
    albumName: String,
    coverUri: android.net.Uri,
    totalIssues: Int,
    selectedIssues: Int,
    checked: Boolean,
    onClick: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val context = LocalContext.current
    val thumbReq = remember(coverUri) {
        ImageRequest.Builder(context)
            .data(coverUri)
            .size(140)
            .crossfade(false)
            .build()
    }
    val placeholder = remember(c.photoPlaceholder) { ColorPainter(c.photoPlaceholder) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = thumbReq,
            contentDescription = albumName,
            contentScale = ContentScale.Crop,
            placeholder = placeholder,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.photoPlaceholder),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = albumName,
                style = KeepsakeTheme.type.cardTitle,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "异常 $totalIssues 张 · 已选 $selectedIssues 张",
                style = KeepsakeTheme.type.micro,
                color = if (selectedIssues > 0) c.iris else c.grey,
            )
        }
        Spacer(Modifier.width(10.dp))
        KeepsakeDoneDisc(selected = checked)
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
private fun TimeAuditItemCard(
    audit: TimeAuditItem,
    albumName: String?,
    selected: Boolean,
    onToggle: () -> Unit,
) {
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

    KeepsakeCard(
        contentPadding = PaddingValues(12.dp),
        onClick = onToggle,
    ) {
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
                    text = "还原至 ${formatDateTime(audit.targetMillis, audit.targetOffset)} (${audit.targetOffset})",
                    style = KeepsakeTheme.type.note,
                    color = c.iris,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (audit.currentDiskMtimeMillis > 0L || !albumName.isNullOrBlank()) {
                    val mtimePart = if (audit.currentDiskMtimeMillis > 0L) {
                        "当前文件 ${formatDateTime(audit.currentDiskMtimeMillis)}${if (audit.fromSiblingOriginal) " · 继承原图" else ""}"
                    } else ""
                    val albumPart = if (!albumName.isNullOrBlank()) albumName else ""
                    val sub = listOf(albumPart, mtimePart).filter { it.isNotBlank() }.joinToString(" · ")
                    Text(
                        text = sub,
                        style = KeepsakeTheme.type.micro,
                        color = c.grey,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (audit.needsExifFix) IssuePill("EXIF")
                    if (audit.needsPhysicalFix) IssuePill("物理 mtime")
                    if (audit.needsMediaStoreFix) IssuePill("媒体库")
                }
            }
            Spacer(Modifier.width(10.dp))
            KeepsakeDoneDisc(selected = selected)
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
