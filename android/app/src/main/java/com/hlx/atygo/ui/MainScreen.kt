package com.hlx.atygo.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.hlx.atygo.control.AppControlPolicy
import com.hlx.atygo.control.AppRulesStore
import com.hlx.atygo.control.AtyAccessibilityService
import com.hlx.atygo.control.AtyNotificationListener
import com.hlx.atygo.control.BackgroundDisplayManager
import com.hlx.atygo.control.SelfAdbManager
import com.hlx.atygo.control.ShizukuBridge
import com.hlx.atygo.model.DesktopConversation
import com.hlx.atygo.model.DesktopProject
import com.hlx.atygo.model.PairingPayload
import com.hlx.atygo.net.AtyApiClient
import com.hlx.atygo.service.AtyForegroundService
import com.hlx.atygo.service.IslandMode
import com.hlx.atygo.state.AtyAppState
import com.hlx.atygo.store.AtyPrefs
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun currentAtyColorScheme() = if (AtyThemeState.isDark) {
    darkColorScheme(
        primary = AtyPalette.Primary,
        onPrimary = AtyPalette.OnPrimary,
        secondary = AtyPalette.Accent,
        onSecondary = Color.White,
        background = AtyPalette.Canvas,
        surface = AtyPalette.Surface,
        surfaceVariant = AtyPalette.SurfaceElevated,
        onBackground = AtyPalette.TextPrimary,
        onSurface = AtyPalette.TextPrimary,
        onSurfaceVariant = AtyPalette.TextSecondary,
        outline = AtyPalette.HairlineStrong,
        error = AtyPalette.Danger,
    )
} else {
    lightColorScheme(
        primary = AtyPalette.Primary,
        onPrimary = AtyPalette.OnPrimary,
        secondary = AtyPalette.Accent,
        onSecondary = Color.White,
        background = AtyPalette.Canvas,
        surface = AtyPalette.Surface,
        surfaceVariant = AtyPalette.SurfaceElevated,
        onBackground = AtyPalette.TextPrimary,
        onSurface = AtyPalette.TextPrimary,
        onSurfaceVariant = AtyPalette.TextSecondary,
        outline = AtyPalette.HairlineStrong,
        error = AtyPalette.Danger,
    )
}

@Composable
private fun atyFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AtyPalette.Primary,
    unfocusedBorderColor = AtyPalette.HairlineStrong,
    focusedLabelColor = AtyPalette.AccentCyan,
    unfocusedLabelColor = AtyPalette.TextSecondary,
    focusedTextColor = AtyPalette.TextPrimary,
    unfocusedTextColor = AtyPalette.TextPrimary,
    cursorColor = AtyPalette.AccentCyan,
    focusedContainerColor = AtyPalette.Canvas,
    unfocusedContainerColor = AtyPalette.Canvas,
)

@Composable
private fun atySwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = AtyPalette.Canvas,
    checkedTrackColor = AtyPalette.Primary,
    uncheckedThumbColor = AtyPalette.TextSecondary,
    uncheckedTrackColor = AtyPalette.SurfaceElevated,
    uncheckedBorderColor = AtyPalette.HairlineStrong,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtyGoRoot(
    onRequestScanQr: () -> Unit,
    externalScanPayload: String?,
    onClearExternalScan: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedConversation by remember { mutableStateOf<DesktopConversation?>(null) }
    var browsingProject by remember { mutableStateOf<DesktopProject?>(null) }
    var showTelemetryDashboard by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showEngineSheet by remember { mutableStateOf(false) }
    var newChatTrigger by remember { mutableIntStateOf(0) }
    var pairingBanner by remember { mutableStateOf<String?>(null) }

    val hostConfig by AtyAppState.hostConfig.collectAsState()
    val connection by AtyAppState.connection.collectAsState()
    val emergencyStopped by AtyAppState.emergencyStopped.collectAsState()
    val quotaSnapshot by AtyAppState.quotaSnapshot.collectAsState()
    val activeEngine by AtyAppState.activeEngine.collectAsState()

    LaunchedEffect(externalScanPayload) {
        if (!externalScanPayload.isNullOrBlank()) {
            val raw = externalScanPayload
            onClearExternalScan()
            scope.launch {
                try {
                    val payload = PairingPayload.parse(raw)
                    pairingBanner = "正在与 ${payload.hubName} 完成配对…"
                    val res = AtyApiClient.pairWithHost(payload)
                    res.fold(
                        onSuccess = { cfg ->
                            AtyAppState.setHostConfig(cfg)
                            AtyForegroundService.startService(context, AtyForegroundService.ACTION_RECONNECT)
                            pairingBanner = "已连接主机：${cfg.hubName}"
                            selectedConversation = null
                            selectedTab = 0
                        },
                        onFailure = { err ->
                            pairingBanner = "配对失败：${err.message}"
                            selectedConversation = null
                            selectedTab = 2
                        },
                    )
                } catch (e: Exception) {
                    pairingBanner = "配对码格式有误：${e.message}"
                    selectedConversation = null
                    selectedTab = 2
                }
            }
        }
    }

    MaterialTheme(colorScheme = currentAtyColorScheme()) {
        if (showTelemetryDashboard) {
            TelemetryDashboardScreen(
                onBack = { showTelemetryDashboard = false },
            )
            return@MaterialTheme
        }

        val activeBrowse = browsingProject
        if (activeBrowse != null) {
            ProjectFilesScreen(
                project = activeBrowse,
                onBack = { browsingProject = null },
            )
            return@MaterialTheme
        }

        val activeConv = selectedConversation
        if (selectedTab == 0 && activeConv != null) {
            ConversationDetailScreen(
                conversation = activeConv,
                onBack = { selectedConversation = null },
                onOpenDashboard = { showTelemetryDashboard = true },
            )
            return@MaterialTheme
        }

        val ambientColor = when {
            emergencyStopped -> AtyPalette.Danger
            connection.connected -> AtyPalette.Accent
            else -> AtyPalette.Warning
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AmbientObsidianBackdrop(glowColor = ambientColor)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding(),
            ) {
                // Ultra-clean 1-Row Header: Emblem + Engine Switcher Pill + Quota + FX Studio
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AtyBrandEmblem(
                        accentColor = ambientColor,
                        size = 34.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    // Tappable Engine Switcher Pill (replaces bulky Row 2 switcher!)
                    Surface(
                        onClick = { showEngineSheet = true },
                        color = AtyPalette.Surface,
                        shape = RoundedCornerShape(18.dp),
                        border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .atyLiquidGlassRim(cornerRadius = 18.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            emergencyStopped -> AtyPalette.Danger
                                            connection.connected -> AtyPalette.Success
                                            else -> AtyPalette.Warning
                                        }
                                    )
                            )
                            Spacer(Modifier.width(7.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (activeEngine == "codex") "⌘ Codex" else "✦ Antigravity",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AtyPalette.TextPrimary,
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        Icons.Rounded.ExpandMore,
                                        contentDescription = "切换引擎",
                                        tint = AtyPalette.Accent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Text(
                                    text = when {
                                        emergencyStopped -> "已急停 · 暂停操控"
                                        connection.connected -> hostConfig.hubName.ifBlank { connection.activeEndpoint }
                                        hostConfig.paired -> "重连桌面主机中…"
                                        else -> "点击右下角扫码配对"
                                    },
                                    fontSize = 10.5.sp,
                                    color = if (emergencyStopped) AtyPalette.ErrorText else AtyPalette.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hostConfig.paired) {
                            TopQuotaRingButton(
                                quota = quotaSnapshot,
                                onClick = { showTelemetryDashboard = true },
                            )
                        }
                        Surface(
                            onClick = { showThemeSheet = true },
                            color = AtyPalette.Surface,
                            shape = CircleShape,
                            shadowElevation = if (AtyPalette.isDark) 0.dp else 2.dp,
                            border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                            modifier = Modifier
                                .size(42.dp)
                                .atyBreathingHalo(
                                    color = AtyPalette.Accent,
                                    cornerRadius = 21.dp,
                                    blurRadius = 11.dp,
                                )
                                .atyLiquidGlassRim(cornerRadius = 21.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = "炫酷特效与主题工坊",
                                    tint = AtyPalette.Accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !pairingBanner.isNullOrBlank(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Surface(
                        color = AtyPalette.SurfaceElevated.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AtyPalette.Accent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = pairingBanner.orEmpty(),
                                fontSize = 13.sp,
                                color = AtyPalette.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { pairingBanner = null },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "关闭提示",
                                    tint = AtyPalette.TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        0 -> ConversationListScreen(
                            onGoPair = { selectedTab = 2 },
                            onOpenConversation = { conv -> selectedConversation = conv },
                            onBrowseProjectFiles = { proj -> browsingProject = proj },
                            newChatTrigger = newChatTrigger,
                        )
                        1 -> PhoneControlTab()
                        2 -> HubCenterTab(
                            onScanQr = onRequestScanQr,
                            onStatusMessage = { pairingBanner = it },
                        )
                    }
                }
            }

            // Plan A: Split-Island Thumb-Zone Dock (3-Tab Glass Capsule + Contextual Glowing FAB)
            val fabIcon = when (selectedTab) {
                0 -> Icons.Rounded.Add
                1 -> if (emergencyStopped) Icons.Rounded.PlayArrow else Icons.Rounded.PanTool
                else -> Icons.Rounded.QrCodeScanner
            }
            val fabDesc = when (selectedTab) {
                0 -> "新建对话"
                1 -> if (emergencyStopped) "恢复操控" else "一键急停"
                else -> "扫码配对"
            }
            val fabPrimary = when {
                selectedTab == 1 && !emergencyStopped -> AtyPalette.Danger
                else -> AtyPalette.Accent
            }
            val fabSecondary = when {
                selectedTab == 1 && !emergencyStopped -> Color(0xFFFF6B81)
                else -> AtyPalette.AccentSecondary
            }

            FloatingSplitIslandDock(
                items = listOf(
                    DockTabItem("对话", Icons.AutoMirrored.Rounded.Chat),
                    DockTabItem("操控", Icons.Rounded.PhoneAndroid),
                    DockTabItem("中枢", Icons.Rounded.Hub),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                fabIcon = fabIcon,
                fabContentDescription = fabDesc,
                fabAccentPrimary = fabPrimary,
                fabAccentSecondary = fabSecondary,
                onFabClick = {
                    when (selectedTab) {
                        0 -> {
                            if (hostConfig.paired) {
                                newChatTrigger += 1
                            } else {
                                onRequestScanQr()
                            }
                        }
                        1 -> {
                            AtyAppState.toggleEmergencyStop()
                            AtyForegroundService.wsClient?.pushStateUpdate()
                        }
                        else -> onRequestScanQr()
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }

        if (showThemeSheet) {
            ThemePaletteSheet(
                onDismiss = { showThemeSheet = false },
            )
        }

        if (showEngineSheet) {
            EnginePickerSheet(
                activeEngine = activeEngine,
                hostLabel = hostConfig.hubName.ifBlank { connection.activeEndpoint.ifBlank { "未配对桌面主机" } },
                connected = connection.connected,
                onSelectEngine = { AtyAppState.setActiveEngine(it) },
                onDismiss = { showEngineSheet = false },
            )
        }
    }
}

// ==================== Tab 1: Phone Control Instrument ====================

@Composable
private fun PhoneControlTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteEnabled by AtyAppState.remoteControlEnabled.collectAsState()
    val emergencyStopped by AtyAppState.emergencyStopped.collectAsState()
    val sensitiveGuard by AtyAppState.sensitiveGuardEnabled.collectAsState()
    val floatingEnabled by AtyAppState.floatingOverlayEnabled.collectAsState()
    val screenGlowEnabled by AtyAppState.screenGlowEnabled.collectAsState()
    val localOcrEnabled by AtyAppState.localOcrEnabled.collectAsState()
    val shizukuEnabled by AtyAppState.shizukuEnabled.collectAsState()
    val appRuleOverrides by AtyAppState.appRuleOverrides.collectAsState()
    val bgDisplay by AtyAppState.backgroundDisplay.collectAsState()
    val selfAdb by SelfAdbManager.snapshot.collectAsState()
    val a11yRunning by AtyAccessibilityService.running.collectAsState()
    val imeAttached by AtyAccessibilityService.imeAttached.collectAsState()
    val notifRunning by AtyNotificationListener.running.collectAsState()
    val logs by AtyAppState.auditLogs.collectAsState()

    var selectedIslandMode by remember { mutableStateOf(IslandMode.CAPSULE) }
    var newRulePkg by remember { mutableStateOf("") }
    var newRulePolicy by remember { mutableStateOf(AppControlPolicy.EVERY_STEP) }
    var adbPortInput by remember { mutableStateOf(if (AtyPrefs.selfAdbConnectPort > 0) "${AtyPrefs.selfAdbConnectPort}" else "") }
    var bgNotice by remember { mutableStateOf("") }
    var showAdvancedAdb by remember { mutableStateOf(false) }
    var showAppRules by remember { mutableStateOf(false) }
    var showAuditLogs by remember { mutableStateOf(false) }

    val overlayGranted = Settings.canDrawOverlays(context)
    val shizukuReady = ShizukuBridge.isAuthorized()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.CHINA) }
    val effectiveRules = remember(appRuleOverrides) { AppRulesStore.effectiveRules(appRuleOverrides) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // 1. Hero Emergency Stop Banner
        item {
            val stopShape = RoundedCornerShape(18.dp)
            Button(
                onClick = {
                    AtyAppState.toggleEmergencyStop()
                    AtyForegroundService.wsClient?.pushStateUpdate()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (emergencyStopped) AtyPalette.Accent else AtyPalette.Danger,
                    contentColor = Color.White,
                ),
                shape = stopShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .atyBreathingHalo(
                        color = if (emergencyStopped) AtyPalette.Accent else AtyPalette.Danger,
                        cornerRadius = 18.dp,
                        blurRadius = 16.dp,
                    )
                    .atyLiquidGlassRim(cornerRadius = 18.dp)
                    .atyNeonGlowTrail(
                        shape = stopShape,
                        primaryColor = if (emergencyStopped) AtyPalette.Accent else AtyPalette.Danger,
                        secondaryColor = if (emergencyStopped) AtyPalette.AccentSecondary else Color(0xFFFF8A80),
                        strokeWidth = 1.6.dp,
                        blurRadius = 9.dp,
                    ),
            ) {
                Icon(
                    imageVector = if (emergencyStopped) Icons.Rounded.PlayArrow else Icons.Rounded.PanTool,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (emergencyStopped) "恢复 AI 手机操控" else "一键急停 · 立即中止操控",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // 2. Bento Control Center Grid — Row 1 (2x1 Primary Toggles)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BentoToggleTile(
                    icon = Icons.Rounded.TouchApp,
                    title = "远程操控",
                    subtitle = if (remoteEnabled) "允许点击与输入" else "仅同步会话",
                    active = remoteEnabled && !emergencyStopped,
                    onClick = {
                        AtyAppState.setRemoteControlEnabled(!remoteEnabled)
                        AtyForegroundService.wsClient?.pushStateUpdate()
                    },
                    modifier = Modifier.weight(1f),
                )
                BentoToggleTile(
                    icon = Icons.Rounded.Security,
                    title = "敏感确认",
                    subtitle = if (sensitiveGuard) "高风险弹窗拦截" else "已放行（慎用）",
                    active = sensitiveGuard,
                    onClick = { AtyAppState.setSensitiveGuardEnabled(!sensitiveGuard) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 3. Bento Control Center Grid — Row 2 (2x1 OCR + Dynamic Island)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BentoToggleTile(
                        icon = Icons.Rounded.Visibility,
                        title = "离线 OCR",
                        subtitle = if (localOcrEnabled) "识别纯图/Canvas" else "仅用无障碍树",
                        active = localOcrEnabled,
                        onClick = { AtyAppState.setLocalOcrEnabled(!localOcrEnabled) },
                        modifier = Modifier.weight(1f),
                    )
                    val islandLabel = when (selectedIslandMode) {
                        IslandMode.CAPSULE -> "胶囊"
                        IslandMode.CARD -> "卡片"
                        IslandMode.BALL -> "贴边球"
                    }
                    BentoToggleTile(
                        icon = Icons.Rounded.Layers,
                        title = "悬浮灵动栏",
                        subtitle = if (floatingEnabled) "切出应用时显示" else "已隐藏",
                        active = floatingEnabled && overlayGranted,
                        trailingBadge = if (floatingEnabled && overlayGranted) islandLabel else "",
                        onClick = {
                            AtyAppState.setFloatingOverlayEnabled(!floatingEnabled)
                            AtyForegroundService.startService(context, AtyForegroundService.ACTION_REFRESH_OVERLAY)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (floatingEnabled && overlayGranted) {
                    SegmentedSelector(
                        options = listOf(
                            IslandMode.CAPSULE to "胶囊形态",
                            IslandMode.CARD to "展开卡片",
                            IslandMode.BALL to "贴边球",
                        ),
                        selected = selectedIslandMode,
                        onSelect = { mode ->
                            selectedIslandMode = mode
                            AtyForegroundService.islandOverlay?.setMode(mode)
                        },
                    )
                }
            }
        }

        // 4. Bento Control Center Grid — Row 3 (2x1 Edge Glow + Shizuku)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BentoToggleTile(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "边缘呼吸光",
                    subtitle = if (screenGlowEnabled) {
                        if (imeAttached) "输入法已接入" else "操作时发光提示"
                    } else "已关闭",
                    active = screenGlowEnabled,
                    onClick = { AtyAppState.setScreenGlowEnabled(!screenGlowEnabled) },
                    modifier = Modifier.weight(1f),
                )
                BentoToggleTile(
                    icon = Icons.Rounded.Speed,
                    title = "Shizuku 通道",
                    subtitle = if (shizukuEnabled) ShizukuBridge.statusSummary().take(12) else "后台投屏加速",
                    active = shizukuEnabled,
                    onClick = {
                        val next = !shizukuEnabled
                        AtyAppState.setShizukuEnabled(next)
                        if (next && ShizukuBridge.isBinderAlive() && !ShizukuBridge.isAuthorized()) {
                            ShizukuBridge.requestPermission()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 5. Wide Bento Tile: Background Virtual Display (2x1)
        item {
            SectionSheet(title = "后台无打扰虚拟副屏", icon = Icons.Rounded.Layers) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (bgDisplay.active) "运行中 · Display #${bgDisplay.displayId}" else "未启动 · 后台运行不占主屏",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (bgDisplay.active) AtyPalette.Accent else AtyPalette.TextPrimary,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (bgDisplay.active) {
                                BackgroundDisplayManager.stopDisplay(context)
                                bgNotice = "已关闭后台虚拟屏"
                            } else {
                                BackgroundDisplayManager.startDisplay(context).fold(
                                    onSuccess = { bgNotice = "已启动后台虚拟屏 #${BackgroundDisplayManager.displayId}" },
                                    onFailure = { bgNotice = "启动失败：${it.message}" },
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (bgDisplay.active) AtyPalette.SurfaceElevated else AtyPalette.Accent,
                            contentColor = if (bgDisplay.active) AtyPalette.TextPrimary else Color.White,
                        ),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Text(if (bgDisplay.active) "关闭虚拟屏" else "启动虚拟屏", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        enabled = bgDisplay.active,
                        onClick = {
                            if (bgDisplay.previewVisible) BackgroundDisplayManager.hidePreview(context)
                            else BackgroundDisplayManager.showPreview(context)
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AtyPalette.HairlineStrong),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Icon(
                            imageVector = if (bgDisplay.previewVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (bgDisplay.previewVisible) "隐藏小窗" else "小窗预览")
                    }
                }
                if (bgNotice.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(bgNotice, fontSize = 12.sp, color = AtyPalette.AccentCyan)
                }
            }
        }

        // 6. Compact 3-Column System Permission Readiness Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReadinessTile(
                    title = "无障碍",
                    ready = a11yRunning,
                    subtitle = if (a11yRunning) "已开启" else "去开启",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                )
                ReadinessTile(
                    title = "悬浮窗",
                    ready = overlayGranted,
                    subtitle = if (overlayGranted) "已授权" else "去授权",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                )
                ReadinessTile(
                    title = "Shizuku",
                    ready = shizukuReady,
                    subtitle = when {
                        shizukuReady -> "已授权"
                        ShizukuBridge.isBinderAlive() -> "待授权"
                        else -> "未启动"
                    },
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (ShizukuBridge.isBinderAlive() && !shizukuReady) {
                            ShizukuBridge.requestPermission()
                        } else {
                            context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let {
                                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    },
                )
            }
        }

        // 7. Collapsible Advanced Panels (Rules, Wireless ADB, Audit Logs)
        item {
            GlassCard(cornerRadius = 20.dp) {
                // App Safety Rules collapsible
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { showAppRules = !showAppRules },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = AtyPalette.Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("应用安全规则 (${effectiveRules.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AtyPalette.TextPrimary)
                    }
                    Icon(if (showAppRules) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = AtyPalette.TextMuted)
                }
                AnimatedVisibility(visible = showAppRules) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                        Text(
                            text = "银行与支付应用默认禁止触碰，社交应用默认每步确认，点击右侧档位可切换。",
                            fontSize = 12.sp,
                            color = AtyPalette.TextSecondary,
                            lineHeight = 17.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newRulePkg,
                                onValueChange = { newRulePkg = it },
                                label = { Text("输入应用包名") },
                                singleLine = true,
                                colors = atyFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                enabled = newRulePkg.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp),
                                onClick = {
                                    AtyAppState.setAppRule(newRulePkg.trim(), newRulePolicy)
                                    newRulePkg = ""
                                },
                            ) { Text("添加") }
                        }
                        SegmentedSelector(
                            options = AppControlPolicy.entries.map { it to it.labelZh },
                            selected = newRulePolicy,
                            onSelect = { newRulePolicy = it },
                        )
                        effectiveRules.entries.take(10).forEachIndexed { idx, (pkg, pol) ->
                            if (idx > 0) SectionDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = pkg,
                                    fontSize = 13.sp,
                                    color = AtyPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                                )
                                val (tint, bg) = when (pol) {
                                    AppControlPolicy.HANDS_OFF -> AtyPalette.Danger to AtyPalette.DangerSurface
                                    AppControlPolicy.EVERY_STEP -> AtyPalette.WarningText to AtyPalette.WarningBg
                                    AppControlPolicy.AS_USUAL -> AtyPalette.AccentCyan to AtyPalette.Primary.copy(alpha = 0.16f)
                                }
                                Surface(
                                    onClick = {
                                        val next = when (pol) {
                                            AppControlPolicy.HANDS_OFF -> AppControlPolicy.EVERY_STEP
                                            AppControlPolicy.EVERY_STEP -> AppControlPolicy.AS_USUAL
                                            AppControlPolicy.AS_USUAL -> AppControlPolicy.HANDS_OFF
                                        }
                                        AtyAppState.setAppRule(pkg, next)
                                    },
                                    color = bg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
                                ) {
                                    Text(
                                        text = pol.labelZh,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = tint,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                SectionDivider()

                // Wireless ADB & Notification collapsible
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { showAdvancedAdb = !showAdvancedAdb },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = AtyPalette.Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("无线调试与通知权限", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AtyPalette.TextPrimary)
                    }
                    Icon(if (showAdvancedAdb) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = AtyPalette.TextMuted)
                }
                AnimatedVisibility(visible = showAdvancedAdb) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                        Text(text = selfAdb.note, fontSize = 12.5.sp, color = AtyPalette.TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = adbPortInput,
                                onValueChange = { adbPortInput = it.filter { ch -> ch.isDigit() }.take(5) },
                                label = { Text("无线调试端口") },
                                singleLine = true,
                                colors = atyFieldColors(),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { SelfAdbManager.startDiscovery(context) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp),
                            ) { Text("扫描") }
                            OutlinedButton(
                                onClick = {
                                    val p = adbPortInput.toIntOrNull() ?: selfAdb.discoveredConnectPort
                                    if (p > 0) {
                                        AtyPrefs.selfAdbConnectPort = p
                                        scope.launch { SelfAdbManager.probeLocalPort(p) }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp),
                            ) { Text("测通") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("通知读取权限（可选）", fontSize = 13.5.sp, color = AtyPalette.TextPrimary)
                                Text(if (notifRunning) "已开启" else "未开启", fontSize = 12.sp, color = if (notifRunning) AtyPalette.Success else AtyPalette.TextMuted)
                            }
                            TextButton(
                                onClick = {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            ) { Text(if (notifRunning) "查看" else "去开启") }
                        }
                    }
                }

                SectionDivider()

                // Recent Audit Logs collapsible
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { showAuditLogs = !showAuditLogs },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = AtyPalette.Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("远程操作审计 (${logs.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AtyPalette.TextPrimary)
                    }
                    Icon(if (showAuditLogs) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = AtyPalette.TextMuted)
                }
                AnimatedVisibility(visible = showAuditLogs) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        if (logs.isEmpty()) {
                            Text("暂无远程操控记录", fontSize = 12.5.sp, color = AtyPalette.TextMuted)
                        } else {
                            logs.take(15).forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text("${entry.action} · ${entry.status}", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = AtyPalette.TextPrimary)
                                        if (entry.detail.isNotBlank()) {
                                            Text(entry.detail, fontSize = 11.5.sp, color = AtyPalette.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Text(timeFmt.format(Date(entry.timestampMs)), fontSize = 11.sp, color = AtyPalette.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== Tab 2: Unified Hub Center (Connection + Official Remote Web) ====================

@Composable
private fun HubCenterTab(
    onScanQr: () -> Unit,
    onStatusMessage: (String) -> Unit,
) {
    var subTab by remember { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            SegmentedSelector(
                options = listOf(0 to "主机连接与隧道", 1 to "官方远程网页"),
                selected = subTab,
                onSelect = { subTab = it },
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (subTab == 0) {
                ConnectionSettingsTab(
                    onScanQr = onScanQr,
                    onStatusMessage = onStatusMessage,
                )
            } else {
                OfficialRemoteWebTab()
            }
        }
    }
}

// ==================== Tab 2: Official Remote Web ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfficialRemoteWebTab() {
    val context = LocalContext.current
    val targetUrl = "https://antigravity.google.com"
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var currentUrl by remember { mutableStateOf(targetUrl) }

    fun openInSystemBrowser(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AtyPalette.Canvas)
            .padding(bottom = 86.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AtyPalette.Surface)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Antigravity 官方网页远程",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = AtyPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = currentUrl,
                    fontSize = 11.5.sp,
                    color = AtyPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        pageError = null
                        progress = 5
                        webViewRef?.reload()
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = AtyPalette.TextSecondary)
                }
                IconButton(
                    onClick = { openInSystemBrowser(currentUrl) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = "系统浏览器打开", tint = AtyPalette.AccentCyan)
                }
            }
        }

        if (progress in 1..99 && pageError == null) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                color = AtyPalette.AccentCyan,
                trackColor = AtyPalette.Surface,
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(0xFF070A0F.toInt())
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.userAgentString = settings.userAgentString.replace("; wv", "")
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                if (!url.isNullOrBlank()) currentUrl = url
                                pageError = null
                                progress = 10
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) currentUrl = url
                                progress = 100
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    progress = 0
                                    pageError = "无法连接到 antigravity.google.com（${error?.description ?: "网络不可达"}）。\n国内网络需在手机开启代理才能访问官方远程页；日常直接使用「对话」页即可直连电脑。"
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        loadUrl(targetUrl)
                        webViewRef = this
                    }
                },
            )

            if (pageError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AtyPalette.Canvas)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = AtyPalette.Surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, AtyPalette.HairlineStrong),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = AtyPalette.Warning,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                "官方远程页加载失败",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AtyPalette.TextPrimary,
                            )
                            Text(
                                text = pageError!!,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = AtyPalette.TextSecondary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        pageError = null
                                        progress = 5
                                        webViewRef?.loadUrl(targetUrl)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text("重新加载") }
                                OutlinedButton(
                                    onClick = { openInSystemBrowser(targetUrl) },
                                    shape = RoundedCornerShape(10.dp),
                                ) { Text("浏览器打开") }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== Tab 3: Connection & Tunnel Settings ====================

@Composable
private fun ConnectionSettingsTab(
    onScanQr: () -> Unit,
    onStatusMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hostConfig by AtyAppState.hostConfig.collectAsState()
    val connection by AtyAppState.connection.collectAsState()

    var pasteJson by remember { mutableStateOf("") }
    var showManualPaste by remember { mutableStateOf(false) }
    var lanUrl by remember(hostConfig.lanUrl) { mutableStateOf(hostConfig.lanUrl) }
    var remoteUrl by remember(hostConfig.remoteUrl) { mutableStateOf(hostConfig.remoteUrl) }
    var preferRemote by remember(hostConfig.preferRemote) { mutableStateOf(hostConfig.preferRemote) }
    var pingInfo by remember { mutableStateOf("") }
    var testingPing by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Host Pairing Hero Sheet
        item {
            SectionSheet(title = "桌面主机配对", icon = Icons.Rounded.QrCodeScanner) {
                if (hostConfig.paired) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (connection.connected) AtyPalette.Success else AtyPalette.Warning)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = hostConfig.hubName.ifBlank { "Antigravity 桌面主机" },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AtyPalette.TextPrimary,
                            )
                            Text(
                                text = if (connection.connected) {
                                    "当前线路：${connection.activeEndpoint}"
                                } else {
                                    connection.lastError.ifBlank { "等待连接…" }
                                },
                                fontSize = 12.5.sp,
                                color = AtyPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                Button(
                    onClick = onScanQr,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (hostConfig.paired) "重新扫描桌面二维码" else "扫描桌面二维码配对",
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clickable { showManualPaste = !showManualPaste },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "无法扫码？手动粘贴配对串",
                        fontSize = 13.sp,
                        color = AtyPalette.TextSecondary,
                    )
                    Icon(
                        imageVector = if (showManualPaste) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = AtyPalette.TextSecondary,
                    )
                }

                AnimatedVisibility(visible = showManualPaste) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        OutlinedTextField(
                            value = pasteJson,
                            onValueChange = { pasteJson = it },
                            label = { Text("粘贴桌面一次性配对 JSON") },
                            minLines = 2,
                            maxLines = 4,
                            colors = atyFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            enabled = pasteJson.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                scope.launch {
                                    try {
                                        val payload = PairingPayload.parse(pasteJson)
                                        AtyApiClient.pairWithHost(payload).fold(
                                            onSuccess = { cfg ->
                                                AtyAppState.setHostConfig(cfg)
                                                pasteJson = ""
                                                showManualPaste = false
                                                AtyForegroundService.startService(context, AtyForegroundService.ACTION_RECONNECT)
                                                onStatusMessage("配对成功：${cfg.hubName}")
                                            },
                                            onFailure = { onStatusMessage("配对失败：${it.message}") },
                                        )
                                    } catch (e: Exception) {
                                        onStatusMessage("配对串格式错误：${e.message}")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) {
                            Text("使用配对串连接")
                        }
                    }
                }
            }
        }

        // Network & Tunnel Sheet
        item {
            SectionSheet(title = "网络与跨网穿透", icon = Icons.Rounded.Lan) {
                OutlinedTextField(
                    value = lanUrl,
                    onValueChange = { lanUrl = it },
                    label = { Text("局域网地址 (Wi-Fi)") },
                    singleLine = true,
                    colors = atyFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = remoteUrl,
                    onValueChange = { remoteUrl = it },
                    label = { Text("跨网穿透地址 (5G / 异地)") },
                    singleLine = true,
                    colors = atyFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                ControlSwitchRow(
                    title = "优先走跨网穿透线路",
                    subtitle = "外出切 5G 流量时开启，同 Wi-Fi 下可关闭走低延迟局域网",
                    checked = preferRemote,
                ) {
                    preferRemote = it
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            AtyPrefs.updateEndpoints(lanUrl, remoteUrl, preferRemote)
                            AtyAppState.reloadFromPrefs()
                            AtyForegroundService.startService(context, AtyForegroundService.ACTION_RECONNECT)
                            onStatusMessage("已保存线路设置并重连")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) { Text("保存并重连", fontWeight = FontWeight.SemiBold) }

                    OutlinedButton(
                        enabled = !testingPing,
                        onClick = {
                            scope.launch {
                                testingPing = true
                                pingInfo = "正在测速…"
                                val lanRes = AtyApiClient.checkEndpointLatency(lanUrl)
                                val remRes = if (remoteUrl.isNotBlank()) AtyApiClient.checkEndpointLatency(remoteUrl) else null
                                val lanTxt = lanRes.fold({ "局域网 ${it}ms" }, { "局域网 不可达" })
                                val remTxt = remRes?.fold({ "跨网 ${it}ms" }, { "跨网 不可达" }) ?: "跨网 未填写"
                                pingInfo = "$lanTxt  ·  $remTxt"
                                testingPing = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AtyPalette.HairlineStrong),
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("测速连通")
                    }
                }

                if (pingInfo.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = AtyPalette.Canvas,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = pingInfo,
                            fontSize = 13.sp,
                            color = AtyPalette.AccentCyan,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        if (hostConfig.paired) {
            item {
                OutlinedButton(
                    onClick = {
                        AtyAppState.clearHostConfig()
                        AtyForegroundService.wsClient?.stop()
                        onStatusMessage("已解除主机配对")
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AtyPalette.Danger.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AtyPalette.Danger),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("解除当前主机配对 (${hostConfig.hubName})")
                }
            }
        }
    }
}

// ==================== Shared Precision UI Primitives ====================

@Composable
private fun SectionSheet(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(cornerRadius = 20.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AtyPalette.AccentCyan,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AtyPalette.TextPrimary,
            )
        }
        content()
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = AtyPalette.Hairline,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun ControlSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = AtyPalette.TextPrimary,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = AtyPalette.TextSecondary,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = atySwitchColors(),
        )
    }
}

@Composable
private fun ReadinessTile(
    title: String,
    ready: Boolean,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = AtyPalette.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (ready) AtyPalette.Primary.copy(alpha = 0.4f) else AtyPalette.HairlineStrong,
        ),
        modifier = modifier.heightIn(min = 72.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AtyPalette.TextPrimary,
                )
                Icon(
                    imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (ready) AtyPalette.Success else AtyPalette.Warning,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = if (ready) AtyPalette.AccentCyan else AtyPalette.WarningText,
            )
        }
    }
}

@Composable
private fun <T> SegmentedSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Surface(
        color = AtyPalette.Canvas,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, AtyPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            options.forEach { (value, label) ->
                val active = value == selected
                Surface(
                    onClick = { onSelect(value) },
                    color = if (active) AtyPalette.SurfaceElevated else Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                    border = if (active) BorderStroke(1.dp, AtyPalette.Primary.copy(alpha = 0.45f)) else null,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) AtyPalette.AccentCyan else AtyPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
