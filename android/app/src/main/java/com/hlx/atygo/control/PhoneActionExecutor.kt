package com.hlx.atygo.control

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import com.hlx.atygo.BuildConfig
import com.hlx.atygo.state.AtyAppState
import com.hlx.atygo.store.AtyPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class RpcResult(
    val ok: Boolean,
    val data: JSONObject = JSONObject(),
    val errorCode: String? = null,
    val errorMessage: String? = null,
)

object PhoneActionExecutor {
    fun collectStatusJson(context: Context): JSONObject {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val svc = AtyAccessibilityService.instance

        return JSONObject()
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            .put("android_version", Build.VERSION.RELEASE)
            .put("sdk_int", Build.VERSION.SDK_INT)
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("battery_percent", pct)
            .put("charging", charging)
            .put("foreground_package", AtyAccessibilityService.currentForegroundPackage)
            .put("accessibility_enabled", AtyAccessibilityService.running.value)
            .put("accessibility_ime_supported", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            .put("accessibility_ime_active", svc?.isImeConnectionActive() == true)
            .put("local_ocr_enabled", AtyAppState.localOcrEnabled.value)
            .put("notification_listener_enabled", AtyNotificationListener.running.value)
            .put("overlay_permission", Settings.canDrawOverlays(context))
            .put("screen_glow_enabled", AtyAppState.screenGlowEnabled.value)
            .put("remote_control_enabled", AtyAppState.remoteControlEnabled.value)
            .put("emergency_stopped", AtyAppState.emergencyStopped.value)
            .put("sensitive_guard_enabled", AtyAppState.sensitiveGuardEnabled.value)
            .put("shizuku_enabled", AtyAppState.shizukuEnabled.value)
            .put("shizuku_authorized", ShizukuBridge.isAuthorized())
            .put("virtual_display", BackgroundDisplayManager.statusJson())
    }

    suspend fun execute(
        context: Context,
        requestId: String,
        action: String,
        params: JSONObject,
    ): RpcResult {
        if (action == "status") {
            return RpcResult(ok = true, data = collectStatusJson(context))
        }
        if (action == "app_rules") {
            return RpcResult(
                ok = true,
                data = JSONObject().put("rules", AppRulesStore.toJsonArray(AtyAppState.appRuleOverrides.value)),
            )
        }

        if (!AtyAppState.remoteControlEnabled.value) {
            AtyAppState.addAudit(action, "blocked", "手机端已关闭允许 AI 操控总开关")
            return RpcResult(
                ok = false,
                errorCode = "REMOTE_CONTROL_DISABLED",
                errorMessage = "手机端当前已关闭「允许 AI 操控本机」总开关。",
            )
        }

        if (AtyAppState.emergencyStopped.value) {
            AtyAppState.addAudit(action, "emergency_stopped", "手机端处于悬浮急停状态")
            return RpcResult(
                ok = false,
                errorCode = "EMERGENCY_STOPPED",
                errorMessage = "用户已触发手机端悬浮急停按钮，所有操控已中止。",
            )
        }

        val isForegroundOp = action != "virtual_display"
        return try {
            AtyAppState.setCurrentActionLabel("执行: $action")
            if (isForegroundOp) AtyAppState.setAiOperatingForeground(true)
            val res = dispatchAction(context, requestId, action, params)
            AtyAppState.addAudit(
                action,
                if (res.ok) "ok" else (res.errorCode ?: "error"),
                if (res.ok) params.toString().take(100) else (res.errorMessage ?: "失败"),
            )
            res
        } catch (e: Exception) {
            AtyAppState.addAudit(action, "exception", e.message ?: e.javaClass.simpleName)
            RpcResult(ok = false, errorCode = "EXECUTION_ERROR", errorMessage = e.message ?: "执行异常")
        } finally {
            AtyAppState.setAiOperatingForeground(false)
            AtyAppState.setCurrentActionLabel("待命中")
        }
    }

    private suspend fun dispatchAction(
        context: Context,
        requestId: String,
        action: String,
        params: JSONObject,
    ): RpcResult {
        return when (action) {
            "screen_tree" -> {
                val svc = AtyAccessibilityService.instance
                    ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先在手机设置中开启 ATY-Go 无障碍服务")
                val maxNodes = params.optInt("max_nodes", 160)
                val includeAll = params.optBoolean("include_non_interactive", false)
                val tree = withContext(Dispatchers.Main) { svc.dumpScreenTree(maxNodes, includeAll) }
                RpcResult(true, data = tree)
            }

            "screenshot" -> {
                val targetDisplay = params.optString("display", "foreground")
                if (targetDisplay == "background") {
                    val quality = params.optInt("quality", 75)
                    return BackgroundDisplayManager.captureScreenshotBase64(quality).fold(
                        onSuccess = { RpcResult(true, data = it) },
                        onFailure = { RpcResult(false, errorCode = "BG_SCREENSHOT_FAILED", errorMessage = it.message) },
                    )
                }
                val svc = AtyAccessibilityService.instance
                    ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先开启 ATY-Go 无障碍服务")
                val maxW = params.optInt("max_width", 720)
                val quality = params.optInt("quality", 75)
                svc.takeScreenshotBase64(maxW, quality).fold(
                    onSuccess = { RpcResult(true, data = it) },
                    onFailure = { RpcResult(false, errorCode = "SCREENSHOT_FAILED", errorMessage = it.message) },
                )
            }

            "ocr_screen" -> {
                if (!AtyAppState.localOcrEnabled.value) {
                    return RpcResult(false, errorCode = "OCR_DISABLED", errorMessage = "手机端已关闭本地离线 OCR 开关")
                }
                val targetDisplay = params.optString("display", "foreground")
                val maxItems = params.optInt("max_items", 180)
                val bmp = if (targetDisplay == "background") {
                    BackgroundDisplayManager.captureFrameCopy()
                        ?: return RpcResult(false, errorCode = "BG_NO_FRAME", errorMessage = "后台虚拟屏暂无已渲染帧")
                } else {
                    val svc = AtyAccessibilityService.instance
                        ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先开启 ATY-Go 无障碍服务")
                    svc.captureRawBitmap().getOrElse {
                        return RpcResult(false, errorCode = "SCREENSHOT_FAILED", errorMessage = it.message)
                    }
                }
                try {
                    val lines = LocalOcrEngine.recognizeBitmap(bmp, bmp.width, bmp.height, maxItems)
                    RpcResult(
                        true,
                        data = JSONObject()
                            .put("display", targetDisplay)
                            .put("package", AtyAccessibilityService.currentForegroundPackage)
                            .put("screen_width", bmp.width)
                            .put("screen_height", bmp.height)
                            .put("line_count", lines.size)
                            .put("lines", LocalOcrEngine.toJsonArray(lines)),
                    )
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            "tap", "long_press" -> {
                val targetDisplay = params.optString("display", "foreground")
                val isLong = action == "long_press" || params.optBoolean("long_press", false)
                val nodeId = params.optString("node_id", "")
                val textQuery = params.optString("text", "")
                val useOcr = params.optBoolean("use_ocr", false)
                var targetLabel = textQuery
                var locator = "coords"

                if (targetDisplay == "background") {
                    val (bx, by) = when {
                        textQuery.isNotBlank() && AtyAppState.localOcrEnabled.value -> {
                            val bmp = BackgroundDisplayManager.captureFrameCopy()
                                ?: return RpcResult(false, errorCode = "BG_NO_FRAME", errorMessage = "后台虚拟屏暂无已渲染帧")
                            try {
                                val ocrLines = LocalOcrEngine.recognizeBitmap(bmp, bmp.width, bmp.height)
                                val hit = LocalOcrEngine.findBestMatch(ocrLines, textQuery)
                                    ?: return RpcResult(false, errorCode = "TEXT_NOT_FOUND", errorMessage = "后台虚拟屏 OCR 未找到「$textQuery」")
                                targetLabel = hit.text
                                locator = "bg_ocr"
                                Pair(hit.centerX, hit.centerY)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                        params.has("x") && params.has("y") -> Pair(params.getInt("x"), params.getInt("y"))
                        else -> return RpcResult(false, errorCode = "INVALID_PARAMS", errorMessage = "后台屏点击请提供 text 或 (x, y)")
                    }
                    return BackgroundDisplayManager.tapOnDisplay(bx, by, isLong).fold(
                        onSuccess = { RpcResult(true, data = it.put("locator", locator)) },
                        onFailure = { RpcResult(false, errorCode = "BG_TAP_FAILED", errorMessage = it.message) },
                    )
                }

                val svc = AtyAccessibilityService.instance
                    ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先开启 ATY-Go 无障碍服务")

                val (tx, ty) = when {
                    nodeId.isNotBlank() -> {
                        val node = AtyAccessibilityService.getCachedNode(nodeId)
                            ?: return RpcResult(false, errorCode = "NODE_NOT_FOUND", errorMessage = "未找到节点 $nodeId，请先刷新 screen_tree")
                        targetLabel = "${node.text} ${node.contentDesc} ${node.viewId}".trim()
                        locator = "node_id"
                        Pair(node.centerX, node.centerY)
                    }
                    textQuery.isNotBlank() -> {
                        val a11yNode = if (!useOcr) withContext(Dispatchers.Main) { svc.findNodeByText(textQuery) } else null
                        if (a11yNode != null) {
                            targetLabel = "${a11yNode.text} ${a11yNode.contentDesc}".trim()
                            locator = "a11y_text"
                            Pair(a11yNode.centerX, a11yNode.centerY)
                        } else if (AtyAppState.localOcrEnabled.value) {
                            val bmp = svc.captureRawBitmap().getOrElse {
                                return RpcResult(false, errorCode = "OCR_CAPTURE_FAILED", errorMessage = it.message)
                            }
                            try {
                                val ocrLines = LocalOcrEngine.recognizeBitmap(bmp, bmp.width, bmp.height)
                                val hit = LocalOcrEngine.findBestMatch(ocrLines, textQuery)
                                    ?: return RpcResult(false, errorCode = "TEXT_NOT_FOUND", errorMessage = "无障碍树与本地 OCR 均未找到「$textQuery」")
                                targetLabel = hit.text
                                locator = "local_ocr"
                                Pair(hit.centerX, hit.centerY)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        } else {
                            return RpcResult(false, errorCode = "TEXT_NOT_FOUND", errorMessage = "屏幕上未找到文本「$textQuery」")
                        }
                    }
                    params.has("x") && params.has("y") -> {
                        Pair(params.getInt("x"), params.getInt("y"))
                    }
                    else -> return RpcResult(false, errorCode = "INVALID_PARAMS", errorMessage = "请提供 node_id、text 或 (x, y)")
                }

                val guardCheck = checkPolicyAndGuard(
                    context = context,
                    requestId = requestId,
                    action = action,
                    targetText = targetLabel,
                    detail = "${if (isLong) "长按" else "点击"} ($tx, $ty) [$locator] ${if (targetLabel.isNotBlank()) "「$targetLabel」" else ""}",
                )
                if (guardCheck != null) return guardCheck

                val ok = svc.performTap(tx, ty, isLong)
                if (ok) RpcResult(
                    true,
                    data = JSONObject().put("x", tx).put("y", ty).put("long_press", isLong).put("locator", locator),
                )
                else RpcResult(false, errorCode = "GESTURE_FAILED", errorMessage = "点击手势被系统取消")
            }

            "swipe" -> {
                val targetDisplay = params.optString("display", "foreground")
                val x1 = params.optInt("x1", 500)
                val y1 = params.optInt("y1", 1400)
                val x2 = params.optInt("x2", 500)
                val y2 = params.optInt("y2", 500)
                val dur = params.optLong("duration_ms", 350L)
                if (targetDisplay == "background") {
                    return BackgroundDisplayManager.swipeOnDisplay(x1, y1, x2, y2, dur.toInt()).fold(
                        onSuccess = { RpcResult(true, data = it) },
                        onFailure = { RpcResult(false, errorCode = "BG_SWIPE_FAILED", errorMessage = it.message) },
                    )
                }
                val svc = AtyAccessibilityService.instance
                    ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先开启 ATY-Go 无障碍服务")
                val guardCheck = checkPolicyAndGuard(
                    context = context,
                    requestId = requestId,
                    action = action,
                    targetText = "",
                    detail = "滑动屏幕",
                )
                if (guardCheck != null) return guardCheck
                val ok = svc.performSwipe(x1, y1, x2, y2, dur)
                if (ok) RpcResult(true, data = JSONObject().put("from", "$x1,$y1").put("to", "$x2,$y2"))
                else RpcResult(false, errorCode = "SWIPE_FAILED", errorMessage = "滑动手势被系统取消")
            }

            "input_text" -> {
                val svc = AtyAccessibilityService.instance
                    ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先开启 ATY-Go 无障碍服务")
                val text = params.optString("text", "")
                val nodeId = params.optString("node_id", "").ifBlank { null }
                val clearFirst = params.optBoolean("clear_first", false)
                val submit = params.optBoolean("submit", false)

                val nodeInfo = nodeId?.let { AtyAccessibilityService.getCachedNode(it) }
                if (nodeInfo?.password == true) {
                    return RpcResult(false, errorCode = "PASSWORD_FIELD_PROTECTED", errorMessage = "拒绝向密码输入框自动填字")
                }

                val guardCheck = checkPolicyAndGuard(
                    context = context,
                    requestId = requestId,
                    action = action,
                    targetText = "$text ${nodeInfo?.text.orEmpty()} ${nodeInfo?.contentDesc.orEmpty()}",
                    detail = "向输入框填入文本：「${text.take(40)}」",
                )
                if (guardCheck != null) return guardCheck

                val (ok, methodUsed, msg) = withContext(Dispatchers.Main) {
                    svc.performInputText(text, nodeId, clearFirst, submit)
                }
                if (ok) RpcResult(true, data = JSONObject().put("method", methodUsed).put("message", msg))
                else RpcResult(
                    false,
                    errorCode = if (msg == "PASSWORD_FIELD_PROTECTED") msg else "INPUT_FAILED",
                    errorMessage = if (msg == "PASSWORD_FIELD_PROTECTED") "拒绝向密码输入框自动填字" else msg,
                )
            }

            "key_action" -> {
                val svc = AtyAccessibilityService.instance
                    ?: return RpcResult(false, errorCode = "ACCESSIBILITY_NOT_ENABLED", errorMessage = "请先开启 ATY-Go 无障碍服务")
                val nav = params.optString("action", "")
                val ok = withContext(Dispatchers.Main) { svc.performNavAction(nav) }
                if (ok) RpcResult(true, data = JSONObject().put("action", nav))
                else RpcResult(false, errorCode = "KEY_ACTION_FAILED", errorMessage = "不支持或执行失败: $nav")
            }

            "list_apps" -> {
                val query = params.optString("query", "").trim().lowercase()
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                val arr = JSONArray()
                for (ri in resolved) {
                    val pkg = ri.activityInfo.packageName
                    val label = ri.loadLabel(pm)?.toString().orEmpty()
                    if (query.isEmpty() || pkg.lowercase().contains(query) || label.lowercase().contains(query)) {
                        arr.put(JSONObject().put("label", label).put("package", pkg))
                    }
                    if (arr.length() >= 80) break
                }
                RpcResult(true, data = JSONObject().put("count", arr.length()).put("apps", arr))
            }

            "launch_app" -> {
                val pm = context.packageManager
                var pkg = params.optString("package_name", "").trim()
                val query = params.optString("query", "").trim()
                val background = params.optBoolean("background", false)
                if (pkg.isEmpty() && query.isNotEmpty()) {
                    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    val hit = resolved.firstOrNull {
                        it.loadLabel(pm).toString().equals(query, ignoreCase = true) ||
                            it.activityInfo.packageName.equals(query, ignoreCase = true)
                    } ?: resolved.firstOrNull {
                        it.loadLabel(pm).toString().contains(query, ignoreCase = true) ||
                            it.activityInfo.packageName.contains(query, ignoreCase = true)
                    }
                    pkg = hit?.activityInfo?.packageName.orEmpty()
                }
                if (pkg.isEmpty()) {
                    return RpcResult(false, errorCode = "APP_NOT_FOUND", errorMessage = "未找到匹配应用: $query")
                }

                val guardCheck = checkPolicyAndGuard(
                    context = context,
                    requestId = requestId,
                    action = action,
                    targetText = "$pkg $query",
                    detail = "启动应用：$pkg${if (background) "（后台虚拟屏）" else ""}",
                    overridePackage = pkg,
                )
                if (guardCheck != null) return guardCheck

                if (background) {
                    return BackgroundDisplayManager.launchPackageOnDisplay(context, pkg).fold(
                        onSuccess = { RpcResult(true, data = it) },
                        onFailure = { RpcResult(false, errorCode = "BG_LAUNCH_FAILED", errorMessage = it.message) },
                    )
                }

                val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    ?: return RpcResult(false, errorCode = "APP_NOT_LAUNCHABLE", errorMessage = "应用 $pkg 无启动入口")
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                RpcResult(true, data = JSONObject().put("package", pkg))
            }

            "virtual_display" -> {
                when (val op = params.optString("op", "status")) {
                    "status" -> RpcResult(true, data = BackgroundDisplayManager.statusJson())
                    "start" -> {
                        val w = params.optInt("width", 720)
                        val h = params.optInt("height", 1440)
                        val dpi = params.optInt("dpi", 320)
                        withContext(Dispatchers.Main) {
                            BackgroundDisplayManager.startDisplay(context, w, h, dpi)
                        }.fold(
                            onSuccess = { RpcResult(true, data = it) },
                            onFailure = { RpcResult(false, errorCode = "BG_START_FAILED", errorMessage = it.message) },
                        )
                    }
                    "stop" -> {
                        withContext(Dispatchers.Main) { BackgroundDisplayManager.stopDisplay(context) }
                        RpcResult(true, data = BackgroundDisplayManager.statusJson())
                    }
                    "preview_on" -> {
                        val ok = withContext(Dispatchers.Main) { BackgroundDisplayManager.showPreview(context) }
                        if (ok) RpcResult(true, data = BackgroundDisplayManager.statusJson())
                        else RpcResult(false, errorCode = "OVERLAY_PERMISSION_REQUIRED", errorMessage = "需要悬浮窗权限才能显示后台屏小窗预览")
                    }
                    "preview_off" -> {
                        withContext(Dispatchers.Main) { BackgroundDisplayManager.hidePreview(context) }
                        RpcResult(true, data = BackgroundDisplayManager.statusJson())
                    }
                    else -> RpcResult(false, errorCode = "INVALID_VD_OP", errorMessage = "未知后台屏操作: $op")
                }
            }

            "notifications" -> {
                val limit = params.optInt("limit", 20)
                RpcResult(
                    true,
                    data = JSONObject()
                        .put("listener_enabled", AtyNotificationListener.running.value)
                        .put("notifications", AtyNotificationListener.recentJson(limit)),
                )
            }

            "clipboard_get" -> {
                val text = withContext(Dispatchers.Main) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                }
                RpcResult(true, data = JSONObject().put("text", text))
            }

            "clipboard_set" -> {
                val text = params.optString("text", "")
                withContext(Dispatchers.Main) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("ATY-Go", text))
                }
                RpcResult(true, data = JSONObject().put("length", text.length))
            }

            "shizuku_exec" -> {
                if (!AtyAppState.shizukuEnabled.value) {
                    return RpcResult(false, errorCode = "SHIZUKU_DISABLED", errorMessage = "手机端未开启 Shizuku 增强开关")
                }
                if (!ShizukuBridge.isAuthorized()) {
                    return RpcResult(false, errorCode = "SHIZUKU_NOT_AUTHORIZED", errorMessage = ShizukuBridge.statusSummary())
                }
                val cmd = params.optString("command", "").trim()
                if (!ShizukuBridge.isCommandAllowed(cmd)) {
                    return RpcResult(false, errorCode = "SHIZUKU_CMD_BLOCKED", errorMessage = "命令不在白名单范围内: $cmd")
                }
                val guardCheck = checkPolicyAndGuard(
                    context = context,
                    requestId = requestId,
                    action = action,
                    targetText = cmd,
                    detail = "执行 Shizuku 白名单命令：$cmd",
                )
                if (guardCheck != null) return guardCheck

                RpcResult(
                    true,
                    data = JSONObject().put("status", "authorized_stub").put("command", cmd),
                )
            }

            else -> RpcResult(false, errorCode = "UNKNOWN_ACTION", errorMessage = "未知动作: $action")
        }
    }

    private suspend fun checkPolicyAndGuard(
        context: Context,
        requestId: String,
        action: String,
        targetText: String,
        detail: String,
        overridePackage: String? = null,
    ): RpcResult? {
        val pkg = overridePackage ?: AtyAccessibilityService.currentForegroundPackage
        val eval = SensitiveActionGuard.evaluate(
            action = action,
            targetText = targetText,
            currentPackage = pkg,
            appRuleOverrides = AtyAppState.appRuleOverrides.value,
            customKeywordsCsv = AtyPrefs.customSensitiveKeywords,
            sensitiveGuardEnabled = AtyAppState.sensitiveGuardEnabled.value,
        )
        if (eval.blockedHard) {
            return RpcResult(
                ok = false,
                errorCode = "APP_HANDS_OFF",
                errorMessage = eval.reason,
            )
        }
        if (!eval.requiresConfirmation) return null

        AtyAppState.setCurrentActionLabel("等待确认")
        val decision = SensitiveActionGuard.requestUserApproval(
            context = context,
            requestId = requestId,
            action = action,
            reason = eval.reason,
            detail = detail,
            allowTurnEligible = eval.allowTurnEligible,
            scopeKey = eval.scopeKey,
        )
        return when (decision) {
            ApprovalDecision.ALLOW_ONCE, ApprovalDecision.ALLOW_TURN -> null
            ApprovalDecision.DENY -> RpcResult(
                ok = false,
                errorCode = "USER_DENIED",
                errorMessage = "操作（${eval.reason}）未获用户在手机端批准或已超时。",
            )
        }
    }
}
