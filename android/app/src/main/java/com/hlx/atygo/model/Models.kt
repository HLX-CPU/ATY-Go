package com.hlx.atygo.model

import org.json.JSONObject

data class PairingPayload(
    val version: Int,
    val hubName: String,
    val lanUrl: String,
    val remoteUrl: String,
    val pairCode: String,
    val pairToken: String,
    val fingerprint: String,
) {
    companion object {
        fun parse(raw: String): PairingPayload {
            val obj = JSONObject(raw.trim())
            val code = obj.optString("pair_code", "").trim()
            val token = obj.optString("pair_token", "").trim()
            val lan = obj.optString("lan_url", "").trim().trimEnd('/')
            val remote = obj.optString("remote_url", "").trim().trimEnd('/')
            require(code.isNotEmpty() && token.isNotEmpty()) { "配对串缺少 pair_code 或 pair_token" }
            require(lan.isNotEmpty() || remote.isNotEmpty()) { "配对串缺少有效的连接地址" }
            return PairingPayload(
                version = obj.optInt("v", 1),
                hubName = obj.optString("name", "Antigravity Desktop"),
                lanUrl = lan,
                remoteUrl = remote,
                pairCode = code,
                pairToken = token,
                fingerprint = obj.optString("fingerprint", ""),
            )
        }
    }
}

data class HostConfig(
    val paired: Boolean = false,
    val deviceId: String = "",
    val deviceToken: String = "",
    val hubId: String = "",
    val hubName: String = "",
    val lanUrl: String = "",
    val remoteUrl: String = "",
    val preferRemote: Boolean = false,
)

data class DesktopModelOption(
    val id: String,
    val label: String,
    val group: String = "桌面模型",
    val description: String = "",
    val remainingPct: Double = -1.0,
    val resetIn: String = "",
)

data class StepMetrics(
    val inputTokens: Long = 0L,
    val cacheReadTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val ttftSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val tokensPerSec: Double = 0.0,
    val costUsd: Double = 0.0,
)

data class ConversationContextSummary(
    val contextUsed: Long = 0L,
    val contextLimit: Long = 1_000_000L,
    val usedPct: Double = 0.0,
    val totalTokens: Long = 0L,
    val inputTokens: Long = 0L,
    val cacheReadTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val totalCostUsd: Double = 0.0,
    val callCount: Int = 0,
    val avgSpeedTps: Double = 0.0,
    val lastTtftSec: Double = 0.0,
    val lastModel: String = "",
)

data class QuotaBucket(
    val bucketId: String,
    val window: String,
    val label: String,
    val remainingPct: Double,
    val resetTime: String = "",
    val resetIn: String = "",
)

data class QuotaGroup(
    val name: String,
    val description: String = "",
    val buckets: List<QuotaBucket> = emptyList(),
)

data class QuotaSnapshot(
    val ok: Boolean = false,
    val email: String = "",
    val planName: String = "",
    val primary5hPct: Double = -1.0,
    val primary7dPct: Double = -1.0,
    val groups: List<QuotaGroup> = emptyList(),
)

data class UsageWindowStats(
    val calls: Int = 0,
    val totalTokens: Long = 0L,
    val inputTokens: Long = 0L,
    val cacheReadTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val costUsd: Double = 0.0,
)

data class DailyHeatmapCell(
    val date: String,
    val calls: Int = 0,
    val totalTokens: Long = 0L,
    val costUsd: Double = 0.0,
    val level: Int = 0,
)

data class ModelUsageStat(
    val modelLabel: String,
    val calls: Int = 0,
    val totalTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val costUsd: Double = 0.0,
    val avgTps: Double = 0.0,
    val avgTtftSec: Double = 0.0,
)

data class RecentCallStat(
    val conversationId: String,
    val stepIndex: Int,
    val modelLabel: String,
    val contextTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val tokensPerSec: Double = 0.0,
    val ttftSec: Double = 0.0,
    val costUsd: Double = 0.0,
    val createdAt: String = "",
)

data class TelemetryDashboard(
    val quota: QuotaSnapshot = QuotaSnapshot(),
    val planPriceLabel: String = "",
    val today: UsageWindowStats = UsageWindowStats(),
    val last7d: UsageWindowStats = UsageWindowStats(),
    val last30d: UsageWindowStats = UsageWindowStats(),
    val allTime: UsageWindowStats = UsageWindowStats(),
    val heatmap: List<DailyHeatmapCell> = emptyList(),
    val modelBreakdown: List<ModelUsageStat> = emptyList(),
    val recentCalls: List<RecentCallStat> = emptyList(),
)

data class TranscriptPayload(
    val steps: List<TranscriptStep>,
    val runState: String,
    val sidecarAgentApi: Boolean,
    val contextSummary: ConversationContextSummary = ConversationContextSummary(),
    val quota: QuotaSnapshot = QuotaSnapshot(),
)

data class DesktopFsItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L,
    val isImage: Boolean = false,
    val isText: Boolean = false,
    val ext: String = "",
)

data class DesktopDirListing(
    val path: String,
    val parent: String,
    val isRoot: Boolean,
    val items: List<DesktopFsItem>,
)

data class StepAttachment(
    val name: String,
    val path: String = "",
    val url: String = "",
    val mimeType: String = "application/octet-stream",
    val isImage: Boolean = false,
    val sizeBytes: Long = 0L,
    val exists: Boolean = true,
)

data class UploadedAttachment(
    val name: String,
    val path: String,
    val mirrorPath: String = "",
    val fileUri: String = "",
    val mimeType: String = "application/octet-stream",
    val isImage: Boolean = false,
    val sizeBytes: Long = 0L,
)

data class DesktopProject(
    val id: String,
    val name: String,
    val folderPath: String = "",
    val isSidecar: Boolean = false,
    val conversationCount: Int = 0,
    val runningCount: Int = 0,
    val lastUpdateTime: String = "",
)

data class DesktopConversation(
    val id: String,
    val title: String,
    val summary: String,
    val runState: String,
    val updateTime: String,
    val pinned: Boolean = false,
    val starred: Boolean = false,
    val projectId: String = "",
    val projectName: String = "",
    val engine: String = "antigravity",
    val source: String = "",
) {
    val displayTitle: String
        get() = title.ifBlank { summary.ifBlank { id } }

    val isCodex: Boolean
        get() = engine.equals("codex", ignoreCase = true) || id.startsWith("codex:")
}

data class ConversationFeed(
    val conversations: List<DesktopConversation>,
    val projects: List<DesktopProject>,
    val models: List<DesktopModelOption> = emptyList(),
    val quota: QuotaSnapshot = QuotaSnapshot(),
    val sidecarAgentApi: Boolean,
    val codexAvailable: Boolean = true,
)

data class QuestionPrompt(
    val question: String,
    val options: List<String>,
    val isMultiSelect: Boolean = false,
)

data class TranscriptStep(
    val stepIndex: Int,
    val role: String,
    val type: String,
    val status: String,
    val createdAt: String,
    val model: String,
    val text: String,
    val thinking: String,
    val tools: List<String> = emptyList(),
    val questions: List<QuestionPrompt> = emptyList(),
    val questionAnswer: String = "",
    val attachments: List<StepAttachment> = emptyList(),
    val metrics: StepMetrics? = null,
)

data class AuditEntry(
    val timestampMs: Long,
    val action: String,
    val status: String,
    val detail: String,
)

data class PendingApproval(
    val requestId: String,
    val action: String,
    val reason: String,
    val detail: String,
)

data class ConnectionStatus(
    val connected: Boolean = false,
    val activeEndpoint: String = "",
    val sidecarAgentApi: Boolean = false,
    val lsConnected: Boolean = false,
    val lastError: String = "",
)

data class UiNodeRecord(
    val nodeId: String,
    val className: String,
    val text: String,
    val contentDesc: String,
    val viewId: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val focused: Boolean,
    val password: Boolean,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}
