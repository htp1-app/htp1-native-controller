package app.htp1.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.htp1.controller.AppViewModel
import app.htp1.controller.theme.Theme

/** First-run: explicit search start, streamed found-device cards, manual
 * entry, firmware note. (Android needs no local-network permission.) */
@Composable
fun ConnectScreen(vm: AppViewModel) {
    var searchStarted by remember { mutableStateOf(false) }
    var manualAddress by remember { mutableStateOf("") }
    val devices = vm.discovery.devices

    DisposableEffect(Unit) { onDispose { vm.discovery.stop() } }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Theme.pageGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(48.dp))
        Icon(
            if (devices.isNotEmpty()) Icons.Filled.CheckCircle else Icons.Filled.Speaker,
            null, tint = Theme.accent, modifier = Modifier.size(44.dp),
        )
        Text(
            when {
                devices.size == 1 -> "Found your HTP-1"
                devices.size > 1 -> "Found ${devices.size} HTP-1s"
                searchStarted -> "Looking for your HTP-1"
                else -> "Connect your HTP-1"
            },
            style = Theme.title, color = Theme.textHi,
        )
        if (devices.isNotEmpty()) {
            Text("Tap it to connect", style = Theme.controlLabel, color = Theme.textMid)
        } else if (searchStarted) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Theme.textMid, strokeWidth = 2.dp)
                Text("Searching this network…", style = Theme.controlLabel, color = Theme.textMid)
            }
        }

        if (!searchStarted) {
            Text(
                "The app finds and controls your HTP-1 over your home network.",
                style = Theme.controlLabel, color = Theme.textMid, textAlign = TextAlign.Center,
            )
            Button(
                onClick = { searchStarted = true; vm.discovery.start() },
                colors = ButtonDefaults.buttonColors(containerColor = Theme.accent, contentColor = Theme.onAccent),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(Theme.radiusTile),
            ) { Text("Search for my HTP-1", style = Theme.rowTitle) }
        }

        devices.forEach { device ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Theme.radiusCardLg))
                    .background(Theme.surface2)
                    .border(1.dp, Theme.accent.copy(alpha = 0.45f), RoundedCornerShape(Theme.radiusCardLg))
                    .clickable { vm.connectTo(device.host) }
                    .padding(Theme.cardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(Theme.selectedFill),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Speaker, null, tint = Theme.accent, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(device.displayName, style = Theme.rowTitle, color = Theme.textHi)
                    val caption = listOfNotNull(
                        device.model?.takeIf { it.isNotBlank() && it != device.displayName },
                        device.host,
                    ).joinToString(" · ")
                    Text(caption, style = Theme.numeric(13, FontWeight.Normal), color = Theme.textMid)
                }
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Theme.accent)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("Connect", style = Theme.controlLabel, fontWeight = FontWeight.SemiBold, color = Theme.onAccent)
                }
            }
        }

        if (searchStarted) {
            TextButton(onClick = { vm.discovery.restart() }) {
                Icon(Icons.Filled.Refresh, null, tint = Theme.accentText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Scan again", style = Theme.label, fontWeight = FontWeight.Medium, color = Theme.accentText)
            }
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Enter address manually")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manualAddress,
                    onValueChange = { manualAddress = it },
                    placeholder = { Text("192.168.1.40", color = Theme.textLow) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Theme.textHi,
                        unfocusedTextColor = Theme.textHi,
                        focusedBorderColor = Theme.accent,
                        unfocusedBorderColor = Theme.surface3,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { vm.connectTo(manualAddress) },
                    enabled = manualAddress.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Theme.accent, contentColor = Theme.onAccent),
                    shape = RoundedCornerShape(Theme.radiusTile),
                ) { Text("Connect", fontWeight = FontWeight.SemiBold) }
            }
        }

        Text(
            "Auto-find requires HTP-1 firmware 2.1.2 or newer. Updating your HTP-1 to that version or later is highly recommended for use with this app. Older firmware can still connect by address above.",
            style = Theme.controlLabel, color = Theme.textLow, textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 32.dp),
        )
    }
}

@Composable
fun ConnectingScreen(vm: AppViewModel) {
    Column(
        Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = Theme.accent)
        Spacer(Modifier.height(14.dp))
        Text(
            "Connecting to ${vm.lastKnownName ?: "your HTP-1"}…",
            style = Theme.controlLabel, color = Theme.textMid,
        )
    }
}

/** Unreachable ≥5 s, or the device itself is offline. */
@Composable
fun TakeoverScreen(vm: AppViewModel, offline: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = Theme.pageGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            if (offline) Icons.Filled.WifiOff else Icons.Filled.Warning,
            null, tint = Theme.warnText, modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            if (offline) "No network connection" else "Can't reach the processor",
            style = Theme.title, color = Theme.textHi,
        )
        if (offline) {
            Spacer(Modifier.height(8.dp))
            Text(
                "This device isn't connected to a network. Join your home Wi-Fi to control the processor.",
                style = Theme.controlLabel, color = Theme.textMid, textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        Card(background = Theme.surface1) {
            Text(vm.lastKnownName ?: "HTP-1", style = Theme.rowTitle, color = Theme.textHi)
            Text(vm.host ?: "", style = Theme.numeric(13, FontWeight.Normal), color = Theme.textMid)
        }
        Spacer(Modifier.height(20.dp))
        if (!offline) {
            Button(
                onClick = { vm.retryNow() },
                colors = ButtonDefaults.buttonColors(containerColor = Theme.accent, contentColor = Theme.onAccent),
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(Theme.radiusTile),
            ) { Text("Retry now", style = Theme.rowTitle) }
        }
    }
}
