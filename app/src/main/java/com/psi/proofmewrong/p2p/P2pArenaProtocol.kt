package com.psi.proofmewrong.p2p

import com.psi.proofmewrong.domain.ArenaEloEngine
import com.psi.proofmewrong.domain.EventCategory
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Serverless P2P Arena protocol & deterministic CRDT-style Elo convergence state.
 * No central server is required: peers exchange anonymized items and votes directly
 * over TCP and converge to identical Elo ratings by replaying deduplicated votes
 * in canonical (timestampMillis, voteId) order.
 */
object P2pArenaProtocol {

    data class PeerInfo(
        val peerId: String,
        val alias: String,
        val host: String,
        val port: Int,
        val playerElo: Double = 1200.0,
        val lastSeenMillis: Long = System.currentTimeMillis()
    )

    data class SharedArenaItem(
        val itemId: String,
        val authorPeerId: String,
        val authorAlias: String,
        val category: EventCategory,
        val anonymizedSummary: String,
        val freeTextTip: String,
        val priorProbability: Double,
        val timestampMillis: Long
    )

    data class P2pVote(
        val voteId: String,
        val itemId: String,
        val voterPeerId: String,
        val isCorrectDecoyMatch: Boolean,
        val raterReliability: Double,
        val timestampMillis: Long
    )

    sealed class WireMessage {
        data class Hello(
            val peerId: String,
            val alias: String,
            val listenPort: Int,
            val playerElo: Double
        ) : WireMessage()

        data class Item(val item: SharedArenaItem) : WireMessage()
        data class Vote(val vote: P2pVote) : WireMessage()
        data class SyncRequest(val fromPeerId: String) : WireMessage()
    }

    /**
     * In-memory converged P2P state. Recomputing Elo from the canonical sorted vote log
     * guarantees that any two peers receiving the same set of votes in any order
     * arrive at the exact same Elo ratings.
     */
    class P2pArenaState {
        private val _items = LinkedHashMap<String, SharedArenaItem>()
        private val _votes = LinkedHashMap<String, P2pVote>()
        private val _peerElos = LinkedHashMap<String, Double>()

        val items: Map<String, SharedArenaItem> get() = _items
        val votes: Map<String, P2pVote> get() = _votes
        val peerElos: Map<String, Double> get() = _peerElos

        fun addItem(item: SharedArenaItem): Boolean {
            if (_items.containsKey(item.itemId)) return false
            _items[item.itemId] = item
            if (!_peerElos.containsKey(item.authorPeerId)) {
                _peerElos[item.authorPeerId] = 1200.0
            }
            recomputeElos()
            return true
        }

        fun addVote(vote: P2pVote): Boolean {
            if (_votes.containsKey(vote.voteId)) return false
            _votes[vote.voteId] = vote
            recomputeElos()
            return true
        }

        fun getEloForPeer(peerId: String): Double = _peerElos[peerId] ?: 1200.0

        private fun recomputeElos() {
            val ratings = LinkedHashMap<String, Double>()
            _items.values.forEach { ratings.putIfAbsent(it.authorPeerId, 1200.0) }

            val canonicalVotes = _votes.values.sortedWith(
                compareBy<P2pVote> { it.timestampMillis }.thenBy { it.voteId }
            )

            for (vote in canonicalVotes) {
                val item = _items[vote.itemId] ?: continue
                val current = ratings[item.authorPeerId] ?: 1200.0
                val diff = ArenaEloEngine.eventDifficultyRating(item.priorProbability)
                val k = 32.0 * vote.raterReliability.coerceIn(0.1, 1.0)
                ratings[item.authorPeerId] = ArenaEloEngine.updatePlayerVsEventElo(
                    playerRating = current,
                    eventDifficulty = diff,
                    isHit = vote.isCorrectDecoyMatch,
                    kFactor = k
                )
            }

            _peerElos.clear()
            _peerElos.putAll(ratings)
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String): String = URLDecoder.decode(s, "UTF-8")

    fun encode(msg: WireMessage): String = when (msg) {
        is WireMessage.Hello -> listOf(
            "HELLO",
            enc(msg.peerId),
            enc(msg.alias),
            msg.listenPort.toString(),
            msg.playerElo.toString()
        ).joinToString("|")

        is WireMessage.Item -> listOf(
            "ITEM",
            enc(msg.item.itemId),
            enc(msg.item.authorPeerId),
            enc(msg.item.authorAlias),
            msg.item.category.name,
            enc(msg.item.anonymizedSummary),
            enc(msg.item.freeTextTip),
            msg.item.priorProbability.toString(),
            msg.item.timestampMillis.toString()
        ).joinToString("|")

        is WireMessage.Vote -> listOf(
            "VOTE",
            enc(msg.vote.voteId),
            enc(msg.vote.itemId),
            enc(msg.vote.voterPeerId),
            msg.vote.isCorrectDecoyMatch.toString(),
            msg.vote.raterReliability.toString(),
            msg.vote.timestampMillis.toString()
        ).joinToString("|")

        is WireMessage.SyncRequest -> "SYNC_REQ|${enc(msg.fromPeerId)}"
    }

    fun decode(line: String): WireMessage? {
        val parts = line.trim().split("|")
        if (parts.isEmpty()) return null
        return runCatching {
            when (parts[0]) {
                "HELLO" -> WireMessage.Hello(
                    peerId = dec(parts[1]),
                    alias = dec(parts[2]),
                    listenPort = parts[3].toInt(),
                    playerElo = parts[4].toDouble()
                )

                "ITEM" -> WireMessage.Item(
                    SharedArenaItem(
                        itemId = dec(parts[1]),
                        authorPeerId = dec(parts[2]),
                        authorAlias = dec(parts[3]),
                        category = EventCategory.valueOf(parts[4]),
                        anonymizedSummary = dec(parts[5]),
                        freeTextTip = dec(parts[6]),
                        priorProbability = parts[7].toDouble(),
                        timestampMillis = parts[8].toLong()
                    )
                )

                "VOTE" -> WireMessage.Vote(
                    P2pVote(
                        voteId = dec(parts[1]),
                        itemId = dec(parts[2]),
                        voterPeerId = dec(parts[3]),
                        isCorrectDecoyMatch = parts[4].toBooleanStrict(),
                        raterReliability = parts[5].toDouble(),
                        timestampMillis = parts[6].toLong()
                    )
                )

                "SYNC_REQ" -> WireMessage.SyncRequest(fromPeerId = dec(parts[1]))
                else -> null
            }
        }.getOrNull()
    }
}
