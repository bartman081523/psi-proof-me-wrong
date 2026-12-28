package com.psi.proofmewrong.domain

import kotlin.math.ln
import kotlin.math.pow

/**
 * Models and scoring algorithms for the crowdsourced Arena mode:
 * 1. Forced-Choice Matching with 3 decoys (25% chance baseline) to defeat the Barnum effect.
 * 2. Player-vs-Event difficulty-adjusted Elo.
 * 3. Pairwise Arena Elo + Rater reliability tracking.
 */
object ArenaEloEngine {

    data class AnonymizedEvent(
        val eventId: String,
        val category: EventCategory,
        val summary: String,
        val priorProbability: Double
    )

    data class DecoyChallenge(
        val challengeId: String,
        val freeTextTip: String,
        val trueEvent: AnonymizedEvent,
        val options: List<AnonymizedEvent> // 4 shuffled options: 1 true + 3 decoys
    )

    /**
     * Builds a blinded 1-of-4 forced-choice matching task from a pool of anonymized events.
     */
    fun createDecoyChallenge(
        challengeId: String,
        freeTextTip: String,
        trueEvent: AnonymizedEvent,
        decoyPool: List<AnonymizedEvent>,
        seed: Int = challengeId.hashCode()
    ): DecoyChallenge {
        val decoys = decoyPool
            .filter { it.eventId != trueEvent.eventId }
            .distinctBy { it.eventId }
            .take(3)
        val options = (listOf(trueEvent) + decoys).sortedBy { (it.eventId.hashCode() xor seed) }
        return DecoyChallenge(
            challengeId = challengeId,
            freeTextTip = freeTextTip,
            trueEvent = trueEvent,
            options = options
        )
    }

    /**
     * Maps event rarity (prior probability P(c)) to an Elo difficulty rating.
     * Baseline P=0.25 -> 1200 Elo; rarer events scale higher (+200 Elo per halving of prior).
     */
    fun eventDifficultyRating(priorProbability: Double): Double {
        val p = priorProbability.coerceIn(1e-4, 0.99)
        val bits = -ln(p) / ln(2.0) // 0.25 -> 2.0 bits
        return 1200.0 + (bits - 2.0) * 200.0
    }

    /**
     * Updates a player's Elo rating against an event's difficulty rating.
     */
    fun updatePlayerVsEventElo(
        playerRating: Double,
        eventDifficulty: Double,
        isHit: Boolean,
        kFactor: Double = 32.0
    ): Double {
        val expected = 1.0 / (1.0 + 10.0.pow((eventDifficulty - playerRating) / 400.0))
        val actual = if (isHit) 1.0 else 0.0
        return playerRating + kFactor * (actual - expected)
    }

    /**
     * Updates pairwise Arena Elo for two (tip + resolution) pairs compared by a rater.
     * Rater reliability (0.0..1.0) scales the effective K-factor to dampen troll votes.
     */
    fun updatePairwiseElo(
        winnerRating: Double,
        loserRating: Double,
        baseKFactor: Double = 24.0,
        raterReliability: Double = 1.0
    ): Pair<Double, Double> {
        val effectiveK = baseKFactor * raterReliability.coerceIn(0.1, 1.0)
        val expectedWinner = 1.0 / (1.0 + 10.0.pow((loserRating - winnerRating) / 400.0))
        val expectedLoser = 1.0 - expectedWinner

        val newWinner = winnerRating + effectiveK * (1.0 - expectedWinner)
        val newLoser = loserRating + effectiveK * (0.0 - expectedLoser)
        return newWinner to newLoser
    }

    /**
     * Updates a rater's reliability score using an exponential moving average on control tasks.
     */
    fun updateRaterReliability(currentReliability: Double, passedControlTask: Boolean): Double {
        val target = if (passedControlTask) 1.0 else 0.0
        return (0.85 * currentReliability + 0.15 * target).coerceIn(0.1, 1.0)
    }
}
