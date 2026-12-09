package com.lennylxx.iptv.tv.core.designsystem.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The webOS icons (`src/components/icons.ts`), path for path, on their 24×24
 * viewBox. Tint them with `Icon(tint = ...)`, as `currentColor` does there.
 */
object WebIcons {
    val Play: ImageVector = filled("Play", "M8 5v14l11-7z")
    val Pause: ImageVector = filled("Pause", "M6 5h4v14H6zM14 5h4v14h-4z")
    val Check: ImageVector = stroked("Check", 2.5f, "M5 13l4 4L19 7")
    val Remove: ImageVector = stroked("Remove", 2.2f, circle(12f, 12f, 8.5f) + "M8.5 12h7")
    val Hide: ImageVector = stroked(
        "Hide", 2f,
        "M3 3l18 18M10.6 10.6a2 2 0 0 0 2.8 2.8M9.9 5.2A9.6 9.6 0 0 1 12 5c5 0 8.6 4.2 9.6 7a13 13 0 0 1-2.8 3.9" +
            "M6.6 6.6A13 13 0 0 0 2.4 12c1 2.8 4.6 7 9.6 7a9.4 9.4 0 0 0 4.4-1.1",
    )
    val Show: ImageVector = stroked(
        "Show", 2f,
        "M2.4 12C3.4 9.2 7 5 12 5s8.6 4.2 9.6 7c-1 2.8-4.6 7-9.6 7s-8.6-4.2-9.6-7z" + circle(12f, 12f, 3f),
    )
    val ChevronRight: ImageVector = stroked("ChevronRight", 2.4f, "m9 5 7 7-7 7")
    val Star: ImageVector = filled("Star", "M12 2l3.1 6.3 6.9 1-5 4.9 1.2 6.8-6.2-3.2L5.8 21 7 14.2 2 9.3l6.9-1z")
    val Warning: ImageVector = stroked("Warning", 2f, "M12 3.5 2.5 20h19zM12 10v4.5M12 17.5h.01")
    val PlayerSettings: ImageVector = stroked(
        "PlayerSettings", 2f,
        "M4 7h10M18 7h2M4 17h2M10 17h10" + circle(16f, 7f, 2f) + circle(8f, 17f, 2f),
    )

    // Player OSD and settings panel (src/components/icons.ts).
    val SkipIntro: ImageVector = filled("SkipIntro", "M6 18l8.5-6L6 6v12zm2-8.14L11.03 12 8 14.14V9.86zM16 6h2v12h-2z")
    val Resync: ImageVector = filled(
        "Resync",
        "M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46A7.93 7.93 0 0 0 20 12c0-4.42-3.58-8-8-8z" +
            "m0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74A7.93 7.93 0 0 0 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z",
    )
    val Speed: ImageVector = filled(
        "Speed",
        "m20.38 8.57-1.23 1.85a8 8 0 0 1-.22 7.58H5.07A8 8 0 0 1 15.58 6.85l1.85-1.23A10 10 0 0 0 3.35 19a2 2 0 0 0 1.72 1h13.85" +
            "a2 2 0 0 0 1.74-1 10 10 0 0 0-.27-10.44zm-9.79 6.84a2 2 0 0 0 2.83 0l5.66-8.49-8.49 5.66a2 2 0 0 0 0 2.83z",
    )
    val Audio: ImageVector = filled("Audio", "M21 2v13a3.2 3.2 0 1 1-1.8-2.88V6.4l-8.4 1.9V17.5a3.2 3.2 0 1 1-1.8-2.88V4.6z")
    val Subtitle: ImageVector = filled(
        "Subtitle",
        "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zm2 7v2h6v-2H6zm8 0v2h4v-2h-4zM6 8v2h4V8H6zm6 0v2h6V8h-6z",
    )
    val Aspect: ImageVector = builder("Aspect").addPath(
        pathData = addPathNodes(
            "M4 4.5h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2zM4 6.5v11h16v-11zM6 8.5h5v2H8v3H6zM18 15.5h-5v-2h3v-3h2z",
        ),
        fill = SolidColor(Color.Black),
        pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd,
    ).build()
    val ChevronLeft: ImageVector = stroked("ChevronLeft", 2.5f, "M15 5 8 12l7 7")

    val Trash: ImageVector = builder("Trash").addPath(
        pathData = addPathNodes(
            "M9.5 2h5a1 1 0 0 1 1 1v1H20a1 1 0 0 1 1 1v1a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1h4.5V3a1 1 0 0 1 1-1z" +
                "M5 8.5h14l-.9 11.1A2.5 2.5 0 0 1 15.6 22H8.4a2.5 2.5 0 0 1-2.5-2.4L5 8.5zm4.1 3v7h1.8v-7H9.1zm4 0v7h1.8v-7h-1.8z",
        ),
        fill = SolidColor(Color.Black),
        pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd,
    ).build()
    val Filter: ImageVector = stroked("Filter", 2f, "M4 7L20 7M7 12L17 12M10 17L14 17")
    val Search: ImageVector = stroked("Search", 2f, circle(11f, 11f, 7f) + "M16.5 16.5L21 21")
    val SeeAll: ImageVector = filled(
        "SeeAll",
        "M5.5 4h4a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-4A1.5 1.5 0 0 1 4 9.5v-4A1.5 1.5 0 0 1 5.5 4z" +
            "M14.5 4h4a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-4A1.5 1.5 0 0 1 13 9.5v-4A1.5 1.5 0 0 1 14.5 4z" +
            "M5.5 13h4a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-4A1.5 1.5 0 0 1 4 18.5v-4A1.5 1.5 0 0 1 5.5 13z" +
            "M14.5 13h4a1.5 1.5 0 0 1 1.5 1.5v4a1.5 1.5 0 0 1-1.5 1.5h-4a1.5 1.5 0 0 1-1.5-1.5v-4a1.5 1.5 0 0 1 1.5-1.5z",
    )

    // Section menu icons (SECTION_ICONS in src/components/tab-bar.ts).
    val SectionHome: ImageVector = stroked("SectionHome", 2f, "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")
    val SectionMovies: ImageVector = stroked(
        "SectionMovies", 2f,
        rect(3f, 3f, 18f, 18f, 2f) + "M7 3v18M17 3v18M3 8h4M3 16h4M17 8h4M17 16h4",
    )
    val SectionSeries: ImageVector = stroked("SectionSeries", 2f, rect(2f, 7f, 20f, 14f, 2f) + "M6 3h12")
    val SectionLive: ImageVector = stroked("SectionLive", 2f, rect(3f, 7f, 18f, 13f, 2f) + "M8 3l4 4 4-4")
    val SectionGuide: ImageVector = stroked("SectionGuide", 2f, rect(3f, 5f, 18f, 16f, 2f) + "M3 10h18M8 3v4M16 3v4")
    val SectionSettings: ImageVector = PlayerSettings
    val SectionSearch: ImageVector = stroked("SectionSearch", 2f, circle(11f, 11f, 7f) + "M20 20l-4-4")
    val Unlock: ImageVector = stroked("Unlock", 2f, rect(5f, 10f, 14f, 11f, 2f) + "M8 10V7a4 4 0 0 1 7.75-1.4")
    val Lock: ImageVector = stroked("Lock", 1.8f, rect(5f, 10f, 14f, 11f, 2f) + "M8 10V7a4 4 0 0 1 8 0v3")
    val Download: ImageVector = filled("Download", "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z")
    val ChevronUp: ImageVector = stroked("ChevronUp", 2.2f, "m6 15 6-6 6 6")
    val ChevronDown: ImageVector = stroked("ChevronDown", 2.2f, "m6 9 6 6 6-6")

    // Settings sidebar categories and navigation hints (src/components/icons.ts).
    val SettingsGlobe: ImageVector = stroked(
        "SettingsGlobe", 1.8f,
        circle(12f, 12f, 9f) +
            "M4.2 8.5c2.2 1.1 4.9 1.7 7.8 1.7s5.6-.6 7.8-1.7M4.2 15.5c2.2-1.1 4.9-1.7 7.8-1.7s5.6.6 7.8 1.7" +
            "M12 3c2.4 2.5 3.6 5.5 3.6 9s-1.2 6.5-3.6 9c-2.4-2.5-3.6-5.5-3.6-9S9.6 5.5 12 3z",
    )
    val SettingsSources: ImageVector = stroked(
        "SettingsSources", 1.8f,
        rect(3f, 4f, 18f, 6f, 1f) + rect(3f, 14f, 18f, 6f, 1f) + "M7 7h.01M7 17h.01",
    )
    val SettingsGuide: ImageVector = stroked(
        "SettingsGuide", 1.8f,
        rect(3f, 5f, 18f, 16f, 1f) + "M3 9h18M8 3v4M16 3v4M7 13h3M14 13h3M7 17h3",
    )
    val SettingsAppearance: ImageVector = stroked(
        "SettingsAppearance", 1.8f,
        circle(12f, 12f, 4f) + "M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9 7 7M17 17l2.1 2.1M19.1 4.9 17 7M7 17l-2.1 2.1",
    )
    val SettingsPlayback: ImageVector = stroked("SettingsPlayback", 1.8f, "m8 5 11 7-11 7z")
    val SettingsCaptions: ImageVector = stroked(
        "SettingsCaptions", 1.8f,
        rect(2f, 4f, 20f, 16f, 2f) + "M5 14h6M14 14h5M5 17h4M12 17h7",
    )
    val SettingsDatabase: ImageVector = stroked(
        "SettingsDatabase", 1.8f,
        "M4 5a8 3 0 1 0 16 0a8 3 0 1 0 -16 0zM4 5v6c0 1.7 3.6 3 8 3s8-1.3 8-3V5M4 11v6c0 1.7 3.6 3 8 3s8-1.3 8-3v-6",
    )
    val SettingsAdvanced: ImageVector = stroked(
        "SettingsAdvanced", 1.8f,
        "M4 7h10M18 7h2M4 17h2M10 17h10" + circle(16f, 7f, 2f) + circle(8f, 17f, 2f),
    )
    val NavVertical: ImageVector = stroked("NavVertical", 2f, "m8 9 4-4 4 4M8 15l4 4 4-4")
    val NavHorizontal: ImageVector = stroked("NavHorizontal", 2f, "m9 8-4 4 4 4M15 8l4 4-4 4")

    private const val WATCHLIST_PATH = "M6 3h12a1 1 0 0 1 1 1v17l-7-4-7 4V4a1 1 0 0 1 1-1z"
    val WatchlistSet: ImageVector = filled("WatchlistSet", WATCHLIST_PATH)
    val WatchlistUnset: ImageVector = stroked("WatchlistUnset", 2f, WATCHLIST_PATH)

    fun watchlist(active: Boolean): ImageVector = if (active) WatchlistSet else WatchlistUnset

    // An SVG <circle> as path data.
    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    // An SVG <rect> with rounded corners as path data.
    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
        "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}" +
            "h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

    private fun builder(name: String) = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )

    private fun filled(name: String, d: String): ImageVector =
        builder(name).addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black)).build()

    private fun stroked(name: String, width: Float, d: String): ImageVector =
        builder(name).addPath(
            pathData = addPathNodes(d),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
