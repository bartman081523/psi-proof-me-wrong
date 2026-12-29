package com.psi.proofmewrong.domain

enum class EventType {
    MESSAGE,
    CALL
}

enum class ConfidenceLevel {
    LOW_GUESS,
    HIGH_INTUITION
}

enum class EventStatus {
    RESOLVED,
    SKIPPED,
    BASELINE_HISTORY
}

enum class EventCategory(val label: String) {
    UNKNOWN_SPAM("Unbekannt / Spam"),
    FAMILY_DAILY("Familie / Alltag"),
    WORK_URGENT("Arbeit / Dringend"),
    DELIVERY("Paket / Termin"),
    OTHER("Sonstiges")
}

data class ContactPrior(
    val contactId: String,
    val displayName: String,
    val eventCount: Int,
    val priorProbability: Double
)

data class PendingTrigger(
    val triggerId: String,
    val eventType: EventType,
    val sourcePackage: String,
    val actualSenderId: String,
    val actualSenderName: String,
    val timestampMillis: Long
)

data class PredictionInput(
    val selectedContactIds: List<String>,
    val isOtherSelected: Boolean,
    val freeText: String,
    val confidence: ConfidenceLevel,
    val skipped: Boolean
)

data class EvaluationResult(
    val isBinaryHit: Boolean,
    val weightedScore: Double,
    val actualPrior: Double,
    val nullHitProbability: Double,
    val surprisalBits: Double,
    val brierScore: Double,
    val frequencyBaselineHit: Boolean
)

data class PsiTrialRecord(
    val id: Long = 0L,
    val timestampMillis: Long,
    val eventType: EventType,
    val sourcePackage: String,
    val actualSenderId: String,
    val actualSenderName: String,
    val predictedContactIds: List<String>,
    val isOtherSelected: Boolean,
    val freeTextGuess: String,
    val confidence: ConfidenceLevel,
    val status: EventStatus,
    val isBinaryHit: Boolean,
    val weightedScore: Double,
    val actualPrior: Double,
    val nullHitProbability: Double,
    val surprisalBits: Double,
    val brierScore: Double,
    val frequencyBaselineHit: Boolean,
    val arenaCategory: EventCategory = EventCategory.OTHER,
    val anonymizedSummary: String = ""
)

data class GroupStats(
    val totalTrials: Int,
    val hitCount: Int,
    val hitRate: Double,
    val zScore: Double,
    val meanBrierScore: Double
)

data class DashboardSummary(
    val totalEvents: Int,
    val resolvedTrials: Int,
    val skippedTrials: Int,
    val skipRate: Double,
    val hitRate: Double,
    val frequencyBaselineRate: Double,
    val randomBaselineRate: Double,
    val cumulativeZScore: Double,
    val meanSurprisalBits: Double,
    val meanBrierScore: Double,
    val messageStats: GroupStats,
    val callStats: GroupStats,
    val highConfidenceStats: GroupStats,
    val lowConfidenceStats: GroupStats,
    val zScoreHistory: List<Double>
)
