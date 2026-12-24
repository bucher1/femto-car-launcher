package io.github.seijikohara.femto.ui.home.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.display.ClockStyle
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.FitText
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.calendarWeekday
import io.github.seijikohara.femto.ui.theme.dashboardHeroNumber
import io.github.seijikohara.femto.ui.theme.eyebrowTight
import io.github.seijikohara.femto.ui.theme.singleLineBox
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ClockFormatter24 = DateTimeFormatter.ofPattern("HH:mm:ss")
private val ClockFormatter24NoSeconds = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Glass time overlay; the dashboard places it (`DashboardOverlays`). Supports
 * six selectable [ClockStyle] presentations and optionally shows the current
 * date when [showDate] is enabled.
 *
 * Subscribes to system time broadcasts (`ACTION_TIME_TICK`, `ACTION_TIME_CHANGED`,
 * `ACTION_TIMEZONE_CHANGED`) so head units that cold-boot with a stale RTC
 * jump immediately to the real time once NTP/cellular/GPS sync lands.
 */
@Composable
internal fun ClockOverlay(
    modifier: Modifier = Modifier,
    is24Hour: Boolean = true,
    showSeconds: Boolean = true,
    showDate: Boolean = false,
    clockStyle: ClockStyle = ClockStyle.CALENDAR_BAR,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    clock: Clock = Clock.systemDefaultZone(),
) {
    val context = LocalContext.current
    var timeSyncNonce by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    receiverContext: Context?,
                    intent: Intent?,
                ) {
                    timeSyncNonce++
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        val registered =
            try {
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                true
            } catch (_: Exception) {
                false
            }
        onDispose {
            if (registered) {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: IllegalArgumentException) {
                    // Already unregistered by the platform.
                }
            }
        }
    }
    val nowDateTime by produceState(
        initialValue = ZonedDateTime.now(clock),
        showSeconds,
        clock,
        timeSyncNonce,
    ) {
        while (true) {
            value = ZonedDateTime.now(clock)
            val nowMs = clock.millis()
            val periodMs = if (showSeconds) 1_000L else 60_000L
            val delayMs = (periodMs - Math.floorMod(nowMs, periodMs)).coerceIn(100L, periodMs)
            delay(delayMs)
        }
    }
    val now = nowDateTime.toLocalTime()
    val today: LocalDate = nowDateTime.toLocalDate()
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("EEE, d MMM", locale) }
    val weekdayFormatter = remember(locale) { DateTimeFormatter.ofPattern("EEE", locale) }
    val dayMonthFormatter = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }
    val fullWeekdayFormatter = remember(locale) { DateTimeFormatter.ofPattern("EEEE", locale) }
    val monthYearFormatter = remember(locale) { DateTimeFormatter.ofPattern("MMMM yyyy", locale) }
    val face =
        ClockFace(
            is24Hour = is24Hour,
            time =
                if (is24Hour) {
                    now
                        .format(if (showSeconds) ClockFormatter24 else ClockFormatter24NoSeconds)
                        .let { MeridiemTime(leading = "", digits = it, trailing = "") }
                } else {
                    meridiemTime(now, showSeconds, locale)
                },
            dateText = if (showDate) today.format(dateFormatter).uppercase(locale) else null,
            weekdayText = if (showDate) today.format(weekdayFormatter).uppercase(locale) else null,
            dayMonthText = if (showDate) today.format(dayMonthFormatter).uppercase(locale) else null,
            dayOfMonth = if (showDate) today.dayOfMonth else null,
            fullWeekdayText = if (showDate) today.format(fullWeekdayFormatter) else null,
            monthYearText = if (showDate) today.format(monthYearFormatter).uppercase(locale) else null,
        )
    val frameModifier =
        when (clockStyle) {
            ClockStyle.CALENDAR_BAR -> {
                modifier
                    .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            }

            ClockStyle.CLASSIC -> {
                modifier
                    .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig)
                    .padding(
                        horizontal = FemtoDimens.OverlayPaddingHorizontal,
                        vertical = FemtoDimens.CardPaddingCompact,
                    )
            }

            ClockStyle.INLINE_SPLIT -> {
                modifier
                    .glassChrome(CircleShape, hazeState, glassConfig)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            }

            ClockStyle.TWO_TONE_SPLIT -> {
                modifier
                    .glassChrome(RoundedCornerShape(16.dp), hazeState, glassConfig)
            }

            ClockStyle.COMPACT_CHIP -> {
                modifier
                    .glassChrome(RoundedCornerShape(14.dp), hazeState, glassConfig)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            }

            ClockStyle.ACCENT_BAR_HUD,
            ClockStyle.FLOATING_HUD,
            -> {
                modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            }
        }
    Motion.ContentCrossfade(
        targetState = face,
        label = "clock",
        modifier = frameModifier,
    ) { shown ->
        when (clockStyle) {
            ClockStyle.CALENDAR_BAR -> CalendarBarClockContent(shown)
            ClockStyle.CLASSIC -> ClassicClockContent(shown)
            ClockStyle.INLINE_SPLIT -> InlineSplitClockContent(shown)
            ClockStyle.TWO_TONE_SPLIT -> TwoToneSplitClockContent(shown)
            ClockStyle.ACCENT_BAR_HUD -> AccentBarHudClockContent(shown)
            ClockStyle.FLOATING_HUD -> FloatingHudClockContent(shown)
            ClockStyle.COMPACT_CHIP -> CompactChipClockContent(shown)
        }
    }
}

@Composable
private fun CalendarBarClockContent(shown: ClockFace) {
    val dayStyle = MaterialTheme.typography.dashboardHeroNumber()
    val timeStyle =
        MaterialTheme.typography.headlineSmall.copy(
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
        )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (shown.dayOfMonth != null && shown.fullWeekdayText != null && shown.monthYearText != null) {
            Text(
                text = "${shown.dayOfMonth}",
                style = dayStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.singleLineBox(dayStyle),
            )
            Column(
                modifier = Modifier.weight(1f).singleLineBox(dayStyle),
                verticalArrangement = Arrangement.Center,
            ) {
                FitText(
                    text = shown.fullWeekdayText,
                    style = MaterialTheme.typography.calendarWeekday(FemtoDimens.MinBodyTextSize),
                    color = MaterialTheme.colorScheme.onSurface,
                    minFontSize = FemtoDimens.GlanceTextSize,
                )
                Text(
                    text = shown.monthYearText,
                    style = MaterialTheme.typography.eyebrowTight(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            TimeReadout(shown = shown, style = timeStyle)
        } else {
            Spacer(modifier = Modifier.weight(1f))
            TimeReadout(shown = shown, style = timeStyle)
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ClassicClockContent(shown: ClockFace) {
    val style = MaterialTheme.typography.dashboardHeroNumber()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TimeReadout(shown = shown, style = style)
        shown.dateText?.let { date ->
            Text(
                text = date,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun InlineSplitClockContent(shown: ClockFace) {
    val timeStyle =
        MaterialTheme.typography.titleLarge.copy(
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TimeReadout(shown = shown, style = timeStyle)
        shown.dateText?.let { date ->
            Box(
                modifier =
                    Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)),
            )
            Text(
                text = date,
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.8.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TwoToneSplitClockContent(shown: ClockFace) {
    val timeStyle =
        MaterialTheme.typography.headlineSmall.copy(
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
        )
    Row(
        modifier = Modifier.height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            TimeReadout(shown = shown, style = timeStyle)
        }
        if (shown.weekdayText != null && shown.dayMonthText != null) {
            Column(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = shown.weekdayText,
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                        ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = shown.dayMonthText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AccentBarHudClockContent(shown: ClockFace) {
    val hudShadow = Shadow(color = Color.Black.copy(alpha = 0.65f), offset = Offset(0f, 2f), blurRadius = 8f)
    val timeStyle =
        MaterialTheme.typography.headlineMedium.copy(
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            shadow = hudShadow,
        )
    Row(
        modifier = Modifier.height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TimeReadout(shown = shown, style = timeStyle)
            shown.dateText?.let { date ->
                Text(
                    text = date,
                    style =
                        MaterialTheme.typography.labelMedium.copy(
                            letterSpacing = 1.sp,
                            shadow = hudShadow,
                        ),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FloatingHudClockContent(shown: ClockFace) {
    val hudShadow = Shadow(color = Color.Black.copy(alpha = 0.7f), offset = Offset(0f, 2f), blurRadius = 10f)
    val timeStyle =
        MaterialTheme.typography.displaySmall.copy(
            fontSize = 30.sp,
            fontWeight = FontWeight.Medium,
            shadow = hudShadow,
        )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        TimeReadout(shown = shown, style = timeStyle)
        shown.dateText?.let { date ->
            Text(
                text = date,
                style =
                    MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 1.sp,
                        shadow = hudShadow,
                    ),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CompactChipClockContent(shown: ClockFace) {
    val timeStyle =
        MaterialTheme.typography.titleMedium.copy(
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        TimeReadout(shown = shown, style = timeStyle)
        shown.dayMonthText?.let { date ->
            Text(
                text = date,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TimeReadout(
    shown: ClockFace,
    style: TextStyle,
) {
    if (shown.is24Hour) {
        Text(
            text = shown.time.digits,
            style = style,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.singleLineBox(style),
        )
    } else {
        MeridiemClockFace(face = shown.time, style = style)
    }
}

@Composable
private fun MeridiemClockFace(
    face: MeridiemTime,
    style: TextStyle,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
) {
    if (face.leading.isNotEmpty()) {
        Box(modifier = Modifier.alignByBaseline()) {
            UnitSuffix(unit = face.leading)
        }
    }
    Text(
        text = face.digits,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.singleLineBox(style).alignByBaseline(),
    )
    if (face.trailing.isNotEmpty()) {
        Box(modifier = Modifier.alignByBaseline()) {
            UnitSuffix(unit = face.trailing)
        }
    }
}

private data class ClockFace(
    val is24Hour: Boolean,
    val time: MeridiemTime,
    val dateText: String?,
    val weekdayText: String?,
    val dayMonthText: String?,
    val dayOfMonth: Int? = null,
    val fullWeekdayText: String? = null,
    val monthYearText: String? = null,
)

@PreviewLightDark
@Preview(name = "Clock overlay", widthDp = 280, heightDp = 80)
@Composable
private fun ClockOverlayPreview() {
    FemtoTheme {
        ClockOverlay(showDate = true, clockStyle = ClockStyle.INLINE_SPLIT)
    }
}

@PreviewLightDark
@Preview(name = "Clock overlay (12-hour)", widthDp = 280, heightDp = 80)
@Composable
private fun ClockOverlay12HourPreview() {
    FemtoTheme {
        ClockOverlay(is24Hour = false, showDate = true, clockStyle = ClockStyle.TWO_TONE_SPLIT)
    }
}
