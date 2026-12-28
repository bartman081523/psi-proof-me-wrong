package com.psi.proofmewrong.ui

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.data.ContactLookupHelper
import com.psi.proofmewrong.domain.ConfidenceLevel
import com.psi.proofmewrong.domain.ContactPrior
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.domain.PredictionInput
import com.psi.proofmewrong.domain.PsiTrialRecord
import com.psi.proofmewrong.ui.theme.PsiTheme
import kotlinx.coroutines.launch
import java.util.Locale

class OverlayPromptActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PsiApplication
        val repository = app.repository

        setContent {
            PsiTheme {
                val activeTrigger by repository.activeTrigger.collectAsState()
                val lastResolution by repository.lastResolution.collectAsState()
                var topContacts by remember { mutableStateOf<List<ContactPrior>>(emptyList()) }
                val scope = rememberCoroutineScope()
                val context = LocalContext.current

                LaunchedEffect(activeTrigger) {
                    topContacts = repository.getTopContacts(context, limit = 8)
                    // Activity is now visible on top; remove the loading shield so user can interact
                    com.psi.proofmewrong.service.OverlayWindowService.dismissShield()
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when {
                        lastResolution != null -> {
                            ResolutionScreen(
                                record = lastResolution!!,
                                onDone = {
                                    com.psi.proofmewrong.service.OverlayWindowService.dismissShield()
                                    finish()
                                }
                            )
                        }

                        activeTrigger != null -> {
                            PredictionOverlayScreen(
                                trigger = activeTrigger!!,
                                topContacts = topContacts,
                                onLoadAllContacts = { repository.getAllOrderedContacts(context) },
                                onSubmit = { input ->
                                    scope.launch {
                                        repository.submitPrediction(activeTrigger!!, input)
                                    }
                                },
                                onSkip = {
                                    scope.launch {
                                        repository.submitPrediction(
                                            activeTrigger!!,
                                            PredictionInput(
                                                selectedContactIds = emptyList(),
                                                isOtherSelected = false,
                                                freeText = "",
                                                confidence = ConfidenceLevel.LOW_GUESS,
                                                skipped = true
                                            )
                                        )
                                        com.psi.proofmewrong.service.OverlayWindowService.dismissShield()
                                        finish()
                                    }
                                }
                            )
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Kein aktiver Trigger vorhanden.")
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(onClick = { finish() }) {
                                    Text("Schließen")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PredictionOverlayScreen(
    trigger: PendingTrigger,
    topContacts: List<ContactPrior>,
    onLoadAllContacts: suspend () -> List<ContactPrior>,
    onSubmit: (PredictionInput) -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    val customAddedContacts = remember { mutableStateListOf<ContactPrior>() }
    val selectedIds = remember { mutableStateListOf<String>() }
    var isOtherSelected by remember { mutableStateOf(false) }
    var freeText by remember { mutableStateOf("") }
    var confidence by remember { mutableStateOf(ConfidenceLevel.LOW_GUESS) }
    var showContactPicker by remember { mutableStateOf(false) }
    var hasContactsPerm by remember { mutableStateOf(ContactLookupHelper.hasContactsPermission(context)) }
    var phoneContacts by remember { mutableStateOf<List<ContactPrior>>(emptyList()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPerm = granted
    }

    LaunchedEffect(showContactPicker, hasContactsPerm) {
        if (showContactPicker && hasContactsPerm) {
            phoneContacts = onLoadAllContacts()
        }
    }

    val allCandidateContacts = remember(topContacts, customAddedContacts.toList()) {
        val merged = LinkedHashMap<String, ContactPrior>()
        topContacts.forEach { merged[it.contactId] = it }
        customAddedContacts.forEach { if (!merged.containsKey(it.contactId)) merged[it.contactId] = it }
        merged.values.toList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val typeLabel = if (trigger.eventType == EventType.CALL) {
                "Eingehender Anruf"
            } else {
                "Eingehende Nachricht"
            }
            Text(
                text = typeLabel,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            TextButton(onClick = onSkip) {
                Text("Überspringen")
            }
        }

        Text(
            text = "Wer meldet sich gerade? (Mehrfachwahl Top-K möglich, 1. Wahl = volles Gewicht)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // + Button right at the top alongside the preselected contacts
            AssistChip(
                onClick = { showContactPicker = true },
                label = { Text("+ Kontakt") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Kontakt hinzufügen"
                    )
                }
            )

            allCandidateContacts.forEach { contact ->
                val rank = selectedIds.indexOf(contact.contactId)
                val selected = rank >= 0
                val label = if (selected) {
                    "#${rank + 1} ${contact.displayName}"
                } else {
                    contact.displayName
                }
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (selected) {
                            selectedIds.remove(contact.contactId)
                        } else if (selectedIds.size < 3) {
                            selectedIds.add(contact.contactId)
                        }
                    },
                    label = { Text(label) }
                )
            }
        }

        if (allCandidateContacts.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Text(
                    text = "Noch keine Kontakt-Historie vorhanden. Tippe oben auf \"+ Kontakt\", wähle \"Jemand anderes\" oder gib einen Freitext-Tipp ein.",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        FilterChip(
            selected = isOtherSelected,
            onClick = { isOtherSelected = !isOtherSelected },
            label = { Text("Jemand anderes / Unbekannt") }
        )

        OutlinedTextField(
            value = freeText,
            onValueChange = { freeText = it },
            label = { Text("Freitext-Eindruck (optional, z. B. Scam-Anruf, Paket)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Konfidenz",
                style = MaterialTheme.typography.labelLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = confidence == ConfidenceLevel.LOW_GUESS,
                    onClick = { confidence = ConfidenceLevel.LOW_GUESS },
                    label = { Text("Geraten (niedrig)") }
                )
                FilterChip(
                    selected = confidence == ConfidenceLevel.HIGH_INTUITION,
                    onClick = { confidence = ConfidenceLevel.HIGH_INTUITION },
                    label = { Text("Bauchgefühl (hoch)") }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                onSubmit(
                    PredictionInput(
                        selectedContactIds = selectedIds.toList(),
                        isOtherSelected = isOtherSelected,
                        freeText = freeText,
                        confidence = confidence,
                        skipped = false
                    )
                )
            },
            enabled = selectedIds.isNotEmpty() || isOtherSelected || freeText.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text("Auflösen & Prüfen")
        }

        OutlinedButton(
            onClick = onSkip,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Als Skip loggen (kein Selection Bias)")
        }
    }

    if (showContactPicker) {
        ContactPickerDialog(
            hasContactsPermission = hasContactsPerm,
            contacts = phoneContacts,
            onRequestPermission = {
                permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onSelectContact = { picked ->
                if (customAddedContacts.none { it.contactId == picked.contactId }) {
                    customAddedContacts.add(0, picked)
                }
                if (!selectedIds.contains(picked.contactId) && selectedIds.size < 3) {
                    selectedIds.add(picked.contactId)
                }
                showContactPicker = false
            },
            onDismiss = { showContactPicker = false }
        )
    }
}

@Composable
private fun ContactPickerDialog(
    hasContactsPermission: Boolean,
    contacts: List<ContactPrior>,
    onRequestPermission: () -> Unit,
    onSelectContact: (ContactPrior) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(contacts, query) {
        if (query.isBlank()) contacts
        else contacts.filter { it.displayName.contains(query.trim(), ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kontakt auswählen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Name suchen oder eingeben") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (query.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val name = query.trim()
                            onSelectContact(
                                ContactPrior(
                                    contactId = ContactLookupHelper.normalizeContactId(name),
                                    displayName = name,
                                    eventCount = 0,
                                    priorProbability = 0.01
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("\"${query.trim()}\" hinzufügen")
                    }
                }

                if (!hasContactsPermission) {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Telefonbuch-Zugriff erlauben")
                    }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(filtered, key = { it.contactId }) { contact ->
                            Text(
                                text = contact.displayName,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectContact(contact) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Schließen")
            }
        }
    )
}

@Composable
private fun ResolutionScreen(
    record: PsiTrialRecord,
    onDone: () -> Unit
) {
    val accent = if (record.isBinaryHit) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.error
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, accent),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (record.isBinaryHit) "TREFFER" else "DANEBEN",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = "Tatsächlicher Absender: ${record.actualSenderName}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "Basisrate P(c): %.1f%% | Surprisal: %.2f bits | Brier: %.3f",
                        record.actualPrior * 100.0,
                        record.surprisalBits,
                        record.brierScore
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (record.freeTextGuess.isNotBlank()) {
                    Text(
                        text = "Freitext-Tipp: \"${record.freeTextGuess}\"",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Weiter")
        }
    }
}
