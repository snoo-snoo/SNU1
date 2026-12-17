package com.snoo.snu1.ui

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.snoo.snu1.data.PrinterStatus
import com.snoo.snu1.data.SliceJobResponse
import com.snoo.snu1.data.ToolheadInfo

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Snu1Screen(
    viewModel: Snu1ViewModel,
    onPickFile: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val clipboard = LocalClipboardManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("SNU1", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        StatusPill(state.serverReachable, state.printerStatus)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshStatus() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Aktualisieren")
                    }
                    IconButton(onClick = { viewModel.openSettings() }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Server-Einstellungen")
                    }
                },
            )
        },
        bottomBar = {
            PrinterBottomBar(
                status = state.printerStatus,
                onPause = { viewModel.controlPrinter("pause") },
                onResume = { viewModel.controlPrinter("resume") },
                onCancel = { viewModel.controlPrinter("cancel") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Feedback banners
            AnimatedVisibility(visible = state.errorMessage != null) {
                state.errorMessage?.let { msg ->
                    BannerCard(
                        text = msg,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        isError = true,
                        onDismiss = { viewModel.clearMessages() },
                    )
                }
            }
            AnimatedVisibility(visible = state.successMessage != null) {
                state.successMessage?.let { msg ->
                    BannerCard(
                        text = msg,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        isError = false,
                        onDismiss = { viewModel.clearMessages() },
                    )
                }
            }

            // 1. Model Input Card
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "1. Modell wählen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )

                    FilledTonalButton(
                        onClick = onPickFile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Datei öffnen (.stp, .stl, .3mf, .zip)")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.urlInput,
                            onValueChange = { viewModel.updateUrlInput(it) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("Thingiverse / Printables Link") },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        clipboard.getText()?.text?.let { text ->
                                            viewModel.updateUrlInput(text)
                                            if (text.contains("http")) {
                                                viewModel.importFromUrl(text)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, contentDescription = "Einfügen")
                                }
                            },
                        )

                        Button(
                            onClick = { viewModel.importFromUrl() },
                            enabled = !state.isImporting && state.urlInput.isNotBlank(),
                            modifier = Modifier.height(54.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            if (state.isImporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text("Laden")
                            }
                        }
                    }

                    // Active loaded file / multi-file Thingiverse picker
                    state.importedPackage?.let { pkg ->
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                pkg.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { viewModel.clearModel() }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Leeren", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (pkg.files.size > 1) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                pkg.files.forEach { file ->
                                    FilterChip(
                                        selected = state.selectedImportedFile?.fileId == file.fileId,
                                        onClick = { viewModel.selectImportedFile(file) },
                                        label = { Text(file.filename, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    )
                                }
                            }
                        } else {
                            pkg.files.firstOrNull()?.let { f ->
                                Text(
                                    f.filename,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    state.localModel?.let { local ->
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    local.filename,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                local.sizeBytes?.let { bytes ->
                                    Text(
                                        formatBytes(bytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(onClick = { viewModel.clearModel() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Entfernen")
                            }
                        }
                    }
                }
            }

            // 2. KISS Slicing Options Card
            AnimatedVisibility(visible = state.hasActiveModel) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            "2. Druck-Optionen",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )

                        // Toolheads T1..T4
                        Text("Toolhead / Filament", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.printerStatus.toolheads.take(4).forEach { th ->
                                ToolheadChip(
                                    toolhead = th,
                                    selected = state.selectedToolhead == th.index,
                                    onClick = { viewModel.selectToolhead(th.index) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Quality Presets
                        Text("Qualität", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                "fast" to "Schnell\n0.28",
                                "standard" to "Standard\n0.20",
                                "fine" to "Fein\n0.12",
                            ).forEach { (key, label) ->
                                val selected = state.quality == key
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { viewModel.selectQuality(key) },
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text(
                                        label,
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                        }

                        // Supports + Copies row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("Stützen (Auto Tree)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    if (state.supports) "Aktiviert" else "Aus",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.supports,
                                onCheckedChange = { viewModel.setSupports(it) },
                            )
                        }

                        // Infill + Copies
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(15, 25, 50).forEach { pct ->
                                    FilterChip(
                                        selected = state.infill == pct,
                                        onClick = { viewModel.selectInfill(pct) },
                                        label = { Text("$pct %") },
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.adjustCopies(-1) },
                                    enabled = state.copies > 1,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Weniger")
                                }
                                Text(
                                    "${state.copies}×",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                IconButton(
                                    onClick = { viewModel.adjustCopies(+1) },
                                    enabled = state.copies < 20,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Mehr")
                                }
                            }
                        }

                        Button(
                            onClick = { viewModel.sliceCurrentModel() },
                            enabled = !state.isSlicing && !state.isSending,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            if (state.isSlicing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("OrcaSlicer rechnet auf tilda…")
                            } else {
                                Text("Mit OrcaSlicer slicen", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // 3. Slice Preview & Send Card
            AnimatedVisibility(visible = state.sliceJob != null) {
                state.sliceJob?.let { job ->
                    SliceResultCard(
                        job = job,
                        thumbnailUrl = viewModel.api.absoluteUrl(job.thumbnailUrl),
                        isSending = state.isSending,
                        onSendOnly = { viewModel.sendCurrentJob(startPrint = false) },
                        onSendAndPrint = { viewModel.requestStartPrintConfirmation() },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    // Settings Dialog (only 1 field: tilda server URL)
    if (state.showSettingsDialog) {
        var draftUrl by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
        AlertDialog(
            onDismissRequest = { viewModel.closeSettings() },
            title = { Text("Server-Adresse (tilda)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Adresse des SNU1 Docker-Servers auf tilda im Heimnetz:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        singleLine = true,
                        placeholder = { Text("http://tilda:8090") },
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.saveServerUrl(draftUrl) }) {
                    Text("Speichern")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.closeSettings() }) {
                    Text("Abbrechen")
                }
            },
        )
    }

    // Safety check before remote print start
    if (state.showConfirmPrintDialog) {
        val job = state.sliceJob
        AlertDialog(
            onDismissRequest = { viewModel.dismissStartPrintConfirmation() },
            icon = { Icon(Icons.Rounded.Print, contentDescription = null) },
            title = { Text("Druck auf Snapmaker U1 starten?") },
            text = {
                Text(
                    "Bitte kurz prüfen, ob das Druckbett frei ist.\n\n" +
                        "Datei: ${job?.gcodeFilename.orEmpty()}\n" +
                        "Toolhead: T${(job?.toolhead ?: 0) + 1} (${job?.material.orEmpty()})" +
                        (job?.printTimeText?.let { "\nDauer: $it" } ?: ""),
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.sendCurrentJob(startPrint = true) }) {
                    Text("Ja, jetzt drucken")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissStartPrintConfirmation() }) {
                    Text("Abbrechen")
                }
            },
        )
    }
}

@Composable
private fun StatusPill(serverReachable: Boolean, status: PrinterStatus) {
    val (label, dotColor) = when {
        !serverReachable -> "tilda offline" to Color(0xFF9CA3AF)
        !status.online -> "U1 offline" to Color(0xFFEF4444)
        status.state == "printing" -> "Druckt ${status.progress.toInt()}%" to Color(0xFF22C55E)
        status.state == "paused" -> "Pausiert" to Color(0xFFF59E0B)
        else -> "U1 bereit" to Color(0xFF10B981)
    }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ToolheadChip(
    toolhead: ToolheadInfo,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val filamentColor = remember(toolhead.colorHex) {
        try {
            Color(AndroidColor.parseColor(toolhead.colorHex))
        } catch (_: Exception) {
            Color.Gray
        }
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(filamentColor)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            Text(
                toolhead.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                toolhead.material,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SliceResultCard(
    job: SliceJobResponse,
    thumbnailUrl: String?,
    isSending: Boolean,
    onSendOnly: () -> Unit,
    onSendAndPrint: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "3. Vorschau & Drucken",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            if (thumbnailUrl != null) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = "Druckvorschau",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentScale = ContentScale.Fit,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatChip("Dauer", job.printTimeText ?: "–")
                StatChip("Filament", job.filamentGrams?.let { "$it g" } ?: "–")
                StatChip("Kopf", "T${job.toolhead + 1} · ${job.material}")
            }

            job.warnings.forEach { warning ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(warning, style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onSendOnly,
                    enabled = !isSending,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nur senden")
                }

                Button(
                    onClick = onSendAndPrint,
                    enabled = !isSending,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Jetzt drucken")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PrinterBottomBar(
    status: PrinterStatus,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val active = status.state == "printing" || status.state == "paused"
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (active) {
                LinearProgressIndicator(
                    progress = { (status.progress / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !status.online -> "Snapmaker U1 nicht verbunden"
                            active -> status.filename ?: "Druck läuft"
                            else -> "Snapmaker U1 · Bereit"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val tempText = buildString {
                        status.bedTemp?.let { append("Bett ${it.toInt()}°C") }
                        val activeNozzle = status.toolheads.firstOrNull { (it.target ?: 0.0) > 0 } ?: status.toolheads.firstOrNull()
                        activeNozzle?.temperature?.let {
                            if (isNotEmpty()) append(" · ")
                            append("${activeNozzle.label} ${it.toInt()}°C")
                        }
                        if (active) {
                            if (isNotEmpty()) append(" · ")
                            append("${status.progress.toInt()} %")
                        }
                    }
                    if (tempText.isNotEmpty()) {
                        Text(
                            tempText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (status.state == "printing") {
                    IconButton(onClick = onPause) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pausieren")
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Abbrechen")
                    }
                } else if (status.state == "paused") {
                    IconButton(onClick = onResume) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Fortsetzen")
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Abbrechen")
                    }
                }
            }
        }
    }
}

@Composable
private fun BannerCard(
    text: String,
    containerColor: Color,
    contentColor: Color,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (isError) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Schließen", modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_000_000 -> String.format("%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000 -> String.format("%.0f KB", bytes / 1_000.0)
        else -> "$bytes B"
    }
}
