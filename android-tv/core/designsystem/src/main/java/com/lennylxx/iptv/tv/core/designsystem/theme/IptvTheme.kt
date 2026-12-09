package com.lennylxx.iptv.tv.core.designsystem.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lennylxx.iptv.tv.core.model.AnimationMode
import com.lennylxx.iptv.tv.core.model.OverlayStyle

@Immutable
data class IptvColors(
    val id: String,
    val displayName: String,
    val isLight: Boolean,
    val bgPrimary: Color,
    val bgSecondary: Color,
    val bgTertiary: Color,
    val bgCard: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentDim: Color,
    val catalogSortSelectedBg: Color,
    val accentGlow: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val border: Color,
    val heroScrim: Color,
    val scrollbarThumb: Color,
)

@Immutable
data class IptvTypography(
    val displayLarge: TextStyle,
    val headlineMedium: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
)

@Immutable
data class OverlayColors(
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val scrimStart: Color,
    val scrimEnd: Color,
)

/**
 * Exact 1:1 port of the 15 color themes in `css/themes.css` and `src/config/themes.ts`.
 */
object IptvThemes {
    const val DEFAULT_THEME_ID = "midnight"
    val SUPPORTED_TEXT_SIZES: List<Int> = listOf(80, 90, 100, 110, 120, 130, 140, 150)

    val Midnight = IptvColors(
        id = "midnight",
        displayName = "Midnight",
        isLight = false,
        bgPrimary = Color(0xFF0A0A0F),
        bgSecondary = Color(0xFF12121A),
        bgTertiary = Color(0xFF1A1A2E),
        bgCard = Color(0xFF16213E),
        textPrimary = Color(0xFFE8E8E8),
        textSecondary = Color(0xFFA0A0B0),
        textMuted = Color(0xFF666680),
        accent = Color(0xFF00D4FF),
        accentDim = Color(0xFF0088AA),
        catalogSortSelectedBg = Color(0xFF007E9E),
        accentGlow = Color(0x4D00D4FF),
        danger = Color(0xFFFF4757),
        success = Color(0xFF2ED573),
        warning = Color(0xFFFFA502),
        border = Color(0xFF2A2A3E),
        heroScrim = Color(0xFF0A0A0F),
        scrollbarThumb = Color(0xFF666680),
    )

    val Ember = IptvColors(
        id = "ember",
        displayName = "Ember",
        isLight = false,
        bgPrimary = Color(0xFF14110F),
        bgSecondary = Color(0xFF1C1815),
        bgTertiary = Color(0xFF241E19),
        bgCard = Color(0xFF26201B),
        textPrimary = Color(0xFFF0E9E2),
        textSecondary = Color(0xFFC2B6AA),
        textMuted = Color(0xFF7A6F64),
        accent = Color(0xFFFF8C42),
        accentDim = Color(0xFFB35A1E),
        catalogSortSelectedBg = Color(0xFFB35A1E),
        accentGlow = Color(0x4DFF8C42),
        danger = Color(0xFFFF5A5F),
        success = Color(0xFF4CD07D),
        warning = Color(0xFFFFB703),
        border = Color(0xFF362E27),
        heroScrim = Color(0xFF14110F),
        scrollbarThumb = Color(0xFF7A6F64),
    )

    val Emerald = IptvColors(
        id = "emerald",
        displayName = "Emerald",
        isLight = false,
        bgPrimary = Color(0xFF0A1410),
        bgSecondary = Color(0xFF0F1C17),
        bgTertiary = Color(0xFF12241D),
        bgCard = Color(0xFF14261F),
        textPrimary = Color(0xFFE6EFE9),
        textSecondary = Color(0xFFA8C2B5),
        textMuted = Color(0xFF5F7A6D),
        accent = Color(0xFF35E0C5),
        accentDim = Color(0xFF1C9A86),
        catalogSortSelectedBg = Color(0xFF188372),
        accentGlow = Color(0x4D35E0C5),
        danger = Color(0xFFFF6B6B),
        success = Color(0xFF4CD07D),
        warning = Color(0xFFFFCF56),
        border = Color(0xFF21362D),
        heroScrim = Color(0xFF0A1410),
        scrollbarThumb = Color(0xFF5F7A6D),
    )

    val Amethyst = IptvColors(
        id = "amethyst",
        displayName = "Amethyst",
        isLight = false,
        bgPrimary = Color(0xFF100A1A),
        bgSecondary = Color(0xFF170F26),
        bgTertiary = Color(0xFF1B1230),
        bgCard = Color(0xFF1F1533),
        textPrimary = Color(0xFFECE6F5),
        textSecondary = Color(0xFFB8AACC),
        textMuted = Color(0xFF6F6188),
        accent = Color(0xFFB06CFF),
        accentDim = Color(0xFF7A3FD0),
        catalogSortSelectedBg = Color(0xFF7A3FD0),
        accentGlow = Color(0x4DB06CFF),
        danger = Color(0xFFFF5470),
        success = Color(0xFF4CD07D),
        warning = Color(0xFFFFB020),
        border = Color(0xFF2C2140),
        heroScrim = Color(0xFF100A1A),
        scrollbarThumb = Color(0xFF6F6188),
    )

    val Daylight = IptvColors(
        id = "daylight",
        displayName = "Daylight",
        isLight = true,
        bgPrimary = Color(0xFFF6F7F9),
        bgSecondary = Color(0xFFECEEF2),
        bgTertiary = Color(0xFFE2E6EC),
        bgCard = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF1F2430),
        textSecondary = Color(0xFF4A5160),
        textMuted = Color(0xFF8A91A0),
        accent = Color(0xFF2F6BFF),
        accentDim = Color(0xFF1F57E6),
        catalogSortSelectedBg = Color(0xFF1F57E6),
        accentGlow = Color(0x382F6BFF),
        danger = Color(0xFFE5484D),
        success = Color(0xFF2EA043),
        warning = Color(0xFFD9820B),
        border = Color(0xFFDFE3EA),
        heroScrim = Color(0xFFF6F7F9),
        scrollbarThumb = Color(0xFFAFB5C0),
    )

    val PlumNight = IptvColors(
        id = "plum-night",
        displayName = "Plum Night",
        isLight = false,
        bgPrimary = Color(0xFF282A36),
        bgSecondary = Color(0xFF21222C),
        bgTertiary = Color(0xFF2D2F3C),
        bgCard = Color(0xFF343746),
        textPrimary = Color(0xFFF8F8F2),
        textSecondary = Color(0xFFC8C8C2),
        textMuted = Color(0xFF6272A4),
        accent = Color(0xFFBD93F9),
        accentDim = Color(0xFF7D5BBE),
        catalogSortSelectedBg = Color(0xFF7D5BBE),
        accentGlow = Color(0x4DBD93F9),
        danger = Color(0xFFFF5555),
        success = Color(0xFF50FA7B),
        warning = Color(0xFFF1FA8C),
        border = Color(0xFF44475A),
        heroScrim = Color(0xFF282A36),
        scrollbarThumb = Color(0xFF6272A4),
    )

    val Arctic = IptvColors(
        id = "arctic",
        displayName = "Arctic",
        isLight = false,
        bgPrimary = Color(0xFF2E3440),
        bgSecondary = Color(0xFF272C36),
        bgTertiary = Color(0xFF353B48),
        bgCard = Color(0xFF3B4252),
        textPrimary = Color(0xFFECEFF4),
        textSecondary = Color(0xFFD8DEE9),
        textMuted = Color(0xFF7B88A1),
        accent = Color(0xFF88C0D0),
        accentDim = Color(0xFF5E81AC),
        catalogSortSelectedBg = Color(0xFF56779E),
        accentGlow = Color(0x4D88C0D0),
        danger = Color(0xFFBF616A),
        success = Color(0xFFA3BE8C),
        warning = Color(0xFFEBCB8B),
        border = Color(0xFF434C5E),
        heroScrim = Color(0xFF2E3440),
        scrollbarThumb = Color(0xFF7B88A1),
    )

    val OceanDark = IptvColors(
        id = "ocean-dark",
        displayName = "Ocean Dark",
        isLight = false,
        bgPrimary = Color(0xFF002B36),
        bgSecondary = Color(0xFF00252E),
        bgTertiary = Color(0xFF052F39),
        bgCard = Color(0xFF073642),
        textPrimary = Color(0xFF93A1A1),
        textSecondary = Color(0xFF839496),
        textMuted = Color(0xFF586E75),
        accent = Color(0xFF268BD2),
        accentDim = Color(0xFF1A6699),
        catalogSortSelectedBg = Color(0xFF1A6699),
        accentGlow = Color(0x4D268BD2),
        danger = Color(0xFFDC322F),
        success = Color(0xFF859900),
        warning = Color(0xFFB58900),
        border = Color(0xFF0E4B59),
        heroScrim = Color(0xFF002B36),
        scrollbarThumb = Color(0xFF586E75),
    )

    val VintageAmber = IptvColors(
        id = "vintage-amber",
        displayName = "Vintage Amber",
        isLight = false,
        bgPrimary = Color(0xFF282828),
        bgSecondary = Color(0xFF1D2021),
        bgTertiary = Color(0xFF32302F),
        bgCard = Color(0xFF3C3836),
        textPrimary = Color(0xFFEBDBB2),
        textSecondary = Color(0xFFD5C4A1),
        textMuted = Color(0xFF928374),
        accent = Color(0xFFFE8019),
        accentDim = Color(0xFFD65D0E),
        catalogSortSelectedBg = Color(0xFFC1540D),
        accentGlow = Color(0x4DFE8019),
        danger = Color(0xFFFB4934),
        success = Color(0xFFB8BB26),
        warning = Color(0xFFFABD2F),
        border = Color(0xFF504945),
        heroScrim = Color(0xFF282828),
        scrollbarThumb = Color(0xFF928374),
    )

    val PastelMocha = IptvColors(
        id = "pastel-mocha",
        displayName = "Pastel Mocha",
        isLight = false,
        bgPrimary = Color(0xFF1E1E2E),
        bgSecondary = Color(0xFF181825),
        bgTertiary = Color(0xFF292C3C),
        bgCard = Color(0xFF313244),
        textPrimary = Color(0xFFCDD6F4),
        textSecondary = Color(0xFFBAC2DE),
        textMuted = Color(0xFF6C7086),
        accent = Color(0xFFCBA6F7),
        accentDim = Color(0xFF7847D1),
        catalogSortSelectedBg = Color(0xFF7847D1),
        accentGlow = Color(0x4DCBA6F7),
        danger = Color(0xFFF38BA8),
        success = Color(0xFFA6E3A1),
        warning = Color(0xFFF9E2AF),
        border = Color(0xFF45475A),
        heroScrim = Color(0xFF1E1E2E),
        scrollbarThumb = Color(0xFF6C7086),
    )

    val NeonNight = IptvColors(
        id = "neon-night",
        displayName = "Neon Night",
        isLight = false,
        bgPrimary = Color(0xFF1A1B26),
        bgSecondary = Color(0xFF16161E),
        bgTertiary = Color(0xFF1F2233),
        bgCard = Color(0xFF24283B),
        textPrimary = Color(0xFFC0CAF5),
        textSecondary = Color(0xFFA9B1D6),
        textMuted = Color(0xFF565F89),
        accent = Color(0xFF7AA2F7),
        accentDim = Color(0xFF3D59A1),
        catalogSortSelectedBg = Color(0xFF3D59A1),
        accentGlow = Color(0x4D7AA2F7),
        danger = Color(0xFFF7768E),
        success = Color(0xFF9ECE6A),
        warning = Color(0xFFE0AF68),
        border = Color(0xFF292E42),
        heroScrim = Color(0xFF1A1B26),
        scrollbarThumb = Color(0xFF565F89),
    )

    val PastelLatte = IptvColors(
        id = "pastel-latte",
        displayName = "Pastel Latte",
        isLight = true,
        bgPrimary = Color(0xFFEFF1F5),
        bgSecondary = Color(0xFFE6E9EF),
        bgTertiary = Color(0xFFDCE0E8),
        bgCard = Color(0xFFFFFFFF),
        textPrimary = Color(0xFF4C4F69),
        textSecondary = Color(0xFF5C5F77),
        textMuted = Color(0xFF8C8FA1),
        accent = Color(0xFF8839EF),
        accentDim = Color(0xFF7A2FD8),
        catalogSortSelectedBg = Color(0xFF7A2FD8),
        accentGlow = Color(0x388839EF),
        danger = Color(0xFFD20F39),
        success = Color(0xFF40A02B),
        warning = Color(0xFFDF8E1D),
        border = Color(0xFFCCD0DA),
        heroScrim = Color(0xFFEFF1F5),
        scrollbarThumb = Color(0xFFA9ADBA),
    )

    val PaperLight = IptvColors(
        id = "paper-light",
        displayName = "Paper Light",
        isLight = true,
        bgPrimary = Color(0xFFFDF6E3),
        bgSecondary = Color(0xFFEEE8D5),
        bgTertiary = Color(0xFFE6DFC8),
        bgCard = Color(0xFFFDF6E3),
        textPrimary = Color(0xFF586E75),
        textSecondary = Color(0xFF657B83),
        textMuted = Color(0xFF93A1A1),
        accent = Color(0xFF268BD2),
        accentDim = Color(0xFF1A6699),
        catalogSortSelectedBg = Color(0xFF1A6699),
        accentGlow = Color(0x38268BD2),
        danger = Color(0xFFDC322F),
        success = Color(0xFF859900),
        warning = Color(0xFFB58900),
        border = Color(0xFFDED8C5),
        heroScrim = Color(0xFFFDF6E3),
        scrollbarThumb = Color(0xFFB0B3A9),
    )

    val Burgundy = IptvColors(
        id = "burgundy",
        displayName = "Burgundy",
        isLight = false,
        bgPrimary = Color(0xFF140B10),
        bgSecondary = Color(0xFF1D0E15),
        bgTertiary = Color(0xFF29131C),
        bgCard = Color(0xFF351923),
        textPrimary = Color(0xFFF6E9EB),
        textSecondary = Color(0xFFCEB5BB),
        textMuted = Color(0xFF8C6D76),
        accent = Color(0xFFC67883),
        accentDim = Color(0xFF914452),
        catalogSortSelectedBg = Color(0xFF914452),
        accentGlow = Color(0x4DC67883),
        danger = Color(0xFFF05B6E),
        success = Color(0xFF6FBA8C),
        warning = Color(0xFFD6A65D),
        border = Color(0xFF4A2732),
        heroScrim = Color(0xFF140B10),
        scrollbarThumb = Color(0xFF8C6D76),
    )

    val CobaltSlate = IptvColors(
        id = "cobalt-slate",
        displayName = "Cobalt Slate",
        isLight = false,
        bgPrimary = Color(0xFF282C34),
        bgSecondary = Color(0xFF21252B),
        bgTertiary = Color(0xFF2C313A),
        bgCard = Color(0xFF3A3F4B),
        textPrimary = Color(0xFFABB2BF),
        textSecondary = Color(0xFF9DA5B4),
        textMuted = Color(0xFF5C6370),
        accent = Color(0xFF61AFEF),
        accentDim = Color(0xFF3E8ED0),
        catalogSortSelectedBg = Color(0xFF3579B1),
        accentGlow = Color(0x4D61AFEF),
        danger = Color(0xFFE06C75),
        success = Color(0xFF98C379),
        warning = Color(0xFFE5C07B),
        border = Color(0xFF3E4451),
        heroScrim = Color(0xFF282C34),
        scrollbarThumb = Color(0xFF5C6370),
    )

    val all: List<IptvColors> = listOf(
        Midnight,
        Ember,
        Emerald,
        Amethyst,
        Daylight,
        PlumNight,
        Arctic,
        OceanDark,
        VintageAmber,
        PastelMocha,
        NeonNight,
        PastelLatte,
        PaperLight,
        Burgundy,
        CobaltSlate,
    )

    private val byId: Map<String, IptvColors> = all.associateBy { it.id }

    fun byId(id: String?): IptvColors = byId[id] ?: Midnight

    fun isValidTheme(id: String?): Boolean = id != null && id in byId

    fun normalizeTextSize(percent: Int): Int =
        if (percent in SUPPORTED_TEXT_SIZES) percent else 100

    fun overlayColorsFor(style: OverlayStyle): OverlayColors = when (style) {
        OverlayStyle.DARK -> OverlayColors(
            surface = Color(0xCC0D0E16),
            surfaceElevated = Color(0xE6151724),
            border = Color(0x33FFFFFF),
            textPrimary = Color(0xFFF4F6FA),
            textSecondary = Color(0xFFB8C0D0),
            scrimStart = Color(0x00000000),
            scrimEnd = Color(0xE605060A),
        )
        OverlayStyle.FROSTED -> OverlayColors(
            surface = Color(0xD9F0F3F8),
            surfaceElevated = Color(0xEBF7F9FC),
            border = Color(0x331F2430),
            textPrimary = Color(0xFF151924),
            textSecondary = Color(0xFF475066),
            scrimStart = Color(0x00FFFFFF),
            scrimEnd = Color(0xD9E6ECF5),
        )
    }

    fun typographyFor(textSizePercent: Int): IptvTypography {
        val scale = normalizeTextSize(textSizePercent) / 100f
        return IptvTypography(
            displayLarge = TextStyle(fontSize = (32f * scale).sp, fontWeight = FontWeight.Bold, lineHeight = (38f * scale).sp),
            headlineMedium = TextStyle(fontSize = (24f * scale).sp, fontWeight = FontWeight.SemiBold, lineHeight = (30f * scale).sp),
            titleLarge = TextStyle(fontSize = (20f * scale).sp, fontWeight = FontWeight.SemiBold, lineHeight = (26f * scale).sp),
            titleMedium = TextStyle(fontSize = (17f * scale).sp, fontWeight = FontWeight.Medium, lineHeight = (22f * scale).sp),
            bodyLarge = TextStyle(fontSize = (16f * scale).sp, fontWeight = FontWeight.Normal, lineHeight = (22f * scale).sp),
            bodyMedium = TextStyle(fontSize = (14f * scale).sp, fontWeight = FontWeight.Normal, lineHeight = (19f * scale).sp),
            labelLarge = TextStyle(fontSize = (14f * scale).sp, fontWeight = FontWeight.SemiBold, lineHeight = (18f * scale).sp),
            labelMedium = TextStyle(fontSize = (12f * scale).sp, fontWeight = FontWeight.Medium, lineHeight = (16f * scale).sp),
            labelSmall = TextStyle(fontSize = (11f * scale).sp, fontWeight = FontWeight.Medium, lineHeight = (14f * scale).sp),
        )
    }
}

val LocalIptvColors = staticCompositionLocalOf { IptvThemes.Midnight }
val LocalIptvTypography = staticCompositionLocalOf { IptvThemes.typographyFor(100) }
val LocalOverlayStyle = staticCompositionLocalOf { OverlayStyle.DARK }
val LocalOverlayColors = staticCompositionLocalOf { IptvThemes.overlayColorsFor(OverlayStyle.DARK) }
val LocalAnimationMode = staticCompositionLocalOf { AnimationMode.FULL }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IptvTheme(
    themeId: String = IptvThemes.DEFAULT_THEME_ID,
    overlayStyle: OverlayStyle = OverlayStyle.DARK,
    textSizePercent: Int = 100,
    animationMode: AnimationMode = AnimationMode.FULL,
    content: @Composable () -> Unit,
) {
    val colors = IptvThemes.byId(themeId)
    val typography = IptvThemes.typographyFor(textSizePercent)
    val overlayColors = IptvThemes.overlayColorsFor(overlayStyle)

    val materialScheme = if (colors.isLight) {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = Color.White,
            secondary = colors.accentDim,
            background = colors.bgPrimary,
            onBackground = colors.textPrimary,
            surface = colors.bgCard,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.bgSecondary,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.border,
            error = colors.danger,
        )
    } else {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.bgPrimary,
            secondary = colors.accentDim,
            background = colors.bgPrimary,
            onBackground = colors.textPrimary,
            surface = colors.bgCard,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.bgSecondary,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.border,
            error = colors.danger,
        )
    }

    val webPx = LocalConfiguration.current.screenWidthDp / WEB_CANVAS_WIDTH_PX
    CompositionLocalProvider(
        LocalWebPx provides webPx,
        LocalIptvColors provides colors,
        LocalIptvTypography provides typography,
        LocalOverlayStyle provides overlayStyle,
        LocalOverlayColors provides overlayColors,
        LocalAnimationMode provides animationMode,
    ) {
        MaterialTheme(colorScheme = materialScheme) {
            // webOS text inherits `body { line-height: 1.4 }` with no tracking, the
            // half-leading split above and below; Material's body style would add
            // 0.5 sp tracking and a fixed 24 sp line.
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides NearestBringIntoViewSpec,
                LocalTextStyle provides LocalTextStyle.current.copy(
                    fontFamily = WebFontFamily,
                    letterSpacing = 0.sp,
                    lineHeight = 1.4.em,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                content = content,
            )
        }
    }
}
