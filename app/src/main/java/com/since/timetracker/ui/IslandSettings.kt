package com.since.timetracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.since.timetracker.data.CameraSpot
import com.since.timetracker.data.IslandConfig
import com.since.timetracker.data.Moment
import com.since.timetracker.data.PrivacyConfig
import com.since.timetracker.data.tr
import com.since.timetracker.ui.theme.SinceTheme

/** Place and size of the floating island. The real island follows every change. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IslandPane(
    config: IslandConfig,
    moment: Moment?,
    privacy: PrivacyConfig,
    onChange: (IslandConfig) -> Unit
) {
    val c = SinceTheme.colors
    SincePane(title = tr("Floating island")) {
        if (moment == null) {
            Text(
                text = tr("A small black island around the front camera that counts for one date. Open a date and turn on Show on the floating island."),
                color = c.text,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            return@SincePane
        }
        SinceSwitchRow(
            title = "${moment.icon} ${moment.title}",
            subtitle = if (moment.isPrivate && privacy.hideInWidget) {
                tr("Hidden for now because this date is private")
            } else {
                tr("Tap the island to open it, and tap again to open Since")
            },
            checked = true,
            onCheckedChange = { onChange(config.copy(momentId = null)) }
        )
        SinceSwitchRow(
            title = tr("Fit to my camera"),
            subtitle = tr("Wraps a camera in the middle. With a corner camera the island stays in the middle, away from the clock. Turn this off to place it by hand"),
            checked = config.auto,
            onCheckedChange = { onChange(config.copy(auto = it)) }
        )
        Spacer(Modifier.height(8.dp))
        Setting(tr("Size"), config.scale, IslandConfig.MIN_SCALE..IslandConfig.MAX_SCALE) {
            onChange(config.copy(scale = it))
        }
        if (!config.auto) {
            Setting(tr("Left and right"), config.x, 0f..1f) { onChange(config.copy(x = it)) }
            Setting(tr("Up and down"), config.y, 0f..IslandConfig.MAX_Y) { onChange(config.copy(y = it)) }
            Text(tr("Camera inside the island"), color = c.muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            LeftToRight {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CameraSpot.entries.forEach { spot ->
                        Chip(
                            label = spot.label,
                            selected = config.camera == spot,
                            onClick = { onChange(config.copy(camera = spot)) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (config.camera != CameraSpot.NONE) {
                Setting(tr("Space for the camera"), config.cameraGap, IslandConfig.MIN_GAP..IslandConfig.MAX_GAP) {
                    onChange(config.copy(cameraGap = it))
                }
            }
        }
        Text(
            text = tr("Android keeps taps on the status bar for itself. If tapping the island does nothing, move it lower or make it larger."),
            color = c.muted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun Setting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val c = SinceTheme.colors
    Row(Modifier.fillMaxWidth()) { Text(label, color = c.muted, fontSize = 12.sp) }
    LeftToRight {
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = c.accent,
                activeTrackColor = c.accent,
                inactiveTrackColor = c.border
            ),
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

/** Left on the slider is left on the screen, in Arabic too. */
@Composable
private fun LeftToRight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
