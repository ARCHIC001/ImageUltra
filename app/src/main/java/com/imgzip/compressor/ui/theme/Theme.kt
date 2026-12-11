package com.imgzip.compressor.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Iris Keepsake 集中式设计令牌（严格派生自根目录 DESIGN.md）。
 * 所有色彩、字号、圆角、阴影与动效参数唯一来源，视图层零硬编码色值。
 */
@Immutable
data class KeepsakeColors(
    val isDark: Boolean,
    // Ground & surfaces
    val ground: Color,
    val groundTop: Color,
    val page: Color,
    val card: Color,
    val chip: Color,
    val chipOnGround: Color,
    val hairline: Color,
    val emptyOutline: Color,
    // Text
    val ink: Color,
    val body: Color,
    val grey: Color,
    val faint: Color,
    val slate: Color,
    // Tier 1: Iris (at most one round action per screen)
    val iris: Color,
    val irisTop: Color,
    val paleIris: Color,
    // Tier 2: Periwinkle -> Mauve summary wash
    val washTop: Color,
    val washBottom: Color,
    // Tier 3: Soft content hues
    val hueApricot: Color,
    val hueRose: Color,
    val hueDustyBlue: Color,
    val hueIris: Color,
    val hueTeal: Color,
    val hueNeutral: Color,
    // Halo suggestion card
    val haloPink: Color,
    val haloLilac: Color,
    val haloIce: Color,
    val suggestionStart: Color,
    val suggestionMid: Color,
    val suggestionEnd: Color,
    // Shadows (wide, violet-tinted whispers)
    val cardShadow: Color,
    val controlShadow: Color,
    val washShadow: Color,
    val irisShadow: Color,
    val haloShadow: Color,
    val sheetShadow: Color,
    // Overlays on photography
    val photoPlaceholder: Color,
    val photoPillScrim: Color,
    val onDark: Color,
    val scrim: Color,
)

private val KeepsakeLightRaw = KeepsakeColors(
    isDark = false,
    ground = Color(0xFFF2F0F5),
    groundTop = Color(0xFFF8F3F4),
    page = Color(0xFFFDFCFD),
    card = Color(0xFFFFFFFF),
    chip = Color(0xFFECEAF0),
    chipOnGround = Color(0xFFE4E2EA),
    hairline = Color(0xFFE9E7EC),
    emptyOutline = Color(0xFFDDDAE3),
    ink = Color(0xFF111114),
    body = Color(0xFF1F1F24),
    grey = Color(0xFF8A8A92),
    faint = Color(0xFFB9B8C0),
    slate = Color(0xFF47465E),
    iris = Color(0xFF5E55D6),
    irisTop = Color(0xFF6A61E2),
    paleIris = Color(0xFFA99CF0),
    washTop = Color(0xFF8683BE),
    washBottom = Color(0xFFA183B4),
    hueApricot = Color(0xFFF0A23A),
    hueRose = Color(0xFFEC6F78),
    hueDustyBlue = Color(0xFF5C82C0),
    hueIris = Color(0xFF5E55D6),
    hueTeal = Color(0xFF3FAFB8),
    hueNeutral = Color(0xFF8E8E96),
    haloPink = Color(0xFFF9D5E5),
    haloLilac = Color(0xFFDCD5FB),
    haloIce = Color(0xFFD6E8FB),
    suggestionStart = Color(0xFFEEF3FD),
    suggestionMid = Color(0xFFECE7FD),
    suggestionEnd = Color(0xFFF8E6F2),
    cardShadow = Color(0x123A2E5C),     // rgba(58,46,92,0.07)
    controlShadow = Color(0x1A3A2E5C),  // rgba(58,46,92,0.10)
    washShadow = Color(0x4DA183B4),     // rgba(161,131,180,0.30)
    irisShadow = Color(0x6B5E55D6),     // rgba(94,85,214,0.42)
    haloShadow = Color(0x388C7BE0),     // rgba(140,123,224,0.22)
    sheetShadow = Color(0x245A3E8C),    // rgba(90,62,140,0.14)
    photoPlaceholder = Color(0xFFE7E4EE),
    photoPillScrim = Color(0x9E111114),
    onDark = Color(0xFFFFFFFF),
    scrim = Color(0xFF1A1626),
)

private val KeepsakeDarkRaw = KeepsakeColors(
    isDark = true,
    ground = Color(0xFF0E0D12),
    groundTop = Color(0xFF15121D),
    page = Color(0xFF121117),
    card = Color(0xFF1C1B22),
    chip = Color(0xFF282731),
    chipOnGround = Color(0xFF23222B),
    hairline = Color(0xFF2C2A35),
    emptyOutline = Color(0xFF3C3A47),
    ink = Color(0xFFF4F3F7),
    body = Color(0xFFE2E0EA),
    grey = Color(0xFFA3A2AC),
    faint = Color(0xFF6B6A76),
    slate = Color(0xFFDCD8EE),
    iris = Color(0xFF5E55D6),
    irisTop = Color(0xFF6A61E2),
    paleIris = Color(0xFFA99CF0),
    washTop = Color(0xFF8683BE),
    washBottom = Color(0xFFA183B4),
    hueApricot = Color(0xFFF0A23A),
    hueRose = Color(0xFFEC6F78),
    hueDustyBlue = Color(0xFF7CA0DB),
    hueIris = Color(0xFF8F87EC),
    hueTeal = Color(0xFF58C3CC),
    hueNeutral = Color(0xFFA3A2AC),
    haloPink = Color(0xFF472E42),
    haloLilac = Color(0xFF342D52),
    haloIce = Color(0xFF283A52),
    suggestionStart = Color(0xFF232234),
    suggestionMid = Color(0xFF272238),
    suggestionEnd = Color(0xFF302334),
    cardShadow = Color(0x00000000),     // 暗色卡片无阴影（DESIGN.md §2）
    controlShadow = Color(0x38000000),
    washShadow = Color(0x388683BE),
    irisShadow = Color(0x5C5E55D6),
    haloShadow = Color(0x338C7BE0),
    sheetShadow = Color(0x40000000),
    photoPlaceholder = Color(0xFF26252F),
    photoPillScrim = Color(0xB30E0D12),
    onDark = Color(0xFFFFFFFF),
    scrim = Color(0xFF07060A),
)

/**
 * Iris Keepsake 排版体系：
 * 纯系统无衬线字体（SansSerif），无全大写、无等宽字体、中文标题不加负字距、中文段落 1.5 倍行高。
 */
@Immutable
data class KeepsakeTypography(
    val heroFigure: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 54.sp,
        lineHeight = 56.sp,
        letterSpacing = (-1.2).sp,
        fontFeatureSettings = "tnum",
    ),
    val screenTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 31.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    val sideFigure: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    ),
    val suggestion: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    val groupHead: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
    ),
    val cardTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.5.sp,
        lineHeight = 21.sp,
    ),
    val primaryButton: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 20.sp,
    ),
    val rowLabel: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 21.sp,
    ),
    val rowValue: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    val body: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.5.sp,
    ),
    val sectionLabel: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 19.sp,
    ),
    val unitTitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 18.sp,
    ),
    val unitSub: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    val subtitle: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    val headerDate: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 17.sp,
    ),
    val note: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 17.5.sp,
    ),
    val micro: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
)

object KeepsakeRadii {
    val Thumb = RoundedCornerShape(9.dp)
    val Picture = RoundedCornerShape(13.dp)
    val Tile = RoundedCornerShape(18.dp)
    val Card = RoundedCornerShape(20.dp)
    val Suggestion = RoundedCornerShape(22.dp)
    val Dialog = RoundedCornerShape(26.dp)
    val Sheet = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    val Full = RoundedCornerShape(9999.dp)
}

object KeepsakeSpacing {
    val Side = 16.dp
    val CardGap = 12.dp
    val CardPad = 14.dp
    val PicturePad = 8.dp
    val Control = 38.dp
    val TouchMin = 48.dp
    val FloatCircle = 56.dp
}

/** 轻柔弹簧动效曲线（250–350ms + Stringers 60fps 物理参数） */
object KeepsakeMotion {
    val PressSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 750f)
    val GentleSpring = spring<Float>(dampingRatio = 0.80f, stiffness = 360f)
    val ModalPresent = spring<Float>(dampingRatio = 0.72f, stiffness = 280f)
    val SliderSpring = spring<Float>(dampingRatio = 0.70f, stiffness = 420f)
}

private val LocalKeepsakeColors = staticCompositionLocalOf { KeepsakeLightRaw }
private val LocalKeepsakeType = staticCompositionLocalOf { KeepsakeTypography() }

object KeepsakeTheme {
    val colors: KeepsakeColors
        @Composable
        @ReadOnlyComposable
        get() = LocalKeepsakeColors.current

    val type: KeepsakeTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalKeepsakeType.current
}

@Composable
fun IMGZIPTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) KeepsakeDarkRaw else KeepsakeLightRaw
    val spec = tween<Color>(durationMillis = 280)

    val ground by animateColorAsState(target.ground, spec, label = "ground")
    val groundTop by animateColorAsState(target.groundTop, spec, label = "groundTop")
    val card by animateColorAsState(target.card, spec, label = "card")
    val chip by animateColorAsState(target.chip, spec, label = "chip")
    val chipOnGround by animateColorAsState(target.chipOnGround, spec, label = "chipGround")
    val hairline by animateColorAsState(target.hairline, spec, label = "hairline")
    val ink by animateColorAsState(target.ink, spec, label = "ink")
    val body by animateColorAsState(target.body, spec, label = "body")
    val grey by animateColorAsState(target.grey, spec, label = "grey")
    val faint by animateColorAsState(target.faint, spec, label = "faint")
    val slate by animateColorAsState(target.slate, spec, label = "slate")
    val photoPlaceholder by animateColorAsState(target.photoPlaceholder, spec, label = "placeholder")

    val colors = target.copy(
        ground = ground,
        groundTop = groundTop,
        card = card,
        chip = chip,
        chipOnGround = chipOnGround,
        hairline = hairline,
        ink = ink,
        body = body,
        grey = grey,
        faint = faint,
        slate = slate,
        photoPlaceholder = photoPlaceholder,
    )
    val type = KeepsakeTypography()

    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.iris,
            onPrimary = colors.onDark,
            primaryContainer = colors.chip,
            onPrimaryContainer = colors.ink,
            secondary = colors.paleIris,
            onSecondary = colors.ink,
            background = colors.ground,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            surfaceVariant = colors.chip,
            onSurfaceVariant = colors.grey,
            outline = colors.hairline,
            outlineVariant = colors.hairline,
            error = colors.hueRose,
            onError = colors.onDark,
        )
    } else {
        lightColorScheme(
            primary = colors.iris,
            onPrimary = colors.onDark,
            primaryContainer = colors.chip,
            onPrimaryContainer = colors.ink,
            secondary = colors.paleIris,
            onSecondary = colors.ink,
            background = colors.ground,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            surfaceVariant = colors.chip,
            onSurfaceVariant = colors.grey,
            outline = colors.hairline,
            outlineVariant = colors.hairline,
            error = colors.hueRose,
            onError = colors.onDark,
        )
    }

    val m3Type = Typography(
        headlineMedium = type.screenTitle,
        titleLarge = type.groupHead,
        titleMedium = type.cardTitle,
        bodyMedium = type.body,
        bodySmall = type.note,
        labelLarge = type.primaryButton,
        labelMedium = type.note,
        labelSmall = type.micro,
    )

    CompositionLocalProvider(
        LocalKeepsakeColors provides colors,
        LocalKeepsakeType provides type,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = m3Type,
            content = content,
        )
    }
}

/**
 * 批量时间检测与还原模块专属配色覆盖（青瓷碧色 / 海盐青系），
 * 与主压缩界面的鸢尾紫体系清晰区隔，同时完整保留亮/暗模式一致性。
 */
@Composable
fun TimeRestoreThemeOverride(content: @Composable () -> Unit) {
    val base = KeepsakeTheme.colors
    val overridden = if (base.isDark) {
        base.copy(
            ground = Color(0xFF0C1214),
            groundTop = Color(0xFF101B1E),
            card = Color(0xFF162023),
            chip = Color(0xFF212E32),
            chipOnGround = Color(0xFF1C272A),
            hairline = Color(0xFF263539),
            emptyOutline = Color(0xFF364A50),
            iris = Color(0xFF199FA3),
            irisTop = Color(0xFF26B4B8),
            paleIris = Color(0xFF6BC7C9),
            washTop = Color(0xFF2C7582),
            washBottom = Color(0xFF478B84),
            hueIris = Color(0xFF48BDC1),
            haloPink = Color(0xFF1F3B42),
            haloLilac = Color(0xFF1E4240),
            haloIce = Color(0xFF1E3749),
            suggestionStart = Color(0xFF17272B),
            suggestionMid = Color(0xFF182A2A),
            suggestionEnd = Color(0xFF192730),
            washShadow = Color(0x382C7582),
            irisShadow = Color(0x5C199FA3),
            haloShadow = Color(0x3348BDC1),
        )
    } else {
        base.copy(
            ground = Color(0xFFEDF3F4),
            groundTop = Color(0xFFF3F8F7),
            card = Color(0xFFFFFFFF),
            chip = Color(0xFFE4ECEE),
            chipOnGround = Color(0xFFDCE7EA),
            hairline = Color(0xFFE0EAEC),
            emptyOutline = Color(0xFFCCD9DC),
            iris = Color(0xFF0F8B8D),
            irisTop = Color(0xFF1AA0A3),
            paleIris = Color(0xFF6BC2C4),
            washTop = Color(0xFF3D8A99),
            washBottom = Color(0xFF5FA39B),
            hueIris = Color(0xFF0F8B8D),
            haloPink = Color(0xFFCDECE8),
            haloLilac = Color(0xFFC9E8F2),
            haloIce = Color(0xFFD9F0EA),
            suggestionStart = Color(0xFFECF7F7),
            suggestionMid = Color(0xFFEAF5F9),
            suggestionEnd = Color(0xFFEDF7F3),
            cardShadow = Color(0x12184952),
            controlShadow = Color(0x1A184952),
            washShadow = Color(0x473D8A99),
            irisShadow = Color(0x5C0F8B8D),
            haloShadow = Color(0x333D8A99),
            sheetShadow = Color(0x24184952),
        )
    }
    CompositionLocalProvider(LocalKeepsakeColors provides overridden, content = content)
}
