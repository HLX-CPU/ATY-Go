package com.hlx.atygo.control

import android.content.Context
import android.content.Intent
import com.hlx.atygo.model.PendingApproval
import com.hlx.atygo.ui.ConfirmActionActivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

enum class ApprovalDecision {
    ALLOW_ONCE,
    ALLOW_TURN,
    DENY,
}

data class GuardEvaluation(
    val blockedHard: Boolean = false,
    val requiresConfirmation: Boolean = false,
    val allowTurnEligible: Boolean = true,
    val scopeKey: String = "",
    val reason: String = "",
)

object SensitiveActionGuard {
    val defaultKeywords: List<String> = listOf(
        "支付", "付款", "转账", "确认支付", "立即付款", "免密",
        "密码", "删除", "卸载", "恢复出厂", "清除数据", "注销",
        "验证码", "授权登录", "同意并继续", "发送短信",
        "pay", "transfer", "checkout", "password", "delete",
        "uninstall", "factory reset", "otp", "verify code"
    )

    private const val TURN_GRANT_TTL_MS = 5 * 60 * 1000L

    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<ApprovalDecision>>()
    private val turnGrants = ConcurrentHashMap<String, Long>()

    @Volatile
    var activeApproval: PendingApproval? = null
        private set

    fun clearTurnGrants() {
        turnGrants.clear()
    }

    fun hasActiveTurnGrant(scopeKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (scopeKey.isBlank()) return false
        val exp = turnGrants[scopeKey] ?: return false
        if (nowMs > exp) {
            turnGrants.remove(scopeKey)
            return false
        }
        return true
    }

    fun grantTurnScope(scopeKey: String, nowMs: Long = System.currentTimeMillis()) {
        if (scopeKey.isNotBlank()) {
            turnGrants[scopeKey] = nowMs + TURN_GRANT_TTL_MS
        }
    }

    fun evaluate(
        action: String,
        targetText: String,
        currentPackage: String,
        appRuleOverrides: Map<String, AppControlPolicy> = emptyMap(),
        customKeywordsCsv: String = "",
        sensitiveGuardEnabled: Boolean = true,
    ): GuardEvaluation {
        // 1. Per-app Hands-Off rule always wins (hard block)
        val policy = AppRulesStore.resolvePolicy(currentPackage, appRuleOverrides)
        if (policy == AppControlPolicy.HANDS_OFF) {
            return GuardEvaluation(
                blockedHard = true,
                requiresConfirmation = false,
                allowTurnEligible = false,
                reason = "应用「$currentPackage」已被分 App 规则设为「禁止碰 (Hands off)」",
            )
        }

        // 2. Shizuku shell commands always require per-call or per-turn confirmation
        if (action == "shizuku_exec") {
            val key = "shizuku:$action"
            if (hasActiveTurnGrant(key)) return GuardEvaluation()
            return GuardEvaluation(
                requiresConfirmation = true,
                allowTurnEligible = true,
                scopeKey = key,
                reason = "Shizuku 增强命令需要人工确认",
            )
        }

        // 3. Sensitive keywords (cannot bypass with turn grant for payment/password/delete)
        if (sensitiveGuardEnabled) {
            val extra = customKeywordsCsv
                .split(",", "，", "\n", ";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val allKeywords = defaultKeywords + extra
            val haystack = targetText.lowercase()
            for (kw in allKeywords) {
                if (haystack.contains(kw.lowercase())) {
                    return GuardEvaluation(
                        requiresConfirmation = true,
                        allowTurnEligible = false,
                        scopeKey = "",
                        reason = "命中敏感操作关键词「$kw」",
                    )
                }
            }
        }

        // 4. Per-app Every-Step rule (eligible for "本轮允许")
        if (policy == AppControlPolicy.EVERY_STEP) {
            val key = "app:${currentPackage.lowercase()}:$action"
            if (hasActiveTurnGrant(key)) return GuardEvaluation()
            return GuardEvaluation(
                requiresConfirmation = true,
                allowTurnEligible = true,
                scopeKey = key,
                reason = "应用「$currentPackage」设为「每步确认」",
            )
        }

        return GuardEvaluation()
    }

    // Legacy convenience helper kept for unit tests
    fun findTriggerReason(
        action: String,
        targetText: String,
        currentPackage: String,
        customKeywordsCsv: String = "",
    ): String? {
        val eval = evaluate(
            action = action,
            targetText = targetText,
            currentPackage = currentPackage,
            customKeywordsCsv = customKeywordsCsv,
        )
        return if (eval.blockedHard || eval.requiresConfirmation) eval.reason else null
    }

    suspend fun requestUserApproval(
        context: Context,
        requestId: String,
        action: String,
        reason: String,
        detail: String,
        allowTurnEligible: Boolean,
        scopeKey: String,
        timeoutMs: Long = 30_000L,
    ): ApprovalDecision {
        val deferred = CompletableDeferred<ApprovalDecision>()
        pendingApprovals[requestId] = deferred
        activeApproval = PendingApproval(requestId, action, reason, detail)

        try {
            val intent = Intent(context, ConfirmActionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("request_id", requestId)
                putExtra("action", action)
                putExtra("reason", reason)
                putExtra("detail", detail)
                putExtra("allow_turn_eligible", allowTurnEligible)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            pendingApprovals.remove(requestId)
            activeApproval = null
            return ApprovalDecision.DENY
        }

        val decision = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: ApprovalDecision.DENY
        pendingApprovals.remove(requestId)
        if (activeApproval?.requestId == requestId) {
            activeApproval = null
        }
        if (decision == ApprovalDecision.ALLOW_TURN && allowTurnEligible && scopeKey.isNotBlank()) {
            grantTurnScope(scopeKey)
        }
        return decision
    }

    fun resolveApproval(requestId: String, decision: ApprovalDecision) {
        pendingApprovals.remove(requestId)?.complete(decision)
        if (activeApproval?.requestId == requestId) {
            activeApproval = null
        }
    }
}
