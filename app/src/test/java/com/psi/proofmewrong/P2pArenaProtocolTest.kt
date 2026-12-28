package com.psi.proofmewrong

import com.psi.proofmewrong.domain.EventCategory
import com.psi.proofmewrong.p2p.NicknameGenerator
import com.psi.proofmewrong.p2p.P2pArenaProtocol
import com.psi.proofmewrong.p2p.P2pArenaProtocol.LeaderboardEntry
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pArenaState
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pVote
import com.psi.proofmewrong.p2p.P2pArenaProtocol.SharedArenaItem
import com.psi.proofmewrong.p2p.P2pArenaProtocol.WireMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class P2pArenaProtocolTest {

    @Test
    fun `nickname generator produces gamer-style names with number suffix`() {
        val nick = NicknameGenerator.generate(Random(42))
        assertTrue(nick.length >= 6)
        assertTrue(nick.takeLast(2).all { it.isDigit() })
    }

    @Test
    fun `wire codec roundtrips Hello LeaderboardUpdate Item Vote and SyncRequest`() {
        val hello = WireMessage.Hello("peer-1", "QuantumFox42", 41234, 1245.5)
        val decodedHello = P2pArenaProtocol.decode(P2pArenaProtocol.encode(hello)) as? WireMessage.Hello
        assertEquals(hello, decodedHello)

        val lb = WireMessage.LeaderboardUpdate(
            LeaderboardEntry(
                peerId = "peer-1",
                nickname = "QuantumFox42",
                elo = 1280.0,
                zScore = 2.15,
                hitRate = 62.5,
                resolvedTrials = 16,
                timestampMillis = 1_700_000_000_000L
            )
        )
        val decodedLb = P2pArenaProtocol.decode(P2pArenaProtocol.encode(lb)) as? WireMessage.LeaderboardUpdate
        assertEquals(lb, decodedLb)

        val item = WireMessage.Item(
            SharedArenaItem(
                itemId = "item-1",
                authorPeerId = "peer-1",
                authorAlias = "QuantumFox42",
                category = EventCategory.UNKNOWN_SPAM,
                anonymizedSummary = "Anruf +44 | Phishing\nTest",
                freeTextTip = "Scam-Anruf | Ausland",
                priorProbability = 0.04,
                timestampMillis = 1_700_000_000_000L
            )
        )
        val decodedItem = P2pArenaProtocol.decode(P2pArenaProtocol.encode(item)) as? WireMessage.Item
        assertEquals(item, decodedItem)

        val vote = WireMessage.Vote(
            P2pVote(
                voteId = "vote-1",
                itemId = "item-1",
                voterPeerId = "peer-2",
                isCorrectDecoyMatch = true,
                raterReliability = 0.9,
                timestampMillis = 1_700_000_005_000L
            )
        )
        val decodedVote = P2pArenaProtocol.decode(P2pArenaProtocol.encode(vote)) as? WireMessage.Vote
        assertEquals(vote, decodedVote)

        val sync = WireMessage.SyncRequest("peer-2")
        val decodedSync = P2pArenaProtocol.decode(P2pArenaProtocol.encode(sync)) as? WireMessage.SyncRequest
        assertNotNull(decodedSync)
        assertEquals(sync, decodedSync)
    }

    @Test
    fun `leaderboard sorts peers by Elo descending and keeps latest timestamp`() {
        val state = P2pArenaState()
        state.upsertLeaderboardEntry(LeaderboardEntry("p1", "NeonOwl11", 1210.0, 0.5, 40.0, 10, 1000L))
        state.upsertLeaderboardEntry(LeaderboardEntry("p2", "CosmicFox99", 1320.0, 2.4, 70.0, 20, 1000L))
        // Stale update ignored
        state.upsertLeaderboardEntry(LeaderboardEntry("p2", "OldNick", 900.0, -1.0, 10.0, 5, 500L))

        val board = state.sortedLeaderboard()
        assertEquals(2, board.size)
        assertEquals("CosmicFox99", board[0].nickname)
        assertEquals(1320.0, board[0].elo, 1e-6)
        assertEquals("NeonOwl11", board[1].nickname)
    }
}
