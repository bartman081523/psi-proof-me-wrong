package com.psi.proofmewrong.data

import com.psi.proofmewrong.domain.ContactPrior
import com.psi.proofmewrong.domain.EventCategory
import com.psi.proofmewrong.domain.EventStatus
import com.psi.proofmewrong.domain.PendingTrigger
import com.psi.proofmewrong.domain.PredictionInput
import com.psi.proofmewrong.domain.PsiTrialRecord
import com.psi.proofmewrong.domain.StatisticalEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

class PsiRepository(private val dao: PsiTrialDao) {

    private val _activeTrigger = MutableStateFlow<PendingTrigger?>(null)
    val activeTrigger: StateFlow<PendingTrigger?> = _activeTrigger.asStateFlow()

    private val _lastResolution = MutableStateFlow<PsiTrialRecord?>(null)
    val lastResolution: StateFlow<PsiTrialRecord?> = _lastResolution.asStateFlow()

    val trialsFlow: Flow<List<PsiTrialRecord>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun postTrigger(trigger: PendingTrigger) {
        _lastResolution.value = null
        _activeTrigger.value = trigger
    }

    fun clearActiveTrigger() {
        _activeTrigger.value = null
    }

    suspend fun getTopContacts(context: android.content.Context, limit: Int = 8): List<ContactPrior> {
        val history = dao.getAllAscending().map { it.toDomain() }
        val priors = StatisticalEngine.computeRollingPriors(history)
        return ContactLookupHelper.loadContactsOrderedByRecency(
            context = context,
            trialHistory = history,
            priors = priors,
            limit = 2000
        ).take(limit)
    }

    suspend fun getAllOrderedContacts(context: android.content.Context): List<ContactPrior> {
        val history = dao.getAllAscending().map { it.toDomain() }
        val priors = StatisticalEngine.computeRollingPriors(history)
        return ContactLookupHelper.loadContactsOrderedByRecency(
            context = context,
            trialHistory = history,
            priors = priors,
            limit = 2000
        )
    }

    suspend fun submitPrediction(
        trigger: PendingTrigger,
        input: PredictionInput,
        arenaCategory: EventCategory = EventCategory.OTHER,
        anonymizedSummary: String = ""
    ): PsiTrialRecord {
        val history = dao.getAllAscending().map { it.toDomain() }
        val priors = StatisticalEngine.computeRollingPriors(
            history = history,
            nowMillis = trigger.timestampMillis
        )
        val evaluation = StatisticalEngine.evaluatePrediction(
            actualSenderId = trigger.actualSenderId,
            input = input,
            priors = priors
        )

        val record = PsiTrialRecord(
            timestampMillis = trigger.timestampMillis,
            eventType = trigger.eventType,
            sourcePackage = trigger.sourcePackage,
            actualSenderId = trigger.actualSenderId,
            actualSenderName = trigger.actualSenderName,
            predictedContactIds = input.selectedContactIds,
            isOtherSelected = input.isOtherSelected,
            freeTextGuess = input.freeText.trim(),
            confidence = input.confidence,
            status = if (input.skipped) EventStatus.SKIPPED else EventStatus.RESOLVED,
            isBinaryHit = evaluation.isBinaryHit,
            weightedScore = evaluation.weightedScore,
            actualPrior = evaluation.actualPrior,
            nullHitProbability = evaluation.nullHitProbability,
            surprisalBits = evaluation.surprisalBits,
            brierScore = evaluation.brierScore,
            frequencyBaselineHit = evaluation.frequencyBaselineHit,
            arenaCategory = arenaCategory,
            anonymizedSummary = anonymizedSummary.trim()
        )

        val insertedId = dao.insert(PsiTrialEntity.fromDomain(record))
        val saved = record.copy(id = insertedId)
        _lastResolution.value = saved
        _activeTrigger.value = null
        return saved
    }

    suspend fun getAllRecords(): List<PsiTrialRecord> {
        return dao.getAllAscending().map { it.toDomain() }
    }

    suspend fun importBaselineHistory(context: android.content.Context): Int {
        val existing = dao.getAllAscending()
        val seenKeys = existing.mapTo(HashSet()) { "${it.timestampMillis}|${it.actualSenderId}|${it.eventType}" }
        val candidates = HistoryBaselineImporter.collectDeviceHistory(context)
        var inserted = 0
        for (record in candidates) {
            val key = "${record.timestampMillis}|${record.actualSenderId}|${record.eventType.name}"
            if (seenKeys.add(key)) {
                dao.insert(PsiTrialEntity.fromDomain(record))
                inserted++
            }
        }
        return inserted
    }

    suspend fun clearAll() {
        dao.deleteAll()
    }
}
