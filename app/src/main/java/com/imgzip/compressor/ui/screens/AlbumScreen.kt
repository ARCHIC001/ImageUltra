package com.imgzip.compressor.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.imgzip.compressor.AppViewModel
import com.imgzip.compressor.data.CompressedFilter
import com.imgzip.compressor.data.FilterState
import com.imgzip.compressor.data.PhotoItem
import com.imgzip.compressor.ui.components.KeepsakeBlurScaleDialog
import com.imgzip.compressor.ui.components.KeepsakeCard
import com.imgzip.compressor.ui.components.KeepsakeChipCircle
import com.imgzip.compressor.ui.components.KeepsakeControlCapsule
import com.imgzip.compressor.ui.components.KeepsakeControlCircle
import com.imgzip.compressor.ui.components.KeepsakeDoneDisc
import com.imgzip.compressor.ui.components.KeepsakeGround
import com.imgzip.compressor.ui.components.KeepsakeHairline
import com.imgzip.compressor.ui.components.KeepsakeHoldDeleteButton
import com.imgzip.compressor.ui.components.KeepsakeIrisButton
import com.imgzip.compressor.ui.components.KeepsakeIrisCircle
import com.imgzip.compressor.ui.components.KeepsakeSecondaryCapsule
import com.imgzip.compressor.ui.components.RollingNumberText
import com.imgzip.compressor.ui.components.keepsakeShadow
import com.imgzip.compressor.ui.theme.KeepsakeMotion
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeSpacing
import com.imgzip.compressor.ui.theme.KeepsakeTheme
import com.imgzip.compressor.util.formatBytes
import com.imgzip.compressor.util.formatDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 相册详情页（Iris Keepsake Feed 原型）：
 * 顶栏 38dp 白色圆钮/胶囊 → 31sp 粗体相册名 → 16dp 留白圆角 3 列照片网格 → 底部“白色统计胶囊 + 56dp 鸢尾紫悬浮圆钮”
 */
@Composable
fun AlbumScreen(
    vm: AppViewModel,
    granted: Boolean,
    onRequestPermission: () -> Unit,
) {
    val album by vm.currentAlbum.collectAsState()
    val items by vm.filteredItems.collectAsState()
    val filters by vm.filters.collectAsState()
    val selected by vm.selectedIds.collectAsState()
    val selection by vm.selection.collectAsState()
    val loading by vm.itemsLoading.collectAsState()
    var showFilter by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val a = album ?: return
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current

    val allVisibleSelected = remember(items, selected) {
        items.isNotEmpty() && items.all { it.id in selected }
    }

    // —— 侧边快速时间轴 ——
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var scrubberVisible by remember { mutableStateOf(false) }
    var scrubberExpanded by remember { mutableStateOf(false) }
    var scrubDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var bubbleDate by remember { mutableStateOf<Long?>(null) }
    var lastJumpIndex by remember { mutableIntStateOf(-1) }
    var jumpJob: Job? by remember { mutableStateOf(null) }
    var collapseJob: Job? by remember { mutableStateOf(null) }

    val followFraction by remember(items) {
        derivedStateOf {
            if (items.size <= 1) 0f
            else gridState.firstVisibleItemIndex.coerceIn(0, items.size - 1).toFloat() / (items.size - 1)
        }
    }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) {
                    scrubberVisible = true
                } else {
                    delay(1000)
                    if (!scrubberExpanded) scrubberVisible = false
                }
            }
    }

    fun onScrub(fraction: Float) {
        dragFraction = fraction
        if (items.isEmpty()) return
        val targetIndex = (fraction * (items.size - 1)).roundToInt().coerceIn(0, items.size - 1)
        val ts = items[targetIndex].dateTaken
        bubbleDate = if (ts > 0) ts else null
        if (targetIndex != lastJumpIndex) {
            lastJumpIndex = targetIndex
            jumpJob?.cancel()
            jumpJob = scope.launch { gridState.scrollToItem(targetIndex) }
        }
    }

    fun onScrubStart(fraction: Float) {
        collapseJob?.cancel()
        scrubberExpanded = true
        scrubberVisible = true
        scrubDragging = true
        onScrub(fraction)
    }

    fun onScrubToggle() {
        collapseJob?.cancel()
        scrubberExpanded = !scrubberExpanded
        if (scrubberExpanded) {
            scrubberVisible = true
            dragFraction = followFraction
        } else {
            collapseJob = scope.launch {
                delay(1500)
                if (!scrubberExpanded && !gridState.isScrollInProgress) {
                    scrubberVisible = false
                }
            }
        }
    }

    fun onScrubEnd() {
        scrubDragging = false
        bubbleDate = null
        lastJumpIndex = -1
        collapseJob?.cancel()
        collapseJob = scope.launch {
            delay(1500)
            scrubberExpanded = false
            delay(2000)
            if (!scrubberExpanded && !gridState.isScrollInProgress) {
                scrubberVisible = false
            }
        }
    }

    val bottomFade = remember(c.ground) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.55f to c.ground.copy(alpha = 0.85f),
            1.0f to c.ground,
        )
    }

    KeepsakeGround {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            /* —— 顶栏白色圆形/胶囊控件行（无导航栏底色） —— */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KeepsakeControlCircle(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "返回相册列表",
                    onClick = { vm.closeAlbum() },
                )
                Spacer(Modifier.weight(1f))
                if (filters.compressedFilter == CompressedFilter.COMPRESSED) {
                    KeepsakeControlCircle(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除已压缩的原图",
                        iconTint = c.hueRose,
                        enabled = items.any { it.hasCompressedCopy },
                        onClick = { showDeleteDialog = true },
                    )
                    Spacer(Modifier.width(4.dp))
                }
                KeepsakeControlCircle(
                    icon = Icons.Rounded.History,
                    contentDescription = "当前相册时间还原",
                    onClick = { vm.openTimeRestore(album = a) },
                )
                Spacer(Modifier.width(4.dp))
                KeepsakeControlCapsule(
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    if (items.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (allVisibleSelected) vm.clearSelection() else vm.selectAllVisible()
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (allVisibleSelected) "清空" else "全选",
                                style = KeepsakeTheme.type.unitTitle,
                                color = c.ink,
                            )
                        }
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(16.dp)
                                .background(c.hairline)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showFilter = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "筛选照片",
                            tint = c.ink,
                            modifier = Modifier.size(18.dp),
                        )
                        if (filters.isActive) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(c.paleIris)
                            )
                        }
                    }
                }
            }

            /* —— 左对齐 31sp 粗体相册标题 + 灰色张数副标题 —— */
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = KeepsakeSpacing.Side)
                    .padding(top = 6.dp, bottom = 10.dp)
            ) {
                Text(
                    text = a.name,
                    style = KeepsakeTheme.type.screenTitle,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (filters.isActive) "已筛选 ${items.size} 张照片" else "${items.size} 张照片",
                    style = KeepsakeTheme.type.subtitle,
                    color = c.grey,
                    maxLines = 1,
                )
            }

            /* —— 活跃筛选白胶囊摘要条 —— */
            AnimatedVisibility(
                visible = filters.isActive,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = KeepsakeSpacing.Side)
                        .padding(bottom = 10.dp)
                        .keepsakeShadow(c.cardShadow, 16.dp, 12.dp, 4.dp, c.card)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.card)
                        .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(c.paleIris)
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = buildFilterSummary(filters, items.size),
                        style = KeepsakeTheme.type.note,
                        color = c.body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(KeepsakeRadii.Full)
                            .background(c.chip)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.resetFilters()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("重置", style = KeepsakeTheme.type.note, color = c.ink)
                    }
                }
            }

            /* —— 中央圆角 3 列照片网格（16dp 屏边留白，10dp 圆角照片，绝不贴边直角） —— */
            when {
                loading && items.isEmpty() -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = KeepsakeSpacing.Side),
                    contentAlignment = Alignment.Center,
                ) {
                    KeepsakeCard {
                        Text("正在加载相册照片…", style = KeepsakeTheme.type.cardTitle, color = c.ink)
                        Spacer(Modifier.height(12.dp))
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
                items.isEmpty() -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = KeepsakeSpacing.Side),
                    contentAlignment = Alignment.Center,
                ) {
                    KeepsakeCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = when {
                                    !granted -> "未获得照片访问权限"
                                    filters.isActive -> "该筛选条件下没有照片"
                                    else -> "此相册暂无照片"
                                },
                                style = KeepsakeTheme.type.cardTitle,
                                color = c.ink,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(14.dp))
                            if (!granted) {
                                KeepsakeIrisButton(
                                    label = "去授权访问照片",
                                    onClick = onRequestPermission,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else if (filters.isActive) {
                                KeepsakeSecondaryCapsule(
                                    label = "清除全部筛选",
                                    onClick = { vm.resetFilters() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KeepsakeSpacing.Side,
                        end = KeepsakeSpacing.Side,
                        top = 2.dp,
                        bottom = 128.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(items, key = { it.id }) { photo ->
                        KeepsakePhotoTile(
                            photo = photo,
                            selected = photo.id in selected,
                            onClick = { vm.toggleSelect(photo.id) },
                        )
                    }
                }
            }
        }

        /* —— 底部柔和渐溶 —— */
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(98.dp)
                .background(bottomFade)
        )

        /* —— 侧边柔白时间轴滑块 —— */
        if (items.size > 1) {
            KeepsakeQuickScrubber(
                thumbFraction = if (scrubDragging) dragFraction else followFraction,
                followFraction = followFraction,
                visible = scrubberVisible,
                expanded = scrubberExpanded,
                onStart = { onScrubStart(it) },
                onMove = { onScrub(it) },
                onEnd = { onScrubEnd() },
                onToggle = { onScrubToggle() },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp),
            )
        }

        /* —— 拖动日期白色气泡 —— */
        val bubble = bubbleDate
        if (bubble != null && scrubberExpanded) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 52.dp)
                    .keepsakeShadow(c.controlShadow, 18.dp, 12.dp, 4.dp, c.card)
                    .clip(KeepsakeRadii.Full)
                    .background(c.card)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = formatDate(bubble),
                    style = KeepsakeTheme.type.unitTitle,
                    color = c.ink,
                )
            }
        }

        /* —— DESIGN.md §4 标志底栏：“60dp 白色悬浮胶囊 + 12dp 间距 + 56dp 鸢尾紫悬浮圆钮” —— */
        KeepsakeBottomSelectionBar(
            count = selection.count,
            bytes = selection.bytes,
            onClear = { vm.clearSelection() },
            onConfirm = { vm.openCompress() },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    if (showFilter) {
        FilterSheet(
            filters = filters,
            onApply = { vm.updateFilters(it) },
            onReset = { vm.resetFilters() },
            onDismiss = { showFilter = false },
        )
    }

    if (showDeleteDialog) {
        val deleteCount = items.count { it.hasCompressedCopy }
        DeleteOriginalsDialog(
            deleteCount = deleteCount,
            onCancel = { showDeleteDialog = false },
            onConfirmed = {
                showDeleteDialog = false
                vm.deleteCompressedOriginals()
            },
        )
    }
}

private fun buildFilterSummary(f: FilterState, matchCount: Int): String {
    val parts = mutableListOf<String>()
    parts += "匹配 $matchCount 张"
    if (f.dateFrom != null || f.dateTo != null) parts += "拍摄日期"
    if (f.sizeThreshold != null || f.sizeMin > 0 || f.sizeMax != Long.MAX_VALUE) parts += "文件体积"
    if (f.dimThreshold != null || f.dimMin > 0 || f.dimMax != Int.MAX_VALUE) parts += "像素尺寸"
    if (f.compressedFilter != CompressedFilter.ALL) parts += f.compressedFilter.label
    return parts.joinToString(" · ")
}

@Composable
private fun KeepsakePhotoTile(
    photo: PhotoItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    val microStyle = KeepsakeTheme.type.micro
    val badgeStyle = remember(microStyle, c.onDark) { microStyle.copy(color = c.onDark) }

    val sizeLabel = remember(photo.id, photo.width, photo.height) {
        if (photo.width > 0 && photo.height > 0) "${photo.width}×${photo.height}" else null
    }
    val bytesLabel = remember(photo.id, photo.size) {
        if (photo.size > 0) formatBytes(photo.size) else null
    }
    val context = LocalContext.current
    val imageRequest = remember(photo.uri) {
        ImageRequest.Builder(context)
            .data(photo.uri)
            .size(480)
            .crossfade(false)
            .build()
    }
    val placeholder = remember(c.photoPlaceholder) { ColorPainter(c.photoPlaceholder) }

    val innerScale by animateFloatAsState(
        targetValue = if (selected) 0.93f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "tileScale",
    )

    val tileShape = RoundedCornerShape(10.dp)

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = innerScale
                    scaleY = innerScale
                }
                .clip(tileShape)
                .background(c.photoPlaceholder)
                .drawWithCache {
                    val padX = 5.dp.toPx()
                    val padY = 2.dp.toPx()
                    val margin = 5.dp.toPx()
                    val corner = CornerRadius(6.dp.toPx())
                    val scrim = c.photoPillScrim
                    val sizeLayout = sizeLabel?.let { textMeasurer.measure(AnnotatedString(it), badgeStyle) }
                    val bytesLayout = bytesLabel?.let { textMeasurer.measure(AnnotatedString(it), badgeStyle) }
                    onDrawWithContent {
                        drawContent()
                        sizeLayout?.let { layout ->
                            val w = layout.size.width + padX * 2
                            val h = layout.size.height + padY * 2
                            drawRoundRect(scrim, Offset(margin, margin), Size(w, h), corner)
                            drawText(layout, topLeft = Offset(margin + padX, margin + padY))
                        }
                        bytesLayout?.let { layout ->
                            val w = layout.size.width + padX * 2
                            val h = layout.size.height + padY * 2
                            val left = size.width - margin - w
                            val top = size.height - margin - h
                            drawRoundRect(scrim, Offset(left, top), Size(w, h), corner)
                            drawText(layout, topLeft = Offset(left + padX, top + padY))
                        }
                    }
                }
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                placeholder = placeholder,
                modifier = Modifier.fillMaxSize(),
            )
            // 已有压缩副本柔和标记（未选中时静默呈现）
            if (photo.hasCompressedCopy && !selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(c.paleIris)
                        .border(1.5.dp, Color.White, CircleShape)
                )
            }
            if (selected) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(c.iris.copy(alpha = 0.14f))
                        .border(2.5.dp, c.paleIris, tileShape)
                )
                KeepsakeDoneDisc(
                    selected = true,
                    size = 22.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                )
            }
        }
    }
}

/** 白色柔影侧边时间轴滑块 */
@Composable
private fun KeepsakeQuickScrubber(
    thumbFraction: Float,
    followFraction: Float,
    visible: Boolean,
    expanded: Boolean,
    onStart: (Float) -> Unit,
    onMove: (Float) -> Unit,
    onEnd: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = KeepsakeTheme.colors
    val configuration = LocalConfiguration.current
    val expandedHeight = remember(configuration) {
        (450.dp * 1.25f).coerceAtMost((configuration.screenHeightDp * 0.66f).dp)
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(360)),
    ) {
        Box(
            Modifier
                .width(34.dp)
                .height(expandedHeight)
                .pointerInput(Unit) { detectTapGestures(onTap = { onToggle() }) }
                .pointerInput(Unit) {
                    fun fracOf(y: Float) = (y / size.height).coerceIn(0f, 1f)
                    detectDragGestures(
                        onDragStart = { onStart(fracOf(it.y)) },
                        onDrag = { change, _ ->
                            change.consume()
                            onMove(fracOf(change.position.y))
                        },
                        onDragEnd = { onEnd() },
                        onDragCancel = { onEnd() },
                    )
                },
        ) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    if (targetState) (fadeIn(tween(200)) togetherWith fadeOut(tween(140))).using(null)
                    else (fadeIn(tween(300)) togetherWith fadeOut(tween(240))).using(null)
                },
                label = "keepsakeScrubber",
            ) { isExpanded ->
                if (isExpanded) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .keepsakeShadow(c.controlShadow, 17.dp, 10.dp, 3.dp, c.card)
                            .clip(KeepsakeRadii.Full)
                            .background(c.card.copy(alpha = 0.96f))
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "更早", tint = c.grey, modifier = Modifier.size(16.dp))
                            BoxWithConstraints(
                                Modifier
                                    .weight(1f)
                                    .padding(vertical = 6.dp)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                val trackH = maxHeight
                                Box(
                                    Modifier
                                        .width(5.dp)
                                        .fillMaxHeight()
                                        .clip(KeepsakeRadii.Full)
                                        .background(c.chip)
                                )
                                Box(
                                    Modifier
                                        .offset(y = ((trackH - 22.dp) * thumbFraction).coerceAtLeast(0.dp))
                                        .size(width = 16.dp, height = 22.dp)
                                        .clip(KeepsakeRadii.Full)
                                        .background(c.paleIris)
                                )
                            }
                            Icon(Icons.Rounded.KeyboardArrowDown, "更晚", tint = c.grey, modifier = Modifier.size(16.dp))
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .offset(y = ((expandedHeight - 60.dp) * followFraction).coerceAtLeast(0.dp))
                            .size(width = 34.dp, height = 60.dp)
                            .keepsakeShadow(c.controlShadow, 17.dp, 10.dp, 3.dp, c.card)
                            .clip(KeepsakeRadii.Full)
                            .background(c.card.copy(alpha = 0.95f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceAround,
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "拖动定位", tint = c.ink, modifier = Modifier.size(16.dp))
                            Icon(Icons.Rounded.KeyboardArrowDown, "拖动定位", tint = c.ink, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

/** DESIGN.md §4 标志底部悬浮条：“60dp 白色胶囊 + 12dp 间距 + 56dp 鸢尾紫悬浮圆钮” */
@Composable
private fun KeepsakeBottomSelectionBar(
    count: Int,
    bytes: Long,
    onClear: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = KeepsakeTheme.colors
    val enabled = count > 0

    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = KeepsakeSpacing.Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(60.dp)
                .keepsakeShadow(
                    color = c.controlShadow,
                    cornerRadius = 30.dp,
                    blurRadius = 18.dp,
                    offsetY = 6.dp,
                    fillColor = c.card,
                )
                .clip(KeepsakeRadii.Full)
                .background(c.card)
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (enabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已选 ", style = KeepsakeTheme.type.cardTitle, color = c.ink)
                        RollingNumberText(
                            text = count.toString(),
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                        )
                        Text(" 张", style = KeepsakeTheme.type.cardTitle, color = c.ink)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("共 ", style = KeepsakeTheme.type.note, color = c.grey)
                        RollingNumberText(
                            text = formatBytes(bytes),
                            style = KeepsakeTheme.type.note,
                            color = c.grey,
                        )
                    }
                } else {
                    Text(
                        text = "轻点照片以选择",
                        style = KeepsakeTheme.type.cardTitle,
                        color = c.ink,
                        maxLines = 1,
                    )
                    Text(
                        text = "已选 0 张 · 共 0 B",
                        style = KeepsakeTheme.type.note,
                        color = c.grey,
                        maxLines = 1,
                    )
                }
            }
            if (enabled) {
                KeepsakeChipCircle(
                    icon = Icons.Rounded.Close,
                    contentDescription = "清空已选",
                    onClick = onClear,
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        // 本屏唯一的 56dp 饱和鸢尾紫动作圆钮
        KeepsakeIrisCircle(
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = "进入压缩设置",
            size = KeepsakeSpacing.FloatCircle,
            enabled = enabled,
            onClick = onConfirm,
        )
    }
}

/** 柔玫瑰色长按蓄力删除确认弹窗 */
@Composable
private fun DeleteOriginalsDialog(
    deleteCount: Int,
    onCancel: () -> Unit,
    onConfirmed: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    KeepsakeBlurScaleDialog(onDismissRequest = onCancel, dismissible = true) {
        Column(Modifier.padding(22.dp)) {
            Text("删除已压缩的原图", style = KeepsakeTheme.type.groupHead, color = c.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "将删除 $deleteCount 张已有 _compressed 副本的原图，仅保留压缩副本。此操作不可撤销，请长按确认。",
                style = KeepsakeTheme.type.body,
                color = c.body,
            )
            Spacer(Modifier.height(16.dp))
            KeepsakeHairline()
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KeepsakeSecondaryCapsule(
                    label = "取消",
                    onClick = onCancel,
                    onCard = true,
                    modifier = Modifier.weight(1f),
                )
                KeepsakeHoldDeleteButton(
                    idleLabel = "长按删除",
                    chargingLabel = "继续按住…",
                    onConfirmed = onConfirmed,
                    modifier = Modifier.weight(1.35f),
                )
            }
        }
    }
}
