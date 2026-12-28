package com.psi.proofmewrong.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.psi.proofmewrong.BuildConfig
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.R
import com.psi.proofmewrong.data.ExportFormatter
import com.psi.proofmewrong.data.NotificationFilterPrefs
import com.psi.proofmewrong.domain.ArenaEloEngine
import com.psi.proofmewrong.domain.DashboardSummary
import com.psi.proofmewrong.domain.EventCategory
import com.psi.proofmewrong.domain.EventStatus
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.domain.PsiTrialRecord
import com.psi.proofmewrong.domain.StatisticalEngine
import com.psi.proofmewrong.p2p.P2pArenaNode
import com.psi.proofmewrong.p2p.P2pArenaProtocol
import com.psi.proofmewrong.service.PsiNotificationListenerService
import com.psi.proofmewrong.ui.theme.PsiTheme
import com.psi.proofmewrong.utils.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
                var availableUpdate by remember { mutableStateOf<UpdateChecker.ReleaseInfo?>(null) }
                val scope = rememberCoroutineScope()
                val context = LocalContext.current

                LaunchedEffect(summary) {
                    val computedElo = 1200.0 + summary.cumulativeZScore * 40.0
                    app.p2pNode.publishLocalScore(
                        elo = computedElo,
                        zScore = summary.cumulativeZScore,
                        hitRate = summary.hitRate * 100.0,
                        resolvedTrials = summary.resolvedTrials
                    )
                }

                LaunchedEffect(Unit) {
                    availableUpdate = withContext(Dispatchers.IO) {
                        UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
                    }
                }

                if (availableUpdate != null) {
                    val release = availableUpdate!!
                    AlertDialog(
                        onDismissRequest = { availableUpdate = null },
                        title = { Text(stringResource(R.string.update_title, release.tagName)) },
                        text = { Text(stringResource(R.string.update_body, release.versionName)) },
                        confirmButton = {
                            Button(onClick = {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(UpdateChecker.RELEASES_PAGE_URL)
                                )
                                context.startActivity(intent)
                                availableUpdate = null
                            }) {
                                Text(stringResource(R.string.update_download))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { availableUpdate = null }) {
                                Text(stringResource(R.string.update_later))
                            }
                        }
                    )
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        @OptIn(ExperimentalMaterial3Api::class)
                        TopAppBar(
                            title = {
                                Text(
                                    stringResource(R.string.app_name),
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                    },
                    bottomBar = {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Default.Analytics, contentDescription = null) },
                                label = { Text(stringResource(R.string.tab_stats)) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Default.History, contentDescription = null) },
                                label = { Text(stringResource(R.string.tab_log)) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Default.Hub, contentDescription = null) },
                                label = { Text(stringResource(R.string.tab_arena)) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                                label = { Text(stringResource(R.string.tab_setup)) }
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
                                        exportMessage = context.getString(
                                            R.string.export_csv_saved,
                                            file.absolutePath,
                                            all.size
                                        )
                                    }
                                },
                                onExportJson = {
                                    scope.launch {
                                        val all = repository.getAllRecords()
                                        val file = File(context.filesDir, "psi_trials_export.json")
                                        file.writeText(ExportFormatter.toJson(all))
                                        exportMessage = context.getString(
                                            R.string.export_json_saved,
                                            file.absolutePath,
                                            all.size
                                        )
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1F2D6B), Color(0xFF121C3D))
                        )
                    )
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.cumulative_z_score, summary.cumulativeZScore),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(
                            R.string.events_summary,
                            summary.totalEvents,
                            summary.resolvedTrials,
                            summary.skippedTrials
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD5DCFA)
                    )
                    Text(
                        text = stringResource(
                            R.string.rates_summary,
                            summary.hitRate * 100.0,
                            summary.frequencyBaselineRate * 100.0,
                            summary.randomBaselineRate * 100.0
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB5C0EB)
                    )
                    Text(
                        text = stringResource(
                            R.string.metrics_summary,
                            summary.meanSurprisalBits,
                            summary.meanBrierScore,
                            summary.skipRate * 100.0
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB5C0EB)
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = stringResource(R.string.card_messages),
                    trials = summary.messageStats.totalTrials,
                    hitRate = summary.messageStats.hitRate,
                    zScore = summary.messageStats.zScore,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = stringResource(R.string.card_calls),
                    trials = summary.callStats.totalTrials,
                    hitRate = summary.callStats.hitRate,
                    zScore = summary.callStats.zScore,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(
                    title = stringResource(R.string.card_high_conf),
                    trials = summary.highConfidenceStats.totalTrials,
                    hitRate = summary.highConfidenceStats.hitRate,
                    zScore = summary.highConfidenceStats.zScore,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = stringResource(R.string.card_low_conf),
                    trials = summary.lowConfidenceStats.totalTrials,
                    hitRate = summary.lowConfidenceStats.hitRate,
                    zScore = summary.lowConfidenceStats.zScore,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.test_simulator),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSimulateTrigger(EventType.MESSAGE) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.btn_test_message))
                        }
                        Button(onClick = { onSimulateTrigger(EventType.CALL) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.btn_test_call))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onExportCsv, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.btn_export_csv))
                        }
                        OutlinedButton(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.btn_export_json))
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
    Card(
        modifier = modifier,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.stat_trials, trials), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.stat_hit_rate, hitRate * 100.0), style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.stat_z, zScore),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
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
                stringResource(R.string.log_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(records, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${item.eventType.name} • ${item.actualSenderName}",
                            fontWeight = FontWeight.Bold
                        )
                        val badge = when {
                            item.status == EventStatus.SKIPPED -> stringResource(R.string.badge_skip)
                            item.isBinaryHit -> stringResource(R.string.badge_hit)
                            else -> stringResource(R.string.badge_miss)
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
                        text = stringResource(
                            R.string.log_prior_line,
                            formatter.format(Date(item.timestampMillis)),
                            item.actualPrior * 100.0,
                            item.surprisalBits
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.freeTextGuess.isNotBlank()) {
                        Text(
                            stringResource(R.string.log_freetext, item.freeTextGuess),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaDemoTab(p2pNode: P2pArenaNode) {
    val isRunning by p2pNode.isRunning.collectAsState()
    val listenPort by p2pNode.listenPort.collectAsState()
    val peers by p2pNode.peers.collectAsState()
    val leaderboard by p2pNode.leaderboard.collectAsState()
    val currentNickname by p2pNode.nickname.collectAsState()
    val sharedItems by p2pNode.sharedItems.collectAsState()
    val peerElos by p2pNode.peerElos.collectAsState()
    val statusLog by p2pNode.statusLog.collectAsState()

    var nicknameDraft by remember(currentNickname) { mutableStateOf(currentNickname) }
    var manualAddress by remember { mutableStateOf("") }
    var shareTipText by remember { mutableStateOf("") }
    var shareSummaryText by remember { mutableStateOf("") }
    var round by remember { mutableIntStateOf(1) }
    var lastResult by remember { mutableStateOf<String?>(null) }

    val localElo = leaderboard.firstOrNull { it.peerId == p2pNode.localPeerId }?.elo
        ?: peerElos[p2pNode.localPeerId]
        ?: 1200.0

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
                summary = "Anonymous foreign call (+44) — suspected phishing",
                priorProbability = 0.04
            )
        }
    }
    val decoys = remember(round, sharedItems) {
        val peerDecoys = sharedItems.drop(1).take(3).map {
            ArenaEloEngine.AnonymizedEvent(it.itemId, it.category, it.anonymizedSummary, it.priorProbability)
        }
        val fallback = listOf(
            ArenaEloEngine.AnonymizedEvent("d1_$round", EventCategory.DELIVERY, "Parcel courier ringing at the door", 0.12),
            ArenaEloEngine.AnonymizedEvent("d2_$round", EventCategory.FAMILY_DAILY, "Quick dinner question from family", 0.35),
            ArenaEloEngine.AnonymizedEvent("d3_$round", EventCategory.WORK_URGENT, "Urgent project deadline follow-up", 0.22)
        )
        (peerDecoys + fallback).take(3)
    }
    val challenge = remember(round, trueEvent, decoys) {
        ArenaEloEngine.createDecoyChallenge(
            challengeId = "ch_${trueEvent.eventId}_$round",
            freeTextTip = activeItem?.freeTextTip ?: "Scam call from abroad",
            trueEvent = trueEvent,
            decoyPool = decoys
        )
    }

    val context = LocalContext.current

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.arena_nickname_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = nicknameDraft,
                        onValueChange = { nicknameDraft = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { nicknameDraft = p2pNode.rerollNickname() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🎲 ${stringResource(R.string.arena_nickname_roll)}")
                        }
                        Button(
                            onClick = { p2pNode.setNickname(nicknameDraft) },
                            enabled = nicknameDraft.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.arena_nickname_save))
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.arena_leaderboard_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    leaderboard.forEachIndexed { idx, entry ->
                        val isMe = entry.peerId == p2pNode.localPeerId
                        Text(
                            text = stringResource(
                                R.string.arena_leaderboard_row,
                                idx + 1,
                                if (isMe) "${entry.nickname} (You)" else entry.nickname,
                                entry.elo,
                                entry.zScore,
                                entry.hitRate
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal,
                            color = if (isMe) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.arena_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(
                            R.string.arena_status_line,
                            localElo,
                            p2pNode.localAlias,
                            if (listenPort > 0) listenPort.toString() else "—"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(statusLog, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = { if (isRunning) p2pNode.stop() else p2pNode.start() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (isRunning) stringResource(R.string.arena_p2p_stop)
                            else stringResource(R.string.arena_p2p_start)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualAddress,
                            onValueChange = { manualAddress = it },
                            label = { Text(stringResource(R.string.arena_peer_hint)) },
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
                            Text(stringResource(R.string.arena_sync))
                        }
                    }
                    if (peers.isNotEmpty()) {
                        Text(
                            stringResource(R.string.arena_connected_peers, peers.size),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall
                        )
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
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.arena_share_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = shareTipText,
                        onValueChange = { shareTipText = it },
                        label = { Text(stringResource(R.string.arena_share_tip_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = shareSummaryText,
                        onValueChange = { shareSummaryText = it },
                        label = { Text(stringResource(R.string.arena_share_summary_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            p2pNode.publishItem(
                                P2pArenaProtocol.SharedArenaItem(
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
                        Text(stringResource(R.string.arena_share_send))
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
                    Text(stringResource(R.string.arena_decoy_title), style = MaterialTheme.typography.labelLarge)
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
                            P2pArenaProtocol.P2pVote(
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
                        context.getString(R.string.arena_vote_hit, localElo, newElo)
                    } else {
                        context.getString(R.string.arena_vote_miss, localElo, newElo)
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
        mutableStateOf(NotificationFilterPrefs.load(context))
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.setup_overlay_title), fontWeight = FontWeight.Bold)
                    Text(
                        if (canDrawOverlays) stringResource(R.string.setup_status_active)
                        else stringResource(R.string.setup_status_inactive)
                    )
                    Button(onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }) {
                        Text(stringResource(R.string.setup_open_overlay))
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.setup_listener_title), fontWeight = FontWeight.Bold)
                    Text(
                        if (isListenerEnabled) stringResource(R.string.setup_status_active)
                        else stringResource(R.string.setup_status_inactive)
                    )
                    Button(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) {
                        Text(stringResource(R.string.setup_open_listener))
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.setup_categories_title), fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.setup_categories_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilterToggleRow(
                        title = stringResource(R.string.cat_calls_title),
                        subtitle = stringResource(R.string.cat_calls_sub),
                        checked = filterConfig.interceptCalls,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptCalls = it)
                            NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                    FilterToggleRow(
                        title = stringResource(R.string.cat_msgs_title),
                        subtitle = stringResource(R.string.cat_msgs_sub),
                        checked = filterConfig.interceptMessages,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptMessages = it)
                            NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                    FilterToggleRow(
                        title = stringResource(R.string.cat_social_title),
                        subtitle = stringResource(R.string.cat_social_sub),
                        checked = filterConfig.interceptSocialComments,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptSocialComments = it)
                            NotificationFilterPrefs.save(context, filterConfig)
                        }
                    )
                    FilterToggleRow(
                        title = stringResource(R.string.cat_status_title),
                        subtitle = stringResource(R.string.cat_status_sub),
                        checked = filterConfig.interceptStatusUpdates,
                        onCheckedChange = {
                            filterConfig = filterConfig.copy(interceptStatusUpdates = it)
                            NotificationFilterPrefs.save(context, filterConfig)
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
