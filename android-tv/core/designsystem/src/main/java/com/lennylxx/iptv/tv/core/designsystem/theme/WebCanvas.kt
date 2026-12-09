package com.lennylxx.iptv.tv.core.designsystem.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.lennylxx.iptv.tv.core.designsystem.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// The webOS app lays out on a 1920 px wide canvas. These units take its CSS
// px values as written, so every screen can copy them straight from `css/`.
const val WEB_CANVAS_WIDTH_PX = 1920f

/** dp per webOS CSS px: 0.5 on a 960 dp wide TV. */
val LocalWebPx = staticCompositionLocalOf { 0.5f }

val Int.wdp: Dp
    @Composable @ReadOnlyComposable
    get() = (this * LocalWebPx.current).dp

val Float.wdp: Dp
    @Composable @ReadOnlyComposable
    get() = (this * LocalWebPx.current).dp

// Font sizes ignore the system font scale, as the webOS canvas does; the
// app's own Text Size setting scales them instead.
val Int.wsp: TextUnit
    @Composable @ReadOnlyComposable
    get() = (this * LocalWebPx.current * LocalWebTextScale.current / LocalDensity.current.fontScale).sp

val Float.wsp: TextUnit
    @Composable @ReadOnlyComposable
    get() = (this * LocalWebPx.current * LocalWebTextScale.current / LocalDensity.current.fontScale).sp

val LocalWebTextScale = staticCompositionLocalOf { 1f }

// `--catalog-surface|control|focus`: Midnight keeps the original catalog
// colors from main.css, every other theme maps them onto its own palette.
val IptvColors.catalogSurface: Color
    get() = if (id == IptvThemes.DEFAULT_THEME_ID) Color(0xFF14161C) else bgCard

val IptvColors.catalogControl: Color
    get() = if (id == IptvThemes.DEFAULT_THEME_ID) Color(0xFF23262F) else bgTertiary

val IptvColors.catalogFocus: Color
    get() = if (id == IptvThemes.DEFAULT_THEME_ID) Color(0xFF5B8CFF) else accent

/** `--radius` */
const val WEB_RADIUS_PX = 8

/**
 * webOS scrolls a focused element only as far as it takes to show it
 * (`scrollIntoView` nearest). Compose on a TV defaults to a pivot spec that
 * pulls every focused item to a third of the viewport instead.
 */
@OptIn(ExperimentalFoundationApi::class)
val NearestBringIntoViewSpec: BringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailing = offset + size
        return when {
            offset >= 0f && trailing <= containerSize -> 0f
            offset < 0f && trailing > containerSize -> 0f
            abs(offset) < abs(trailing - containerSize) -> offset
            else -> trailing - containerSize
        }
    }
}

// webOS sets `'LG Smart UI', 'Helvetica Neue', Arial`; Liberation Sans keeps
// Arial's metrics, so text wraps where it does on the reference captures.
// Medium (500) falls back to regular and SemiBold/Bold to bold, as a browser
// does with a two-weight family.
val WebFontFamily: FontFamily = FontFamily(
    Font(R.font.liberation_sans_regular, FontWeight.Normal),
    Font(R.font.liberation_sans_bold, FontWeight.Bold),
)

/** `avatarColor()` from src/utils/avatar.ts: hsl(hash % 360, 55%, 45%). */
fun webAvatarColor(name: String): Color {
    var h = 0L
    for (ch in name) h = (h * 31 + ch.code) and 0xFFFFFFFFL
    return Color.hsl((h % 360).toFloat(), 0.55f, 0.45f)
}

/** `firstLetter()` from src/utils/avatar.ts: ASCII digits and punctuation show '#'. */
fun webFirstLetter(name: String): String {
    val c = name.trim().firstOrNull() ?: return "#"
    return when {
        c in 'a'..'z' || c in 'A'..'Z' -> c.uppercase()
        c.code >= 0x80 -> c.uppercase()
        else -> "#"
    }
}

/** `--remote-key-red|green|yellow|blue` */
val RemoteKeyRed = Color(0xFFE74C3C)
val RemoteKeyGreen = Color(0xFF2ECC71)
val RemoteKeyYellow = Color(0xFFF1C40F)
val RemoteKeyBlue = Color(0xFF3498DB)
