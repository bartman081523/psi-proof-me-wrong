package com.psi.proofmewrong

import com.psi.proofmewrong.domain.ConfidenceLevel
import com.psi.proofmewrong.domain.EventStatus
import com.psi.proofmewrong.domain.EventType
import com.psi.proofmewrong.domain.PredictionInput
import com.psi.proofmewrong.domain.PsiTrialRecord
import com.psi.proofmewrong.domain.StatisticalEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatisticalEngineTest {

    private fun makeRecord(
        id: Long,
        senderId: String,
        timestampMillis: Long,
        isHit: Boolean = false,
        nullProb: Double = 0.25,
        status: EventStatus = EventStatus.RESOLVED
    ): PsiTrialRecord {
        return PsiTrialRecord(
            id = id,
            timestampMillis = timestampMillis,
            eventType = EventType.MESSAGE,
            sourcePackage = "com.example",
            actualSenderId = senderId,
            actualSenderName = senderId,
            predictedContactIds = listOf(senderId),
            isOtherSelected = false,
            freeTextGuess = "",
            confidence = ConfidenceLevel.HIGH_INTUITION,
            status = status,
            isBinaryHit = isHit,
            weightedScore = if (isHit) 1.0 else 0.0,
            actualPrior = nullProb,
            nullHitProbability = nullProb,
            surprisalBits = if (isHit) 2.0 else 0.0,
            brierScore = if (isHit) 0.0225 else 0.7225,
            frequencyBaselineHit = false
        )
    }

    @Test
    fun `computeRollingPriors respects sliding window and Laplace smoothing`() {
        val now = 1_700_000_000_000L
        val fortyDaysAgo = now - 40L * 86_400_000L
        val twoDaysAgo = now - 2L * 86_400_000L

        val history = listOf(
            makeRecord(1, "old_contact", fortyDaysAgo),
            makeRecord(2, "alex", twoDaysAgo),
            makeRecord(3, "alex", twoDaysAgo + 1000),
            makeRecord(4, "alex", twoDaysAgo + 2000),
            makeRecord(5, "mara", twoDaysAgo + 3000)
        )

        val priors = StatisticalEngine.computeRollingPriors(history, windowDays = 30, nowMillis = now, smoothingAlpha = 0.5)
        assertFalse(priors.containsKey("old_contact"))
        assertTrue(priors.containsKey("alex"))
        assertTrue(priors.containsKey("mara"))

        val alexPrior = priors.getValue("alex").priorProbability
        val maraPrior = priors.getValue("mara").priorProbability
        // 4 recent events, 2 contacts, alpha=0.5 -> denom = 5.0; alex = 3.5/5.0 = 0.7, mara = 1.5/5.0 = 0.3
        assertEquals(0.7, alexPrior, 1e-6)
        assertEquals(0.3, maraPrior, 1e-6)
    }

    @Test
    fun `evaluatePrediction awards weighted Top-K scores and higher surprisal for rare contacts`() {
        val now = 1_700_000_000_000L
        val history = List(9) { makeRecord(it.toLong(), "alex", now - 1000L) } +
            listOf(makeRecord(10L, "rare", now - 500L))
        val priors = StatisticalEngine.computeRollingPriors(history, nowMillis = now)

        val hitRareSecondChoice = StatisticalEngine.evaluatePrediction(
            actualSenderId = "rare",
            input = PredictionInput(
                selectedContactIds = listOf("alex", "rare"),
                isOtherSelected = false,
                freeText = "",
                confidence = ConfidenceLevel.HIGH_INTUITION,
                skipped = false
            ),
            priors = priors
        )

        assertTrue(hitRareSecondChoice.isBinaryHit)
        assertEquals(0.5, hitRareSecondChoice.weightedScore, 1e-6)
        assertTrue(hitRareSecondChoice.surprisalBits > 2.0)
        assertFalse(hitRareSecondChoice.frequencyBaselineHit)
    }

    @Test
    fun `evaluatePrediction logs skips with zero score and zero surprisal`() {
        val result = StatisticalEngine.evaluatePrediction(
            actualSenderId = "alex",
            input = PredictionInput(
                selectedContactIds = emptyList(),
                isOtherSelected = false,
                freeText = "",
                confidence = ConfidenceLevel.LOW_GUESS,
                skipped = true
            ),
            priors = emptyMap()
        )

        assertFalse(result.isBinaryHit)
        assertEquals(0.0, result.weightedScore, 1e-6)
        assertEquals(0.0, result.surprisalBits, 1e-6)
        assertEquals(0.0, result.nullHitProbability, 1e-6)
    }

    @Test
    fun `computeDashboardSummary computes positive Z-score when beating random baseline`() {
        val now = 1_700_000_000_000L
        val records = listOf(
            makeRecord(1, "a", now + 1, isHit = true, nullProb = 0.2),
            makeRecord(2, "b", now + 2, isHit = true, nullProb = 0.2),
            makeRecord(3, "c", now + 3, isHit = true, nullProb = 0.2),
            makeRecord(4, "d", now + 4, isHit = false, nullProb = 0.2),
            makeRecord(5, "e", now + 5, isHit = false, nullProb = 0.2, status = EventStatus.SKIPPED)
        )

        val summary = StatisticalEngine.computeDashboardSummary(records)
        assertEquals(5, summary.totalEvents)
        assertEquals(4, summary.resolvedTrials)
        assertEquals(1, summary.skippedTrials)
        assertEquals(0.2, summary.skipRate, 1e-6)
        assertEquals(0.75, summary.hitRate, 1e-6)
        // sum(x - p) = (0.8 + 0.8 + 0.8 - 0.2) = 2.2; var = 4 * 0.16 = 0.64; sqrt(0.64) = 0.8; Z = 2.75
        assertEquals(2.75, summary.cumulativeZScore, 1e-6)
    }

    @Test
    fun `BASELINE_HISTORY feeds priors without altering Z-score or resolvedTrials`() {
        val now = 1_700_000_000_000L
        val history = listOf(
            makeRecord(1, "alex", now - 100_000L, status = EventStatus.BASELINE_HISTORY),
            makeRecord(2, "alex", now - 80_000L, status = EventStatus.BASELINE_HISTORY),
            makeRecord(3, "mara", now - 20_000L, status = EventStatus.BASELINE_HISTORY)
        )

        val priors = StatisticalEngine.computeRollingPriors(history, nowMillis = now, smoothingAlpha = 0.5)
        assertEquals(2, priors.getValue("alex").eventCount)
        assertEquals(1, priors.getValue("mara").eventCount)

        val summary = StatisticalEngine.computeDashboardSummary(history)
        assertEquals(0, summary.totalEvents)
        assertEquals(0, summary.resolvedTrials)
        assertEquals(0.0, summary.cumulativeZScore, 1e-6)
    }
}
