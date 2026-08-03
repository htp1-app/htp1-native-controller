package app.htp1.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import app.htp1.controller.theme.Theme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), style = Theme.sectionLabel, color = Theme.textLow,
        modifier = modifier,
    )
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    padding: androidx.compose.ui.unit.Dp = Theme.cardPadding,
    background: Color = Theme.surface1,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Theme.radiusCard))
            .background(background)
            .border(1.dp, Theme.textHi.copy(alpha = 0.045f), RoundedCornerShape(Theme.radiusCard))
            .padding(padding),
        content = content,
    )
}

data class SegmentOption(val value: String, val label: String, val disabled: Boolean = false)

/** Cinema Native segmented select: individual segments can render disabled. */
@Composable
fun Segmented(
    options: List<SegmentOption>,
    selection: String,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Theme.surfaceInset)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val selected = option.value == selection
            Box(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) Theme.selectedFill else Color.Transparent)
                    .clickable(enabled = !selected && !option.disabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(option.value)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option.label, style = Theme.label,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        option.disabled -> Theme.textDisabled
                        selected -> Theme.accentText
                        else -> Theme.textMid
                    },
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
fun AmberToggle(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Theme.accent,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = Theme.surface3,
            uncheckedThumbColor = Color.White,
        ),
    )
}

/** − value + stepper with tabular numerals. */
@Composable
fun StepperRow(
    value: Int,
    range: IntRange,
    display: (Int) -> String = { it.toString() },
    onChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        StepCircle("−", value > range.first) { onChange(value - 1) }
        Text(
            display(value), style = Theme.numeric(19, FontWeight.SemiBold), color = Theme.textHi,
            modifier = Modifier.defaultMinSize(minWidth = 34.dp),
        )
        StepCircle("+", value < range.last) { onChange(value + 1) }
    }
}

@Composable
private fun StepCircle(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Theme.surface3)
            .clickable(enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = Theme.control, color = if (enabled) Theme.textControl else Theme.textDisabled)
    }
}

/** 54 dp circular stepper: fires on press, repeats 3/s while held. */
@Composable
fun HoldRepeatButton(icon: ImageVector, contentDescription: String, action: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(Theme.stepperPrimary)
            .clip(CircleShape)
            .background(Theme.surface3.copy(alpha = if (pressed) 0.5f else 0.65f))
            .holdRepeat(
                scope = scope,
                onPressChange = { pressed = it },
                fire = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    action()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = Theme.textControl)
    }
}

private fun Modifier.holdRepeat(
    scope: kotlinx.coroutines.CoroutineScope,
    onPressChange: (Boolean) -> Unit,
    fire: () -> Unit,
): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        detectTapGestures(onPress = {
            onPressChange(true)
            fire()
            val repeater: Job = scope.launch {
                delay(450)
                while (true) {
                    fire()
                    delay(333)
                }
            }
            tryAwaitRelease()
            repeater.cancel()
            onPressChange(false)
        })
    }
)

/** 8-segment 0–7 brightness bar; "4/7" fills exactly 4 segments, max fills 8. */
@Composable
fun BrightnessBar(level: Int, onChange: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        repeat(8) { index ->
            val filled = index < level || (level == 7 && index == 7)
            Box(
                Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (filled) Theme.accent else Theme.surface3)
                    .clickable { onChange(index) },
            )
        }
    }
}

/** Status dot for engaged/health lines. */
@Composable
fun StatusDot(color: Color) {
    Box(Modifier.size(6.dp).clip(CircleShape).background(color))
}
