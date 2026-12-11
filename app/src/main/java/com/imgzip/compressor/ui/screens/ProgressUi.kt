package com.imgzip.compressor.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.imgzip.compressor.data.CompressSettings
import com.imgzip.compressor.data.CompressUiState
import com.imgzip.compressor.data.CompressionEngine
import com.imgzip.compressor.data.TimeRestoreUiState
import com.imgzip.compressor.ui.components.KeepsakeBlurScaleDialog
import com.imgzip.compressor.ui.components.KeepsakeHairline
import com.imgzip.compressor.ui.components.KeepsakeIrisButton
import com.imgzip.compressor.ui.components.KeepsakeProgressOrb
import com.imgzip.compressor.ui.components.KeepsakeSecondaryCapsule
import com.imgzip.compressor.ui.components.RollingNumberText
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeTheme
import com.imgzip.compressor.util.formatBytes
import kotlin.math.max
import kotlin.math.roundToInt

/** 确认压缩弹窗（Iris Keepsake 柔白无边框卡片 + 事实行 + 唯一鸢尾紫确定胶囊） */
@Composable
fun ConfirmDialog(
    state: CompressUiState.Confirm,
    settings: CompressSettings,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val estSaved = max(0L, state.originalBytes - state.estTotal)
    val savedPct = if (state.originalBytes > 0) {
        (estSaved.toDouble() / state.originalBytes * 100.0).roundToInt()
    } else 0

    KeepsakeBlurScaleDialog(onDismissRequest = onCancel, dismissible = true) {
        Column(Modifier.padding(22.dp)) {
            Text("确认压缩", style = KeepsakeTheme.type.groupHead, color = c.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(settings.algo.label)
                    append(" · 质量 ")
                    append(CompressionEngine.effectiveQuality(settings))
                    if (settings.effectiveUltraHdr) {
                        append(" · ")
                        append(settings.hdrMode.badge)
                    }
                    append(" · ")
                    append(settings.saveMode.label)
                },
                style = KeepsakeTheme.type.note,
                color = c.grey,
            )
            Spacer(Modifier.height(14.dp))
            KeepsakeHairline()
            Spacer(Modifier.height(6.dp))

            FactRow("当前选中", "${state.count} 张")
            FactRow("原始体积", formatBytes(state.originalBytes))
            FactRow("预估压缩后", "≈ ${formatBytes(state.estTotal)}")
            if (estSaved > 0) {
                FactRow("预计节省", "约 ${formatBytes(estSaved)} (${savedPct}%)")
            }

            Spacer(Modifier.height(6.dp))
            KeepsakeHairline()
            Spacer(Modifier.height(18.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KeepsakeSecondaryCapsule(
                    label = "取消",
                    onClick = onCancel,
                    onCard = true,
                    modifier = Modifier.weight(1f),
                )
                KeepsakeIrisButton(
                    label = "确定",
                    onClick = onConfirm,
                    modifier = Modifier.weight(1.3f),
                )
            }
        }
    }
}

/** DESIGN.md §4 Fact Row：左 Ink 标签，右 Grey 等宽数值（不用红绿着色数字） */
@Composable
private fun FactRow(label: String, value: String) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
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

/**
 * 压缩进度与完成弹窗：
 * - 柔紫渐变圆盘 + 6dp 淡鸢尾紫胶囊进度条（DESIGN.md §4）
 * - 完成后同心波纹脉冲 + 矢量白勾绘制 + 唯一鸢尾紫完成按钮
 * - 所有区域固定高度防跳动，全分支使用安全 as? 避免过渡期闪退
 */
@Composable
fun CompressionProgressDialog(state: CompressUiState, onConfirm: () -> Unit) {
    val c = KeepsakeTheme.colors
    val running = state is CompressUiState.Running
    val runningState = state as? CompressUiState.Running
    val doneState = state as? CompressUiState.Done
    val progress = runningState?.let { it.done.toFloat() / it.total.coerceAtLeast(1) } ?: 1f
    val animBar by animateFloatAsState(
        targetValue = progress.coerceIn(0.03f, 1f),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "barProg",
    )

    KeepsakeBlurScaleDialog(
        onDismissRequest = {},
        dismissible = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KeepsakeProgressOrb(
                running = running,
                progress = progress,
                orbSize = 128.dp,
            )

            Spacer(Modifier.height(14.dp))

            /* —— 6dp 淡鸢尾紫胶囊进度线 —— */
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(6.dp)
                    .clip(KeepsakeRadii.Full)
                    .background(c.chip)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (running) animBar else 1f)
                        .fillMaxHeight()
                        .clip(KeepsakeRadii.Full)
                        .background(c.paleIris)
                )
            }

            Spacer(Modifier.height(16.dp))

            /* —— 固定高度主状态标题 —— */
            Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                if (runningState != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("正在压缩 ", style = KeepsakeTheme.type.cardTitle, color = c.ink)
                        RollingNumberText(
                            text = "${runningState.done}/${runningState.total}",
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                        )
                    }
                } else {
                    Text(
                        text = "压缩完成",
                        style = KeepsakeTheme.type.groupHead,
                        color = c.ink,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            /* —— 固定高度摘要行 —— */
            AnimatedContent(
                targetState = running,
                transitionSpec = {
                    (fadeIn(tween(220)) togetherWith fadeOut(tween(150))).using(null)
                },
                label = "keepsakeProgressSummary",
            ) { isRunning ->
                Text(
                    text = if (isRunning) {
                        "正在回写完整 EXIF 元数据，请稍候"
                    } else {
                        "成功 ${doneState?.success ?: 0} 张 · 失败 ${doneState?.failed ?: 0} 张 · 节省 ${formatBytes(doneState?.savedBytes ?: 0)}"
                    },
                    style = KeepsakeTheme.type.note,
                    color = c.grey,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                )
            }

            Spacer(Modifier.height(14.dp))

            /* —— 固定 52dp 底部操作区 —— */
            AnimatedContent(
                targetState = running,
                transitionSpec = {
                    (fadeIn(tween(220)) togetherWith fadeOut(tween(150))).using(null)
                },
                label = "keepsakeProgressAction",
            ) { isRunning ->
                if (isRunning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(KeepsakeRadii.Full)
                            .background(c.chip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "后台保活运行中，切桌面或息屏可继续",
                            style = KeepsakeTheme.type.note,
                            color = c.grey,
                        )
                    }
                } else {
                    KeepsakeIrisButton(
                        label = "完成",
                        onClick = onConfirm,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 批量时间还原进度与完成弹窗（同款 Iris Keepsake 光晕波纹进度球 + 后台保活提示） */
@Composable
fun TimeRestoreProgressDialog(state: TimeRestoreUiState, onConfirm: () -> Unit) {
    val c = KeepsakeTheme.colors
    val running = state is TimeRestoreUiState.Running
    val runningState = state as? TimeRestoreUiState.Running
    val doneState = state as? TimeRestoreUiState.Done
    val progress = runningState?.let { it.done.toFloat() / it.total.coerceAtLeast(1) } ?: 1f
    val animBar by animateFloatAsState(
        targetValue = progress.coerceIn(0.03f, 1f),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "restoreBarProg",
    )

    KeepsakeBlurScaleDialog(
        onDismissRequest = {},
        dismissible = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KeepsakeProgressOrb(
                running = running,
                progress = progress,
                orbSize = 128.dp,
            )

            Spacer(Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(6.dp)
                    .clip(KeepsakeRadii.Full)
                    .background(c.chip)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (running) animBar else 1f)
                        .fillMaxHeight()
                        .clip(KeepsakeRadii.Full)
                        .background(c.paleIris)
                )
            }

            Spacer(Modifier.height(16.dp))

            Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) {
                if (runningState != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("正在还原 ", style = KeepsakeTheme.type.cardTitle, color = c.ink)
                        RollingNumberText(
                            text = "${runningState.done}/${runningState.total}",
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                        )
                    }
                } else {
                    Text(
                        text = "时间还原完成",
                        style = KeepsakeTheme.type.groupHead,
                        color = c.ink,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            AnimatedContent(
                targetState = running,
                transitionSpec = {
                    (fadeIn(tween(220)) togetherWith fadeOut(tween(150))).using(null)
                },
                label = "keepsakeRestoreSummary",
            ) { isRunning ->
                Text(
                    text = if (isRunning) {
                        "正在校准 EXIF、物理 mtime 与媒体库时间索引"
                    } else {
                        "成功 ${doneState?.success ?: 0} 张 · 失败 ${doneState?.failed ?: 0} 张 · 排序已与原时间对齐"
                    },
                    style = KeepsakeTheme.type.note,
                    color = c.grey,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                )
            }

            Spacer(Modifier.height(14.dp))

            AnimatedContent(
                targetState = running,
                transitionSpec = {
                    (fadeIn(tween(220)) togetherWith fadeOut(tween(150))).using(null)
                },
                label = "keepsakeRestoreAction",
            ) { isRunning ->
                if (isRunning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(KeepsakeRadii.Full)
                            .background(c.chip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "后台保活运行中，切桌面或息屏可继续",
                            style = KeepsakeTheme.type.note,
                            color = c.grey,
                        )
                    }
                } else {
                    KeepsakeIrisButton(
                        label = "完成",
                        onClick = onConfirm,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
