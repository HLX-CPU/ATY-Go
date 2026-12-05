package com.hlx.atygo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hlx.atygo.model.ConversationContextSummary
import com.hlx.atygo.model.DailyHeatmapCell
import com.hlx.atygo.model.QuotaSnapshot
import com.hlx.atygo.model.TelemetryDashboard
import com.hlx.atygo.model.UsageWindowStats
import com.hlx.atygo.net.AtyApiClient
import com.hlx.atygo.state.AtyAppState
import kotlinx.coroutines.launch
import java.util.Locale

internal fun formatTokenCount(tokens: Long): String {
    return when {
        tokens >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", tokens / 1_000_000_000.0)
        tokens >= 1_000_000L -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
        tokens >= 1_000L -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
        else -> tokens.toString()
    }
}

internal fun formatUsd(usd: Double): String {
    return when {
        usd >= 100.0 -> String.format(Locale.US, "$%.1f", usd)
        usd >= 1.0 -> String.format(Locale.US, "$%.2f", usd)
        usd > 0.0 -> String.format(Locale.US, "$%.3f", usd)
        else -> "$0.00"
    }
}

internal fun quotaToneColor(pct: Double): Color {
    return when {
        pct < 0 -> AtyPalette.TextMuted
        pct <= 15.0 -> AtyPalette.Danger
        pct <= 35.0 -> AtyPalette.Warning
        else -> AtyPalette.Success
    }
}

// ==================== Top Bar Circular Quota Ring Button ====================

@Composable
internal fun TopQuotaRingButton(
    quota: QuotaSnapshot,
    onClick: () -> Unit,
) {
    val pct = quota.primary5hPct
    val ringColor = quotaToneColor(pct)
    val trackColor = AtyPalette.HairlineStrong

    Surface(
        onClick = onClick,
        color = AtyPalette.Surface,
        shape = RoundedCornerShape(999.dp),
        shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
        border = BorderStroke(1.dp, AtyPalette.Hairline),
        modifier = Modifier.height(40.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke,
                    )
                    if (pct >= 0.0) {
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = ((pct.coerceIn(0.0, 100.0) / 100.0) * 360.0).toFloat(),
                            useCenter = false,
                            style = stroke,
                        )
                    }
                }
                if (pct < 0.0) {
                    Icon(
                        Icons.Rounded.Insights,
                        contentDescription = "用量看板",
                        tint = AtyPalette.TextSecondary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Text(
                text = if (pct >= 0.0) "${pct.toInt()}%" else "看板",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = if (pct >= 0.0) FontFamily.Monospace else FontFamily.Default,
                color = if (pct >= 0.0 && pct <= 15.0) AtyPalette.Danger else AtyPalette.TextPrimary,
            )
        }
    }
}

// ==================== Chat Detail Slim Context Meter Bar ====================

@Composable
internal fun ConversationContextBar(
    summary: ConversationContextSummary,
    quota: QuotaSnapshot,
    onClick: () -> Unit,
) {
    if (summary.callCount <= 0 && quota.primary5hPct < 0.0) return
    val pct = summary.usedPct.coerceIn(0.0, 100.0)
    val barColor = when {
        pct >= 80.0 -> AtyPalette.Danger
        pct >= 55.0 -> AtyPalette.Warning
        else -> AtyPalette.Accent
    }

    Surface(
        onClick = onClick,
        color = AtyPalette.Surface.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (summary.callCount > 0) {
                            "上下文 ${formatTokenCount(summary.contextUsed)} / ${formatTokenCount(summary.contextLimit)}"
                        } else {
                            "上下文监控"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = AtyPalette.TextSecondary,
                    )
                    if (summary.callCount > 0) {
                        Text(
                            text = String.format(Locale.US, "%.1f%%", pct),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = barColor,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (summary.avgSpeedTps > 0.0) {
                        Text(
                            text = "${summary.avgSpeedTps.toInt()} t/s",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = AtyPalette.TextMuted,
                        )
                    }
                    if (quota.primary5hPct >= 0.0) {
                        val qColor = quotaToneColor(quota.primary5hPct)
                        Surface(
                            color = qColor.copy(alpha = 0.13f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "5h余量 ${quota.primary5hPct.toInt()}%",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = qColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            if (summary.callCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(AtyPalette.SurfaceElevated),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((pct / 100.0).toFloat().coerceIn(0.02f, 1f))
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor),
                    )
                }
            }
        }
    }
}

// ==================== Conversation Context Detail Sheet ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationContextSheet(
    summary: ConversationContextSummary,
    quota: QuotaSnapshot,
    onSendCompact: () -> Unit,
    onOpenDashboard: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AtyPalette.Surface,
        contentColor = AtyPalette.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "当前会话上下文与速度",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = AtyPalette.TextPrimary,
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = AtyPalette.TextMuted)
                }
            }

            Surface(
                color = AtyPalette.SurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AtyPalette.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MetricStatCell("当前上下文", "${formatTokenCount(summary.contextUsed)} / ${formatTokenCount(summary.contextLimit)}", Modifier.weight(1f))
                        MetricStatCell("上下文占比", String.format(Locale.US, "%.1f%%", summary.usedPct), Modifier.weight(1f))
                    }
                    GlassHairline()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MetricStatCell("累计消耗", formatTokenCount(summary.totalTokens), Modifier.weight(1f))
                        MetricStatCell("缓存命中", formatTokenCount(summary.cacheReadTokens), Modifier.weight(1f))
                        MetricStatCell("输出 Token", formatTokenCount(summary.outputTokens), Modifier.weight(1f))
                    }
                    GlassHairline()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MetricStatCell("调用次数", "${summary.callCount} 次", Modifier.weight(1f))
                        MetricStatCell("平均速度", if (summary.avgSpeedTps > 0) "${summary.avgSpeedTps} t/s" else "—", Modifier.weight(1f))
                        MetricStatCell("API 折算", formatUsd(summary.totalCostUsd), Modifier.weight(1f))
                    }
                }
            }

            if (quota.groups.isNotEmpty()) {
                Surface(
                    color = AtyPalette.SurfaceElevated,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "实时模型额度池",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AtyPalette.TextSecondary,
                        )
                        quota.groups.forEach { grp ->
                            QuotaGroupRowCompact(grp)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSendCompact()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AtyPalette.HairlineStrong),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) {
                    Icon(Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("压缩上下文", fontSize = 13.sp)
                }
                Button(
                    onClick = {
                        onDismiss()
                        onOpenDashboard()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) {
                    Icon(Icons.Rounded.Insights, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("完整看板", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun MetricStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = label, fontSize = 11.sp, color = AtyPalette.TextMuted)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = AtyPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuotaGroupRowCompact(group: com.hlx.atygo.model.QuotaGroup) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = group.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = AtyPalette.TextPrimary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            group.buckets.forEach { b ->
                val c = quotaToneColor(b.remainingPct)
                Surface(
                    color = AtyPalette.Surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(b.label, fontSize = 11.sp, color = AtyPalette.TextMuted)
                            Text(
                                text = String.format(Locale.US, "%.1f%%", b.remainingPct),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = c,
                            )
                        }
                        if (b.resetIn.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = b.resetIn,
                                fontSize = 10.5.sp,
                                color = AtyPalette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== Full-Screen Context & Token Telemetry Dashboard ====================

@Composable
internal fun TelemetryDashboardScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hostConfig by AtyAppState.hostConfig.collectAsState()
    var dashboard by remember { mutableStateOf<TelemetryDashboard?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var selectedWindowIdx by remember { mutableIntStateOf(0) } // 0=今日 1=7天 2=30天 3=全部
    var selectedHeatCell by remember { mutableStateOf<DailyHeatmapCell?>(null) }

    BackHandler { onBack() }

    fun reload(force: Boolean) {
        if (!hostConfig.paired) return
        scope.launch {
            loading = true
            errorMsg = null
            AtyApiClient.getTelemetryDashboard(hostConfig, forceRefresh = force).fold(
                onSuccess = { data ->
                    dashboard = data
                    AtyAppState.setQuotaSnapshot(data.quota)
                    if (selectedHeatCell == null) {
                        selectedHeatCell = data.heatmap.lastOrNull { it.totalTokens > 0 }
                    }
                },
                onFailure = { err -> errorMsg = err.message },
            )
            loading = false
        }
    }

    LaunchedEffect(hostConfig.paired) {
        if (hostConfig.paired) reload(force = true)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientObsidianBackdrop(glowColor = AtyPalette.Accent)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onBack,
                    color = AtyPalette.Surface,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = AtyPalette.TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "上下文与 Token 看板",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = AtyPalette.TextPrimary,
                    )
                    val q = dashboard?.quota
                    val sub = if (q != null && q.email.isNotBlank()) {
                        listOf(q.email, q.planName, dashboard?.planPriceLabel.orEmpty())
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                    } else {
                        "同步自 Antigravity Context Viewer"
                    }
                    Text(
                        text = sub,
                        fontSize = 12.sp,
                        color = AtyPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = { reload(force = true) },
                    color = AtyPalette.Surface,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AtyPalette.Accent,
                            )
                        } else {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "刷新",
                                tint = AtyPalette.TextPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
            GlassHairline()

            if (errorMsg != null) {
                Text(
                    text = errorMsg!!,
                    color = AtyPalette.ErrorText,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            val data = dashboard
            if (data == null && loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AtyPalette.Accent)
                        Spacer(Modifier.height(10.dp))
                        Text("正在同步桌面额度与账本…", fontSize = 13.sp, color = AtyPalette.TextSecondary)
                    }
                }
            } else if (data != null) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // 1. Live Quota Pools
                    if (data.quota.groups.isNotEmpty()) {
                        item(key = "quota_pools") {
                            DashboardCard(title = "实时模型额度池") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    data.quota.groups.forEachIndexed { idx, grp ->
                                        if (idx > 0) GlassHairline()
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = grp.name,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AtyPalette.TextPrimary,
                                            )
                                            grp.buckets.forEach { bucket ->
                                                val barColor = quotaToneColor(bucket.remainingPct)
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            text = bucket.label,
                                                            fontSize = 12.5.sp,
                                                            color = AtyPalette.TextSecondary,
                                                        )
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            if (bucket.resetIn.isNotBlank()) {
                                                                Text(
                                                                    text = bucket.resetIn,
                                                                    fontSize = 11.sp,
                                                                    color = AtyPalette.TextMuted,
                                                                )
                                                            }
                                                            Text(
                                                                text = String.format(Locale.US, "%.1f%%", bucket.remainingPct),
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                fontFamily = FontFamily.Monospace,
                                                                color = barColor,
                                                            )
                                                        }
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(7.dp)
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(AtyPalette.SurfaceElevated),
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth(
                                                                    (bucket.remainingPct / 100.0).toFloat().coerceIn(0.01f, 1f)
                                                                )
                                                                .height(7.dp)
                                                                .clip(RoundedCornerShape(999.dp))
                                                                .background(barColor),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Token & Cost Window Summary
                    item(key = "usage_summary") {
                        val windowStats: UsageWindowStats = when (selectedWindowIdx) {
                            0 -> data.today
                            1 -> data.last7d
                            2 -> data.last30d
                            else -> data.allTime
                        }
                        DashboardCard(title = "Token 用量与费用参考") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                // 4-tab window selector
                                Surface(
                                    color = AtyPalette.SurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        listOf("今日", "近 7 天", "近 30 天", "全部").forEachIndexed { idx, label ->
                                            val sel = selectedWindowIdx == idx
                                            Surface(
                                                onClick = { selectedWindowIdx = idx },
                                                color = if (sel) AtyPalette.Surface else Color.Transparent,
                                                shape = RoundedCornerShape(9.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(vertical = 6.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = label,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                                        color = if (sel) AtyPalette.TextPrimary else AtyPalette.TextMuted,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    Column {
                                        Text("总 Token 消耗", fontSize = 11.5.sp, color = AtyPalette.TextMuted)
                                        Text(
                                            text = formatTokenCount(windowStats.totalTokens),
                                            fontSize = 26.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = AtyPalette.TextPrimary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("API 折算价值", fontSize = 11.5.sp, color = AtyPalette.TextMuted)
                                        Text(
                                            text = formatUsd(windowStats.costUsd),
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = AtyPalette.Accent,
                                        )
                                    }
                                }

                                GlassHairline()

                                Row(modifier = Modifier.fillMaxWidth()) {
                                    MetricStatCell("调用次数", "${windowStats.calls}", Modifier.weight(1f))
                                    MetricStatCell("输入", formatTokenCount(windowStats.inputTokens), Modifier.weight(1f))
                                    MetricStatCell("缓存命中", formatTokenCount(windowStats.cacheReadTokens), Modifier.weight(1f))
                                    MetricStatCell("输出", formatTokenCount(windowStats.outputTokens), Modifier.weight(1f))
                                }

                                if (data.planPriceLabel.isNotBlank()) {
                                    Text(
                                        text = "当前订阅方案：${data.quota.planName.ifBlank { "Pro" }} · ${data.planPriceLabel}（费用参考按公开 API 费率估算，不代表实际扣费）",
                                        fontSize = 11.sp,
                                        color = AtyPalette.TextMuted,
                                        lineHeight = 16.sp,
                                    )
                                }
                            }
                        }
                    }

                    // 3. 35-Day Heatmap
                    if (data.heatmap.isNotEmpty()) {
                        item(key = "heatmap") {
                            DashboardCard(title = "近 35 天活跃热力图") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val rows = data.heatmap.chunked(7)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        rows.forEach { week ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                week.forEach { cell ->
                                                    val bg = when (cell.level) {
                                                        0 -> AtyPalette.SurfaceElevated
                                                        1 -> AtyPalette.Accent.copy(alpha = 0.25f)
                                                        2 -> AtyPalette.Accent.copy(alpha = 0.48f)
                                                        3 -> AtyPalette.Accent.copy(alpha = 0.74f)
                                                        else -> AtyPalette.Accent
                                                    }
                                                    val isSel = selectedHeatCell?.date == cell.date
                                                    Surface(
                                                        onClick = { selectedHeatCell = cell },
                                                        color = bg,
                                                        shape = RoundedCornerShape(6.dp),
                                                        border = if (isSel) BorderStroke(1.5.dp, AtyPalette.TextPrimary) else BorderStroke(0.5.dp, AtyPalette.Hairline),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(26.dp),
                                                    ) {}
                                                }
                                                repeat((7 - week.size).coerceAtLeast(0)) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    val picked = selectedHeatCell
                                    if (picked != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = picked.date,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = AtyPalette.TextSecondary,
                                            )
                                            Text(
                                                text = "${picked.calls} 次 · ${formatTokenCount(picked.totalTokens)} · ${formatUsd(picked.costUsd)}",
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = AtyPalette.TextPrimary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Per-Model Breakdown
                    if (data.modelBreakdown.isNotEmpty()) {
                        item(key = "models_breakdown") {
                            DashboardCard(title = "各模型消耗与生成速度") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val maxTok = data.modelBreakdown.maxOfOrNull { it.totalTokens }?.coerceAtLeast(1L) ?: 1L
                                    data.modelBreakdown.forEachIndexed { idx, m ->
                                        if (idx > 0) GlassHairline()
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = m.modelLabel,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = AtyPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = "${formatTokenCount(m.totalTokens)} · ${formatUsd(m.costUsd)}",
                                                    fontSize = 12.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = AtyPalette.Accent,
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(AtyPalette.SurfaceElevated),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth((m.totalTokens.toFloat() / maxTok.toFloat()).coerceIn(0.03f, 1f))
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(AtyPalette.Accent),
                                                )
                                            }
                                            Text(
                                                text = "${m.calls} 次调用 · 均速 ${m.avgTps} t/s · 首字 ${m.avgTtftSec}s",
                                                fontSize = 11.5.sp,
                                                color = AtyPalette.TextMuted,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. Recent Calls
                    if (data.recentCalls.isNotEmpty()) {
                        item(key = "recent_calls") {
                            DashboardCard(title = "最近调用记录") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    data.recentCalls.take(10).forEachIndexed { idx, call ->
                                        if (idx > 0) GlassHairline()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = call.modelLabel,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = AtyPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "上下文 ${formatTokenCount(call.contextTokens)} · 输出 ${formatTokenCount(call.outputTokens)} · ${call.tokensPerSec} t/s",
                                                    fontSize = 11.sp,
                                                    color = AtyPalette.TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = formatUsd(call.costUsd),
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = AtyPalette.TextSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = AtyPalette.TextMuted,
            modifier = Modifier.padding(start = 6.dp),
        )
        Surface(
            color = AtyPalette.Surface,
            shape = RoundedCornerShape(18.dp),
            shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
            border = BorderStroke(1.dp, AtyPalette.Hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}
