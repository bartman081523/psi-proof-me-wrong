package com.psi.proofmewrong.domain

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure statistical engine for "Psi-Connection – Proof me wrong".
 *
 * Evaluates user predictions against a dynamic sliding-window baseline H0,
 * computing Surprisal (bits), Brier Score, Frequency/Random baselines,
 * and cumulative Poisson-Binomial Z-scores.
 */
object StatisticalEngine {

    private const val MS_PER_DAY = 86_400_000L

    /**
     * Computes smoothed prior probabilities P(c) for all contacts observed within
     * [windowDays] before [nowMillis]. Uses Laplace smoothing ([smoothingAlpha]) so
     * rare or new contacts retain a non-zero prior.
     */
    fun computeRollingPriors(
        history: List<PsiTrialRecord>,
        windowDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis(),
        smoothingAlpha: Double = 0.5
    ): Map<String, ContactPrior> {
        val cutoff = nowMillis - windowDays.toLong() * MS_PER_DAY
        val recent = history.filter { it.timestampMillis >= cutoff }
        if (recent.isEmpty()) return emptyMap()

        val counts = LinkedHashMap<String, Int>()
        val names = LinkedHashMap<String, String>()
        for (record in recent) {
            counts[record.actualSenderId] = (counts[record.actualSenderId] ?: 0) + 1
            names[record.actualSenderId] = record.actualSenderName
        }

        val total = recent.size.toDouble()
        val k = counts.size.coerceAtLeast(1)
        val denominator = total + smoothingAlpha * k

        return counts.mapValues { (contactId, count) ->
            val prior = (count + smoothingAlpha) / denominator
            ContactPrior(
                contactId = contactId,
                displayName = names[contactId] ?: contactId,
                eventCount = count,
                priorProbability = prior
            )
        }
    }

    /**
     * Evaluates a single prediction against the current contact priors.
     *
     * Multi-selection (Top-K) uses halving weights w_k = 2^(-k) (1.0 for 1st, 0.5 for 2nd, etc.).
     */
    fun evaluatePrediction(
        actualSenderId: String,
        input: PredictionInput,
        priors: Map<String, ContactPrior>
    ): EvaluationResult {
        val fallbackPrior = if (priors.isEmpty()) {
            0.1
        } else {
            val minPrior = priors.values.minOf { it.priorProbability }
            min(0.05, minPrior * 0.5)
        }

        val actualPrior = (priors[actualSenderId]?.priorProbability ?: fallbackPrior)
            .coerceIn(1e-6, 1.0 - 1e-6)

        val mostFrequentId = priors.maxByOrNull { it.value.priorProbability }?.key
        val frequencyBaselineHit = mostFrequentId != null && mostFrequentId == actualSenderId

        if (input.skipped) {
            return EvaluationResult(
                isBinaryHit = false,
                weightedScore = 0.0,
                actualPrior = actualPrior,
                nullHitProbability = 0.0,
                surprisalBits = 0.0,
                brierScore = 0.0,
                frequencyBaselineHit = frequencyBaselineHit
            )
        }

        val rankIndex = input.selectedContactIds.indexOf(actualSenderId)
        val isDirectHit = rankIndex >= 0
        val isOtherHit = input.isOtherSelected && !priors.containsKey(actualSenderId)
        val isBinaryHit = isDirectHit || isOtherHit

        val weightedScore = when {
            isDirectHit -> 0.5.pow(rankIndex.toDouble())
            isOtherHit -> 1.0
            else -> 0.0
        }

        // Null-hypothesis probability of hitting by drawing according to priors:
        // sum of priors of selected contacts (plus fallback if "Other" is selected).
        var nullHitProb = input.selectedContactIds.sumOf { id ->
            priors[id]?.priorProbability ?: fallbackPrior
        }
        if (input.isOtherSelected) {
            nullHitProb += fallbackPrior
        }
        nullHitProb = nullHitProb.coerceIn(1e-6, 0.999999)

        // Surprisal in bits (-log2 P(actual)) when hit; 0 when missed.
        val surprisalBits = if (isBinaryHit) {
            -ln(actualPrior) / ln(2.0)
        } else {
            0.0
        }

        // Brier score: if user selected contacts, treat selection as a confidence-weighted forecast.
        val forecastProb = if (isBinaryHit) {
            when (input.confidence) {
                ConfidenceLevel.HIGH_INTUITION -> 0.85
                ConfidenceLevel.LOW_GUESS -> 0.45
            }
        } else {
            when (input.confidence) {
                ConfidenceLevel.HIGH_INTUITION -> 0.85
                ConfidenceLevel.LOW_GUESS -> 0.45
            }
        }
        val outcome = if (isBinaryHit) 1.0 else 0.0
        val brierScore = (forecastProb - outcome).pow(2)

        return EvaluationResult(
            isBinaryHit = isBinaryHit,
            weightedScore = weightedScore,
            actualPrior = actualPrior,
            nullHitProbability = nullHitProb,
            surprisalBits = surprisalBits,
            brierScore = brierScore,
            frequencyBaselineHit = frequencyBaselineHit
        )
    }

    /**
     * Aggregates all recorded trials into a DashboardSummary, including cumulative Z-score
     * trajectory and breakdowns by EventType and ConfidenceLevel.
     */
    fun computeDashboardSummary(records: List<PsiTrialRecord>): DashboardSummary {
        val resolved = records.filter { it.status == EventStatus.RESOLVED }
        val skipped = records.filter { it.status == EventStatus.SKIPPED }
        val total = resolved.size + skipped.size

        if (resolved.isEmpty()) {
            val emptyGroup = GroupStats(0, 0, 0.0, 0.0, 0.0)
            return DashboardSummary(
                totalEvents = total,
                resolvedTrials = 0,
                skippedTrials = skipped.size,
                skipRate = if (total > 0) skipped.size.toDouble() / total else 0.0,
                hitRate = 0.0,
                frequencyBaselineRate = 0.0,
                randomBaselineRate = 0.0,
                cumulativeZScore = 0.0,
                meanSurprisalBits = 0.0,
                meanBrierScore = 0.0,
                messageStats = emptyGroup,
                callStats = emptyGroup,
                highConfidenceStats = emptyGroup,
                lowConfidenceStats = emptyGroup,
                zScoreHistory = emptyList()
            )
        }

        val sortedResolved = resolved.sortedBy { it.timestampMillis }
        val zHistory = ArrayList<Double>(sortedResolved.size)
        var sumDiff = 0.0
        var sumVar = 0.0

        for (trial in sortedResolved) {
            val x = if (trial.isBinaryHit) 1.0 else 0.0
            val p = trial.nullHitProbability.coerceIn(1e-6, 1.0 - 1e-6)
            sumDiff += (x - p)
            sumVar += p * (1.0 - p)
            val z = if (sumVar > 1e-9) sumDiff / sqrt(sumVar) else 0.0
            zHistory.add(z)
        }

        val hits = resolved.count { it.isBinaryHit }
        val freqHits = resolved.count { it.frequencyBaselineHit }
        val randomExpected = resolved.sumOf { it.nullHitProbability }

        return DashboardSummary(
            totalEvents = total,
            resolvedTrials = resolved.size,
            skippedTrials = skipped.size,
            skipRate = if (total > 0) skipped.size.toDouble() / total else 0.0,
            hitRate = hits.toDouble() / resolved.size,
            frequencyBaselineRate = freqHits.toDouble() / resolved.size,
            randomBaselineRate = randomExpected / resolved.size,
            cumulativeZScore = zHistory.lastOrNull() ?: 0.0,
            meanSurprisalBits = resolved.map { it.surprisalBits }.average(),
            meanBrierScore = resolved.map { it.brierScore }.average(),
            messageStats = computeGroupStats(resolved.filter { it.eventType == EventType.MESSAGE }),
            callStats = computeGroupStats(resolved.filter { it.eventType == EventType.CALL }),
            highConfidenceStats = computeGroupStats(resolved.filter { it.confidence == ConfidenceLevel.HIGH_INTUITION }),
            lowConfidenceStats = computeGroupStats(resolved.filter { it.confidence == ConfidenceLevel.LOW_GUESS }),
            zScoreHistory = zHistory
        )
    }

    private fun computeGroupStats(group: List<PsiTrialRecord>): GroupStats {
        if (group.isEmpty()) return GroupStats(0, 0, 0.0, 0.0, 0.0)
        val hits = group.count { it.isBinaryHit }
        var sumDiff = 0.0
        var sumVar = 0.0
        for (trial in group) {
            val x = if (trial.isBinaryHit) 1.0 else 0.0
            val p = trial.nullHitProbability.coerceIn(1e-6, 1.0 - 1e-6)
            sumDiff += (x - p)
            sumVar += p * (1.0 - p)
        }
        val z = if (sumVar > 1e-9) sumDiff / sqrt(sumVar) else 0.0
        return GroupStats(
            totalTrials = group.size,
            hitCount = hits,
            hitRate = hits.toDouble() / group.size,
            zScore = z,
            meanBrierScore = group.map { it.brierScore }.average()
        )
    }
}
