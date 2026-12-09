package com.imgzip.compressor.ui.components

import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.imgzip.compressor.ui.theme.KeepsakeMotion
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeSpacing
import com.imgzip.compressor.ui.theme.KeepsakeTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/* ============================================================================
 * 1. 柔紫微阴影 + 珍珠灰粉画布 + 基础卡片
 * ============================================================================ */

/**
 * 绘制 Iris Keepsake 专属宽幅柔紫投影（rgba(58,46,92,0.07) 等，绝不使用生硬灰黑阴影）。
 */
fun Modifier.keepsakeShadow(
    color: Color,
    cornerRadius: Dp,
    blurRadius: Dp = 18.dp,
    offsetY: Dp = 6.dp,
    fillColor: Color = Color.Transparent,
): Modifier {
    if (color.alpha <= 0.001f) return this
    return this.drawBehind {
        val shadowArgb = color.toArgb()
        val fillArgb = if (fillColor.alpha > 0f) fillColor.toArgb() else shadowArgb
        val blurPx = blurRadius.toPx().coerceAtLeast(1f)
        val dyPx = offsetY.toPx()
        val rPx = cornerRadius.toPx()
        drawIntoCanvas { canvas ->
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                this.color = fillArgb
                setShadowLayer(blurPx, 0f, dyPx, shadowArgb)
            }
            canvas.nativeCanvas.drawRoundRect(
                0f, 0f, size.width, size.height, rPx, rPx, paint
            )
        }
    }
}

/** 珍珠灰画布（#F8F3F4 柔粉顶渐溶至 #F2F0F5，暗色下平滑过渡至 #0E0D12） */
@Composable
fun KeepsakeGround(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = KeepsakeTheme.colors
    val brush = remember(c.groundTop, c.ground) {
        Brush.verticalGradient(
            0.0f to c.groundTop,
            0.46f to c.ground,
            1.0f to c.ground,
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(brush),
        content = content,
    )
}

@Composable
fun KeepsakeHairline(
    modifier: Modifier = Modifier,
    color: Color = KeepsakeTheme.colors.hairline,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

/** 20dp 无边框白卡 + 宽幅柔紫微影（Iris Keepsake 默认容器） */
@Composable
fun KeepsakeCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = KeepsakeSpacing.CardPad,
        vertical = KeepsakeSpacing.CardPad,
    ),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.975f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "cardScale",
    )
    val shape = RoundedCornerShape(cornerRadius)

    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    } else Modifier

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .keepsakeShadow(
                color = c.cardShadow,
                cornerRadius = cornerRadius,
                blurRadius = 18.dp,
                offsetY = 6.dp,
                fillColor = c.card,
            )
            .clip(shape)
            .background(c.card)
            .then(clickMod)
            .padding(contentPadding),
        content = content,
    )
}

/** 珍珠底上的分区小标题（15sp Semibold Grey，左缩进 6dp） */
@Composable
fun KeepsakeSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = KeepsakeTheme.type.sectionLabel,
            color = c.grey,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        if (trailing != null) trailing()
    }
}

/* ============================================================================
 * 2. Tier 2 标志组件：长春花紫→柔藕粉摘要渐变卡（Summary Wash Card）
 * ============================================================================ */

data class WashSideStat(
    val icon: ImageVector?,
    val figure: String,
    val label: String,
)

/**
 * DESIGN.md §4 Summary Wash Card：
 * #8683BE → #A183B4 纵向渐变 + 右下四层同心细白弧 + 54–58sp 白色粗体大数字 + 侧栏双统计 + 可选 6dp 白色进度胶囊。
 * 每屏至多一张。
 */
@Composable
fun KeepsakeSummaryWashCard(
    label: String,
    heroFigure: String,
    unitPrimary: String,
    unitSecondary: String,
    sideStats: List<WashSideStat>,
    modifier: Modifier = Modifier,
    progressRatio: Float? = null,
    isLoading: Boolean = false,
) {
    val c = KeepsakeTheme.colors
    val gradient = remember(c.washTop, c.washBottom) {
        Brush.verticalGradient(listOf(c.washTop, c.washBottom))
    }
    val infinite = rememberInfiniteTransition(label = "washPulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "washDot",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .keepsakeShadow(
                color = c.washShadow,
                cornerRadius = 20.dp,
                blurRadius = 20.dp,
                offsetY = 8.dp,
                fillColor = c.washBottom,
            )
            .clip(KeepsakeRadii.Card)
            .background(gradient)
    ) {
        // 细腻同心圆白细线纹理 + 左上柔白微光（DESIGN.md §4）
        Canvas(Modifier.matchParentSize()) {
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.16f, h * 0.12f),
                    radius = h * 0.95f,
                ),
                radius = h * 0.95f,
                center = Offset(size.width * 0.16f, h * 0.12f),
            )
            val arcCenter = Offset(size.width * 0.92f, h * 1.18f)
            val radii = listOf(0.58f, 0.84f, 1.12f, 1.40f)
            val alphas = listOf(0.11f, 0.09f, 0.07f, 0.05f)
            radii.forEachIndexed { idx, factor ->
                drawCircle(
                    color = Color.White.copy(alpha = alphas[idx]),
                    radius = h * factor,
                    center = arcCenter,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = KeepsakeTheme.type.unitTitle,
                    color = c.onDark,
                    maxLines = 1,
                )
                if (isLoading) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(c.onDark.copy(alpha = pulseAlpha))
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    modifier = Modifier.weight(1.3f),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    RollingNumberText(
                        text = heroFigure,
                        style = KeepsakeTheme.type.heroFigure,
                        color = c.onDark,
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.padding(bottom = 5.dp)) {
                        Text(
                            text = unitPrimary,
                            style = KeepsakeTheme.type.unitTitle,
                            color = c.onDark,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = unitSecondary,
                            style = KeepsakeTheme.type.unitSub,
                            color = c.onDark.copy(alpha = 0.80f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (sideStats.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        sideStats.forEach { stat ->
                            Column(horizontalAlignment = Alignment.End) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (stat.icon != null) {
                                        Icon(
                                            imageVector = stat.icon,
                                            contentDescription = null,
                                            tint = c.onDark.copy(alpha = 0.88f),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    RollingNumberText(
                                        text = stat.figure,
                                        style = KeepsakeTheme.type.sideFigure,
                                        color = c.onDark,
                                    )
                                }
                                Text(
                                    text = stat.label,
                                    style = KeepsakeTheme.type.micro,
                                    color = c.onDark.copy(alpha = 0.80f),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (progressRatio != null) {
                Spacer(Modifier.height(12.dp))
                val animRatio by animateFloatAsState(
                    targetValue = progressRatio.coerceIn(0.04f, 1f),
                    animationSpec = KeepsakeMotion.GentleSpring,
                    label = "washRatio",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(KeepsakeRadii.Full)
                        .background(c.onDark.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animRatio)
                            .fillMaxHeight()
                            .clip(KeepsakeRadii.Full)
                            .background(c.onDark)
                    )
                }
            }
        }
    }
}

/* ============================================================================
 * 3. 顶栏白色圆形/胶囊控件 + Tier 1 唯一饱和鸢尾紫圆钮
 * ============================================================================ */

/** 38dp 白色圆形顶栏控件（包裹于 48dp 触控区，柔紫微影，按压 0.93 弹簧缩放） */
@Composable
fun KeepsakeControlCircle(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = KeepsakeTheme.colors.ink,
    activeDot: Boolean = false,
    enabled: Boolean = true,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "ctrlScale",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = KeepsakeSpacing.TouchMin, minHeight = KeepsakeSpacing.TouchMin)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(KeepsakeSpacing.Control)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .keepsakeShadow(
                    color = c.controlShadow,
                    cornerRadius = 19.dp,
                    blurRadius = 10.dp,
                    offsetY = 3.dp,
                    fillColor = c.card,
                )
                .clip(CircleShape)
                .background(c.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) iconTint else c.faint,
                modifier = Modifier.size(19.dp),
            )
            if (activeDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(c.paleIris)
                )
            }
        }
    }
}

/** 38dp 白色胶囊控件组（合并两个相关顶栏操作，如“刷新 + 暗色”或“全选 + 筛选”） */
@Composable
fun KeepsakeControlCapsule(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val c = KeepsakeTheme.colors
    Row(
        modifier = modifier
            .height(KeepsakeSpacing.Control)
            .keepsakeShadow(
                color = c.controlShadow,
                cornerRadius = 19.dp,
                blurRadius = 10.dp,
                offsetY = 3.dp,
                fillColor = c.card,
            )
            .clip(KeepsakeRadii.Full)
            .background(c.card)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 28–30dp 芯片灰静默小圆钮（卡片/弹窗内关闭、清除等辅助动作） */
@Composable
fun KeepsakeChipCircle(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onGround: Boolean = false,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "chipCircle",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(if (onGround) c.chipOnGround else c.chip),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = c.ink,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/**
 * Tier 1 唯一饱和鸢尾紫动作圆钮（56dp 悬浮圆钮 或 38dp 顶栏确认圆钮）：
 * #6A61E2 → #5E55D6 纵向渐变 + 1dp 22% 白色内描边 + 鸢尾紫柔影 + 0.94 弹簧按压反馈。
 */
@Composable
fun KeepsakeIrisCircle(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = KeepsakeSpacing.FloatCircle,
    enabled: Boolean = true,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "irisCircle",
    )
    val irisGradient = remember(c.irisTop, c.iris) {
        Brush.verticalGradient(listOf(c.irisTop, c.iris))
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = KeepsakeSpacing.TouchMin, minHeight = KeepsakeSpacing.TouchMin)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .then(
                    if (enabled) {
                        Modifier.keepsakeShadow(
                            color = c.irisShadow,
                            cornerRadius = size / 2,
                            blurRadius = if (size >= 50.dp) 18.dp else 11.dp,
                            offsetY = if (size >= 50.dp) 7.dp else 3.dp,
                            fillColor = c.iris,
                        )
                    } else Modifier
                )
                .clip(CircleShape)
                .then(
                    if (enabled) {
                        Modifier
                            .background(irisGradient)
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    } else {
                        Modifier.background(c.chip)
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) c.onDark else c.faint,
                modifier = Modifier.size(if (size >= 50.dp) 24.dp else 18.dp),
            )
        }
    }
}

/** 52dp 全宽鸢尾紫胶囊主按钮（17sp 白色半粗体，仅用于弹窗 / 底部面板唯一主动作） */
@Composable
fun KeepsakeIrisButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "irisBtn",
    )
    val irisGradient = remember(c.irisTop, c.iris) {
        Brush.verticalGradient(listOf(c.irisTop, c.iris))
    }

    Box(
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (enabled) {
                    Modifier.keepsakeShadow(
                        color = c.irisShadow,
                        cornerRadius = 26.dp,
                        blurRadius = 18.dp,
                        offsetY = 7.dp,
                        fillColor = c.iris,
                    )
                } else Modifier
            )
            .clip(KeepsakeRadii.Full)
            .then(
                if (enabled) {
                    Modifier
                        .background(irisGradient)
                        .border(1.dp, Color.White.copy(alpha = 0.22f), KeepsakeRadii.Full)
                } else {
                    Modifier.background(c.chip)
                }
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = KeepsakeTheme.type.primaryButton,
            color = if (enabled) c.onDark else c.faint,
            maxLines = 1,
        )
    }
}

/** 48dp 次级白色 / 芯片灰胶囊按钮（绝不使用鸢尾紫） */
@Composable
fun KeepsakeSecondaryCapsule(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCard: Boolean = true,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "secBtn",
    )
    val fill = if (onCard) c.chip else c.card

    Box(
        modifier = modifier
            .height(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (!onCard) {
                    Modifier.keepsakeShadow(
                        color = c.controlShadow,
                        cornerRadius = 24.dp,
                        blurRadius = 10.dp,
                        offsetY = 3.dp,
                        fillColor = c.card,
                    )
                } else Modifier
            )
            .clip(KeepsakeRadii.Full)
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = KeepsakeTheme.type.cardTitle,
            color = c.ink,
            maxLines = 1,
        )
    }
}

/* ============================================================================
 * 4. 分段胶囊、柔紫开关、选中圆盘与唯一 Pastel Halo 建议卡
 * ============================================================================ */

/** Iris Keepsake 分段胶囊（卡片内 #ECEAF0 底轨 + 选中纯白微影胶囊，绝不使用鸢尾紫） */
@Composable
fun KeepsakeSegmentedPills(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(KeepsakeRadii.Full)
            .background(c.chip)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val fg by animateColorAsState(
                targetValue = if (selected) c.ink else c.grey,
                animationSpec = tween(160),
                label = "segFg",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .then(
                        if (selected) {
                            Modifier.keepsakeShadow(
                                color = c.controlShadow,
                                cornerRadius = 18.dp,
                                blurRadius = 8.dp,
                                offsetY = 2.dp,
                                fillColor = c.card,
                            )
                        } else Modifier
                    )
                    .clip(KeepsakeRadii.Full)
                    .background(if (selected) c.card else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                    ) {
                        if (!selected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(idx)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = if (selected) KeepsakeTheme.type.unitTitle else KeepsakeTheme.type.subtitle,
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 淡鸢尾紫胶囊开关（#ECEAF0 关闭 / #A99CF0 开启 + 白色圆钮） */
@Composable
fun KeepsakeCapsuleToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.paleIris else c.chip,
        animationSpec = tween(200),
        label = "toggleTrack",
    )
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = KeepsakeMotion.GentleSpring,
        label = "toggleThumb",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 54.dp, minHeight = KeepsakeSpacing.TouchMin)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 50.dp, height = 30.dp)
                .clip(KeepsakeRadii.Full)
                .background(trackColor)
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = 20.dp * thumbProgress)
                    .size(24.dp)
                    .keepsakeShadow(
                        color = c.controlShadow,
                        cornerRadius = 12.dp,
                        blurRadius = 6.dp,
                        offsetY = 2.dp,
                        fillColor = c.card,
                    )
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/** DESIGN.md §2 语义选择圆盘：选中为淡紫实心圆+白勾，未选为 1.4dp #DDDAE3 细圈 */
@Composable
fun KeepsakeDoneDisc(
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    filledBrush: Brush? = null,
) {
    val c = KeepsakeTheme.colors
    val checkScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = KeepsakeMotion.GentleSpring,
        label = "discCheck",
    )
    val defaultBrush = remember(c.washTop, c.washBottom) {
        Brush.verticalGradient(listOf(c.washTop, c.washBottom))
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (selected) Modifier.background(filledBrush ?: defaultBrush)
                else Modifier.border(1.4.dp, c.emptyOutline, CircleShape)
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checkScale > 0.02f) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = c.onDark,
                modifier = Modifier
                    .size(size * 0.62f)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                        alpha = checkScale.coerceIn(0f, 1f)
                    },
            )
        }
    }
}

/**
 * DESIGN.md §4 Pastel Halo Suggestion Card：
 * 仅用于应用主动给出的实用提示/采样说明，每屏至多一处；粉/丁香/冰蓝柔晕位于卡片背后。
 */
@Composable
fun KeepsakeHaloSuggestionCard(
    text: String,
    caption: String,
    modifier: Modifier = Modifier,
) {
    val c = KeepsakeTheme.colors
    val cardGradient = remember(c.suggestionStart, c.suggestionMid, c.suggestionEnd) {
        Brush.linearGradient(
            colors = listOf(c.suggestionStart, c.suggestionMid, c.suggestionEnd),
        )
    }

    Box(modifier = modifier.fillMaxWidth()) {
        // 背后粉 / 丁香 / 冰蓝三色柔光晕（置于卡片之下，不遮盖邻卡）
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 4.dp)
        ) {
            val r = size.minDimension * 0.95f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.haloPink.copy(alpha = 0.72f), Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.85f),
                    radius = r,
                ),
                radius = r,
                center = Offset(size.width * 0.14f, size.height * 0.85f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.haloLilac.copy(alpha = 0.75f), Color.Transparent),
                    center = Offset(size.width * 0.50f, size.height * 0.15f),
                    radius = r,
                ),
                radius = r,
                center = Offset(size.width * 0.50f, size.height * 0.15f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.haloIce.copy(alpha = 0.72f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.82f),
                    radius = r,
                ),
                radius = r,
                center = Offset(size.width * 0.88f, size.height * 0.82f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .keepsakeShadow(
                    color = c.haloShadow,
                    cornerRadius = 22.dp,
                    blurRadius = 20.dp,
                    offsetY = 8.dp,
                    fillColor = c.suggestionMid,
                )
                .clip(KeepsakeRadii.Suggestion)
                .background(cardGradient)
                .border(
                    width = 1.2.dp,
                    color = if (c.isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.90f),
                    shape = KeepsakeRadii.Suggestion,
                )
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(
                text = text,
                style = KeepsakeTheme.type.suggestion,
                color = c.slate,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = c.paleIris,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = caption,
                    style = KeepsakeTheme.type.note,
                    color = c.grey,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/* ============================================================================
 * 5. Stringers 60fps 动效：滚筒数字 / 高斯触感胶囊滑轨 / 双针区间轨 / 长按防误触 / 柔影弹窗
 * ============================================================================ */

/** 逐位数字弹簧滚筒过渡（Stringers 3d-drum-balance-pop-in 思路，等宽零抖动） */
@Composable
fun RollingNumberText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val tabular = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { idx, ch ->
            if (ch.isDigit()) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val up = targetState > initialState
                        val enter = slideInVertically(
                            animationSpec = tween(230, easing = FastOutSlowInEasing),
                            initialOffsetY = { if (up) (it * 0.52f).roundToInt() else -(it * 0.52f).roundToInt() },
                        ) + fadeIn(tween(180))
                        val exit = slideOutVertically(
                            animationSpec = tween(180, easing = FastOutSlowInEasing),
                            targetOffsetY = { if (up) -(it * 0.52f).roundToInt() else (it * 0.52f).roundToInt() },
                        ) + fadeOut(tween(140))
                        enter togetherWith exit
                    },
                    label = "kd_$idx",
                ) { digit ->
                    Text(digit.toString(), style = tabular, color = color, maxLines = 1)
                }
            } else {
                Text(ch.toString(), style = tabular, color = color, maxLines = 1)
            }
        }
    }
}

/**
 * Stringers `spring-numeric-scale-slider` 物理内核 × Iris Keepsake 柔和胶囊美学：
 * - 6dp #ECEAF0 胶囊底轨 + 淡鸢尾紫（#A99CF0）平滑填充
 * - 轨道下方高斯波峰微刻度：手指滑过时邻近刻度柔弹抬升并提亮
 * - 纯白微影圆形滑钮（按压柔和放大至 1.12）+ 每档位触觉反馈 + 平衡点定位强化
 */
@Composable
fun KeepsakeTickSlider(
    stepCount: Int,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    axisLabels: Map<Int, String>,
    modifier: Modifier = Modifier,
    subTicksPerStep: Int = 1,
    referenceIndex: Int? = null,
    referenceLabel: String? = null,
) {
    require(stepCount >= 2)
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val maxStep = (stepCount - 1).coerceAtLeast(1)
    val clampedIndex = selectedIndex.coerceIn(0, maxStep)

    val pos = remember { Animatable(clampedIndex.toFloat()) }
    var velocity by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var lastHaptic by remember { mutableIntStateOf(clampedIndex) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val latestMaxStep by rememberUpdatedState(maxStep)

    val pressScale by animateFloatAsState(
        targetValue = if (dragging) 1.12f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "thumbPress",
    )

    LaunchedEffect(clampedIndex, stepCount) {
        if (!dragging) {
            lastHaptic = clampedIndex
            pos.animateTo(clampedIndex.toFloat(), KeepsakeMotion.SliderSpring)
            velocity = 0f
        }
    }

    val microStyle = KeepsakeTheme.type.micro
    val labelMuted = remember(microStyle, c.faint) { microStyle.copy(color = c.faint) }
    val labelActive = remember(microStyle, c.ink) { microStyle.copy(color = c.ink) }
    val labelRef = remember(microStyle, c.washTop) { microStyle.copy(color = c.washTop) }

    val insetPx = with(density) { 14.dp.toPx() }
    val totalTicks = maxStep * subTicksPerStep + 1

    fun xToIndex(x: Float): Float {
        val usable = (widthPx - insetPx * 2f).coerceAtLeast(1f)
        return (((x - insetPx) / usable).coerceIn(0f, 1f)) * latestMaxStep
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (referenceLabel != null) 78.dp else 64.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(stepCount) {
                detectTapGestures { offset ->
                    val idx = xToIndex(offset.x).roundToInt().coerceIn(0, latestMaxStep)
                    if (idx != lastHaptic) {
                        lastHaptic = idx
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    latestOnSelect(idx)
                    scope.launch { pos.animateTo(idx.toFloat(), KeepsakeMotion.SliderSpring) }
                }
            }
            .pointerInput(stepCount) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        dragging = true
                        val target = xToIndex(start.x)
                        val snapped = target.roundToInt().coerceIn(0, latestMaxStep)
                        if (snapped != lastHaptic) {
                            lastHaptic = snapped
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        latestOnSelect(snapped)
                        scope.launch { pos.snapTo(target) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val target = xToIndex(change.position.x)
                        velocity = (velocity * 0.55f + dragAmount * 0.45f).coerceIn(-50f, 50f)
                        val snapped = target.roundToInt().coerceIn(0, latestMaxStep)
                        if (snapped != lastHaptic) {
                            lastHaptic = snapped
                            val isRef = referenceIndex != null && snapped == referenceIndex
                            haptic.performHapticFeedback(
                                if (isRef) HapticFeedbackType.LongPress
                                else HapticFeedbackType.TextHandleMove
                            )
                            latestOnSelect(snapped)
                        }
                        scope.launch { pos.snapTo(target) }
                    },
                    onDragEnd = {
                        dragging = false
                        velocity = 0f
                        val snapped = pos.value.roundToInt().coerceIn(0, latestMaxStep)
                        latestOnSelect(snapped)
                        scope.launch { pos.animateTo(snapped.toFloat(), KeepsakeMotion.SliderSpring) }
                    },
                    onDragCancel = {
                        dragging = false
                        velocity = 0f
                        val snapped = pos.value.roundToInt().coerceIn(0, latestMaxStep)
                        scope.launch { pos.animateTo(snapped.toFloat(), KeepsakeMotion.SliderSpring) }
                    },
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val usableW = (size.width - insetPx * 2f).coerceAtLeast(1f)
            val p = pos.value.coerceIn(0f, maxStep.toFloat())
            val pTick = p * subTicksPerStep
            val trackY = 18.dp.toPx()
            val trackH = 6.dp.toPx()
            val thumbX = insetPx + (p / maxStep) * usableW

            // 6dp 胶囊底轨 + 淡鸢尾紫（#A99CF0）填充
            drawLine(
                color = c.chip,
                start = Offset(insetPx, trackY),
                end = Offset(size.width - insetPx, trackY),
                strokeWidth = trackH,
                cap = StrokeCap.Round,
            )
            if (thumbX > insetPx + 1f) {
                drawLine(
                    color = c.paleIris,
                    start = Offset(insetPx, trackY),
                    end = Offset(thumbX, trackY),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round,
                )
            }

            // 轨道下方高斯波峰微刻度
            val tickTopY = 34.dp.toPx()
            val speed = (abs(velocity) / 40f).coerceIn(0f, 1f)
            val sigma = (1.6f + 1.0f * speed) * max(1f, subTicksPerStep * 0.65f)
            for (t in 0 until totalTicks) {
                val frac = t.toFloat() / (totalTicks - 1).coerceAtLeast(1)
                val x = insetPx + frac * usableW
                val isStop = t % subTicksPerStep == 0
                val stopIdx = t / subTicksPerStep
                val isRef = referenceIndex != null && isStop && stopIdx == referenceIndex
                val d = t - pTick
                val g = exp(-(d * d) / (2f * sigma * sigma))
                val baseH = if (isRef) 9.dp.toPx() else if (isStop) 6.dp.toPx() else 3.5.dp.toPx()
                val h = baseH + 5.dp.toPx() * g
                val col = when {
                    isRef -> c.washTop
                    else -> lerp(c.emptyOutline, c.paleIris, g.pow(0.8f).coerceIn(0f, 1f))
                }
                drawLine(
                    color = col,
                    start = Offset(x, tickTopY),
                    end = Offset(x, tickTopY + h),
                    strokeWidth = if (isRef) 2.2.dp.toPx() else 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // 刻度文字（Faint，当前附近平滑变 Ink）
            val labelY = 47.dp.toPx()
            axisLabels.forEach { (idx, text) ->
                if (idx in 0..maxStep) {
                    val x = insetPx + (idx.toFloat() / maxStep) * usableW
                    val near = abs(idx - p) < 0.6f
                    val layout = textMeasurer.measure(AnnotatedString(text), if (near) labelActive else labelMuted)
                    val lx = (x - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                    drawText(layout, topLeft = Offset(lx, labelY))
                }
            }

            // 平衡点标注（如“平衡点 80”）
            if (referenceIndex != null && !referenceLabel.isNullOrEmpty() && referenceIndex in 0..maxStep) {
                val rx = insetPx + (referenceIndex.toFloat() / maxStep) * usableW
                val layout = textMeasurer.measure(AnnotatedString(referenceLabel), labelRef)
                val lx = (rx - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                drawText(layout, topLeft = Offset(lx, 62.dp.toPx()))
            }

            // 纯白微影圆形滑钮
            val thumbR = 12.dp.toPx() * pressScale
            drawIntoCanvas { canvas ->
                val shadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = Color.White.toArgb()
                    setShadowLayer(8.dp.toPx(), 0f, 2.5.dp.toPx(), c.controlShadow.toArgb())
                }
                canvas.nativeCanvas.drawCircle(thumbX, trackY, thumbR, shadowPaint)
            }
            drawCircle(
                color = c.paleIris,
                radius = 3.5.dp.toPx() * pressScale,
                center = Offset(thumbX, trackY),
            )
        }
    }
}

/** 双端纯白微影胶囊区间滑轨（替代 FilterSheet 原生 RangeSlider） */
@Composable
fun KeepsakeRangeSlider(
    labels: List<String>,
    startIndex: Int,
    endIndex: Int,
    onRangeChange: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    require(labels.size >= 2)
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val maxIdx = labels.lastIndex
    val lo = startIndex.coerceIn(0, maxIdx)
    val hi = endIndex.coerceIn(lo, maxIdx)

    val loAnim by animateFloatAsState(lo.toFloat(), KeepsakeMotion.SliderSpring, label = "rLo")
    val hiAnim by animateFloatAsState(hi.toFloat(), KeepsakeMotion.SliderSpring, label = "rHi")

    var widthPx by remember { mutableFloatStateOf(1f) }
    var activeThumb by remember { mutableIntStateOf(0) }
    val latestLo by rememberUpdatedState(lo)
    val latestHi by rememberUpdatedState(hi)
    val latestOnChange by rememberUpdatedState(onRangeChange)

    val microStyle = KeepsakeTheme.type.micro
    val labelMuted = remember(microStyle, c.faint) { microStyle.copy(color = c.faint) }
    val insetPx = with(density) { 14.dp.toPx() }

    fun xToStop(x: Float): Int {
        val usable = (widthPx - insetPx * 2f).coerceAtLeast(1f)
        return (((x - insetPx) / usable).coerceIn(0f, 1f) * maxIdx).roundToInt().coerceIn(0, maxIdx)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(labels.size) {
                detectTapGestures { offset ->
                    val idx = xToStop(offset.x)
                    if (abs(idx - latestLo) <= abs(idx - latestHi)) {
                        val next = idx.coerceAtMost(latestHi)
                        if (next != latestLo) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnChange(next, latestHi)
                        }
                    } else {
                        val next = idx.coerceAtLeast(latestLo)
                        if (next != latestHi) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnChange(latestLo, next)
                        }
                    }
                }
            }
            .pointerInput(labels.size) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val idx = xToStop(start.x)
                        activeThumb = if (abs(idx - latestLo) <= abs(idx - latestHi)) 0 else 1
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val idx = xToStop(change.position.x)
                        if (activeThumb == 0) {
                            val next = idx.coerceAtMost(latestHi)
                            if (next != latestLo) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnChange(next, latestHi)
                            }
                        } else {
                            val next = idx.coerceAtLeast(latestLo)
                            if (next != latestHi) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnChange(latestLo, next)
                            }
                        }
                    },
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val usableW = (size.width - insetPx * 2f).coerceAtLeast(1f)
            val trackY = 18.dp.toPx()
            val trackH = 6.dp.toPx()
            val loX = insetPx + (loAnim / maxIdx) * usableW
            val hiX = insetPx + (hiAnim / maxIdx) * usableW

            drawLine(c.chip, Offset(insetPx, trackY), Offset(size.width - insetPx, trackY), trackH, StrokeCap.Round)
            drawLine(c.paleIris, Offset(loX, trackY), Offset(hiX, trackY), trackH, StrokeCap.Round)

            // 首尾刻度说明
            val firstL = textMeasurer.measure(AnnotatedString(labels.first()), labelMuted)
            val lastL = textMeasurer.measure(AnnotatedString(labels.last()), labelMuted)
            drawText(firstL, topLeft = Offset(insetPx, 38.dp.toPx()))
            drawText(lastL, topLeft = Offset(size.width - insetPx - lastL.size.width, 38.dp.toPx()))

            // 双白色微影圆钮
            val thumbR = 11.5.dp.toPx()
            listOf(loX, hiX).forEach { tx ->
                drawIntoCanvas { canvas ->
                    val shadowPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = Color.White.toArgb()
                        setShadowLayer(7.dp.toPx(), 0f, 2.dp.toPx(), c.controlShadow.toArgb())
                    }
                    canvas.nativeCanvas.drawCircle(tx, trackY, thumbR, shadowPaint)
                }
                drawCircle(c.paleIris, 3.dp.toPx(), Offset(tx, trackY))
            }
        }
    }
}

/** 柔玫瑰色长按蓄力防误触按钮（Stringers hold-to-confirm-fill-button，用于永久删除原图） */
@Composable
fun KeepsakeHoldDeleteButton(
    idleLabel: String,
    chargingLabel: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdDurationMs: Int = 950,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var charging by remember { mutableStateOf(false) }
    var fired by remember { mutableStateOf(false) }
    val latestOnConfirmed by rememberUpdatedState(onConfirmed)

    val scale by animateFloatAsState(
        targetValue = if (charging) 0.96f else 1f,
        animationSpec = KeepsakeMotion.PressSpring,
        label = "holdDelScale",
    )

    Box(
        modifier = modifier
            .height(50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(KeepsakeRadii.Full)
            .background(c.hueRose.copy(alpha = 0.14f))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (fired) return@awaitEachGesture
                    charging = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val job = scope.launch {
                        try {
                            val remain = ((1f - progress.value) * holdDurationMs).roundToInt().coerceAtLeast(80)
                            progress.animateTo(1f, tween(remain, easing = LinearEasing))
                            if (!fired) {
                                fired = true
                                charging = false
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnConfirmed()
                            }
                        } catch (_: CancellationException) {
                            // 提前松手
                        }
                    }
                    waitForUpOrCancellation()
                    job.cancel()
                    charging = false
                    if (!fired) {
                        scope.launch {
                            val drainMs = (progress.value * 320f).roundToInt().coerceAtLeast(60)
                            progress.animateTo(0f, tween(drainMs, easing = FastOutSlowInEasing))
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val p = progress.value
        if (p > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(p)
                    .fillMaxHeight()
                    .align(Alignment.CenterStart)
                    .background(c.hueRose)
            )
        }
        Text(
            text = if (charging) chargingLabel else idleLabel,
            style = KeepsakeTheme.type.primaryButton,
            color = if (p > 0.45f) c.onDark else c.hueRose,
            maxLines = 1,
        )
    }
}

/** Stringers `blur-scale-modal-dialog` 弹簧入场 + 柔白无边框弹窗容器 */
@Composable
fun KeepsakeBlurScaleDialog(
    onDismissRequest: () -> Unit,
    dismissible: Boolean = true,
    content: @Composable () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        appear.animateTo(1f, KeepsakeMotion.ModalPresent)
    }

    fun rubberBandY(raw: Float): Float {
        if (raw >= 0f) return raw * 0.85f
        val limit = 40f
        val a = abs(raw)
        return -limit * (1f - 1f / (a / limit * 0.55f + 1f))
    }

    Dialog(
        onDismissRequest = { if (dismissible) onDismissRequest() },
        properties = DialogProperties(
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val p = appear.value.coerceIn(0f, 1.15f)
        val dragProg = (dragY.value / 240f).coerceIn(0f, 1f)
        val scale = (0.92f + 0.08f * p) * (1f - 0.05f * dragProg)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.scrim.copy(alpha = (0.36f * p.coerceAtMost(1f) * (1f - 0.45f * dragProg)).coerceIn(0f, 0.45f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = dismissible,
                    onClick = onDismissRequest,
                )
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationY = dragY.value
                        alpha = p.coerceIn(0f, 1f)
                    }
                    .keepsakeShadow(
                        color = c.sheetShadow,
                        cornerRadius = 26.dp,
                        blurRadius = 26.dp,
                        offsetY = 10.dp,
                        fillColor = c.card,
                    )
                    .clip(KeepsakeRadii.Dialog)
                    .background(c.card)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .then(
                        if (dismissible) {
                            Modifier.pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onVerticalDrag = { change, amount ->
                                        change.consume()
                                        scope.launch { dragY.snapTo(rubberBandY(dragY.value + amount)) }
                                    },
                                    onDragEnd = {
                                        if (dragY.value > 110f) onDismissRequest()
                                        else scope.launch { dragY.animateTo(0f, KeepsakeMotion.GentleSpring) }
                                    },
                                    onDragCancel = {
                                        scope.launch { dragY.animateTo(0f, KeepsakeMotion.GentleSpring) }
                                    },
                                )
                            }
                        } else Modifier
                    ),
            ) {
                content()
            }
        }
    }
}

/**
 * 压缩进度与完成动效核心：
 * 长春花紫→柔藕粉柔光圆盘 + 同心脉冲波纹（Stringers concentric-pulse-ring-morph）+ 矢量对勾绘制。
 */
@Composable
fun KeepsakeProgressOrb(
    running: Boolean,
    progress: Float,
    modifier: Modifier = Modifier,
    orbSize: Dp = 128.dp,
) {
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val animProg by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "orbProg",
    )

    val completeWave = remember { Animatable(0f) }
    val checkDraw = remember { Animatable(0f) }
    LaunchedEffect(running) {
        if (!running) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            completeWave.snapTo(0f)
            checkDraw.snapTo(0f)
            launch { completeWave.animateTo(1f, tween(920, easing = LinearEasing)) }
            launch { checkDraw.animateTo(1f, tween(420, delayMillis = 60, easing = FastOutSlowInEasing)) }
        } else {
            completeWave.snapTo(0f)
            checkDraw.snapTo(0f)
        }
    }

    val infinite = rememberInfiniteTransition(label = "orbBreathe")
    val breathe by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )

    Box(modifier = modifier.size(orbSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseR = size.minDimension * 0.36f

            // 运行态呼吸光晕
            if (running) {
                val haloR = baseR * (1.26f + 0.14f * breathe)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.haloLilac.copy(alpha = 0.65f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = haloR,
                    ),
                    radius = haloR,
                    center = Offset(cx, cy),
                )
            } else if (completeWave.value < 0.99f) {
                // 完成瞬间双层三次缓出同心波纹
                listOf(completeWave.value, (completeWave.value - 0.18f).coerceAtLeast(0f)).forEach { wp ->
                    if (wp > 0f && wp < 1f) {
                        val ep = 1f - (1f - wp).pow(3)
                        val rr = baseR * (1.0f + 0.45f * ep)
                        val lw = 3.2.dp.toPx() * (1f - ep) + 0.5.dp.toPx()
                        drawCircle(
                            color = c.paleIris.copy(alpha = 0.55f * (1f - wp).pow(1.6f)),
                            radius = rr,
                            center = Offset(cx, cy),
                            style = Stroke(width = lw),
                        )
                    }
                }
            }

            // 柔紫渐变中心圆盘
            val discR = baseR * (1f + if (running) 0.03f * breathe else 0f)
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(c.washTop, c.washBottom),
                    startY = cy - discR,
                    endY = cy + discR,
                ),
                radius = discR,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = discR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )

            // 完成矢量对勾
            if (!running) {
                val cd = checkDraw.value.coerceIn(0f, 1f)
                if (cd > 0.01f) {
                    val p0 = Offset(cx - 16.dp.toPx(), cy + 1.dp.toPx())
                    val p1 = Offset(cx - 4.dp.toPx(), cy + 13.dp.toPx())
                    val p2 = Offset(cx + 18.dp.toPx(), cy - 11.dp.toPx())
                    val seg1 = (cd / 0.42f).coerceIn(0f, 1f)
                    val seg2 = ((cd - 0.42f) / 0.58f).coerceIn(0f, 1f)
                    val path = Path().apply {
                        moveTo(p0.x, p0.y)
                        lineTo(p0.x + (p1.x - p0.x) * seg1, p0.y + (p1.y - p0.y) * seg1)
                        if (seg2 > 0f) {
                            lineTo(p1.x + (p2.x - p1.x) * seg2, p1.y + (p2.y - p1.y) * seg2)
                        }
                    }
                    drawPath(
                        path = path,
                        color = Color.White,
                        style = Stroke(
                            width = 3.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
        }

        if (running) {
            RollingNumberText(
                text = "${(animProg * 100f).roundToInt()}%",
                style = KeepsakeTheme.type.sideFigure,
                color = c.onDark,
            )
        }
    }
}
