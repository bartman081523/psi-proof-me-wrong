package com.psi.proofmewrong.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.psi.proofmewrong.PsiApplication
import com.psi.proofmewrong.R
import com.psi.proofmewrong.data.ContactLookupHelper
import com.psi.proofmewrong.domain.ConfidenceLevel
import com.psi.proofmewrong.domain.ContactPrior
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.domain.PredictionInput
import com.psi.proofmewrong.domain.PsiTrialRecord
import com.psi.proofmewrong.service.OverlayWindowService
import com.psi.proofmewrong.ui.theme.PsiTheme
import kotlinx.coroutines.launch

class OverlayPromptActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTrueFullscreenShield()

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
                    OverlayWindowService.dismissShield()
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF0E152B), Color(0xFF090D16))
                                )
                            )
                    ) {
                        when {
                            lastResolution != null -> {
                                ResolutionScreen(
                                    record = lastResolution!!,
                                    onDone = {
                                        OverlayWindowService.dismissShield()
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
                                            OverlayWindowService.dismissShield()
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
                                    Text(stringResource(R.string.overlay_no_trigger))
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(onClick = { finish() }) {
                                        Text(stringResource(R.string.overlay_close))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableTrueFullscreenShield()
    }

    /**
     * Hides status bar & navigation bar (edge-to-edge + cutout shortEdges) so that
     * top notification icons / heads-up banners cannot leak the caller's identity.
     */
    private fun enableTrueFullscreenShield() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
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
            .safeDrawingPadding()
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
                stringResource(R.string.overlay_incoming_call)
            } else {
                stringResource(R.string.overlay_incoming_message)
            }
            Text(
                text = typeLabel,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            TextButton(onClick = onSkip) {
                Text(stringResource(R.string.overlay_skip))
            }
        }

        Text(
            text = stringResource(R.string.overlay_prompt_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(
                onClick = { showContactPicker = true },
                label = { Text(stringResource(R.string.overlay_add_contact)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.overlay_add_contact)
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
                    text = stringResource(R.string.overlay_no_history),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        FilterChip(
            selected = isOtherSelected,
            onClick = { isOtherSelected = !isOtherSelected },
            label = { Text(stringResource(R.string.overlay_other_unknown)) }
        )

        OutlinedTextField(
            value = freeText,
            onValueChange = { freeText = it },
            label = { Text(stringResource(R.string.overlay_freetext_label)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.overlay_confidence),
                style = MaterialTheme.typography.labelLarge
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = confidence == ConfidenceLevel.LOW_GUESS,
                    onClick = { confidence = ConfidenceLevel.LOW_GUESS },
                    label = { Text(stringResource(R.string.overlay_conf_low)) }
                )
                FilterChip(
                    selected = confidence == ConfidenceLevel.HIGH_INTUITION,
                    onClick = { confidence = ConfidenceLevel.HIGH_INTUITION },
                    label = { Text(stringResource(R.string.overlay_conf_high)) }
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
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(stringResource(R.string.overlay_submit), fontWeight = FontWeight.SemiBold)
        }

        OutlinedButton(
            onClick = onSkip,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.overlay_log_skip))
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
        title = { Text(stringResource(R.string.picker_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.picker_search_label)) },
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
                        Text(stringResource(R.string.picker_add_custom, query.trim()))
                    }
                }

                if (!hasContactsPermission) {
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.picker_grant_contacts))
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
                Text(stringResource(R.string.overlay_close))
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
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.5.dp, accent),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (record.isBinaryHit) {
                        stringResource(R.string.badge_hit)
                    } else {
                        stringResource(R.string.badge_miss)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = stringResource(R.string.overlay_actual_sender, record.actualSenderName),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = stringResource(
                        R.string.overlay_resolution_metrics,
                        record.actualPrior * 100.0,
                        record.surprisalBits,
                        record.brierScore
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (record.freeTextGuess.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.log_freetext, record.freeTextGuess),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = onDone,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(stringResource(R.string.overlay_continue), fontWeight = FontWeight.SemiBold)
        }
    }
}
