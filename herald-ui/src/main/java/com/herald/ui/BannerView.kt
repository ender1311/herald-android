package com.herald.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.herald.sdk.Banner
import com.herald.sdk.Herald

/**
 * The banner Herald picked for this person in [placement] (a key from Settings › Placements, such as `"home_top"`),
 * or nothing at all (zero size) when there is none. [height] is the slot's height while a banner shows; null sizes it
 * to the content.
 *
 * It logs an impression when it appears (once per banner per session) and a click when tapped; the click then goes
 * to [onClick], which by default opens the banner's url with `Herald.openUrl`. Colors and text styles come from
 * [LocalHeraldTheme], so it follows dark mode and the font scale; TalkBack reads it as one button. Same as iOS.
 */
@Composable
fun BannerView(
    placement: String,
    modifier: Modifier = Modifier,
    height: Dp? = null,
    onClick: (Banner) -> Unit = { banner -> banner.url?.let(Herald::openUrl) },
) {
    Herald.banners.collectAsState().value // recomposes when banners change
    val banner = Herald.banner(placement) ?: return
    LaunchedEffect(banner.id) { Herald.logImpression(banner) }
    BannerContent(banner, if (height != null) modifier.height(height) else modifier) {
        Herald.logClick(banner)
        onClick(banner)
    }
}

/**
 * Herald's default banner layout: the image alone when there is no text, else a leading square image, the title and
 * body, and a trailing button. A button when the banner has a url.
 */
@Composable
internal fun BannerContent(banner: Banner, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val theme = LocalHeraldTheme.current
    val colors = theme.colors()
    val shape = RoundedCornerShape(theme.cornerRadius)
    val frame = modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(shape)
        .background(colors.surface)
        .border(1.dp, colors.outline, shape)
        .then(if (banner.url != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
    if (banner.title == null && banner.body == null) {
        val description = banner.cta ?: stringResource(R.string.herald_banner)
        CardImage(banner.imageUrl, description, frame.aspectRatio(3f))
        return
    }
    Row(
        frame.semantics(mergeDescendants = true) {}.padding(theme.spacing * 0.75f),
        horizontalArrangement = Arrangement.spacedBy(theme.spacing * 0.75f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (banner.imageUrl != null) CardImage(banner.imageUrl, description = null, Modifier.size(56.dp).clip(RoundedCornerShape(theme.cornerRadius / 2)))
        Column(Modifier.weight(1f)) {
            banner.title?.let { Text(it, style = theme.typography.title, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            banner.body?.let { Text(it, style = theme.typography.body, color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
        banner.cta?.let {
            Text(
                it,
                style = theme.typography.button,
                color = colors.onAccent,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.accent).padding(horizontal = theme.spacing * 0.75f, vertical = theme.spacing / 3),
            )
        }
    }
}
