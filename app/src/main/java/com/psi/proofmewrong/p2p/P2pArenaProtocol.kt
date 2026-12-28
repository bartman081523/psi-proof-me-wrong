package com.psi.proofmewrong.p2p

import com.psi.proofmewrong.domain.ArenaEloEngine
import com.psi.proofmewrong.domain.EventCategory
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Serverless P2P protocol for decentralized leaderboard sharing and anonymized Arena challenges.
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

    data class LeaderboardEntry(
        val peerId: String,
        val nickname: String,
        val elo: Double,
        val zScore: Double,
        val hitRate: Double,
        val resolvedTrials: Int,
        val timestampMillis: Long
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

        data class LeaderboardUpdate(val entry: LeaderboardEntry) : WireMessage()
        data class Item(val item: SharedArenaItem) : WireMessage()
        data class Vote(val vote: P2pVote) : WireMessage()
        data class SyncRequest(val fromPeerId: String) : WireMessage()
    }

    class P2pArenaState {
        private val _items = LinkedHashMap<String, SharedArenaItem>()
        private val _votes = LinkedHashMap<String, P2pVote>()
        private val _peerElos = LinkedHashMap<String, Double>()
        private val _leaderboard = LinkedHashMap<String, LeaderboardEntry>()

        val items: Map<String, SharedArenaItem> get() = _items
        val votes: Map<String, P2pVote> get() = _votes
        val peerElos: Map<String, Double> get() = _peerElos
        val leaderboard: Map<String, LeaderboardEntry> get() = _leaderboard

        fun upsertLeaderboardEntry(entry: LeaderboardEntry): Boolean {
            val existing = _leaderboard[entry.peerId]
            if (existing != null && existing.timestampMillis >= entry.timestampMillis) {
                return false
            }
            _leaderboard[entry.peerId] = entry
            return true
        }

        fun sortedLeaderboard(): List<LeaderboardEntry> {
            return _leaderboard.values.sortedWith(
                compareByDescending<LeaderboardEntry> { it.elo }
                    .thenByDescending { it.zScore }
                    .thenBy { it.nickname.lowercase() }
            )
        }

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

        is WireMessage.LeaderboardUpdate -> listOf(
            "LB",
            enc(msg.entry.peerId),
            enc(msg.entry.nickname),
            msg.entry.elo.toString(),
            msg.entry.zScore.toString(),
            msg.entry.hitRate.toString(),
            msg.entry.resolvedTrials.toString(),
            msg.entry.timestampMillis.toString()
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

                "LB" -> WireMessage.LeaderboardUpdate(
                    LeaderboardEntry(
                        peerId = dec(parts[1]),
                        nickname = dec(parts[2]),
                        elo = parts[3].toDouble(),
                        zScore = parts[4].toDouble(),
                        hitRate = parts[5].toDouble(),
                        resolvedTrials = parts[6].toInt(),
                        timestampMillis = parts[7].toLong()
                    )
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
