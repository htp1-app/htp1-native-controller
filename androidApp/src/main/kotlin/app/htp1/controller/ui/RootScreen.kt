package app.htp1.controller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.htp1.controller.AppViewModel
import app.htp1.controller.Presentation
import app.htp1.controller.theme.Theme
import app.htp1.shared.state.MsoView

private enum class Tab(val label: String) { REMOTE("Remote"), SOUND("Sound") }

@Composable
fun RootScreen(vm: AppViewModel) {
    Box(Modifier.fillMaxSize().background(Theme.bg)) {
        when (vm.presentation) {
            Presentation.FIRST_RUN -> Box(Modifier.statusBarsPadding()) { ConnectScreen(vm) }
            Presentation.CONNECTING -> ConnectingScreen(vm)
            Presentation.PROCESSOR_OFF -> StandbyScreen(vm)
            Presentation.TAKEOVER -> Box(Modifier.statusBarsPadding()) { TakeoverScreen(vm, offline = false) }
            Presentation.OFFLINE -> Box(Modifier.statusBarsPadding()) { TakeoverScreen(vm, offline = true) }
            Presentation.LIVE -> LiveScreen(vm)
        }
        ToastHost(vm, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun LiveScreen(vm: AppViewModel) {
    val mso = vm.mso ?: return
    var tab by rememberSaveable { mutableStateOf(Tab.REMOTE) }
    var settingsShown by rememberSaveable { mutableStateOf(false) }
    var powerSheetShown by remember { mutableStateOf(false) }

    BackHandler(enabled = settingsShown) { settingsShown = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Mirrors the iPad rules: regular width shows everything at once,
        // two columns in landscape, one tall stacked column in portrait,
        // and no tab pill either way. The threshold sits above the 600 dp
        // size-class boundary because 7-inch tablets land exactly there and
        // are too narrow for the single-page view: three-across control
        // cards clip their titles. Those keep the phone's tabbed layout.
        val isTablet = maxWidth >= 700.dp
        val isLandscape = maxWidth > maxHeight

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(
                vm, mso,
                settingsShown = settingsShown,
                onToggleSettings = { settingsShown = !settingsShown },
                onPower = { powerSheetShown = true },
            )
            if (vm.bannerVisible) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Theme.pageGutter)
                        .clip(RoundedCornerShape(Theme.radiusTile))
                        .background(Theme.warnSurface)
                        .border(1.dp, Theme.warnBorder, RoundedCornerShape(Theme.radiusTile))
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Reconnecting…", style = Theme.controlLabel, color = Theme.warnText)
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Theme.pageGutter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(6.dp))
                when {
                    settingsShown -> DeviceSettingsScreen(vm)
                    isTablet && isLandscape -> Row(
                        Modifier.widthIn(max = 1100.dp),
                        horizontalArrangement = Arrangement.spacedBy(Theme.pageGutter),
                    ) {
                        Box(Modifier.weight(1f)) { RemoteScreen(vm) }
                        Box(Modifier.weight(1f)) { SoundScreen(vm, condensed = false) }
                    }
                    isTablet -> Column(
                        Modifier.widthIn(max = 700.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        RemoteScreen(vm)
                        SoundScreen(vm, condensed = true)
                    }
                    else -> when (tab) {
                        Tab.REMOTE -> RemoteScreen(vm)
                        Tab.SOUND -> SoundScreen(vm, condensed = false)
                    }
                }
                // Room for the floating dock so content can scroll clear of it.
                Spacer(Modifier.height(if (isTablet) 120.dp else 150.dp))
            }
        }

        if (!settingsShown) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VolumeDock(vm, mso, maxWidth = if (isTablet) 640.dp else 420.dp)
                if (!isTablet) TabPill(tab) { tab = it }
            }
        }
    }

    if (powerSheetShown) {
        PowerSheet(vm, onClose = { powerSheetShown = false })
    }
    BeqPickerSheet(vm)
}

@Composable
private fun Header(
    vm: AppViewModel,
    mso: MsoView,
    settingsShown: Boolean,
    onToggleSettings: () -> Unit,
    onPower: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Theme.pageGutter, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                if (settingsShown) "Device" else mso.unitName,
                style = Theme.title, color = Theme.textHi,
            )
            if (settingsShown) {
                Text(mso.unitName, style = Theme.controlLabel, color = Theme.textMid)
            }
        }
        Spacer(Modifier.weight(1f))
        Box {
            HeaderIcon(Icons.Filled.Settings, "Device settings", active = settingsShown, onClick = onToggleSettings)
            if (mso.firmware.updateAvailable && !settingsShown) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Theme.accent),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        HeaderIcon(Icons.Filled.PowerSettingsNew, "Power", active = false, onClick = onPower)
    }
}

@Composable
private fun HeaderIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (active) Theme.selectedFill else Theme.surface2)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (active) Theme.accentText else Theme.textControl, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TabPill(selected: Tab, onSelect: (Tab) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Theme.surface2)
            .border(1.dp, Theme.textHi.copy(alpha = 0.06f), RoundedCornerShape(50))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Tab.entries.forEach { tab ->
            val active = tab == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) Theme.selectedFill else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 26.dp, vertical = 12.dp),
            ) {
                Text(
                    tab.label, style = Theme.label,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) Theme.accentText else Theme.textMid,
                )
            }
        }
    }
}

@Composable
private fun VolumeDock(vm: AppViewModel, mso: MsoView, maxWidth: androidx.compose.ui.unit.Dp = 420.dp) {
    val vol = mso.volume
    Column(
        Modifier
            .widthIn(max = maxWidth)
            .padding(horizontal = Theme.pageGutter)
            .clip(RoundedCornerShape(Theme.radiusCardLg))
            .background(Theme.surface2.copy(alpha = 0.97f))
            .border(1.dp, Theme.textHi.copy(alpha = 0.06f), RoundedCornerShape(Theme.radiusCardLg))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HoldRepeatButton(Icons.Filled.Remove, "Volume down") { vm.controller.volumeDown() }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (vol.muted) "Muted" else "${vol.display}",
                    style = Theme.numeric(if (vol.muted) 24 else 36, FontWeight.Bold),
                    color = if (vol.muted) Theme.textMid else Theme.readout,
                )
                if (!vol.muted) {
                    Text(
                        "dB", style = Theme.numeric(15, FontWeight.Medium), color = Theme.textMid,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (vol.muted) Theme.selectedFill else Theme.surface3.copy(alpha = 0.65f))
                        .clickable { vm.controller.toggleMute() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (vol.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (vol.muted) "Unmute" else "Mute",
                        tint = if (vol.muted) Theme.accentText else Theme.textControl,
                        modifier = Modifier.size(19.dp),
                    )
                }
                HoldRepeatButton(Icons.Filled.Add, "Volume up") { vm.controller.volumeUp() }
            }
        }
        // Level track: current volume across the configured min…max span.
        val span = (vol.displayMax - vol.displayMin).coerceAtLeast(1)
        val fraction = ((vol.display - vol.displayMin).toFloat() / span).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Theme.surface3),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (vol.muted) Theme.textDisabled else Theme.accent),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PowerSheet(vm: AppViewModel, onClose: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var armed by remember { mutableStateOf<String?>(null) }
    var confirmShutdown by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = Theme.surface1,
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Power", style = Theme.title, color = Theme.textHi, modifier = Modifier.padding(bottom = 6.dp))
            PowerRow(
                icon = Icons.Filled.Bedtime, title = "Sleep",
                subtitle = "Standby. Wake it from this app anytime.",
                armed = armed == "sleep",
                onTap = {
                    if (armed == "sleep") { vm.controller.sleep(); onClose() } else armed = "sleep"
                },
            )
            PowerRow(
                icon = Icons.Filled.RestartAlt, title = "Reboot",
                subtitle = "Restarts the processor. Takes about a minute.",
                armed = armed == "reboot",
                onTap = {
                    if (armed == "reboot") { vm.controller.reboot(); onClose() } else armed = "reboot"
                },
            )
            PowerRow(
                icon = Icons.Filled.PowerSettingsNew, title = "Shut down",
                subtitle = "Full power off.",
                armed = false,
                destructive = true,
                onTap = { confirmShutdown = true },
            )
        }
    }

    if (confirmShutdown) {
        AlertDialog(
            onDismissRequest = { confirmShutdown = false },
            containerColor = Theme.surface2,
            title = { Text("Shut down the HTP-1?", color = Theme.textHi) },
            text = {
                Text(
                    "This fully powers off the processor. You will need to turn it back on at the unit. The app cannot power it back on.",
                    color = Theme.textMid,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmShutdown = false
                    vm.controller.powerOff()
                    onClose()
                }) { Text("Shut down", color = Theme.errorText) }
            },
            dismissButton = {
                TextButton(onClick = { confirmShutdown = false }) { Text("Cancel", color = Theme.textMid) }
            },
        )
    }
}

@Composable
private fun PowerRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    armed: Boolean,
    destructive: Boolean = false,
    onTap: () -> Unit,
) {
    val tint = if (destructive) Theme.errorText else Theme.textControl
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Theme.radiusTile))
            .background(if (armed) Theme.selectedFill else Theme.surface2)
            .clickable(onClick = onTap)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = if (armed) Theme.accentText else tint, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (armed) "Tap again to confirm" else title,
                style = Theme.rowTitle,
                color = if (armed) Theme.accentText else if (destructive) Theme.errorText else Theme.textHi,
            )
            Text(subtitle, style = Theme.controlLabel, color = Theme.textMid)
        }
    }
}

@Composable
private fun StandbyScreen(vm: AppViewModel) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = Theme.pageGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Theme.surface2)
                .border(1.dp, Theme.textHi.copy(alpha = 0.06f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.PowerSettingsNew, null, tint = Theme.textMid, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(vm.mso?.unitName ?: vm.lastKnownName ?: "HTP-1", style = Theme.title, color = Theme.textHi)
        Spacer(Modifier.height(4.dp))
        Text("Standby", style = Theme.controlLabel, color = Theme.textMid, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = { vm.controller.powerOn() },
            colors = ButtonDefaults.buttonColors(containerColor = Theme.accent, contentColor = Theme.onAccent),
            modifier = Modifier.widthIn(min = 200.dp).height(52.dp),
            shape = RoundedCornerShape(26.dp),
        ) { Text("Wake", style = Theme.rowTitle) }
    }
}

@Composable
private fun ToastHost(vm: AppViewModel, modifier: Modifier) {
    val hostState = remember { SnackbarHostState() }
    LaunchedEffect(vm.toast) {
        val message = vm.toast ?: return@LaunchedEffect
        vm.toast = null
        hostState.showSnackbar(message)
    }
    SnackbarHost(hostState, modifier = modifier.navigationBarsPadding()) { data ->
        Snackbar(
            snackbarData = data,
            containerColor = Theme.surface3,
            contentColor = Theme.textHi,
        )
    }
}
