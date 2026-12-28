package com.psi.proofmewrong.p2p

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pArenaState
import com.psi.proofmewrong.p2p.P2pArenaProtocol.P2pVote
import com.psi.proofmewrong.p2p.P2pArenaProtocol.PeerInfo
import com.psi.proofmewrong.p2p.P2pArenaProtocol.SharedArenaItem
import com.psi.proofmewrong.p2p.P2pArenaProtocol.WireMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 * Also supports manual `host:port` peer connections (for VPN/Tailscale or hotspot setups).
 */
class P2pArenaNode(context: Context) {

    companion object {
        private const val SERVICE_TYPE = "_psiarena._tcp."
        private const val SERVICE_NAME_PREFIX = "PsiArena-"
    }

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val localPeerId: String = loadOrCreatePeerId()
    val localAlias: String = Build.MODEL ?: "Android-Peer"

    private val arenaState = P2pArenaState()

    private var serverSocket: ServerSocket? = null
    private var localPort: Int = 0
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _listenPort = MutableStateFlow(0)
    val listenPort: StateFlow<Int> = _listenPort.asStateFlow()

    private val _peers = MutableStateFlow<List<PeerInfo>>(emptyList())
    val peers: StateFlow<List<PeerInfo>> = _peers.asStateFlow()

    private val _sharedItems = MutableStateFlow<List<SharedArenaItem>>(emptyList())
    val sharedItems: StateFlow<List<SharedArenaItem>> = _sharedItems.asStateFlow()

    private val _peerElos = MutableStateFlow<Map<String, Double>>(emptyMap())
    val peerElos: StateFlow<Map<String, Double>> = _peerElos.asStateFlow()

    private val _statusLog = MutableStateFlow("P2P-Knoten gestoppt")
    val statusLog: StateFlow<String> = _statusLog.asStateFlow()

    private val knownPeers = LinkedHashMap<String, PeerInfo>()

    fun start() {
        if (_isRunning.value) return
        scope.launch {
            runCatching {
                val ss = ServerSocket(0)
                serverSocket = ss
                localPort = ss.localPort
                _listenPort.value = localPort
                _isRunning.value = true
                _statusLog.value = "P2P aktiv auf Port $localPort ($localAlias)"

                registerNsdService(localPort)
                startNsdDiscovery()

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

                    // Exchange HELLO + SYNC_REQ
                    out.println(
                        P2pArenaProtocol.encode(
                            WireMessage.Hello(
                                peerId = localPeerId,
                                alias = localAlias,
                                listenPort = localPort,
                                playerElo = arenaState.getEloForPeer(localPeerId)
                            )
                        )
                    )
                    out.println(P2pArenaProtocol.encode(WireMessage.SyncRequest(localPeerId)))

                    // Push our known items & votes
                    synchronized(arenaState) {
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
                                    alias = localAlias,
                                    listenPort = localPort,
                                    playerElo = arenaState.getEloForPeer(localPeerId)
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
                        alias = localAlias,
                        listenPort = localPort,
                        playerElo = arenaState.getEloForPeer(localPeerId)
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

    private fun loadOrCreatePeerId(): String {
        val prefs = appContext.getSharedPreferences("psi_p2p_prefs", Context.MODE_PRIVATE)
        val existing = prefs.getString("peer_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString("peer_id", created).apply()
        return created
    }
}
