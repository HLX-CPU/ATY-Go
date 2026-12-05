package com.hlx.atygo.net

import android.content.Context
import com.hlx.atygo.control.PhoneActionExecutor
import com.hlx.atygo.model.ConnectionStatus
import com.hlx.atygo.state.AtyAppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

class AtyWebSocketClient(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var heartbeatJob: Job? = null
    private var endpointCursor = 0
    private var running = false

    fun start() {
        if (running) return
        running = true
        connectNext(delayMs = 0)
    }

    fun reconnectNow() {
        webSocket?.close(1000, "Reconnect requested")
        webSocket = null
        running = true
        connectNext(delayMs = 200)
    }

    fun stop() {
        running = false
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        webSocket?.close(1000, "Client stopped")
        webSocket = null
        AtyAppState.updateConnection(ConnectionStatus(connected = false))
    }

    fun subscribeConversation(conversationId: String?, afterStep: Int = -1) {
        val ws = webSocket ?: return
        val msg = if (conversationId.isNullOrBlank()) {
            JSONObject().put("type", "desktop.unsubscribe")
        } else {
            JSONObject()
                .put("type", "desktop.subscribe")
                .put("conversation_id", conversationId)
                .put("after_step", afterStep)
        }
        ws.send(msg.toString())
    }

    fun pushStateUpdate() {
        val ws = webSocket ?: return
        val snapshot = PhoneActionExecutor.collectStatusJson(context)
        val msg = JSONObject()
            .put("type", "device.state")
            .put("state", snapshot)
        ws.send(msg.toString())
    }

    private fun connectNext(delayMs: Long) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            if (delayMs > 0) delay(delayMs)
            if (!running) return@launch

            val cfg = AtyAppState.hostConfig.value
            if (!cfg.paired || cfg.deviceToken.isBlank()) {
                AtyAppState.updateConnection(ConnectionStatus(connected = false, lastError = "未配对桌面主机"))
                return@launch
            }

            val endpoints = EndpointManager.orderedEndpoints(cfg)
            if (endpoints.isEmpty()) {
                AtyAppState.updateConnection(ConnectionStatus(connected = false, lastError = "无可用端点"))
                return@launch
            }

            val chosenBase = endpoints[endpointCursor % endpoints.size]
            endpointCursor++
            val wsUrl = EndpointManager.toWebSocketUrl(chosenBase)

            val request = Request.Builder()
                .url(wsUrl)
                .header("Authorization", "Bearer ${cfg.deviceToken}")
                .build()

            webSocket = AtyApiClient.httpClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    AtyAppState.updateConnection(
                        ConnectionStatus(
                            connected = true,
                            activeEndpoint = chosenBase,
                            lastError = "",
                        )
                    )
                    val hello = JSONObject()
                        .put("type", "device.hello")
                        .put("state", PhoneActionExecutor.collectStatusJson(context))
                    webSocket.send(hello.toString())

                    val activeCid = AtyAppState.activeConversationId.value
                    if (!activeCid.isNullOrBlank()) {
                        subscribeConversation(activeCid, -1)
                    }

                    startHeartbeat(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    scope.launch { handleMessage(webSocket, text) }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    heartbeatJob?.cancel()
                    if (response?.code == 401) {
                        AtyAppState.updateConnection(
                            ConnectionStatus(connected = false, lastError = "令牌已失效或被吊销")
                        )
                        return
                    }
                    AtyAppState.updateConnection(
                        ConnectionStatus(
                            connected = false,
                            activeEndpoint = chosenBase,
                            lastError = t.message ?: "连接断开，正在重连",
                        )
                    )
                    if (running) connectNext(delayMs = 3500)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    heartbeatJob?.cancel()
                    AtyAppState.updateConnection(
                        ConnectionStatus(connected = false, lastError = reason.ifBlank { "连接已关闭" })
                    )
                    if (code == 4003) {
                        AtyAppState.clearHostConfig()
                        return
                    }
                    if (running) connectNext(delayMs = 3000)
                }
            })
        }
    }

    private fun startHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && running) {
                delay(20_000)
                try {
                    val ping = JSONObject().put("type", "ping").put("ts", System.currentTimeMillis() / 1000)
                    ws.send(ping.toString())
                    pushStateUpdate()
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private suspend fun handleMessage(ws: WebSocket, raw: String) {
        val obj = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        when (obj.optString("type")) {
            "hub.welcome" -> {
                val cur = AtyAppState.connection.value
                AtyAppState.updateConnection(
                    cur.copy(
                        connected = true,
                        sidecarAgentApi = obj.optBoolean("sidecar_agentapi", false),
                        lsConnected = obj.optBoolean("ls_connected", false),
                    )
                )
            }
            "hub.revoked" -> {
                AtyAppState.addAudit("device_revoked", "revoked", "桌面端已吊销本机授权")
                AtyAppState.clearHostConfig()
                stop()
            }
            "desktop.transcript_delta" -> {
                val cid = obj.optString("conversation_id")
                val steps = AtyApiClient.parseSteps(obj.optJSONArray("steps"))
                val runState = obj.optString("run_state", "")
                if (cid.isNotBlank()) {
                    AtyAppState.mergeTranscriptDelta(cid, steps, runState)
                }
            }
            "phone.rpc" -> {
                val reqId = obj.optString("request_id")
                val action = obj.optString("action")
                val params = obj.optJSONObject("params") ?: JSONObject()
                val result = PhoneActionExecutor.execute(context, reqId, action, params)
                val reply = JSONObject()
                    .put("type", "phone.rpc_result")
                    .put("request_id", reqId)
                    .put("ok", result.ok)
                    .put("data", result.data)
                    .put("error_code", result.errorCode)
                    .put("error_message", result.errorMessage)
                ws.send(reply.toString())
            }
        }
    }
}
