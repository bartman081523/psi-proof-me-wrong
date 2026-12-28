package com.psi.proofmewrong

import com.psi.proofmewrong.domain.EventCategory
import com.psi.proofmewrong.p2p.P2pArenaProtocol
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pArenaState
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pVote
import com.psi.proofmewrong.p2p.P2pArenaProtocol.SharedArenaItem
import com.psi.proofmewrong.p2p.P2pArenaProtocol.WireMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pArenaProtocolTest {

    @Test
    fun `wire codec roundtrips Hello Item Vote and SyncRequest with special characters`() {
        val hello = WireMessage.Hello("peer-1", "Galaxy | J7", 41234, 1245.5)
        val decodedHello = P2pArenaProtocol.decode(P2pArenaProtocol.encode(hello)) as? WireMessage.Hello
        assertEquals(hello, decodedHello)

        val item = WireMessage.Item(
            SharedArenaItem(
                itemId = "item-1",
                authorPeerId = "peer-1",
                authorAlias = "Julian",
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
    fun `two peers receiving same votes in different order converge to identical Elo`() {
        val itemA = SharedArenaItem(
            itemId = "i1",
            authorPeerId = "peerA",
            authorAlias = "Alice",
            category = EventCategory.DELIVERY,
            anonymizedSummary = "DHL-Bote",
            freeTextTip = "Paket kommt",
            priorProbability = 0.10,
            timestampMillis = 1000L
        )
        val v1 = P2pVote("v1", "i1", "peerB", true, 1.0, 2000L)
        val v2 = P2pVote("v2", "i1", "peerC", false, 0.8, 3000L)

        val peer1State = P2pArenaState()
        peer1State.addItem(itemA)
        peer1State.addVote(v1)
        peer1State.addVote(v2)

        val peer2State = P2pArenaState()
        peer2State.addVote(v2) // vote arrives before item and before v1
        peer2State.addItem(itemA)
        peer2State.addVote(v1)
        peer2State.addVote(v1) // duplicate ignored

        assertEquals(
            peer1State.getEloForPeer("peerA"),
            peer2State.getEloForPeer("peerA"),
            1e-9
        )
        assertTrue(peer1State.getEloForPeer("peerA") != 1200.0)
    }
}
