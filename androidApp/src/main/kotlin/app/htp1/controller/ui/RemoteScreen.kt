package app.htp1.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.htp1.controller.AppViewModel
import app.htp1.controller.theme.Theme
import app.htp1.shared.state.DiracHealth
import app.htp1.shared.state.MsoView

/** Full upmixer names: spell out what each upmixer actually is. */
fun upmixLabel(key: String): String = when (key) {
    "off" -> "Direct"
    "native" -> "Native"
    "dolby" -> "Dolby Surround"
    "dts" -> "DTS Neural:X"
    "auro" -> "Auro-3D"
    "mono" -> "Mono"
    "stereo" -> "Stereo"
    else -> key.replaceFirstChar { it.uppercase() }
}

fun diracFlavorName(filterType: String?): String {
    val f = filterType?.lowercase() ?: return "Dirac Live"
    return when {
        "active room treatment" in f -> "Dirac Live ART"
        "bass control" in f || "bass management" in f -> "Dirac Live Bass Control"
        else -> "Dirac Live"
    }
}

@Composable
fun RemoteScreen(vm: AppViewModel) {
    val mso = vm.mso ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        NowPlayingHero(vm, mso)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Input")
            InputGrid(vm, mso)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Upmixer")
            UpmixGrid(vm, mso)
        }
        DiracRow(vm, mso)
    }
}

private data class SignalLine(val text: String, val dot: Color? = null, val bright: Boolean = false)

private fun signalLines(vm: AppViewModel, mso: MsoView): List<SignalLine> {
    val lines = mutableListOf<SignalLine>()
    val p = mso.signalPath
    var audio = listOfNotNull(p.sourceProgram, p.programFormat).joinToString(" ")
    p.surroundMode?.takeIf { it.isNotEmpty() }?.let {
        audio = if (audio.isEmpty()) it else "$audio → $it"
    }
    if (audio.isNotEmpty()) lines += SignalLine(audio)

    when (mso.dirac.mode) {
        "on" -> {
            val slot = mso.dirac.slots.getOrNull(mso.dirac.currentSlot)
            var text = diracFlavorName(slot?.filterType)
            slot?.name?.takeIf { it.isNotEmpty() }?.let { text += " · $it" }
            val dot = when (mso.diracHealth) {
                DiracHealth.ERROR -> Theme.errorText
                DiracHealth.UNEXPECTED_STATE -> Theme.warnText
                else -> Theme.okDot
            }
            lines += SignalLine(text, dot, bright = true)
        }
        "bypass" -> lines += SignalLine("Dirac Bypass")
    }

    mso.peq.beqActive?.let {
        lines += SignalLine("Bass EQ · ${vm.beqTitle(it)}", Theme.okDot, bright = true)
    }

    val v = mso.videoStatus
    if (v.hasVideo && v.resolution != null) {
        var text = v.resolution!!
        v.hdrStatus?.takeIf { it.isNotEmpty() && !it.all { c -> c == '-' } }?.let { text += " $it" }
        lines += SignalLine(text)
    }
    return lines
}

@Composable
private fun NowPlayingHero(vm: AppViewModel, mso: MsoView) {
    val currentLabel = mso.inputs.firstOrNull { it.id == mso.currentInput }?.label
        ?: mso.currentInput ?: "—"
    Card(padding = 16.dp, background = Theme.surface2) {
        Row {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("Now playing")
                Text(
                    currentLabel, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    color = Theme.textHi, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                signalLines(vm, mso).forEach { line ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.dot?.let { StatusDot(it) }
                        Text(
                            line.text, style = Theme.numeric(12, FontWeight.Normal),
                            color = if (line.bright) Theme.textControl else Theme.textMid,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InputGrid(vm: AppViewModel, mso: MsoView) {
    val visible = mso.inputs.filter { vm.isInputVisible(it.id) }
    val switching = vm.switchingInputId
    Column(verticalArrangement = Arrangement.spacedBy(Theme.gridGap)) {
        visible.chunked(3).forEach { rowInputs ->
            Row(horizontalArrangement = Arrangement.spacedBy(Theme.gridGap)) {
                rowInputs.forEach { input ->
                    val selected = switching == null && mso.currentInput == input.id
                    val isSwitching = switching == input.id
                    val inert = switching != null && !isSwitching
                    Box(
                        Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 62.dp)
                            .clip(RoundedCornerShape(Theme.radiusTile))
                            .background(if (selected) Theme.accent else Theme.surface2)
                            .then(
                                if (isSwitching)
                                    Modifier.border(1.5.dp, Theme.accent, RoundedCornerShape(Theme.radiusTile))
                                else Modifier
                            )
                            .clickable(enabled = !inert) { vm.selectInput(input.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSwitching) {
                            CircularProgressIndicator(
                                Modifier.size(20.dp), color = Theme.accentText, strokeWidth = 2.dp,
                            )
                        } else {
                            Text(
                                input.label, style = Theme.control,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    selected -> Theme.onAccent
                                    inert -> Theme.textDisabled
                                    else -> Theme.textControl
                                },
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 18.dp, horizontal = 6.dp),
                            )
                        }
                    }
                }
                repeat(3 - rowInputs.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun UpmixGrid(vm: AppViewModel, mso: MsoView) {
    Column(verticalArrangement = Arrangement.spacedBy(Theme.gridGap)) {
        mso.upmix.visibleModes.chunked(3).forEach { rowModes ->
            Row(horizontalArrangement = Arrangement.spacedBy(Theme.gridGap)) {
                rowModes.forEach { key ->
                    val selected = key == mso.upmix.selected
                    Box(
                        Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = Theme.hitTargetMin)
                            .clip(RoundedCornerShape(Theme.radiusTile))
                            .background(if (selected) Theme.accent else Theme.surface2)
                            .clickable(enabled = !selected) { vm.controller.selectUpmix(key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            upmixLabel(key), style = Theme.label,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Theme.onAccent else Theme.textControl,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 13.dp, horizontal = 6.dp),
                        )
                    }
                }
                repeat(3 - rowModes.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DiracRow(vm: AppViewModel, mso: MsoView) {
    var slotPickerShown by remember { mutableStateOf(false) }
    var healthDialogShown by remember { mutableStateOf(false) }
    val health = mso.diracHealth

    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Dirac", style = Theme.rowTitle, color = Theme.textHi)
            if (health == DiracHealth.UNEXPECTED_STATE || health == DiracHealth.ERROR) {
                Icon(
                    Icons.Filled.Warning, contentDescription = "Dirac warning",
                    tint = if (health == DiracHealth.ERROR) Theme.errorText else Theme.warnText,
                    modifier = Modifier.size(18.dp).clickable { healthDialogShown = true },
                )
            }
            Segmented(
                options = listOf(
                    SegmentOption("on", "On"),
                    SegmentOption("bypass", "Bypass"),
                    SegmentOption("off", "Off"),
                ),
                selection = mso.dirac.mode,
                modifier = Modifier.weight(1f),
            ) { vm.controller.setDiracMode(it) }
            val slotName = mso.dirac.slots.getOrNull(mso.dirac.currentSlot)?.name
                ?: "Slot ${mso.dirac.currentSlot + 1}"
            Text(
                slotName, style = Theme.label, fontWeight = FontWeight.Medium,
                color = Theme.accentText, maxLines = 1,
                modifier = Modifier.clickable { slotPickerShown = true },
            )
        }
    }

    if (slotPickerShown) {
        ModalBottomSheet(
            onDismissRequest = { slotPickerShown = false },
            containerColor = Theme.surface1,
        ) {
            Column(Modifier.padding(horizontal = Theme.pageGutter).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Dirac slot")
                mso.dirac.selectableSlots.forEach { slot ->
                    val selected = slot.index == mso.dirac.currentSlot
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Theme.radiusTile))
                            .background(if (selected) Theme.selectedFill else Theme.surface2)
                            .clickable {
                                if (vm.controller.selectDiracSlot(slot.index)) slotPickerShown = false
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                slot.name, style = Theme.control,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) Theme.accentText else Theme.textHi,
                            )
                            Text(slot.filterType, style = Theme.controlLabel, color = Theme.textMid)
                        }
                        if (selected) Text("✓", color = Theme.accent)
                    }
                }
            }
        }
    }

    if (healthDialogShown) {
        AlertDialog(
            onDismissRequest = { healthDialogShown = false },
            containerColor = Theme.surface2,
            title = {
                Text(
                    if (health == DiracHealth.ERROR) "Dirac Live error" else "Dirac Live warning",
                    color = Theme.textHi,
                )
            },
            text = {
                Text(
                    if (health == DiracHealth.ERROR)
                        "The Dirac Live filter failed to load. Restart the processor (power menu, Reboot) to resolve it."
                    else
                        "Dirac Live calibration is in an unexpected state. Turn Dirac off and back on to resolve it.",
                    color = Theme.textMid,
                )
            },
            confirmButton = {
                TextButton(onClick = { healthDialogShown = false }) { Text("OK", color = Theme.accentText) }
            },
        )
    }
}
