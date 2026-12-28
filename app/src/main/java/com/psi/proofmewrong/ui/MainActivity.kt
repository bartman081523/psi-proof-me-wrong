package com.psi.proofmewrong.ui

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.data.ExportFormatter
import com.psi.proofmewrong.domain.ArenaEloEngine
import com.psi.proofmewrong.domain.DashboardSummary
import com.psi.proofmewrong.domain.EventCategory
import com.psi.proofmewrong.domain.EventStatus
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.domain.PsiTrialRecord
import com.psi.proofmewrong.domain.StatisticalEngine
import com.psi.proofmewrong.service.PsiNotificationListenerService
import com.psi.proofmewrong.ui.theme.PsiTheme
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PsiApplication
        val repository = app.repository

        setContent {
            PsiTheme {
                val records by repository.trialsFlow.collectAsState(initial = emptyList())
                val summary = remember(records) {
                    StatisticalEngine.computeDashboardSummary(records)
                }
                var selectedTab by remember { mutableIntStateOf(0) }
                var exportMessage by remember { mutableStateOf<String?>(null) }
                var availableUpdate by remember { mutableStateOf<com.psi.proofmewrong.utils.UpdateChecker.ReleaseInfo?>(null) }
                val scope = rememberCoroutineScope()
                val context = LocalContext.current

                LaunchedEffect(Unit) {
                    availableUpdate = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.psi.proofmewrong.utils.UpdateChecker.checkForUpdate(
                            com.psi.proofmewrong.BuildConfig.VERSION_NAME
                        )
                    }
                }

                if (availableUpdate != null) {
                    val release = availableUpdate!!
                    AlertDialog(
                        onDismissRequest = { availableUpdate = null },
                        title = { Text("Update verfügbar (${release.tagName})") },
                        text = {
                            Text("Eine neue Version (${release.versionName}) von Psi-Proof me wrong ist auf GitHub verfügbar.")
                        },
                        confirmButton = {
                            Button(onClick = {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(com.psi.proofmewrong.utils.UpdateChecker.RELEASES_PAGE_URL)
                                )
                                context.startActivity(intent)
                                availableUpdate = null
                            }) {
                                Text("Herunterladen")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { availableUpdate = null }) {
                                Text("Später")
                            }
                        }
                    )
                }

                Scaffold(
                    topBar = {
                        @OptIn(ExperimentalMaterial3Api::class)
                        TopAppBar(
                            title = { Text("Psi-Proof me wrong") }
                        )
                    },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Text("Σ") },
                                label = { Text("Statistik") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Text("≡") },
                                label = { Text("Protokoll") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Text("⚔") },
                                label = { Text("Arena") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Text("⚙") },
                                label = { Text("Setup") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 16.dp)
                    ) {
                        when (selectedTab) {
                            0 -> DashboardTab(
                                summary = summary,
                                exportMessage = exportMessage,
                                onSimulateTrigger = { eventType ->
                                    val contacts = listOf(
                                        "alex" to "Alex",
                                        "mama" to "Mama",
                                        "paketdienst" to "Paketdienst",
                                        "kollege_jan" to "Jan (Arbeit)",
                                        "unbekannt_spam" to "Unbekannte Nummer"
                                    )
                                    val pick = contacts.random()
                                    repository.postTrigger(
                                        PendingTrigger(
                                            triggerId = UUID.randomUUID().toString(),
                                            eventType = eventType,
                                            sourcePackage = "com.psi.simulator",
                                            actualSenderId = pick.first,
                                            actualSenderName = pick.second,
                                            timestampMillis = System.currentTimeMillis()
                                        )
                                    )
                                    context.startActivity(
                                        Intent(context, OverlayPromptActivity::class.java)
                                    )
                                },
                                onExportCsv = {
                                    scope.launch {
                                        val all = repository.getAllRecords()
                                        val file = File(context.filesDir, "psi_trials_export.csv")
                                        file.writeText(ExportFormatter.toCsv(all))
                                        exportMessage = "CSV gespeichert: ${file.absolutePath} (${all.size} Einträge)"
                                    }
                                },
                                onExportJson = {
                                    scope.launch {
                                        val all = repository.getAllRecords()
                                        val file = File(context.filesDir, "psi_trials_export.json")
                                        file.writeText(ExportFormatter.toJson(all))
                                        exportMessage = "JSON gespeichert: ${file.absolutePath} (${all.size} Einträge)"
                                    }
                                }
                            )

                            1 -> LogTab(records = records)
                            2 -> ArenaDemoTab(p2pNode = app.p2pNode)
                            3 -> SetupTab(context = context)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardTab(
    summary: DashboardSummary,
    exportMessage: String?,
    onSimulateTrigger: (EventType) -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = String.format(Locale.US, "Kumulativer Z-Score: %+.2f", summary.cumulativeZScore),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Events: ${summary.totalEvents} (Aufgelöst: ${summary.resolvedTrials}, Übersprungen: ${summary.skippedTrials})",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Trefferquote: %.1f%% | Frequenz-Baseline: %.1f%% | Zufalls-Baseline: %.1f%%",
                            summary.hitRate * 100.0,
                            summary.frequencyBaselineRate * 100.0,
                            summary.randomBaselineRate * 100.0
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Ø Surprisal: %.2f bits | Ø Brier-Score: %.3f | Skip-Rate: %.1f%%",
                            summary.meanSurprisalBits,
                            summary.meanBrierScore,
                            summary.skipRate * 100.0
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = "Nachrichten",
                    trials = summary.messageStats.totalTrials,
                    hitRate = summary.messageStats.hitRate,
                    zScore = summary.messageStats.zScore,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "Anrufe",
                    trials = summary.callStats.totalTrials,
                    hitRate = summary.callStats.hitRate,
                    zScore = summary.callStats.zScore,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = "Bauchgefühl",
                    trials = summary.highConfidenceStats.totalTrials,
                    hitRate = summary.highConfidenceStats.hitRate,
                    zScore = summary.highConfidenceStats.zScore,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = "Geraten",
                    trials = summary.lowConfidenceStats.totalTrials,
                    hitRate = summary.lowConfidenceStats.hitRate,
                    zScore = summary.lowConfidenceStats.zScore,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Test-Simulator", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSimulateTrigger(EventType.MESSAGE) }, modifier = Modifier.weight(1f)) {
                            Text("Nachricht testen")
                        }
                        Button(onClick = { onSimulateTrigger(EventType.CALL) }, modifier = Modifier.weight(1f)) {
                            Text("Anruf testen")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onExportCsv, modifier = Modifier.weight(1f)) {
                            Text("Export CSV")
                        }
                        OutlinedButton(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                            Text("Export JSON")
                        }
                    }
                    if (exportMessage != null) {
                        Text(
                            text = exportMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatCard(
    title: String,
    trials: Int,
    hitRate: Double,
    zScore: Double,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("Trials: $trials", style = MaterialTheme.typography.bodySmall)
            Text(
                String.format(Locale.US, "Treffer: %.1f%%", hitRate * 100.0),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                String.format(Locale.US, "Z: %+.2f", zScore),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun LogTab(records: List<PsiTrialRecord>) {
    val formatter = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()) }
    if (records.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "Noch keine Events protokolliert. Nutze \"Test-Simulator\" im Statistik-Tab.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(records, key = { it.id }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${item.eventType.name} • ${item.actualSenderName}",
                            fontWeight = FontWeight.Bold
                        )
                        val badge = when {
                            item.status == EventStatus.SKIPPED -> "SKIP"
                            item.isBinaryHit -> "TREFFER"
                            else -> "DANEBEN"
                        }
                        Text(
                            text = badge,
                            color = when {
                                item.status == EventStatus.SKIPPED -> MaterialTheme.colorScheme.tertiary
                                item.isBinaryHit -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.error
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "${formatter.format(Date(item.timestampMillis))} • Prior P(c)=${String.format(Locale.US, "%.1f%%", item.actualPrior * 100.0)} • Surprisal=${String.format(Locale.US, "%.2f", item.surprisalBits)} bits",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.freeTextGuess.isNotBlank()) {
                        Text("Freitext: \"${item.freeTextGuess}\"", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaDemoTab(p2pNode: com.psi.proofmewrong.p2p.P2pArenaNode) {
    val isRunning by p2pNode.isRunning.collectAsState()
    val listenPort by p2pNode.listenPort.collectAsState()
    val peers by p2pNode.peers.collectAsState()
    val sharedItems by p2pNode.sharedItems.collectAsState()
    val peerElos by p2pNode.peerElos.collectAsState()
    val statusLog by p2pNode.statusLog.collectAsState()

    var manualAddress by remember { mutableStateOf("") }
    var shareTipText by remember { mutableStateOf("") }
    var shareSummaryText by remember { mutableStateOf("") }
    var round by remember { mutableIntStateOf(1) }
    var lastResult by remember { mutableStateOf<String?>(null) }

    val localElo = peerElos[p2pNode.localPeerId] ?: 1200.0

    val activeItem = sharedItems.firstOrNull()
    val trueEvent = remember(round, activeItem) {
        if (activeItem != null) {
            ArenaEloEngine.AnonymizedEvent(
                eventId = activeItem.itemId,
                category = activeItem.category,
                summary = activeItem.anonymizedSummary,
                priorProbability = activeItem.priorProbability
            )
        } else {
            ArenaEloEngine.AnonymizedEvent(
                eventId = "true_$round",
                category = EventCategory.UNKNOWN_SPAM,
                summary = "Anonymer Anruf von ausländischer Vorwahl (+44) – Phishing-Verdacht",
                priorProbability = 0.04
            )
        }
    }
    val decoys = remember(round, sharedItems) {
        val peerDecoys = sharedItems.drop(1).take(3).map {
            ArenaEloEngine.AnonymizedEvent(it.itemId, it.category, it.anonymizedSummary, it.priorProbability)
        }
        val fallback = listOf(
            ArenaEloEngine.AnonymizedEvent("d1_$round", EventCategory.DELIVERY, "DHL-Paketbote klingelt wegen Abstellgenehmigung", 0.12),
            ArenaEloEngine.AnonymizedEvent("d2_$round", EventCategory.FAMILY_DAILY, "Kurze Frage zum Abendessen aus der Familie", 0.35),
            ArenaEloEngine.AnonymizedEvent("d3_$round", EventCategory.WORK_URGENT, "Rückfrage zu Projekt-Deadline vom Team", 0.22)
        )
        (peerDecoys + fallback).take(3)
    }
    val challenge = remember(round, trueEvent, decoys) {
        ArenaEloEngine.createDecoyChallenge(
            challengeId = "ch_${trueEvent.eventId}_$round",
            freeTextTip = activeItem?.freeTextTip ?: "Scam-Anruf aus dem Ausland",
            trueEvent = trueEvent,
            decoyPool = decoys
        )
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Serverlose P2P-Arena (NSD + TCP)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        String.format(
                            Locale.US,
                            "Mein Elo: %.0f | Alias: %s | Port: %s",
                            localElo,
                            p2pNode.localAlias,
                            if (listenPort > 0) listenPort.toString() else "—"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(statusLog, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (isRunning) p2pNode.stop() else p2pNode.start() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isRunning) "P2P stoppen" else "P2P starten")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            value = manualAddress,
                            onValueChange = { manualAddress = it },
                            label = { Text("Peer IP:Port (z. B. 192.168.178.50:41234)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val parts = manualAddress.trim().split(":")
                                val host = parts.getOrNull(0).orEmpty()
                                val port = parts.getOrNull(1)?.toIntOrNull()
                                if (host.isNotBlank() && port != null) {
                                    p2pNode.connectToPeer(host, port)
                                }
                            },
                            enabled = isRunning && manualAddress.contains(":")
                        ) {
                            Text("Sync")
                        }
                    }
                    if (peers.isNotEmpty()) {
                        Text("Verbundene Peers (${peers.size}):", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                        peers.forEach { p ->
                            val elo = peerElos[p.peerId] ?: p.playerElo
                            Text(
                                String.format(Locale.US, "• %s (%s:%d) — Elo %.0f", p.alias, p.host, p.port, elo),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Anonymisierten Tipp ins P2P-Netz teilen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    androidx.compose.material3.OutlinedTextField(
                        value = shareTipText,
                        onValueChange = { shareTipText = it },
                        label = { Text("Freitext-Tipp (z. B. Paketdienst)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = shareSummaryText,
                        onValueChange = { shareSummaryText = it },
                        label = { Text("Anonymisierte Auflösung (ohne Klarnamen)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            p2pNode.publishItem(
                                com.psi.proofmewrong.p2p.P2pArenaProtocol.SharedArenaItem(
                                    itemId = UUID.randomUUID().toString(),
                                    authorPeerId = p2pNode.localPeerId,
                                    authorAlias = p2pNode.localAlias,
                                    category = EventCategory.OTHER,
                                    anonymizedSummary = shareSummaryText.trim(),
                                    freeTextTip = shareTipText.trim(),
                                    priorProbability = 0.15,
                                    timestampMillis = System.currentTimeMillis()
                                )
                            )
                            shareTipText = ""
                            shareSummaryText = ""
                        },
                        enabled = shareTipText.isNotBlank() && shareSummaryText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("An alle Peers senden")
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1-aus-4 Decoy-Matching (25% Zufall, Barnum-frei):", style = MaterialTheme.typography.labelLarge)
                    Text("\"${challenge.freeTextTip}\"", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        items(challenge.options, key = { it.eventId }) { option ->
            OutlinedButton(
                onClick = {
                    val isHit = option.eventId == challenge.trueEvent.eventId
                    if (activeItem != null) {
                        p2pNode.publishVote(
                            com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pVote(
                                voteId = UUID.randomUUID().toString(),
                                itemId = activeItem.itemId,
                                voterPeerId = p2pNode.localPeerId,
                                isCorrectDecoyMatch = isHit,
                                raterReliability = 1.0,
                                timestampMillis = System.currentTimeMillis()
                            )
                        )
                    }
                    val diff = ArenaEloEngine.eventDifficultyRating(challenge.trueEvent.priorProbability)
                    val newElo = ArenaEloEngine.updatePlayerVsEventElo(localElo, diff, isHit)
                    lastResult = if (isHit) {
                        String.format(Locale.US, "Richtig zugeordnet! P2P-Vote gesendet (Elo: %.0f → %.0f)", localElo, newElo)
                    } else {
                        String.format(Locale.US, "Falsch (Decoy gewählt). P2P-Vote gesendet (Elo: %.0f → %.0f)", localElo, newElo)
                    }
                    round += 1
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("[${option.category.label}] ${option.summary}", modifier = Modifier.padding(vertical = 4.dp))
            }
        }

        if (lastResult != null) {
            item {
                Text(lastResult!!, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun SetupTab(context: Context) {
    val canDrawOverlays = Settings.canDrawOverlays(context)
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ).orEmpty()
    val listenerComponent = ComponentName(context, PsiNotificationListenerService::class.java).flattenToString()
    val isListenerEnabled = enabledListeners.contains(listenerComponent)
    var filterConfig by remember {
        mutableStateOf(com.psi.proofmewrong.data.NotificationFilterPrefs.load(context))
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Overlay-Berechtigung (SYSTEM_ALERT_WINDOW)", fontWeight = FontWeight.Bold)
                    Text(if (canDrawOverlays) "Status: Aktiv" else "Status: Nicht erteilt")
                    Button(onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }) {
                        Text("Overlay-Einstellungen öffnen")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("2. Benachrichtigungszugriff (NotificationListenerService)", fontWeight = FontWeight.Bold)
                    Text(if (isListenerEnabled) "Status: Aktiv" else "Status: Nicht aktiviert")
                    Button(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) {
                        Text("Benachrichtigungszugriff öffnen")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("3. Benachrichtigungs-Kategorien (Sane Defaults)", fontWeight = FontWeight.Bold)
                    Text(
                        "Steuert für alle Telefon-, Messenger- & Social-Apps, welche Ereignisse das Overlay auslösen (ohne Proxy-Rolle).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilterToggleRow(
                        title = "Anrufe, Video- & Gruppenanrufe",
                        subtitle = "Standard: AN (Telefon, WhatsApp, Signal, Telegram, Messenger...)",
                        checked = filterConfig.interceptCalls,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptCalls = it)
                            com.psi.proofmewrong.data.NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                    FilterToggleRow(
                        title = "SMS & Direktnachrichten (DMs)",
                        subtitle = "Standard: AN (SMS, WhatsApp, Signal, Telegram, Instagram/FB DM...)",
                        checked = filterConfig.interceptMessages,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptMessages = it)
                            com.psi.proofmewrong.data.NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                    FilterToggleRow(
                        title = "Social-Kommentare & Likes",
                        subtitle = "Standard: AUS (Facebook-Kommentare, Instagram-Likes, Feed)",
                        checked = filterConfig.interceptSocialComments,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptSocialComments = it)
                            com.psi.proofmewrong.data.NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                    FilterToggleRow(
                        title = "Status-Updates & Hintergrund",
                        subtitle = "Standard: AUS (Stories, Status, 'Nachrichten werden abgerufen')",
                        checked = filterConfig.interceptStatusUpdates,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptStatusUpdates = it)
                            com.psi.proofmewrong.data.NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun FilterToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
