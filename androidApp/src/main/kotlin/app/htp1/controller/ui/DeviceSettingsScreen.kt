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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.htp1.controller.AppViewModel
import app.htp1.controller.theme.Theme
import app.htp1.shared.state.MsoView

@Composable
fun DeviceSettingsScreen(vm: AppViewModel) {
    val mso = vm.mso ?: return
    val uriHandler = LocalUriHandler.current
    var confirmForget by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (mso.firmware.updateAvailable) {
            UpdateCard(vm)
        }

        SectionLabel("Processor")
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow("Name", mso.unitName)
                InfoRow("Model", "HTP-1")
                InfoRow("Firmware", mso.firmware.swVer ?: "Unknown")
                InfoRow("Serial", mso.firmware.serialNumber ?: "Unknown")
                InfoRow("Address", vm.host ?: "")
            }
        }

        vm.host?.let { host ->
            Card {
                Row(
                    Modifier.clickable { uriHandler.openUri("http://$host/") },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Open the web UI", style = Theme.rowTitle, color = Theme.textHi)
                        Text(
                            "Full setup: speakers, calibration, PEQ bands and more",
                            style = Theme.controlLabel, color = Theme.textMid,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, null, tint = Theme.accentText, modifier = Modifier.size(20.dp))
                }
            }
        }

        SectionLabel("Inputs shown in this app")
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Hiding an input here only hides it in this app. The web UI and other remotes are not affected.",
                    style = Theme.controlLabel, color = Theme.textLow,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                mso.inputs.sortedBy { it.order }.forEach { input ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            input.label, style = Theme.label, color = Theme.textHi,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        AmberToggle(vm.isInputVisible(input.id)) {
                            vm.setInputVisibleLocally(input.id, it)
                        }
                    }
                }
            }
        }

        SectionLabel("Bass EQ catalog")
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Catalog", style = Theme.rowTitle, color = Theme.textHi)
                    Text(
                        vm.catalog?.let { "${it.entries.size} titles" } ?: "Loading…",
                        style = Theme.controlLabel, color = Theme.textMid,
                    )
                }
                TextButton(onClick = { vm.refreshCatalog() }, enabled = !vm.catalogRefreshing) {
                    Text(
                        if (vm.catalogRefreshing) "Updating…" else "Update",
                        color = if (vm.catalogRefreshing) Theme.textDisabled else Theme.accentText,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        SectionLabel("This app")
        Card {
            Row(
                Modifier.clickable { confirmForget = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Forget this processor", style = Theme.rowTitle, color = Theme.errorText)
            }
        }
        Spacer(Modifier.height(4.dp))
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            containerColor = Theme.surface2,
            title = { Text("Forget this processor?", color = Theme.textHi) },
            text = {
                Text(
                    "The app returns to setup and you can search again or enter an address.",
                    color = Theme.textMid,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmForget = false; vm.forgetDevice() }) {
                    Text("Forget", color = Theme.errorText)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) { Text("Cancel", color = Theme.textMid) }
            },
        )
    }
}

@Composable
private fun UpdateCard(vm: AppViewModel) {
    val uriHandler = LocalUriHandler.current
    Card(background = Theme.surface2) {
        Row(
            Modifier.clickable { vm.host?.let { uriHandler.openUri("http://$it/#/system") } },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(38.dp).background(Theme.selectedFill, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.SystemUpdate, null, tint = Theme.accentText, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Firmware update available", style = Theme.rowTitle, color = Theme.textHi)
                Text(
                    "Install it from the HTP-1 web UI's System page",
                    style = Theme.controlLabel, color = Theme.textMid,
                )
            }
            Icon(Icons.AutoMirrored.Filled.ExitToApp, null, tint = Theme.accentText, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Theme.label, color = Theme.textMid, modifier = Modifier.padding(end = 16.dp))
        Text(
            value, style = Theme.numeric(15, FontWeight.Medium), color = Theme.textHi,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}
