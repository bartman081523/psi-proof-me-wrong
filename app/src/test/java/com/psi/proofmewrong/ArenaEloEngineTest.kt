package com.psi.proofmewrong

import com.psi.proofmewrong.domain.ArenaEloEngine
import com.psi.proofmewrong.domain.EventCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArenaEloEngineTest {

    @Test
    fun `createDecoyChallenge returns 4 distinct options including true event`() {
        val trueEvent = ArenaEloEngine.AnonymizedEvent("true", EventCategory.UNKNOWN_SPAM, "Scam", 0.05)
        val decoys = listOf(
            ArenaEloEngine.AnonymizedEvent("d1", EventCategory.DELIVERY, "DHL", 0.2),
            ArenaEloEngine.AnonymizedEvent("d2", EventCategory.FAMILY_DAILY, "Mama", 0.3),
            ArenaEloEngine.AnonymizedEvent("d3", EventCategory.WORK_URGENT, "Chef", 0.15),
            ArenaEloEngine.AnonymizedEvent("d4", EventCategory.OTHER, "Sonstiges", 0.1)
        )

        val challenge = ArenaEloEngine.createDecoyChallenge("c1", "Scam-Anruf", trueEvent, decoys)
        assertEquals(4, challenge.options.size)
        assertTrue(challenge.options.any { it.eventId == "true" })
        assertEquals(4, challenge.options.map { it.eventId }.distinct().size)
    }

    @Test
    fun `rarer event yields higher difficulty and larger Elo gain on hit`() {
        val commonDiff = ArenaEloEngine.eventDifficultyRating(0.5)
        val rareDiff = ArenaEloEngine.eventDifficultyRating(0.05)
        assertTrue(rareDiff > commonDiff)

        val eloAfterCommon = ArenaEloEngine.updatePlayerVsEventElo(1200.0, commonDiff, isHit = true)
        val eloAfterRare = ArenaEloEngine.updatePlayerVsEventElo(1200.0, rareDiff, isHit = true)
        assertTrue(eloAfterRare > eloAfterCommon)
    }

    @Test
    fun `pairwise Elo scales with rater reliability`() {
        val (wHigh, lHigh) = ArenaEloEngine.updatePairwiseElo(1200.0, 1200.0, raterReliability = 1.0)
        val (wLow, lLow) = ArenaEloEngine.updatePairwiseElo(1200.0, 1200.0, raterReliability = 0.2)

        assertTrue(wHigh > wLow)
        assertTrue(lHigh < lLow)
    }
}
