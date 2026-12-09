package com.lennylxx.iptv.tv.feature.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.lennylxx.iptv.tv.core.designsystem.components.WebIcons
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalIptvColors
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.designsystem.theme.wsp

internal fun ratingScore(raw: String?): String? =
    raw?.trim()?.takeIf { it.toDoubleOrNull()?.let { score -> score > 0 && score <= 10 } == true }

@Composable
internal fun CatalogRatingBadge(imdbRating: String?, providerRating: String?, modifier: Modifier = Modifier) {
    val imdb = ratingScore(imdbRating)
    val score = imdb ?: ratingScore(providerRating) ?: return
    val colors = LocalIptvColors.current

    Row(
        modifier = modifier.clip(RoundedCornerShape(6.wdp)).background(colors.bgPrimary)
            .padding(horizontal = 8.wdp, vertical = 4.wdp),
        horizontalArrangement = Arrangement.spacedBy(6.wdp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(WebIcons.Star, contentDescription = null, tint = colors.warning, modifier = Modifier.size(19.wdp))
        Text(
            if (imdb != null) "IMDb $score" else score,
            color = colors.textPrimary,
            fontSize = 18.wsp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CatalogDetailMetadata(meta: String, imdbRating: String?, providerRating: String?) {
    if (meta.isBlank() && ratingScore(imdbRating) == null && ratingScore(providerRating) == null) return
    FlowRow(
        modifier = Modifier.padding(bottom = 24.wdp),
        horizontalArrangement = Arrangement.spacedBy(12.wdp),
        verticalArrangement = Arrangement.spacedBy(6.wdp),
    ) {
        if (meta.isNotBlank()) {
            Text(
                meta, color = LocalIptvColors.current.textSecondary, fontSize = 24.wsp,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        CatalogRatingBadge(imdbRating, providerRating, Modifier.align(Alignment.CenterVertically))
    }
}
