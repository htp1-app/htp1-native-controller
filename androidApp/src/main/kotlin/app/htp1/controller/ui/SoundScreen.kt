package app.htp1.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.htp1.controller.AppViewModel
import app.htp1.controller.theme.Theme
import app.htp1.shared.state.MsoView
import kotlinx.coroutines.launch

@Composable
fun SoundScreen(vm: AppViewModel, condensed: Boolean = false) {
    val mso = vm.mso ?: return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (condensed) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { NightCard(vm, mso, stacked = true) }
                Box(Modifier.weight(1f)) { DialogCard(vm, mso, stacked = true) }
                Box(Modifier.weight(1f)) { BassReinforcementCard(vm, mso, stacked = true) }
            }
        } else {
            NightCard(vm, mso, stacked = false)
            DialogCard(vm, mso, stacked = false)
        }
        EqCard(vm, mso, singleRow = condensed)
        BrightnessCard(vm, mso)
        if (!condensed) BassReinforcementCard(vm, mso, stacked = false)
        LipsyncCard(vm, mso)
    }
}

@Composable
private fun RowTitle(text: String) {
    Text(text, style = Theme.rowTitle, color = Theme.textHi, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun NightCard(vm: AppViewModel, mso: MsoView, stacked: Boolean) {
    Card {
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RowTitle("Night mode")
                Segmented(nightOptions, mso.night) { vm.controller.setNight(it) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowTitle("Night mode")
                Spacer(Modifier.weight(1f))
                Segmented(nightOptions, mso.night, Modifier.width(190.dp)) {
                    vm.controller.setNight(it)
                }
            }
        }
    }
}

private val nightOptions = listOf(
    SegmentOption("off", "Off"),
    SegmentOption("auto", "Auto"),
    SegmentOption("on", "On"),
)

@Composable
private fun DialogCard(vm: AppViewModel, mso: MsoView, stacked: Boolean) {
    val stepper: @Composable () -> Unit = {
        StepperRow(
            value = mso.dialogEnh, range = 0..6,
            display = { if (it == 0) "Off" else "+$it dB" },
        ) { vm.controller.setDialogEnhancement(it) }
    }
    Card {
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RowTitle("Dialog enhancement")
                stepper()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowTitle("Dialog enhancement")
                Spacer(Modifier.weight(1f))
                stepper()
            }
        }
    }
}

@Composable
private fun EqCard(vm: AppViewModel, mso: MsoView, singleRow: Boolean) {
    Card {
        if (singleRow) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RowTitle("Bass EQ")
                BeqContent(vm, mso)
                Spacer(Modifier.weight(1f))
                RowTitle("PEQ")
                PeqContent(vm, mso)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RowTitle("Bass EQ")
                    Spacer(Modifier.weight(1f))
                    BeqContent(vm, mso)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.surfaceInset))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RowTitle("PEQ")
                    Spacer(Modifier.weight(1f))
                    PeqContent(vm, mso)
                }
            }
        }
    }
}

@Composable
private fun BeqContent(vm: AppViewModel, mso: MsoView) {
    val scope = rememberCoroutineScope()
    val active = mso.peq.beqActive
    if (active != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Theme.surfaceInset)
                .clickable {
                    vm.beqPickerInitialDigest = active
                    vm.beqPickerShown = true
                }
                .padding(start = 10.dp),
        ) {
            Icon(Icons.Filled.GraphicEq, null, tint = Theme.accentText, modifier = Modifier.size(14.dp))
            Text(
                vm.beqTitle(active), style = Theme.controlLabel, color = Theme.textHi,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(
                Icons.Filled.Clear, contentDescription = "Clear Bass EQ",
                tint = Theme.textMid,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable {
                        scope.launch {
                            vm.controller.clearBeq()
                            vm.show("Bass EQ cleared")
                        }
                    }
                    .padding(7.dp),
            )
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(7.dp).clip(CircleShape)
                    .border(1.5.dp, Theme.textDisabled, CircleShape)
            )
            Text("None active", style = Theme.controlLabel, color = Theme.textLow, maxLines = 1)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Theme.selectedFill)
                .border(1.dp, Theme.accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                .clickable { vm.beqPickerShown = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Filled.Add, null, tint = Theme.accentText, modifier = Modifier.size(14.dp))
            Text("Choose", style = Theme.controlLabel, fontWeight = FontWeight.SemiBold, color = Theme.accentText)
        }
    }
}

@Composable
private fun PeqContent(vm: AppViewModel, mso: MsoView) {
    val uriHandler = LocalUriHandler.current
    vm.host?.let { host ->
        Icon(
            Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Edit PEQ bands in the web UI",
            tint = Theme.accentText,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable { uriHandler.openUri("http://$host/#/peq") }
                .padding(5.dp),
        )
    }
    AmberToggle(mso.peq.enabled) { vm.controller.setPeqEnabled(it) }
}

@Composable
private fun BrightnessCard(vm: AppViewModel, mso: MsoView) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowTitle("Panel brightness")
                Spacer(Modifier.weight(1f))
                mso.fpBright?.let {
                    Text("$it/7", style = Theme.numeric(16), color = Theme.textHi)
                }
            }
            BrightnessBar(mso.fpBright ?: 0) { vm.controller.setFrontPanelBrightness(it) }
        }
    }
}

@Composable
private fun BassReinforcementCard(vm: AppViewModel, mso: MsoView, stacked: Boolean) {
    val currentSlot = mso.dirac.slots.getOrNull(mso.dirac.currentSlot)
    val bassOwnedByDirac = mso.dirac.mode == "on" &&
        currentSlot?.filterType?.contains("Bass Control") == true

    Card {
        Column(verticalArrangement = Arrangement.spacedBy(if (stacked) 12.dp else 8.dp)) {
            if (stacked) {
                RowTitle("Bass reinforcement")
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AmberToggle(mso.advanced.bassEnhance, enabled = !bassOwnedByDirac) {
                        vm.controller.setBassEnhance(it)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RowTitle("Bass reinforcement")
                    Spacer(Modifier.weight(1f))
                    AmberToggle(mso.advanced.bassEnhance, enabled = !bassOwnedByDirac) {
                        vm.controller.setBassEnhance(it)
                    }
                }
            }
            if (bassOwnedByDirac) {
                Text(
                    "Dirac Bass Control owns bass while this slot is active.",
                    style = Theme.controlLabel, color = Theme.textLow,
                )
            }
        }
    }
}

@Composable
private fun LipsyncCard(vm: AppViewModel, mso: MsoView) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowTitle("Lipsync")
                Spacer(Modifier.weight(1f))
                Text("${mso.advanced.lipsyncMs} ms", style = Theme.numeric(15), color = Theme.readout)
            }
            Slider(
                value = mso.advanced.lipsyncMs.toFloat(),
                onValueChange = { vm.controller.setLipsync(it.toInt()) },
                valueRange = 0f..340f,
                colors = SliderDefaults.colors(
                    thumbColor = Theme.accent,
                    activeTrackColor = Theme.accent,
                    inactiveTrackColor = Theme.surface3,
                ),
            )
        }
    }
}
