package com.hlx.atygo.control

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket

data class SelfAdbSnapshot(
    val discovering: Boolean = false,
    val discoveredPairingPort: Int = 0,
    val discoveredConnectPort: Int = 0,
    val configuredConnectPort: Int = 0,
    val portReachable: Boolean = false,
    val note: String = "未发现本机无线调试端口（请在开发者选项开启无线调试）",
)

object SelfAdbManager {
    private const val TYPE_PAIRING = "_adb-tls-pairing._tcp."
    private const val TYPE_CONNECT = "_adb-tls-connect._tcp."

    private val _snapshot = MutableStateFlow(SelfAdbSnapshot())
    val snapshot: StateFlow<SelfAdbSnapshot> = _snapshot.asStateFlow()

    private var nsdManager: NsdManager? = null
    private var pairingListener: NsdManager.DiscoveryListener? = null
    private var connectListener: NsdManager.DiscoveryListener? = null

    fun startDiscovery(context: Context) {
        if (_snapshot.value.discovering) return
        val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = mgr
        _snapshot.value = _snapshot.value.copy(discovering = true, note = "正在扫描本机无线调试 mDNS 端口…")

        pairingListener = makeListener(mgr, isPairing = true)
        connectListener = makeListener(mgr, isPairing = false)
        try {
            mgr.discoverServices(TYPE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingListener)
            mgr.discoverServices(TYPE_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectListener)
        } catch (e: Exception) {
            _snapshot.value = _snapshot.value.copy(discovering = false, note = "mDNS 发现失败：${e.message}")
        }
    }

    fun stopDiscovery() {
        val mgr = nsdManager ?: return
        try {
            pairingListener?.let { mgr.stopServiceDiscovery(it) }
        } catch (_: Exception) {
        }
        try {
            connectListener?.let { mgr.stopServiceDiscovery(it) }
        } catch (_: Exception) {
        }
        pairingListener = null
        connectListener = null
        _snapshot.value = _snapshot.value.copy(discovering = false)
    }

    @Suppress("DEPRECATION")
    private fun makeListener(mgr: NsdManager, isPairing: Boolean): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                try {
                    mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(si: NsdServiceInfo) {
                            val port = si.port
                            if (port <= 0) return
                            val cur = _snapshot.value
                            _snapshot.value = if (isPairing) {
                                cur.copy(
                                    discoveredPairingPort = port,
                                    note = "已发现无线调试配对端口 $port",
                                )
                            } else {
                                cur.copy(
                                    discoveredConnectPort = port,
                                    portReachable = true,
                                    note = "已发现本机无线调试连接端口 $port",
                                )
                            }
                        }
                    })
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun probeLocalPort(port: Int): Boolean = withContext(Dispatchers.IO) {
        if (port !in 1..65535) return@withContext false
        val ok = try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), 1500)
                true
            }
        } catch (_: Exception) {
            false
        }
        _snapshot.value = _snapshot.value.copy(
            configuredConnectPort = port,
            portReachable = ok,
            note = if (ok) "本机无线调试端口 127.0.0.1:$port 连通" else "127.0.0.1:$port 未响应，请确认已开启无线调试",
        )
        ok
    }

    fun statusJson(): JSONObject {
        val s = _snapshot.value
        return JSONObject()
            .put("discovering", s.discovering)
            .put("discovered_pairing_port", s.discoveredPairingPort)
            .put("discovered_connect_port", s.discoveredConnectPort)
            .put("configured_connect_port", s.configuredConnectPort)
            .put("port_reachable", s.portReachable)
            .put("note", s.note)
    }
}
