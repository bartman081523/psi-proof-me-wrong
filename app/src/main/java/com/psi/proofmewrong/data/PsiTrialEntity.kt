package com.psi.proofmewrong.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.psi.proofmewrong.domain.ConfidenceLevel
import com.psi.proofmewrong.domain.EventCategory
import com.psi.proofmewrong.domain.EventStatus
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PsiTrialRecord

@Entity(tableName = "psi_trials")
data class PsiTrialEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMillis: Long,
    val eventType: String,
    val sourcePackage: String,
    val actualSenderId: String,
    val actualSenderName: String,
    val predictedContactIdsCsv: String,
    val isOtherSelected: Boolean,
    val freeTextGuess: String,
    val confidence: String,
    val status: String,
    val isBinaryHit: Boolean,
    val weightedScore: Double,
    val actualPrior: Double,
    val nullHitProbability: Double,
    val surprisalBits: Double,
    val brierScore: Double,
    val frequencyBaselineHit: Boolean,
    val arenaCategory: String,
    val anonymizedSummary: String
) {
    fun toDomain(): PsiTrialRecord = PsiTrialRecord(
        id = id,
        timestampMillis = timestampMillis,
        eventType = EventType.valueOf(eventType),
        sourcePackage = sourcePackage,
        actualSenderId = actualSenderId,
        actualSenderName = actualSenderName,
        predictedContactIds = if (predictedContactIdsCsv.isBlank()) {
            emptyList()
        } else {
            predictedContactIdsCsv.split("|")
        },
        isOtherSelected = isOtherSelected,
        freeTextGuess = freeTextGuess,
        confidence = ConfidenceLevel.valueOf(confidence),
        status = EventStatus.valueOf(status),
        isBinaryHit = isBinaryHit,
        weightedScore = weightedScore,
        actualPrior = actualPrior,
        nullHitProbability = nullHitProbability,
        surprisalBits = surprisalBits,
        brierScore = brierScore,
        frequencyBaselineHit = frequencyBaselineHit,
        arenaCategory = EventCategory.valueOf(arenaCategory),
        anonymizedSummary = anonymizedSummary
    )

    companion object {
        fun fromDomain(record: PsiTrialRecord): PsiTrialEntity = PsiTrialEntity(
            id = record.id,
            timestampMillis = record.timestampMillis,
            eventType = record.eventType.name,
            sourcePackage = record.sourcePackage,
            actualSenderId = record.actualSenderId,
            actualSenderName = record.actualSenderName,
            predictedContactIdsCsv = record.predictedContactIds.joinToString("|"),
            isOtherSelected = record.isOtherSelected,
            freeTextGuess = record.freeTextGuess,
            confidence = record.confidence.name,
            status = record.status.name,
            isBinaryHit = record.isBinaryHit,
            weightedScore = record.weightedScore,
            actualPrior = record.actualPrior,
            nullHitProbability = record.nullHitProbability,
            surprisalBits = record.surprisalBits,
            brierScore = record.brierScore,
            frequencyBaselineHit = record.frequencyBaselineHit,
            arenaCategory = record.arenaCategory.name,
            anonymizedSummary = record.anonymizedSummary
        )
    }
}
