package com.hlx.atygo.net

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.hlx.atygo.BuildConfig
import com.hlx.atygo.model.ConversationContextSummary
import com.hlx.atygo.model.ConversationFeed
import com.hlx.atygo.model.DailyHeatmapCell
import com.hlx.atygo.model.DesktopConversation
import com.hlx.atygo.model.DesktopDirListing
import com.hlx.atygo.model.DesktopFsItem
import com.hlx.atygo.model.DesktopModelOption
import com.hlx.atygo.model.DesktopProject
import com.hlx.atygo.model.HostConfig
import com.hlx.atygo.model.ModelUsageStat
import com.hlx.atygo.model.PairingPayload
import com.hlx.atygo.model.QuestionPrompt
import com.hlx.atygo.model.QuotaBucket
import com.hlx.atygo.model.QuotaGroup
import com.hlx.atygo.model.QuotaSnapshot
import com.hlx.atygo.model.RecentCallStat
import com.hlx.atygo.model.StepAttachment
import com.hlx.atygo.model.StepMetrics
import com.hlx.atygo.model.TelemetryDashboard
import com.hlx.atygo.model.TranscriptPayload
import com.hlx.atygo.model.TranscriptStep
import com.hlx.atygo.model.UploadedAttachment
import com.hlx.atygo.model.UsageWindowStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SavedPhoneFile(
    val uri: Uri,
    val displayName: String,
    val displayLocation: String,
    val mimeType: String,
)

object AtyApiClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val transferClient: OkHttpClient = httpClient.newBuilder()
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun pairWithHost(payload: PairingPayload): Result<HostConfig> = withContext(Dispatchers.IO) {
        val candidates = listOf(payload.lanUrl, payload.remoteUrl)
            .map { EndpointManager.normalizeBaseUrl(it) }
            .filter { it.isNotBlank() }
            .distinct()

        var lastError = "没有可用的连接地址"
        for (baseUrl in candidates) {
            try {
                val bodyJson = JSONObject().apply {
                    put("pair_code", payload.pairCode)
                    put("pair_token", payload.pairToken)
                    put("device_name", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    put("model", Build.MODEL)
                    put("android_version", Build.VERSION.RELEASE)
                    put("app_version", BuildConfig.VERSION_NAME)
                }
                val req = Request.Builder()
                    .url("$baseUrl/api/v1/pair/exchange")
                    .post(bodyJson.toString().toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        lastError = "配对失败 (${resp.code}): $text"
                        continue
                    }
                    val obj = JSONObject(text)
                    val normRemote = EndpointManager.normalizeBaseUrl(obj.optString("remote_url", payload.remoteUrl))
                    val pairedViaRemote = normRemote.isNotBlank() && baseUrl == normRemote
                    val effectiveLan = if (!pairedViaRemote) {
                        baseUrl
                    } else {
                        obj.optString("lan_url", payload.lanUrl).ifBlank { baseUrl }
                    }
                    val cfg = HostConfig(
                        paired = true,
                        deviceId = obj.getString("device_id"),
                        deviceToken = obj.getString("device_token"),
                        hubId = obj.optString("hub_id", payload.fingerprint),
                        hubName = obj.optString("hub_name", payload.hubName),
                        lanUrl = effectiveLan,
                        remoteUrl = normRemote,
                        preferRemote = pairedViaRemote,
                    )
                    return@withContext Result.success(cfg)
                }
            } catch (e: Exception) {
                lastError = "$baseUrl -> ${e.message ?: e.javaClass.simpleName}"
            }
        }
        Result.failure(IllegalStateException(lastError))
    }

    private suspend fun executeAuthed(
        cfg: HostConfig,
        path: String,
        method: String = "GET",
        jsonBody: JSONObject? = null,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val endpoints = EndpointManager.orderedEndpoints(cfg)
        if (endpoints.isEmpty()) return@withContext Result.failure(IllegalStateException("尚未配置桌面端地址"))
        var lastErr = "无法连接桌面端"
        for (base in endpoints) {
            try {
                val builder = Request.Builder()
                    .url("$base$path")
                    .header("Authorization", "Bearer ${cfg.deviceToken}")
                if (method == "POST") {
                    builder.post((jsonBody ?: JSONObject()).toString().toRequestBody(jsonMedia))
                } else {
                    builder.get()
                }
                httpClient.newCall(builder.build()).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (resp.code == 401) {
                        return@withContext Result.failure(SecurityException("设备授权已失效，请重新扫码配对"))
                    }
                    if (!resp.isSuccessful) {
                        lastErr = "HTTP ${resp.code}: $text"
                        continue
                    }
                    return@withContext Result.success(JSONObject(text))
                }
            } catch (e: Exception) {
                lastErr = "$base: ${e.message ?: "连接失败"}"
            }
        }
        Result.failure(IllegalStateException(lastErr))
    }

    suspend fun checkEndpointLatency(url: String): Result<Long> = withContext(Dispatchers.IO) {
        val base = EndpointManager.normalizeBaseUrl(url)
        if (base.isBlank()) return@withContext Result.failure(IllegalArgumentException("地址为空"))
        val t0 = System.currentTimeMillis()
        try {
            val req = Request.Builder().url("$base/api/v1/health").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                Result.success(System.currentTimeMillis() - t0)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listConversations(
        cfg: HostConfig,
        engine: String = "antigravity",
    ): Result<ConversationFeed> {
        val eng = if (engine.equals("codex", ignoreCase = true)) "codex" else "antigravity"
        return executeAuthed(cfg, "/api/v1/desktop/conversations?page_size=100&engine=$eng").map { obj ->
            val arr = obj.optJSONArray("conversations")
            val list = mutableListOf<DesktopConversation>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    list.add(
                        DesktopConversation(
                            id = item.optString("id"),
                            title = item.optString("title"),
                            summary = item.optString("summary"),
                            runState = item.optString("runState", "RUN_STATE_IDLE"),
                            updateTime = item.optString("updateTime"),
                            pinned = item.optBoolean("pinned", false),
                            starred = item.optBoolean("starred", false),
                            projectId = item.optString("projectId", ""),
                            projectName = item.optString("projectName", ""),
                            engine = item.optString("engine", eng),
                            source = item.optString("source"),
                        )
                    )
                }
            }
            val projArr = obj.optJSONArray("projects")
            val projects = mutableListOf<DesktopProject>()
            if (projArr != null) {
                for (i in 0 until projArr.length()) {
                    val p = projArr.getJSONObject(i)
                    projects.add(
                        DesktopProject(
                            id = p.optString("id"),
                            name = p.optString("name"),
                            folderPath = p.optString("folder_path", ""),
                            isSidecar = p.optBoolean("is_sidecar", false),
                            conversationCount = p.optInt("conversation_count", 0),
                            runningCount = p.optInt("running_count", 0),
                            lastUpdateTime = p.optString("last_update_time", ""),
                        )
                    )
                }
            }
            val modelsArr = obj.optJSONArray("models")
            val models = parseModels(modelsArr)
            val quota = parseQuotaSnapshot(obj.optJSONObject("quota"))
            ConversationFeed(
                conversations = list,
                projects = projects,
                models = models,
                quota = quota,
                sidecarAgentApi = obj.optBoolean("sidecar_agentapi", false),
                codexAvailable = obj.optBoolean("codex_available", true),
            )
        }
    }

    suspend fun listModels(
        cfg: HostConfig,
        forceRefresh: Boolean = false,
        engine: String = "antigravity",
    ): Result<Pair<List<DesktopModelOption>, QuotaSnapshot>> {
        val eng = if (engine.equals("codex", ignoreCase = true)) "codex" else "antigravity"
        val q = if (forceRefresh) "?force_refresh=true&engine=$eng" else "?engine=$eng"
        return executeAuthed(cfg, "/api/v1/desktop/models$q").map { obj ->
            Pair(
                parseModels(obj.optJSONArray("models")),
                parseQuotaSnapshot(obj.optJSONObject("quota")),
            )
        }
    }

    suspend fun getTelemetryDashboard(cfg: HostConfig, forceRefresh: Boolean = false): Result<TelemetryDashboard> {
        val q = if (forceRefresh) "?force_refresh=true" else ""
        return executeAuthed(cfg, "/api/v1/desktop/telemetry$q").map { obj ->
            val quota = parseQuotaSnapshot(obj.optJSONObject("quota"))
            val planObj = obj.optJSONObject("plan")
            val planLabel = if (planObj != null && !planObj.isNull("price_paid")) {
                val sym = planObj.optString("currency_symbol", "$")
                val price = planObj.opt("price_paid")?.toString().orEmpty()
                val cycle = planObj.optString("billing_cycle", "")
                if (price.isNotBlank()) "$sym$price${if (cycle.isNotBlank()) "/$cycle" else ""}" else ""
            } else ""

            val wins = obj.optJSONObject("windows")
            fun parseWin(name: String): UsageWindowStats {
                val w = wins?.optJSONObject(name) ?: return UsageWindowStats()
                return UsageWindowStats(
                    calls = w.optInt("calls", 0),
                    totalTokens = w.optLong("total_tokens", 0L),
                    inputTokens = w.optLong("input_tokens", 0L),
                    cacheReadTokens = w.optLong("cache_read_tokens", 0L),
                    outputTokens = w.optLong("output_tokens", 0L),
                    costUsd = w.optDouble("cost_usd", 0.0),
                )
            }

            val hmArr = obj.optJSONArray("heatmap")
            val heatmap = mutableListOf<DailyHeatmapCell>()
            if (hmArr != null) {
                for (i in 0 until hmArr.length()) {
                    val h = hmArr.optJSONObject(i) ?: continue
                    heatmap.add(
                        DailyHeatmapCell(
                            date = h.optString("date", ""),
                            calls = h.optInt("calls", 0),
                            totalTokens = h.optLong("total_tokens", 0L),
                            costUsd = h.optDouble("cost_usd", 0.0),
                            level = h.optInt("level", 0),
                        )
                    )
                }
            }

            val mbArr = obj.optJSONArray("model_breakdown")
            val modelBreakdown = mutableListOf<ModelUsageStat>()
            if (mbArr != null) {
                for (i in 0 until mbArr.length()) {
                    val m = mbArr.optJSONObject(i) ?: continue
                    modelBreakdown.add(
                        ModelUsageStat(
                            modelLabel = m.optString("model_label", ""),
                            calls = m.optInt("calls", 0),
                            totalTokens = m.optLong("total_tokens", 0L),
                            outputTokens = m.optLong("output_tokens", 0L),
                            costUsd = m.optDouble("cost_usd", 0.0),
                            avgTps = m.optDouble("avg_tps", 0.0),
                            avgTtftSec = m.optDouble("avg_ttft_sec", 0.0),
                        )
                    )
                }
            }

            val rcArr = obj.optJSONArray("recent_calls")
            val recentCalls = mutableListOf<RecentCallStat>()
            if (rcArr != null) {
                for (i in 0 until rcArr.length()) {
                    val r = rcArr.optJSONObject(i) ?: continue
                    recentCalls.add(
                        RecentCallStat(
                            conversationId = r.optString("conversation_id", ""),
                            stepIndex = r.optInt("step_index", 0),
                            modelLabel = r.optString("model_label", ""),
                            contextTokens = r.optLong("context_tokens", 0L),
                            outputTokens = r.optLong("output_tokens", 0L),
                            tokensPerSec = r.optDouble("tokens_per_sec", 0.0),
                            ttftSec = r.optDouble("ttft_sec", 0.0),
                            costUsd = r.optDouble("cost_usd", 0.0),
                            createdAt = r.optString("created_at", ""),
                        )
                    )
                }
            }

            TelemetryDashboard(
                quota = quota,
                planPriceLabel = planLabel,
                today = parseWin("today"),
                last7d = parseWin("last_7d"),
                last30d = parseWin("last_30d"),
                allTime = parseWin("all_time"),
                heatmap = heatmap,
                modelBreakdown = modelBreakdown,
                recentCalls = recentCalls,
            )
        }
    }

    private fun parseModels(arr: JSONArray?): List<DesktopModelOption> {
        if (arr == null) return emptyList()
        val list = mutableListOf<DesktopModelOption>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            list.add(
                DesktopModelOption(
                    id = m.optString("id", ""),
                    label = m.optString("label", "").ifBlank { m.optString("id", "默认") },
                    group = m.optString("group", "桌面模型"),
                    description = m.optString("description", ""),
                    remainingPct = m.optDouble("remaining_pct", -1.0),
                    resetIn = m.optString("reset_in", ""),
                )
            )
        }
        return list
    }

    private fun parseQuotaSnapshot(obj: JSONObject?): QuotaSnapshot {
        if (obj == null) return QuotaSnapshot()
        val acc = obj.optJSONObject("account")
        val groupsArr = obj.optJSONArray("groups")
        val groups = mutableListOf<QuotaGroup>()
        if (groupsArr != null) {
            for (i in 0 until groupsArr.length()) {
                val g = groupsArr.optJSONObject(i) ?: continue
                val bArr = g.optJSONArray("buckets")
                val buckets = mutableListOf<QuotaBucket>()
                if (bArr != null) {
                    for (j in 0 until bArr.length()) {
                        val b = bArr.optJSONObject(j) ?: continue
                        buckets.add(
                            QuotaBucket(
                                bucketId = b.optString("bucket_id", ""),
                                window = b.optString("window", ""),
                                label = b.optString("label", ""),
                                remainingPct = b.optDouble("remaining_pct", -1.0),
                                resetTime = b.optString("reset_time", ""),
                                resetIn = b.optString("reset_in", ""),
                            )
                        )
                    }
                }
                groups.add(
                    QuotaGroup(
                        name = g.optString("name", ""),
                        description = g.optString("description", ""),
                        buckets = buckets,
                    )
                )
            }
        }
        return QuotaSnapshot(
            ok = obj.optBoolean("ok", false),
            email = acc?.optString("email", "") ?: "",
            planName = acc?.optString("plan_name", "") ?: "",
            primary5hPct = obj.optDouble("primary_5h_pct", -1.0),
            primary7dPct = obj.optDouble("primary_7d_pct", -1.0),
            groups = groups,
        )
    }

    private fun parseContextSummary(obj: JSONObject?): ConversationContextSummary {
        if (obj == null) return ConversationContextSummary()
        return ConversationContextSummary(
            contextUsed = obj.optLong("context_used", 0L),
            contextLimit = obj.optLong("context_limit", 1_000_000L),
            usedPct = obj.optDouble("used_pct", 0.0),
            totalTokens = obj.optLong("total_tokens", 0L),
            inputTokens = obj.optLong("input_tokens", 0L),
            cacheReadTokens = obj.optLong("cache_read_tokens", 0L),
            outputTokens = obj.optLong("output_tokens", 0L),
            totalCostUsd = obj.optDouble("total_cost_usd", 0.0),
            callCount = obj.optInt("call_count", 0),
            avgSpeedTps = obj.optDouble("avg_speed_tps", 0.0),
            lastTtftSec = obj.optDouble("last_ttft_sec", 0.0),
            lastModel = obj.optString("last_model", ""),
        )
    }

    suspend fun getTranscript(
        cfg: HostConfig,
        conversationId: String,
    ): Result<TranscriptPayload> {
        return executeAuthed(cfg, "/api/v1/desktop/conversations/$conversationId/transcript?limit=150").map { obj ->
            val arr = obj.optJSONArray("steps")
            val list = parseSteps(arr)
            val convObj = obj.optJSONObject("conversation")
            val runState = convObj?.optString("runState", "") ?: ""
            val sidecar = obj.optBoolean("sidecar_agentapi", false)
            val ctxSummary = parseContextSummary(obj.optJSONObject("context_summary"))
            val quota = parseQuotaSnapshot(obj.optJSONObject("quota"))
            TranscriptPayload(
                steps = list,
                runState = runState,
                sidecarAgentApi = sidecar,
                contextSummary = ctxSummary,
                quota = quota,
            )
        }
    }

    suspend fun createConversation(
        cfg: HostConfig,
        prompt: String,
        title: String = "",
        model: String = "flash",
        projectId: String = "",
        engine: String = "antigravity",
        attachments: List<UploadedAttachment> = emptyList(),
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("prompt", prompt)
            put("title", title)
            put("model", model)
            put("project_id", projectId)
            put("engine", engine)
            if (attachments.isNotEmpty()) {
                put("attachments", attachmentsToJson(attachments))
            }
        }
        return executeAuthed(cfg, "/api/v1/desktop/conversations", method = "POST", jsonBody = body)
    }

    suspend fun sendMessage(
        cfg: HostConfig,
        conversationId: String,
        prompt: String,
        model: String = "",
        attachments: List<UploadedAttachment> = emptyList(),
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("prompt", prompt)
            if (model.isNotBlank()) put("model", model)
            if (attachments.isNotEmpty()) {
                put("attachments", attachmentsToJson(attachments))
            }
        }
        return executeAuthed(
            cfg,
            "/api/v1/desktop/conversations/$conversationId/messages",
            method = "POST",
            jsonBody = body,
        )
    }

    private fun attachmentsToJson(attachments: List<UploadedAttachment>): JSONArray {
        return JSONArray().apply {
            attachments.forEach { att ->
                put(
                    JSONObject().apply {
                        put("name", att.name)
                        put("path", att.path)
                        put("file_uri", att.fileUri)
                        put("mime_type", att.mimeType)
                        put("is_image", att.isImage)
                    }
                )
            }
        }
    }

    suspend fun listDesktopDir(cfg: HostConfig, dirPath: String): Result<DesktopDirListing> {
        val enc = URLEncoder.encode(dirPath, "UTF-8")
        return executeAuthed(cfg, "/api/v1/desktop/fs/list?path=$enc").map { obj ->
            val arr = obj.optJSONArray("items")
            val items = mutableListOf<DesktopFsItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    items.add(
                        DesktopFsItem(
                            name = it.optString("name", ""),
                            path = it.optString("path", ""),
                            isDir = it.optBoolean("is_dir", false),
                            sizeBytes = it.optLong("size_bytes", 0L),
                            isImage = it.optBoolean("is_image", false),
                            isText = it.optBoolean("is_text", false),
                            ext = it.optString("ext", ""),
                        )
                    )
                }
            }
            DesktopDirListing(
                path = obj.optString("path", dirPath),
                parent = obj.optString("parent", ""),
                isRoot = obj.optBoolean("is_root", true),
                items = items,
            )
        }
    }

    suspend fun uploadFile(
        cfg: HostConfig,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        conversationId: String = "",
        targetDir: String = "",
    ): Result<UploadedAttachment> = withContext(Dispatchers.IO) {
        val endpoints = EndpointManager.orderedEndpoints(cfg)
        if (endpoints.isEmpty()) return@withContext Result.failure(IllegalStateException("尚未配置桌面端地址"))
        val safeMime = mimeType.ifBlank { "application/octet-stream" }
        var lastErr = "上传失败"
        for (base in endpoints) {
            try {
                val multipart = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("conversation_id", conversationId)
                    .addFormDataPart("target_dir", targetDir)
                    .addFormDataPart(
                        "file",
                        fileName.ifBlank { "upload.bin" },
                        bytes.toRequestBody(safeMime.toMediaTypeOrNull()),
                    )
                    .build()
                val req = Request.Builder()
                    .url("$base/api/v1/desktop/files/upload")
                    .header("Authorization", "Bearer ${cfg.deviceToken}")
                    .post(multipart)
                    .build()
                transferClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (resp.code == 401) {
                        return@withContext Result.failure(SecurityException("设备授权已失效，请重新扫码配对"))
                    }
                    if (!resp.isSuccessful) {
                        lastErr = "HTTP ${resp.code}: $text"
                        continue
                    }
                    val obj = JSONObject(text)
                    return@withContext Result.success(
                        UploadedAttachment(
                            name = obj.optString("name", fileName),
                            path = obj.optString("path", ""),
                            mirrorPath = obj.optString("mirror_path", ""),
                            fileUri = obj.optString("file_uri", ""),
                            mimeType = obj.optString("mime_type", safeMime),
                            isImage = obj.optBoolean("is_image", safeMime.startsWith("image/")),
                            sizeBytes = obj.optLong("size_bytes", bytes.size.toLong()),
                        )
                    )
                }
            } catch (e: Exception) {
                lastErr = "$base: ${e.message ?: "上传连接失败"}"
            }
        }
        Result.failure(IllegalStateException(lastErr))
    }

    suspend fun fetchAttachmentBytes(
        cfg: HostConfig,
        attachment: StepAttachment,
        maxWidth: Int = 0,
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        if (attachment.path.isBlank() && attachment.url.startsWith("http")) {
            return@withContext try {
                val req = Request.Builder().url(attachment.url).get().build()
                transferClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    Result.success(bytes)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
        val endpoints = EndpointManager.orderedEndpoints(cfg)
        if (endpoints.isEmpty()) return@withContext Result.failure(IllegalStateException("尚未配置桌面端地址"))
        val encodedPath = URLEncoder.encode(attachment.path, "UTF-8")
        val query = if (maxWidth > 0) "path=$encodedPath&max_width=$maxWidth" else "path=$encodedPath"
        var lastErr = "加载文件失败"
        for (base in endpoints) {
            try {
                val req = Request.Builder()
                    .url("$base/api/v1/desktop/files?$query")
                    .header("Authorization", "Bearer ${cfg.deviceToken}")
                    .get()
                    .build()
                transferClient.newCall(req).execute().use { resp ->
                    if (resp.code == 401) {
                        return@withContext Result.failure(SecurityException("设备授权已失效"))
                    }
                    if (!resp.isSuccessful) {
                        lastErr = "HTTP ${resp.code}"
                        continue
                    }
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    return@withContext Result.success(bytes)
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "读取失败"
            }
        }
        Result.failure(IllegalStateException(lastErr))
    }

    suspend fun downloadAttachmentToPhone(
        context: Context,
        cfg: HostConfig,
        attachment: StepAttachment,
        saveToGallery: Boolean = false,
    ): Result<SavedPhoneFile> = withContext(Dispatchers.IO) {
        val safeName = attachment.name.ifBlank { "aty_file.bin" }
        val mime = attachment.mimeType.ifBlank { "application/octet-stream" }
        val resolver = context.contentResolver

        val collection: Uri
        val relPath: String
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (saveToGallery && attachment.isImage) {
                collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                relPath = "${Environment.DIRECTORY_PICTURES}/ATY-Go"
            } else {
                collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                relPath = "${Environment.DIRECTORY_DOWNLOADS}/ATY-Go"
            }
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val endpoints = if (attachment.path.isNotBlank()) EndpointManager.orderedEndpoints(cfg) else listOf("")
        if (endpoints.isEmpty()) return@withContext Result.failure(IllegalStateException("尚未配置桌面端地址"))
        val encodedPath = if (attachment.path.isNotBlank()) URLEncoder.encode(attachment.path, "UTF-8") else ""
        var lastErr = "下载失败"

        for (base in endpoints) {
            var targetUri: Uri? = null
            try {
                val url = if (attachment.path.isNotBlank()) {
                    "$base/api/v1/desktop/files?path=$encodedPath&download=true"
                } else {
                    attachment.url
                }
                val reqBuilder = Request.Builder().url(url).get()
                if (attachment.path.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer ${cfg.deviceToken}")
                }
                transferClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 401) {
                        return@withContext Result.failure(SecurityException("设备授权已失效，请重新配对"))
                    }
                    if (!resp.isSuccessful) {
                        lastErr = "HTTP ${resp.code}"
                        return@use
                    }
                    val bodyStream = resp.body?.byteStream() ?: run {
                        lastErr = "空响应体"
                        return@use
                    }
                    targetUri = resolver.insert(collection, values)
                        ?: return@withContext Result.failure(IllegalStateException("无法创建手机下载文件"))
                    resolver.openOutputStream(targetUri!!)?.use { out ->
                        bodyStream.copyTo(out, bufferSize = 32 * 1024)
                    } ?: run {
                        resolver.delete(targetUri!!, null, null)
                        return@withContext Result.failure(IllegalStateException("无法写入目标文件"))
                    }
                    val doneValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(targetUri!!, doneValues, null, null)
                    return@withContext Result.success(
                        SavedPhoneFile(
                            uri = targetUri!!,
                            displayName = safeName,
                            displayLocation = "$relPath/$safeName",
                            mimeType = mime,
                        )
                    )
                }
            } catch (e: Exception) {
                targetUri?.let { runCatching { resolver.delete(it, null, null) } }
                lastErr = e.message ?: "下载连接中断"
            }
        }
        Result.failure(IllegalStateException(lastErr))
    }

    fun parseSteps(arr: org.json.JSONArray?): List<TranscriptStep> {
        if (arr == null) return emptyList()
        val list = mutableListOf<TranscriptStep>()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val toolsArr = s.optJSONArray("tools")
            val tools = mutableListOf<String>()
            if (toolsArr != null) {
                for (j in 0 until toolsArr.length()) {
                    val t = toolsArr.optString(j).trim()
                    if (t.isNotEmpty()) tools.add(t)
                }
            }
            val qArr = s.optJSONArray("questions")
            val questions = mutableListOf<QuestionPrompt>()
            if (qArr != null) {
                for (j in 0 until qArr.length()) {
                    val qo = qArr.optJSONObject(j) ?: continue
                    val qText = qo.optString("question", "").trim()
                    val optArr = qo.optJSONArray("options")
                    val opts = mutableListOf<String>()
                    if (optArr != null) {
                        for (k in 0 until optArr.length()) {
                            val opt = optArr.optString(k).trim()
                            if (opt.isNotEmpty()) opts.add(opt)
                        }
                    }
                    if (qText.isNotEmpty()) {
                        questions.add(
                            QuestionPrompt(
                                question = qText,
                                options = opts,
                                isMultiSelect = qo.optBoolean("is_multi_select", false),
                            )
                        )
                    }
                }
            }
            val attArr = s.optJSONArray("attachments")
            val attachments = mutableListOf<StepAttachment>()
            if (attArr != null) {
                for (j in 0 until attArr.length()) {
                    val ao = attArr.optJSONObject(j) ?: continue
                    val name = ao.optString("name", "").trim()
                    val path = ao.optString("path", "").trim()
                    val url = ao.optString("url", "").trim()
                    if (path.isNotEmpty() || url.isNotEmpty()) {
                        attachments.add(
                            StepAttachment(
                                name = name.ifBlank { "file" },
                                path = path,
                                url = url,
                                mimeType = ao.optString("mime_type", "application/octet-stream"),
                                isImage = ao.optBoolean("is_image", false),
                                sizeBytes = ao.optLong("size_bytes", 0L),
                                exists = ao.optBoolean("exists", true),
                            )
                        )
                    }
                }
            }
            val mObj = s.optJSONObject("metrics")
            val metrics = if (mObj != null) {
                StepMetrics(
                    inputTokens = mObj.optLong("input_tokens", 0L),
                    cacheReadTokens = mObj.optLong("cache_read_tokens", 0L),
                    outputTokens = mObj.optLong("output_tokens", 0L),
                    totalTokens = mObj.optLong("total_tokens", 0L),
                    ttftSec = mObj.optDouble("ttft_sec", 0.0),
                    durationSec = mObj.optDouble("duration_sec", 0.0),
                    tokensPerSec = mObj.optDouble("tokens_per_sec", 0.0),
                    costUsd = mObj.optDouble("cost_usd", 0.0),
                )
            } else null
            list.add(
                TranscriptStep(
                    stepIndex = s.optInt("step_index", i),
                    role = s.optString("role", "system"),
                    type = s.optString("type", ""),
                    status = s.optString("status", ""),
                    createdAt = s.optString("created_at", ""),
                    model = s.optString("model", ""),
                    text = s.optString("text", ""),
                    thinking = s.optString("thinking", ""),
                    tools = tools,
                    questions = questions,
                    questionAnswer = s.optString("question_answer", ""),
                    attachments = attachments,
                    metrics = metrics,
                )
            )
        }
        return list
    }
}
