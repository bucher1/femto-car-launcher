package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.SkipBack
import com.composables.icons.lucide.SkipForward
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.trackKey
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.ScrollingText

/**
 * Slim horizontal media bar for [io.github.seijikohara.femto.data.display.DashboardLayoutStyle.COCKPIT_HUD]:
 * rounded album art, scrolling title/artist + active player label, frosted
 * Play/Pause pill, and an optional ambient album-art glow.
 */
@Composable
internal fun CompactHudMusicBar(
    state: MusicCardState,
    onCommand: (MusicCommand) -> Unit,
    onExpand: () -> Unit,
    onPlay: () -> Unit,
    onResume: (String) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    showArt: Boolean = true,
    ambientGlow: Boolean = true,
) {
    val playing = (state as? MusicCardState.Playing)?.nowPlaying
    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val fallbackSecondary = MaterialTheme.colorScheme.tertiary
    val palette =
        remember(playing?.trackKey, playing?.albumArt, ambientGlow, fallbackPrimary, fallbackSecondary) {
            if (ambientGlow) extractAmbientPalette(playing?.albumArt, fallbackPrimary, fallbackSecondary) else null
        }
    val glowPrimary = palette?.primary ?: fallbackPrimary
    val glowSecondary = palette?.secondary ?: fallbackSecondary
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier =
            modifier
                .widthIn(min = 280.dp, max = 420.dp)
                .glassChrome(shape, hazeState, glassConfig)
                .clip(shape)
                .then(
                    if (ambientGlow && playing != null) {
                        Modifier.drawBehind {
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        colors =
                                            listOf(
                                                glowPrimary.copy(alpha = 0.28f),
                                                glowSecondary.copy(alpha = 0.10f),
                                                Color.Transparent,
                                            ),
                                        center = Offset(size.width * 0.2f, size.height * 0.5f),
                                        radius = size.width * 0.75f,
                                    ),
                            )
                        }
                    } else {
                        Modifier
                    },
                ).clickable(
                    onClick = {
                        when (state) {
                            is MusicCardState.Playing -> onExpand()
                            is MusicCardState.LastPlayed -> onResume(state.track.packageName)
                            else -> onPlay()
                        }
                    },
                ).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        when (state) {
            is MusicCardState.Playing -> {
                CompactPlayingRow(
                    nowPlaying = state.nowPlaying,
                    showArt = showArt,
                    frostedAccent = if (ambientGlow) glowPrimary else null,
                    onCommand = onCommand,
                )
            }

            is MusicCardState.LastPlayed -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.track.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        state.track.artist?.let { artist ->
                            Text(
                                text = artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    CompactPlayPill(
                        isPlaying = false,
                        accent = if (ambientGlow) glowPrimary else null,
                        onClick = { onResume(state.track.packageName) },
                    )
                }
            }

            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.music_now_playing),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    CompactPlayPill(
                        isPlaying = false,
                        accent = if (ambientGlow) glowPrimary else null,
                        onClick = onPlay,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactPlayingRow(
    nowPlaying: NowPlaying,
    showArt: Boolean,
    frostedAccent: Color?,
    onCommand: (MusicCommand) -> Unit,
) {
    val prevLabel = stringResource(R.string.music_skip_previous)
    val nextLabel = stringResource(R.string.music_skip_next)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showArt) {
            Box(
                modifier =
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                val art = nowPlaying.albumArt
                if (art != null) {
                    Image(
                        bitmap = art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(46.dp),
                    )
                } else {
                    AlbumArtPlaceholder(modifier = Modifier.size(46.dp))
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ScrollingText(
                text = nowPlaying.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                scrolling = true,
            )
            val subtitle =
                buildString {
                    nowPlaying.artist?.takeIf { it.isNotBlank() }?.let { append(it) }
                    nowPlaying.appLabel?.takeIf { it.isNotBlank() }?.let { app ->
                        if (isNotEmpty()) append(" · ")
                        append(app)
                    }
                }
            if (subtitle.isNotEmpty()) {
                ScrollingText(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    scrolling = true,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = { onCommand(MusicCommand.SkipPrevious) },
                modifier = Modifier.size(38.dp).semantics { contentDescription = prevLabel },
            ) {
                FemtoIcon(
                    imageVector = Lucide.SkipBack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
            CompactPlayPill(
                isPlaying = nowPlaying.isPlaying,
                accent = frostedAccent,
                onClick = { onCommand(MusicCommand.PlayPause) },
            )
            IconButton(
                onClick = { onCommand(MusicCommand.SkipNext) },
                modifier = Modifier.size(38.dp).semantics { contentDescription = nextLabel },
            ) {
                FemtoIcon(
                    imageVector = Lucide.SkipForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactPlayPill(
    isPlaying: Boolean,
    accent: Color?,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.music_play_pause)
    val fill = (accent ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.42f)
    Box(
        modifier =
            Modifier
                .height(38.dp)
                .widthIn(min = 48.dp)
                .clip(CircleShape)
                .background(fill)
                .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        FemtoIcon(
            imageVector = if (isPlaying) Lucide.Pause else Lucide.Play,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}
