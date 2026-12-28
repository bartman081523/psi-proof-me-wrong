package com.psi.proofmewrong.p2p

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.psi.proofmewrong.p2p.P2pArenaProtocol.LeaderboardEntry
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pArenaState
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pVote
import com.psi.proofmewrong.p2p.P2pArenaProtocol.PeerInfo
import com.psi.proofmewrong.p2p.P2pArenaProtocol.SharedArenaItem
import com.psi.proofmewrong.p2p.P2pArenaProtocol.WireMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

/**
 * Serverless P2P node using Android NsdManager (mDNS `_psiarena._tcp.`) + direct TCP sockets.
 * Exchanges decentralized leaderboard standings (nickname, Elo, Z-score, hit rate)
 * and anonymized items across peers without a central server.
 */
class P2pArenaNode(context: Context) {

    companion object {
        private const val SERVICE_TYPE = "_psiarena._tcp."
        private const val SERVICE_NAME_PREFIX = "PsiArena-"
        private const val PREFS_NAME = "psi_p2p_prefs"
        private const val KEY_PEER_ID = "peer_id"
        private const val KEY_NICKNAME = "player_nickname"
    }

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val localPeerId: String = loadOrCreatePeerId()

    private val _nickname = MutableStateFlow(loadOrCreateNickname())
    val nickname: StateFlow<String> = _nickname.asStateFlow()

    val localAlias: String get() = _nickname.value

    private val arenaState = P2pArenaState()

    private var serverSocket: ServerSocket? = null
    private var localPort: Int = 0
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var trackerJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _listenPort = MutableStateFlow(0)
    val listenPort: StateFlow<Int> = _listenPort.asStateFlow()

    private val _peers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val peers: StateFlow<List<PeerInfo>> = _peers.asStateFlow()

    private val _leaderboard = MutableStateFlow<List<LeaderboardEntry>>(emptyList())
    val leaderboard: StateFlow<List<LeaderboardEntry>> = _leaderboard.asStateFlow()

    private val _sharedItems = MutableStateFlow<List<SharedArenaItem>>(emptyList())
    val sharedItems: StateFlow<List<SharedArenaItem>> = _sharedItems.asStateFlow()

    private val _peerElos = MutableStateFlow<Map<String, Double>>(emptyMap())
    val peerElos: StateFlow<Map<String, Double>> = _peerElos.asStateFlow()

    private val _statusLog = MutableStateFlow("P2P-Knoten gestoppt")
    val statusLog: StateFlow<String> = _statusLog.asStateFlow()

    private val _trackerListText = MutableStateFlow(PublicTrackerDiscovery.loadTrackersText(appContext))
    val trackerListText: StateFlow<String> = _trackerListText.asStateFlow()

    private val knownPeers = LinkedHashMap<String, PeerInfo>()

    init {
        publishLocalScore(elo = 1200.0, zScore = 0.0, hitRate = 0.0, resolvedTrials = 0)
    }

    fun setNickname(newNickname: String) {
        val cleaned = newNickname.trim().take(24)
        if (cleaned.isEmpty()) return
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NICKNAME, cleaned)
            .apply()
        _nickname.value = cleaned
        val existing = synchronized(arenaState) { arenaState.leaderboard[localPeerId] }
        publishLocalScore(
            elo = existing?.elo ?: 1200.0,
            zScore = existing?.zScore ?: 0.0,
            hitRate = existing?.hitRate ?: 0.0,
            resolvedTrials = existing?.resolvedTrials ?: 0
        )
    }

    fun rerollNickname(): String {
        val generated = NicknameGenerator.generate()
        setNickname(generated)
        return generated
    }

    fun publishLocalScore(elo: Double, zScore: Double, hitRate: Double, resolvedTrials: Int) {
        val entry = LeaderboardEntry(
            peerId = localPeerId,
            nickname = _nickname.value,
            elo = elo,
            zScore = zScore,
            hitRate = hitRate,
            resolvedTrials = resolvedTrials,
            timestampMillis = System.currentTimeMillis()
        )
        synchronized(arenaState) {
            arenaState.upsertLeaderboardEntry(entry)
            publishStateFlows()
        }
        if (_isRunning.value) {
            broadcastMessage(WireMessage.LeaderboardUpdate(entry))
        }
    }

    fun start() {
        if (_isRunning.value) return
        scope.launch {
            runCatching {
                val ss = ServerSocket(0)
                serverSocket = ss
                localPort = ss.localPort
                _listenPort.value = localPort
                _isRunning.value = true
                _statusLog.value = "P2P aktiv auf Port $localPort (${_nickname.value})"

                registerNsdService(localPort)
                startNsdDiscovery()
                startPublicTrackerLoop(localPort)

                while (_isRunning.value && !ss.isClosed) {
                    val client = ss.accept()
                    scope.launch { handleIncomingSocket(client) }
                }
            }.onFailure { err ->
                _statusLog.value = "P2P-Startfehler: ${err.message}"
                _isRunning.value = false
            }
        }
    }

    fun stop() {
        _isRunning.value = false
        trackerJob?.cancel()
        trackerJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        registrationListener?.let { runCatching { nsdManager.unregisterService(it) } }
        discoveryListener?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
        registrationListener = null
        discoveryListener = null
        _statusLog.value = "P2P-Knoten gestoppt"
    }

    fun connectToPeer(host: String, port: Int) {
        scope.launch {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 4000)
                    val out = PrintWriter(socket.getOutputStream(), true)
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))

                    out.println(
                        P2pArenaProtocol.encode(
                            WireMessage.Hello(
                                peerId = localPeerId,
                                alias = _nickname.value,
                                listenPort = localPort,
                                playerElo = arenaState.leaderboard[localPeerId]?.elo ?: 1200.0
                            )
                        )
                    )
                    out.println(P2pArenaProtocol.encode(WireMessage.SyncRequest(localPeerId)))

                    synchronized(arenaState) {
                        arenaState.leaderboard.values.forEach {
                            out.println(P2pArenaProtocol.encode(WireMessage.LeaderboardUpdate(it)))
                        }
                        arenaState.items.values.forEach { out.println(P2pArenaProtocol.encode(WireMessage.Item(it))) }
                        arenaState.votes.values.forEach { out.println(P2pArenaProtocol.encode(WireMessage.Vote(it))) }
                    }
                    out.println("END")

                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        if (line == "END") break
                        line?.let { processWireLine(it, host) }
                    }
                }
                _statusLog.value = "Sync mit $host:$port abgeschlossen"
            }.onFailure { err ->
                _statusLog.value = "Verbindung zu $host:$port fehlgeschlagen: ${err.message}"
            }
        }
    }

    fun publishItem(item: SharedArenaItem) {
        synchronized(arenaState) {
            arenaState.addItem(item)
            publishStateFlows()
        }
        broadcastMessage(WireMessage.Item(item))
    }

    fun publishVote(vote: P2pVote) {
        synchronized(arenaState) {
            arenaState.addVote(vote)
            publishStateFlows()
        }
        broadcastMessage(WireMessage.Vote(vote))
    }

    private fun broadcastMessage(msg: WireMessage) {
        val encoded = P2pArenaProtocol.encode(msg)
        val targets = synchronized(knownPeers) { knownPeers.values.toList() }
        targets.forEach { peer ->
            scope.launch {
                runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(peer.host, peer.port), 3000)
                        val out = PrintWriter(socket.getOutputStream(), true)
                        out.println(
                            P2pArenaProtocol.encode(
                                WireMessage.Hello(
                                    peerId = localPeerId,
                                    alias = _nickname.value,
                                    listenPort = localPort,
                                    playerElo = arenaState.leaderboard[localPeerId]?.elo ?: 1200.0
                                )
                            )
                        )
                        out.println(encoded)
                        out.println("END")
                    }
                }
            }
        }
    }

    private fun handleIncomingSocket(socket: Socket) {
        val remoteHost = socket.inetAddress?.hostAddress ?: return
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val out = PrintWriter(s.getOutputStream(), true)

            out.println(
                P2pArenaProtocol.encode(
                    WireMessage.Hello(
                        peerId = localPeerId,
                        alias = _nickname.value,
                        listenPort = localPort,
                        playerElo = arenaState.leaderboard[localPeerId]?.elo ?: 1200.0
                    )
                )
            )

            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val raw = line ?: break
                if (raw == "END") break
                val msg = processWireLine(raw, remoteHost)
                if (msg is WireMessage.SyncRequest) {
                    synchronized(arenaState) {
                        arenaState.leaderboard.values.forEach {
                            out.println(P2pArenaProtocol.encode(WireMessage.LeaderboardUpdate(it)))
                        }
                        arenaState.items.values.forEach { out.println(P2pArenaProtocol.encode(WireMessage.Item(it))) }
                        arenaState.votes.values.forEach { out.println(P2pArenaProtocol.encode(WireMessage.Vote(it))) }
                    }
                    out.println("END")
                }
            }
        }
    }

    private fun processWireLine(raw: String, remoteHost: String): WireMessage? {
        val msg = P2pArenaProtocol.decode(raw) ?: return null
        when (msg) {
            is WireMessage.Hello -> {
                if (msg.peerId != localPeerId && msg.listenPort > 0) {
                    synchronized(knownPeers) {
                        knownPeers[msg.peerId] = PeerInfo(
                            peerId = msg.peerId,
                            alias = msg.alias,
                            host = remoteHost,
                            port = msg.listenPort,
                            playerElo = msg.playerElo,
                            lastSeenMillis = System.currentTimeMillis()
                        )
                        _peers.value = knownPeers.values.toList()
                    }
                }
            }

            is WireMessage.LeaderboardUpdate -> {
                synchronized(arenaState) {
                    if (arenaState.upsertLeaderboardEntry(msg.entry)) publishStateFlows()
                }
            }

            is WireMessage.Item -> {
                synchronized(arenaState) {
                    if (arenaState.addItem(msg.item)) publishStateFlows()
                }
            }

            is WireMessage.Vote -> {
                synchronized(arenaState) {
                    if (arenaState.addVote(msg.vote)) publishStateFlows()
                }
            }

            is WireMessage.SyncRequest -> Unit
        }
        return msg
    }

    private fun publishStateFlows() {
        _sharedItems.value = arenaState.items.values.sortedByDescending { it.timestampMillis }
        _peerElos.value = HashMap(arenaState.peerElos)
        _leaderboard.value = arenaState.sortedLeaderboard()
    }

    private fun registerNsdService(port: Int) {
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "$SERVICE_NAME_PREFIX${localPeerId.take(6)}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                _statusLog.value = "NSD registriert: ${info.serviceName} (Port $port)"
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                _statusLog.value = "NSD-Registrierung fehlgeschlagen ($errorCode)"
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun startNsdDiscovery() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType != SERVICE_TYPE) return
                if (service.serviceName == "$SERVICE_NAME_PREFIX${localPeerId.take(6)}") return
                nsdManager.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host?.hostAddress ?: return
                        val port = info.port
                        if (port > 0) connectToPeer(host, port)
                    }
                })
            }

            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun updateTrackerList(rawText: String) {
        _trackerListText.value = PublicTrackerDiscovery.saveTrackersText(appContext, rawText)
        if (_isRunning.value && localPort > 0) {
            startPublicTrackerLoop(localPort)
        }
    }

    fun resetTrackerList(): String {
        val defaults = PublicTrackerDiscovery.resetTrackers(appContext)
        _trackerListText.value = defaults
        if (_isRunning.value && localPort > 0) {
            startPublicTrackerLoop(localPort)
        }
        return defaults
    }

    private fun startPublicTrackerLoop(port: Int) {
        trackerJob?.cancel()
        trackerJob = scope.launch {
            while (isActive && _isRunning.value) {
                val activeTrackers = PublicTrackerDiscovery.loadTrackers(appContext)
                val (okTrackers, discovered) = PublicTrackerDiscovery.announceAll(
                    listenPort = port,
                    localPeerId = localPeerId,
                    trackers = activeTrackers
                )
                val remotePeers = discovered.filter { it.port != port }
                _statusLog.value = "Port $port • Tracker: $okTrackers/${activeTrackers.size} aktiv • ${remotePeers.size} Peers gefunden"
                remotePeers.forEach { peer ->
                    connectToPeer(peer.host, peer.port)
                }
                delay(60_000L)
            }
        }
    }

    private fun loadOrCreatePeerId(): String {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_PEER_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_PEER_ID, created).apply()
        return created
    }

    private fun loadOrCreateNickname(): String {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_NICKNAME, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = NicknameGenerator.generate()
        prefs.edit().putString(KEY_NICKNAME, generated).apply()
        return generated
    }
}
