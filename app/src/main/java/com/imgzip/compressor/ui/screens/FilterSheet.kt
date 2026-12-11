package com.imgzip.compressor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.imgzip.compressor.data.CompressedFilter
import com.imgzip.compressor.data.DimAxis
import com.imgzip.compressor.data.FilterState
import com.imgzip.compressor.data.ThresholdMode
import com.imgzip.compressor.ui.components.KeepsakeChipCircle
import com.imgzip.compressor.ui.components.KeepsakeHairline
import com.imgzip.compressor.ui.components.KeepsakeIrisButton
import com.imgzip.compressor.ui.components.KeepsakeRangeSlider
import com.imgzip.compressor.ui.components.KeepsakeSegmentedPills
import com.imgzip.compressor.ui.components.KeepsakeTickSlider
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeSpacing
import com.imgzip.compressor.ui.theme.KeepsakeTheme
import com.imgzip.compressor.util.formatBytes
import com.imgzip.compressor.util.formatDate
import com.imgzip.compressor.util.localDayEndMillis
import com.imgzip.compressor.util.utcPickerToLocalDayStart
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

private val SIZE_STOPS = listOf(512_000L, 1L shl 20, 2L shl 20, 5L shl 20, 10L shl 20, 20L shl 20)
private val SIZE_LABELS = listOf("500K", "1M", "2M", "5M", "10M", "20M", "不限")
private val DIM_STOPS = listOf(1440, 2160, 3200, 4320, 5300, 6000, 7680)
private val DIM_LABELS = listOf("不限", "1440", "2160", "3200", "4320", "5300", "6000", "7680")

private val RANGE_SIZE_STOPS = listOf(
    0L, 512_000L, 1L shl 20, 2L shl 20, 5L shl 20, 7L shl 20,
    10L shl 20, 15L shl 20, 20L shl 20, 30L shl 20, 50L shl 20, Long.MAX_VALUE,
)
private val RANGE_SIZE_LABELS = listOf("0", "500K", "1M", "2M", "5M", "7M", "10M", "15M", "20M", "30M", "50M", "不限")
private val RANGE_DIM_STOPS = listOf(0, 1440, 2160, 3200, 4320, 5300, 6000, 7680, Int.MAX_VALUE)
private val RANGE_DIM_LABELS = listOf("0", "1440", "2160", "3200", "4320", "5300", "6000", "7680", "不限")

/** Iris Keepsake 筛选底部面板（34dp 顶部大圆角纯白抽屉 + 柔紫微滑轨 + 唯一鸢尾紫完成钮） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(
    filters: FilterState,
    onApply: (FilterState) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember { mutableStateOf(filters) }
    LaunchedEffect(filters) { draft = filters }

    fun updateDraft(newDraft: FilterState) {
        draft = newDraft
        onApply(newDraft)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.card,
        contentColor = c.ink,
        shape = KeepsakeRadii.Sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(KeepsakeRadii.Full)
                    .background(c.chip)
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            /* —— 顶栏：标题 + 重置胶囊 + 30dp 芯片灰关闭圆钮 —— */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("筛选照片", style = KeepsakeTheme.type.groupHead, color = c.ink)
                    Text(
                        text = if (draft.isActive) "调整条件后实时生效" else "当前展示全部照片",
                        style = KeepsakeTheme.type.note,
                        color = c.grey,
                    )
                }
                if (draft.isActive) {
                    Box(
                        modifier = Modifier
                            .clip(KeepsakeRadii.Full)
                            .background(c.chip)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReset()
                                updateDraft(FilterState())
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text("重置", style = KeepsakeTheme.type.note, color = c.ink)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                KeepsakeChipCircle(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭筛选",
                    onClick = onDismiss,
                )
            }
            KeepsakeHairline(Modifier.padding(horizontal = 20.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                /* ================= 拍摄日期 ================= */
                SheetSectionRow(
                    title = "拍摄日期",
                    note = if (draft.dateFrom != null || draft.dateTo != null) "已设区间" else "不限",
                )
                Spacer(Modifier.height(10.dp))
                DateSection(draft) { updateDraft(it) }

                Spacer(Modifier.height(18.dp))
                KeepsakeHairline()
                Spacer(Modifier.height(18.dp))

                /* ================= 文件大小 ================= */
                SheetSectionRow(
                    title = "文件大小",
                    note = buildSizeSummary(draft),
                )
                Spacer(Modifier.height(10.dp))
                KeepsakeSegmentedPills(
                    labels = ThresholdMode.entries.map { it.label },
                    selectedIndex = ThresholdMode.entries.indexOf(draft.sizeMode),
                    onSelect = { idx -> updateDraft(draft.copy(sizeMode = ThresholdMode.entries[idx])) },
                )
                Spacer(Modifier.height(12.dp))
                if (draft.sizeMode == ThresholdMode.RANGE) {
                    RangeSizeSlider(draft) { updateDraft(it) }
                } else {
                    SingleSizeSlider(draft) { updateDraft(it) }
                }

                Spacer(Modifier.height(16.dp))
                KeepsakeHairline()
                Spacer(Modifier.height(18.dp))

                /* ================= 图片尺寸 ================= */
                SheetSectionRow(
                    title = "图片尺寸",
                    note = buildDimSummary(draft),
                )
                Spacer(Modifier.height(10.dp))
                KeepsakeSegmentedPills(
                    labels = DimAxis.entries.map { it.label },
                    selectedIndex = DimAxis.entries.indexOf(draft.dimAxis),
                    onSelect = { idx -> updateDraft(draft.copy(dimAxis = DimAxis.entries[idx])) },
                )
                Spacer(Modifier.height(8.dp))
                KeepsakeSegmentedPills(
                    labels = ThresholdMode.entries.map { it.label },
                    selectedIndex = ThresholdMode.entries.indexOf(draft.dimMode),
                    onSelect = { idx -> updateDraft(draft.copy(dimMode = ThresholdMode.entries[idx])) },
                )
                Spacer(Modifier.height(12.dp))
                if (draft.dimMode == ThresholdMode.RANGE) {
                    RangeDimSlider(draft) { updateDraft(it) }
                } else {
                    SingleDimSlider(draft) { updateDraft(it) }
                }

                Spacer(Modifier.height(16.dp))
                KeepsakeHairline()
                Spacer(Modifier.height(18.dp))

                /* ================= 压缩状态 ================= */
                SheetSectionRow(
                    title = "压缩状态",
                    note = draft.compressedFilter.label,
                )
                Spacer(Modifier.height(10.dp))
                KeepsakeSegmentedPills(
                    labels = CompressedFilter.entries.map { it.label },
                    selectedIndex = CompressedFilter.entries.indexOf(draft.compressedFilter),
                    onSelect = { idx -> updateDraft(draft.copy(compressedFilter = CompressedFilter.entries[idx])) },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "“已压缩”仅显示已有副本的原图，可在相册顶栏去重清理",
                    style = KeepsakeTheme.type.note,
                    color = c.grey,
                )
                Spacer(Modifier.height(8.dp))
            }

            /* —— 底部固定唯一鸢尾紫完成钮 —— */
            KeepsakeHairline(Modifier.padding(horizontal = 20.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                KeepsakeIrisButton(
                    label = "完成",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SheetSectionRow(title: String, note: String) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = KeepsakeTheme.type.cardTitle,
            color = c.ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = note,
            style = KeepsakeTheme.type.note,
            color = c.grey,
            maxLines = 1,
        )
    }
}

private fun buildSizeSummary(f: FilterState): String = when (f.sizeMode) {
    ThresholdMode.RANGE -> {
        val lo = if (f.sizeMin > 0) formatBytes(f.sizeMin) else "0"
        val hi = if (f.sizeMax == Long.MAX_VALUE) "不限" else formatBytes(f.sizeMax)
        "$lo ~ $hi"
    }
    ThresholdMode.AT_MOST -> f.sizeThreshold?.let { "不大于 ${formatBytes(it)}" } ?: "不限"
    ThresholdMode.AT_LEAST -> f.sizeThreshold?.let { "不小于 ${formatBytes(it)}" } ?: "不限"
}

private fun buildDimSummary(f: FilterState): String {
    val axis = f.dimAxis.label
    return when (f.dimMode) {
        ThresholdMode.RANGE -> {
            val lo = if (f.dimMin > 0) "${f.dimMin}px" else "0"
            val hi = if (f.dimMax == Int.MAX_VALUE) "不限" else "${f.dimMax}px"
            "$axis $lo ~ $hi"
        }
        ThresholdMode.AT_MOST -> f.dimThreshold?.let { "$axis ≤ $it px" } ?: "$axis 不限"
        ThresholdMode.AT_LEAST -> f.dimThreshold?.let { "$axis ≥ $it px" } ?: "$axis 不限"
    }
}

/* ---------------- 日期区间 ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateSection(draft: FilterState, onChange: (FilterState) -> Unit) {
    val c = KeepsakeTheme.colors
    var showFrom by remember { mutableStateOf(false) }
    var showTo by remember { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateChipSlot(
            label = "开始日期",
            value = draft.dateFrom?.let { formatDate(it) } ?: "不限",
            active = draft.dateFrom != null,
            onClick = { showFrom = true },
            modifier = Modifier.weight(1f),
        )
        DateChipSlot(
            label = "结束日期",
            value = draft.dateTo?.let { formatDate(it) } ?: "不限",
            active = draft.dateTo != null,
            onClick = { showTo = true },
            modifier = Modifier.weight(1f),
        )
    }

    if (draft.dateFrom != null || draft.dateTo != null) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                text = "清除日期",
                style = KeepsakeTheme.type.note,
                color = c.grey,
                modifier = Modifier
                    .clip(KeepsakeRadii.Full)
                    .clickable { onChange(draft.copy(dateFrom = null, dateTo = null)) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }

    if (showFrom) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = draft.dateFrom?.let { toUtcPickerMillis(it) }
        )
        DatePickerDialog(
            onDismissRequest = { showFrom = false },
            confirmButton = {
                TextButton(onClick = {
                    val picked = state.selectedDateMillis
                    if (picked != null) onChange(draft.copy(dateFrom = utcPickerToLocalDayStart(picked)))
                    showFrom = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onChange(draft.copy(dateFrom = null))
                    showFrom = false
                }) { Text("清除") }
            },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTo) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = draft.dateTo?.let { toUtcPickerMillis(it) }
        )
        DatePickerDialog(
            onDismissRequest = { showTo = false },
            confirmButton = {
                TextButton(onClick = {
                    val picked = state.selectedDateMillis
                    if (picked != null) onChange(draft.copy(dateTo = localDayEndMillis(utcPickerToLocalDayStart(picked))))
                    showTo = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onChange(draft.copy(dateTo = null))
                    showTo = false
                }) { Text("清除") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun DateChipSlot(
    label: String,
    value: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.CalendarToday,
            contentDescription = label,
            tint = if (active) c.hueDustyBlue else c.grey,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column {
            Text(label, style = KeepsakeTheme.type.micro, color = c.grey)
            Text(
                text = value,
                style = KeepsakeTheme.type.note,
                color = if (active) c.ink else c.grey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* ---------------- 文件大小滑轨 ---------------- */

@Composable
private fun SingleSizeSlider(draft: FilterState, onChange: (FilterState) -> Unit) {
    val currentIndex = draft.sizeThreshold?.let { threshold ->
        val found = SIZE_STOPS.indexOfFirst { it == threshold }
        if (found < 0) SIZE_STOPS.size else found
    } ?: SIZE_STOPS.size

    val axisLabels = remember { SIZE_LABELS.indices.associateWith { SIZE_LABELS[it] } }

    KeepsakeTickSlider(
        stepCount = SIZE_LABELS.size,
        selectedIndex = currentIndex,
        onSelectIndex = { idx -> onChange(draft.copy(sizeThreshold = SIZE_STOPS.getOrNull(idx))) },
        axisLabels = axisLabels,
        subTicksPerStep = 3,
    )
}

@Composable
private fun RangeSizeSlider(draft: FilterState, onChange: (FilterState) -> Unit) {
    val minIdx = nearestSizeIndex(RANGE_SIZE_STOPS, draft.sizeMin)
    val maxIdx = nearestSizeIndex(RANGE_SIZE_STOPS, draft.sizeMax)
    KeepsakeRangeSlider(
        labels = RANGE_SIZE_LABELS,
        startIndex = minIdx,
        endIndex = maxIdx,
        onRangeChange = { lo, hi ->
            onChange(draft.copy(sizeMin = RANGE_SIZE_STOPS[lo], sizeMax = RANGE_SIZE_STOPS[hi]))
        },
    )
}

/* ---------------- 图片尺寸滑轨 ---------------- */

@Composable
private fun SingleDimSlider(draft: FilterState, onChange: (FilterState) -> Unit) {
    val currentIndex = draft.dimThreshold?.let { threshold ->
        val found = DIM_STOPS.indexOf(threshold)
        if (found < 0) 0 else found + 1
    } ?: 0

    val axisLabels = remember {
        listOf(0, 1, 3, 5, DIM_LABELS.lastIndex)
            .filter { it in DIM_LABELS.indices }
            .associateWith { DIM_LABELS[it] }
    }

    KeepsakeTickSlider(
        stepCount = DIM_LABELS.size,
        selectedIndex = currentIndex,
        onSelectIndex = { idx -> onChange(draft.copy(dimThreshold = if (idx == 0) null else DIM_STOPS[idx - 1])) },
        axisLabels = axisLabels,
        subTicksPerStep = 4,
    )
}

@Composable
private fun RangeDimSlider(draft: FilterState, onChange: (FilterState) -> Unit) {
    val minIdx = nearestDimIndex(RANGE_DIM_STOPS, draft.dimMin)
    val maxIdx = nearestDimIndex(RANGE_DIM_STOPS, draft.dimMax)
    KeepsakeRangeSlider(
        labels = RANGE_DIM_LABELS,
        startIndex = minIdx,
        endIndex = maxIdx,
        onRangeChange = { lo, hi ->
            onChange(draft.copy(dimMin = RANGE_DIM_STOPS[lo], dimMax = RANGE_DIM_STOPS[hi]))
        },
    )
}

private fun nearestSizeIndex(stops: List<Long>, v: Long): Int {
    if (v <= 0L) return 0
    if (v >= Long.MAX_VALUE) return stops.size - 1
    var best = 0
    var bestDist = Long.MAX_VALUE
    stops.forEachIndexed { i, s ->
        if (s >= Long.MAX_VALUE) return@forEachIndexed
        val d = abs(s - v)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

private fun nearestDimIndex(stops: List<Int>, v: Int): Int {
    if (v <= 0) return 0
    if (v >= Int.MAX_VALUE) return stops.size - 1
    var best = 0
    var bestDist = Int.MAX_VALUE
    stops.forEachIndexed { i, s ->
        if (s >= Int.MAX_VALUE) return@forEachIndexed
        val d = abs(s - v)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

private fun toUtcPickerMillis(localDayStart: Long): Long =
    Instant.ofEpochMilli(localDayStart).atZone(ZoneId.systemDefault()).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
