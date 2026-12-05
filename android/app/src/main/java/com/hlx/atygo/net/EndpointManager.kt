package com.hlx.atygo.net

import com.hlx.atygo.model.HostConfig

object EndpointManager {
    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun orderedEndpoints(cfg: HostConfig): List<String> {
        val lan = normalizeBaseUrl(cfg.lanUrl)
        val remote = normalizeBaseUrl(cfg.remoteUrl)
        val rawList = if (cfg.preferRemote) listOf(remote, lan) else listOf(lan, remote)
        return rawList.filter { it.isNotBlank() }.distinct()
    }

    fun toWebSocketUrl(baseHttpUrl: String): String {
        val norm = normalizeBaseUrl(baseHttpUrl)
        val wsBase = when {
            norm.startsWith("https://") -> "wss://" + norm.removePrefix("https://")
            norm.startsWith("http://") -> "ws://" + norm.removePrefix("http://")
            else -> "ws://$norm"
        }
        return "$wsBase/ws/v1/device"
    }
}
