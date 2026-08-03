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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.htp1.controller.AppViewModel
import app.htp1.controller.theme.Theme
import app.htp1.shared.beq.BeqCatalogEntry
import app.htp1.shared.beq.BeqSearchFilters
import app.htp1.shared.client.BeqResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val RESULT_CAP = 300

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeqPickerSheet(vm: AppViewModel) {
    if (!vm.beqPickerShown) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = {
        vm.beqPickerShown = false
        vm.beqPickerInitialDigest = null
    }

    var query by remember { mutableStateOf("") }
    var contentType by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<BeqCatalogEntry>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    // Deep-link straight to the active entry's detail when opened from a chip.
    var detail by remember {
        mutableStateOf(vm.beqPickerInitialDigest?.let { vm.beqEntry(it) })
    }

    val catalog = vm.catalog

    LaunchedEffect(query, contentType, catalog) {
        if (catalog == null) return@LaunchedEffect
        searching = true
        delay(300)
        results = withContext(Dispatchers.Default) {
            catalog.search(BeqSearchFilters(query = query, contentType = contentType))
                .take(RESULT_CAP)
        }
        searching = false
    }

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        containerColor = Theme.surface1,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            // Bespoke header: back (in detail) / title / close.
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (detail != null) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
                        tint = Theme.textHi,
                        modifier = Modifier
                            .size(34.dp).clip(CircleShape)
                            .clickable { detail = null }
                            .padding(6.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(
                    if (detail != null) "Bass EQ" else "Bass EQ Catalog",
                    style = Theme.title, color = Theme.textHi,
                )
                Spacer(Modifier.weight(1f))
                if (detail == null) {
                    Icon(
                        Icons.Filled.Refresh, contentDescription = "Update catalog",
                        tint = if (vm.catalogRefreshing) Theme.textDisabled else Theme.accentText,
                        modifier = Modifier
                            .size(34.dp).clip(CircleShape)
                            .clickable(enabled = !vm.catalogRefreshing) { vm.refreshCatalog() }
                            .padding(6.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                }
                Icon(
                    Icons.Filled.Close, contentDescription = "Close",
                    tint = Theme.textHi,
                    modifier = Modifier
                        .size(34.dp).clip(CircleShape).background(Theme.surface3)
                        .clickable(onClick = close)
                        .padding(7.dp),
                )
            }

            val entry = detail
            if (entry != null) {
                BeqDetail(vm, entry, onDone = close)
            } else if (catalog == null) {
                Box(Modifier.fillMaxWidth().padding(vertical = 60.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Theme.accent)
                }
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search movies and TV", color = Theme.textLow) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = Theme.textMid) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Theme.textHi,
                        unfocusedTextColor = Theme.textHi,
                        focusedBorderColor = Theme.accent,
                        unfocusedBorderColor = Theme.surface3,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Segmented(
                    listOf(
                        SegmentOption("all", "All"),
                        SegmentOption("film", "Movies"),
                        SegmentOption("TV", "TV"),
                    ),
                    contentType ?: "all",
                ) { contentType = if (it == "all") null else it }
                Spacer(Modifier.height(10.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(results, key = { it.digest }) { e ->
                        BeqRow(e, active = vm.mso?.peq?.beqActive == e.digest) { detail = e }
                    }
                    item {
                        val note = when {
                            searching -> "Searching…"
                            results.size == RESULT_CAP -> "Showing first $RESULT_CAP results. Keep typing to narrow down."
                            results.isEmpty() -> "No matches"
                            else -> null
                        }
                        note?.let {
                            Text(
                                it, style = Theme.controlLabel, color = Theme.textLow,
                                modifier = Modifier.padding(vertical = 14.dp),
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BeqRow(entry: BeqCatalogEntry, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Theme.radiusTile))
            .background(if (active) Theme.selectedFill else Theme.surface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (active) {
            Icon(Icons.Filled.GraphicEq, null, tint = Theme.accentText, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                entry.displayTitle, style = Theme.rowTitle,
                color = if (active) Theme.accentText else Theme.textHi,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val caption = listOfNotNull(
                entry.year,
                entry.audioTypes.firstOrNull(),
                entry.edition?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (caption.isNotEmpty()) {
                Text(caption, style = Theme.controlLabel, color = Theme.textMid, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BeqDetail(vm: AppViewModel, entry: BeqCatalogEntry, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val isActive = vm.mso?.peq?.beqActive == entry.digest
    var applying by remember { mutableStateOf(false) }
    var bandsWarning by remember { mutableStateOf(false) }

    val apply: () -> Unit = {
        val filters = entry.toBeqFilters()
        if (filters == null) {
            vm.show("This entry uses filters the HTP-1 can't apply")
        } else {
            applying = true
            scope.launch {
                when (val r = vm.controller.applyBeq(entry.digest, filters)) {
                    BeqResult.Applied -> { vm.show("Bass EQ applied"); onDone() }
                    BeqResult.Locked -> vm.show("PEQ is locked by the web UI right now")
                    BeqResult.NotConnected -> vm.show("Not connected to the processor")
                    is BeqResult.TooManyFilters ->
                        vm.show("Needs ${r.needed} bands but the HTP-1 has ${r.capacity}")
                    else -> {}
                }
                applying = false
            }
        }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(entry.displayTitle, style = Theme.title, color = Theme.textHi)
            val caption = listOfNotNull(entry.year, entry.runtime, entry.rating).joinToString(" · ")
            if (caption.isNotEmpty()) {
                Text(caption, style = Theme.controlLabel, color = Theme.textMid, modifier = Modifier.padding(top = 4.dp))
            }
        }
        entry.warning?.takeIf { it.isNotBlank() }?.let { warning ->
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radiusTile))
                        .background(Theme.warnSurface)
                        .border(1.dp, Theme.warnBorder, RoundedCornerShape(Theme.radiusTile))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Warning, null, tint = Theme.warnText, modifier = Modifier.size(18.dp))
                    Text(warning, style = Theme.controlLabel, color = Theme.warnText)
                }
            }
        }
        item {
            Card(background = Theme.surface2) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailLine("Audio", entry.audioTypes.joinToString(", ").ifEmpty { null })
                    DetailLine("Source", entry.source)
                    DetailLine("Edition", entry.edition?.takeIf { it.isNotBlank() })
                    DetailLine("Author", entry.author)
                    DetailLine("Suggested MV", entry.mv?.takeIf { it.isNotBlank() && it != "0.0" })
                    DetailLine("Bands", "${entry.filters.sumOf { it.count }}")
                }
            }
        }
        entry.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            item { Text(overview, style = Theme.controlLabel, color = Theme.textMid) }
        }
        item {
            if (isActive) {
                Button(
                    onClick = {
                        scope.launch {
                            vm.controller.clearBeq()
                            vm.show("Bass EQ cleared")
                            onDone()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Theme.surface3, contentColor = Theme.textHi),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(Theme.radiusTile),
                ) { Text("Clear this Bass EQ", style = Theme.rowTitle) }
            } else {
                Button(
                    onClick = {
                        if (!vm.beqBandsWarningShown && vm.controller.beqUserBandsAtRisk().isNotEmpty()) {
                            bandsWarning = true
                        } else {
                            apply()
                        }
                    },
                    enabled = !applying,
                    colors = ButtonDefaults.buttonColors(containerColor = Theme.accent, contentColor = Theme.onAccent),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(Theme.radiusTile),
                ) {
                    if (applying) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Theme.onAccent, strokeWidth = 2.dp)
                    } else {
                        Text("Apply Bass EQ", style = Theme.rowTitle)
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (bandsWarning) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { bandsWarning = false },
            containerColor = Theme.surface2,
            title = { Text("Overwrite PEQ bands?", color = Theme.textHi) },
            text = {
                Text(
                    "Applying a Bass EQ writes the processor's 16 PEQ bands. Bands you set in the web UI will be replaced. Clearing the Bass EQ later zeroes them, it does not restore them.",
                    color = Theme.textMid,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    bandsWarning = false
                    vm.beqBandsWarningShown = true
                    apply()
                }) { Text("Apply", color = Theme.accentText) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { bandsWarning = false }) {
                    Text("Cancel", color = Theme.textMid)
                }
            },
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String?) {
    if (value == null) return
    Row {
        Text(label, style = Theme.controlLabel, color = Theme.textLow, modifier = Modifier.padding(end = 10.dp))
        Spacer(Modifier.weight(1f))
        Text(value, style = Theme.controlLabel, fontWeight = FontWeight.Medium, color = Theme.textHi)
    }
}
