package com.psi.proofmewrong.p2p

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.random.Random

/**
 * Serverless global peer discovery via public BitTorrent UDP trackers (BEP 15).
 * Multiple independent public trackers are queried in parallel using a shared
 * 20-byte swarm info_hash so Psi-Connection instances automatically find each other
 * across the internet without any central app server.
 */
object PublicTrackerDiscovery {

    data class TrackerEndpoint(val host: String, val port: Int)
    data class DiscoveredPeer(val host: String, val port: Int)

    val DEFAULT_TRACKERS: List<TrackerEndpoint> = listOf(
        TrackerEndpoint("tracker.opentrackr.org", 1337),
        TrackerEndpoint("open.stealth.si", 80),
        TrackerEndpoint("tracker.torrent.eu.org", 451),
        TrackerEndpoint("exodus.desync.com", 6969),
        TrackerEndpoint("tracker.tiny-vps.com", 6969)
    )

    private const val PROTOCOL_ID = 0x41727101980L
    private const val ACTION_CONNECT = 0
    private const val ACTION_ANNOUNCE = 1
    private const val SWARM_KEY = "psi-connection-proof-me-wrong-p2p-v1"
    private const val PREFS_NAME = "psi_p2p_prefs"
    private const val KEY_CUSTOM_TRACKERS = "custom_trackers_text"

    fun defaultTrackersText(): String =
        DEFAULT_TRACKERS.joinToString("\n") { "${it.host}:${it.port}" }

    /**
     * Parses lines like `tracker.opentrackr.org:1337` or `udp://open.stealth.si:80/announce`.
     */
    fun parseTrackerList(rawText: String): List<TrackerEndpoint> {
        return rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val cleaned = line
                    .removePrefix("udp://")
                    .removePrefix("http://")
                    .removePrefix("https://")
                    .substringBefore("/")
                    .trim()
                val idx = cleaned.lastIndexOf(':')
                if (idx <= 0) return@mapNotNull null
                val host = cleaned.substring(0, idx).trim()
                val port = cleaned.substring(idx + 1).trim().toIntOrNull()
                if (host.isNotEmpty() && port != null && port in 1..65535) {
                    TrackerEndpoint(host, port)
                } else {
                    null
                }
            }
            .distinct()
            .toList()
    }

    fun loadTrackersText(context: android.content.Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_CUSTOM_TRACKERS, null)
        return if (saved.isNullOrBlank()) defaultTrackersText() else saved
    }

    fun loadTrackers(context: android.content.Context): List<TrackerEndpoint> {
        val parsed = parseTrackerList(loadTrackersText(context))
        return parsed.ifEmpty { DEFAULT_TRACKERS }
    }

    fun saveTrackersText(context: android.content.Context, rawText: String): String {
        val normalized = rawText.trim()
        context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_TRACKERS, normalized)
            .apply()
        return normalized.ifEmpty { defaultTrackersText() }
    }

    fun resetTrackers(context: android.content.Context): String {
        context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CUSTOM_TRACKERS)
            .apply()
        return defaultTrackersText()
    }

    fun swarmInfoHash(): ByteArray {
        return MessageDigest.getInstance("SHA-1")
            .digest(SWARM_KEY.toByteArray(Charsets.UTF_8))
    }

    fun peerIdBytes(localPeerId: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest(localPeerId.toByteArray(Charsets.UTF_8))
        // Prefix with -PC01- to look clean in tracker logs
        val prefix = "-PC01-".toByteArray(Charsets.US_ASCII)
        System.arraycopy(prefix, 0, digest, 0, prefix.size)
        return digest
    }

    fun buildConnectRequest(transactionId: Int): ByteArray {
        return ByteBuffer.allocate(16)
            .order(ByteOrder.BIG_ENDIAN)
            .putLong(PROTOCOL_ID)
            .putInt(ACTION_CONNECT)
            .putInt(transactionId)
            .array()
    }

    fun buildAnnounceRequest(
        connectionId: Long,
        transactionId: Int,
        infoHash: ByteArray,
        peerId: ByteArray,
        listenPort: Int,
        numWant: Int = 30
    ): ByteArray {
        return ByteBuffer.allocate(98)
            .order(ByteOrder.BIG_ENDIAN)
            .putLong(connectionId)
            .putInt(ACTION_ANNOUNCE)
            .putInt(transactionId)
            .put(infoHash, 0, 20)
            .put(peerId, 0, 20)
            .putLong(0L) // downloaded
            .putLong(0L) // left
            .putLong(0L) // uploaded
            .putInt(2)   // event: 2 = started
            .putInt(0)   // IP address: 0 = default
            .putInt(transactionId) // key
            .putInt(numWant)
            .putShort((listenPort and 0xFFFF).toShort())
            .array()
    }

    fun parseCompactPeers(response: ByteArray, length: Int): List<DiscoveredPeer> {
        // BEP 15 announce response: 20-byte header + N * 6-byte (4B IPv4 + 2B port)
        if (length < 20) return emptyList()
        val buf = ByteBuffer.wrap(response, 0, length).order(ByteOrder.BIG_ENDIAN)
        val action = buf.getInt(0)
        if (action != ACTION_ANNOUNCE) return emptyList()

        val peers = ArrayList<DiscoveredPeer>()
        var offset = 20
        while (offset + 6 <= length) {
            val b1 = response[offset].toInt() and 0xFF
            val b2 = response[offset + 1].toInt() and 0xFF
            val b3 = response[offset + 2].toInt() and 0xFF
            val b4 = response[offset + 3].toInt() and 0xFF
            val port = ((response[offset + 4].toInt() and 0xFF) shl 8) or
                (response[offset + 5].toInt() and 0xFF)
            val ip = "$b1.$b2.$b3.$b4"
            if (port > 0 && ip != "0.0.0.0") {
                peers.add(DiscoveredPeer(ip, port))
            }
            offset += 6
        }
        return peers
    }

    fun announceAll(
        listenPort: Int,
        localPeerId: String,
        trackers: List<TrackerEndpoint> = DEFAULT_TRACKERS,
        timeoutMs: Int = 2500
    ): Pair<Int, List<DiscoveredPeer>> {
        val infoHash = swarmInfoHash()
        val peerId = peerIdBytes(localPeerId)
        val discovered = LinkedHashSet<DiscoveredPeer>()
        var succeededTrackers = 0

        for (tracker in trackers) {
            runCatching {
                val peers = announceSingle(tracker, infoHash, peerId, listenPort, timeoutMs)
                succeededTrackers++
                discovered.addAll(peers)
            }
        }
        return succeededTrackers to discovered.toList()
    }

    private fun announceSingle(
        tracker: TrackerEndpoint,
        infoHash: ByteArray,
        peerId: ByteArray,
        listenPort: Int,
        timeoutMs: Int
    ): List<DiscoveredPeer> {
        val address = InetAddress.getByName(tracker.host)
        DatagramSocket().use { socket ->
            socket.soTimeout = timeoutMs

            val txConnect = Random.nextInt()
            val connectReq = buildConnectRequest(txConnect)
            socket.send(DatagramPacket(connectReq, connectReq.size, address, tracker.port))

            val connectBuf = ByteArray(16)
            val connectResp = DatagramPacket(connectBuf, connectBuf.size)
            socket.receive(connectResp)
            if (connectResp.length < 16) return emptyList()

            val cbb = ByteBuffer.wrap(connectBuf, 0, connectResp.length).order(ByteOrder.BIG_ENDIAN)
            if (cbb.getInt(0) != ACTION_CONNECT || cbb.getInt(4) != txConnect) return emptyList()
            val connectionId = cbb.getLong(8)

            val txAnnounce = Random.nextInt()
            val announceReq = buildAnnounceRequest(
                connectionId = connectionId,
                transactionId = txAnnounce,
                infoHash = infoHash,
                peerId = peerId,
                listenPort = listenPort
            )
            socket.send(DatagramPacket(announceReq, announceReq.size, address, tracker.port))

            val announceBuf = ByteArray(2048)
            val announceResp = DatagramPacket(announceBuf, announceBuf.size)
            socket.receive(announceResp)

            val abb = ByteBuffer.wrap(announceBuf, 0, announceResp.length).order(ByteOrder.BIG_ENDIAN)
            if (announceResp.length < 20 || abb.getInt(4) != txAnnounce) return emptyList()
            return parseCompactPeers(announceBuf, announceResp.length)
        }
    }
}
