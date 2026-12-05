package com.hlx.atygo.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hlx.atygo.model.ConversationContextSummary
import com.hlx.atygo.model.DesktopConversation
import com.hlx.atygo.model.DesktopModelOption
import com.hlx.atygo.model.DesktopProject
import com.hlx.atygo.model.HostConfig
import com.hlx.atygo.model.QuestionPrompt
import com.hlx.atygo.model.StepAttachment
import com.hlx.atygo.model.TranscriptStep
import com.hlx.atygo.model.UploadedAttachment
import com.hlx.atygo.net.AtyApiClient
import com.hlx.atygo.service.AtyForegroundService
import com.hlx.atygo.state.AtyAppState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private enum class SessionViewMode(val label: String) {
    PROJECTS("项目列表"),
    TIMELINE("全部会话"),
}

private data class PendingLocalMessage(
    val id: Long,
    val text: String,
    val sentAtMs: Long,
    val attachments: List<StepAttachment> = emptyList(),
)

// ==================== Time & Model Formatting Helpers ====================

private fun parseIsoInstant(raw: String): Instant? {
    if (raw.isBlank()) return null
    return try {
        Instant.parse(raw.trim())
    } catch (_: Exception) {
        null
    }
}

private fun formatRelativeTime(iso: String): String {
    val instant = parseIsoInstant(iso) ?: return ""
    val now = Instant.now()
    val mins = ChronoUnit.MINUTES.between(instant, now)
    val zone = ZoneId.systemDefault()
    val dt = instant.atZone(zone)
    val today = LocalDate.now(zone)
    val date = dt.toLocalDate()
    return when {
        mins < 1 -> "刚刚"
        mins < 60 -> "${mins}分钟前"
        date == today -> dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        date == today.minusDays(1) -> "昨天"
        ChronoUnit.DAYS.between(date, today) < 7 -> dt.format(DateTimeFormatter.ofPattern("E"))
        else -> dt.format(DateTimeFormatter.ofPattern("MM/dd"))
    }
}

private fun formatCompactProjectTime(iso: String): String {
    val instant = parseIsoInstant(iso) ?: return ""
    val now = Instant.now()
    val mins = ChronoUnit.MINUTES.between(instant, now)
    val hours = ChronoUnit.HOURS.between(instant, now)
    val days = ChronoUnit.DAYS.between(instant, now)
    return when {
        mins < 1 -> "刚刚"
        mins < 60 -> "${mins}m"
        hours < 24 -> "${hours}h"
        days < 7 -> "${days}d"
        else -> instant.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM/dd"))
    }
}

private fun formatStepTime(iso: String): String {
    val instant = parseIsoInstant(iso) ?: return ""
    return instant.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
}

private fun timeBucketLabel(conv: DesktopConversation): String {
    if (conv.pinned) return "置顶"
    val instant = parseIsoInstant(conv.updateTime) ?: return "更早"
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val date = instant.atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(date, today)
    return when {
        days <= 0 -> "今天"
        days == 1L -> "昨天"
        days <= 7 -> "近 7 天"
        else -> "更早"
    }
}

private fun formatModelLabel(raw: String): String {
    val m = raw.trim()
    if (m.isEmpty()) return "Antigravity"
    val low = m.lowercase()
    return when {
        low.contains("gemini-4") && low.contains("neon") && low.contains("high") -> "Gemini 4 Neon · High"
        low.contains("gemini-4") && low.contains("neon") -> "Gemini 4 Neon"
        low.contains("gemini-4") && low.contains("hydrogen") && low.contains("high") -> "Gemini 4 Hydrogen · High"
        low.contains("gemini-4") && low.contains("hydrogen") -> "Gemini 4 Hydrogen"
        low.contains("gemini-4") && low.contains("carbon") && low.contains("high") -> "Gemini 4 Carbon · High"
        low.contains("gemini-4") && low.contains("carbon") -> "Gemini 4 Carbon"
        low.contains("gemini-3") && low.contains("pro") -> "Gemini 3 Pro"
        low.contains("gemini-3") && low.contains("flash") -> "Gemini 3 Flash"
        low.contains("gemini-2.5-pro") -> "Gemini 2.5 Pro"
        low.contains("gemini-2.5-flash") -> "Gemini 2.5 Flash"
        low.contains("claude") -> m.replace("-", " ").replaceFirstChar { it.uppercase() }
        else -> m.removePrefix("models/").take(28)
    }
}

private fun cleanUserDisplayText(raw: String, hasAttachments: Boolean): String {
    if (!hasAttachments) return raw
    val filtered = raw.lines().filterNot { line ->
        val t = line.trim()
        t.startsWith("📎 手机上传图片：") ||
            t.startsWith("📎 手机上传文件：") ||
            (t.startsWith("![") && t.contains("](file://"))
    }
    return filtered.joinToString("\n").trim()
}

// ==================== Conversation List Screen (DSH-GO Inspired) ====================

@Composable
internal fun ConversationListScreen(
    onGoPair: () -> Unit,
    onOpenConversation: (DesktopConversation) -> Unit,
    onBrowseProjectFiles: (DesktopProject) -> Unit = {},
    newChatTrigger: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val hostConfig by AtyAppState.hostConfig.collectAsState()
    val connection by AtyAppState.connection.collectAsState()
    val activeEngine by AtyAppState.activeEngine.collectAsState()
    val availableAgyModels by AtyAppState.availableModels.collectAsState()
    val preferredAgyModel by AtyAppState.preferredModel.collectAsState()
    val availableCodexModels by AtyAppState.availableCodexModels.collectAsState()
    val preferredCodexModel by AtyAppState.preferredCodexModel.collectAsState()

    val isCodex = activeEngine == "codex"
    val currentModels = if (isCodex) availableCodexModels else availableAgyModels
    val currentPreferredModel = if (isCodex) preferredCodexModel else preferredAgyModel

    var conversations by remember { mutableStateOf<List<DesktopConversation>>(emptyList()) }
    var projects by remember { mutableStateOf<List<DesktopProject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf(SessionViewMode.PROJECTS) }
    var expandedProjectIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var didAutoExpandEngine by remember { mutableStateOf("") }
    var showNewDialog by remember { mutableStateOf(false) }
    var newDialogProjectId by remember { mutableStateOf("") }

    LaunchedEffect(newChatTrigger) {
        if (newChatTrigger > 0 && hostConfig.paired) {
            newDialogProjectId = ""
            showNewDialog = true
        }
    }

    fun refreshList(targetEngine: String = activeEngine) {
        if (!hostConfig.paired) return
        scope.launch {
            loading = true
            errorMsg = null
            AtyApiClient.listConversations(hostConfig, engine = targetEngine).fold(
                onSuccess = { feed ->
                    if (targetEngine != AtyAppState.activeEngine.value) return@fold
                    conversations = feed.conversations
                    projects = feed.projects
                    if (feed.models.isNotEmpty()) {
                        if (targetEngine == "codex") {
                            AtyAppState.setAvailableCodexModels(feed.models)
                        } else {
                            AtyAppState.setAvailableModels(feed.models)
                        }
                    }
                    if (targetEngine != "codex") {
                        AtyAppState.setQuotaSnapshot(feed.quota)
                    }
                    if (didAutoExpandEngine != targetEngine && feed.projects.isNotEmpty()) {
                        val firstActive = feed.projects.firstOrNull { it.conversationCount > 0 }
                            ?: feed.projects.first()
                        expandedProjectIds = setOf(firstActive.id)
                        didAutoExpandEngine = targetEngine
                    }
                },
                onFailure = { err -> errorMsg = err.message },
            )
            loading = false
        }
    }

    LaunchedEffect(hostConfig.paired, connection.connected, activeEngine) {
        if (hostConfig.paired) {
            conversations = emptyList()
            projects = emptyList()
            refreshList(activeEngine)
        }
    }

    if (!hostConfig.paired) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 32.dp),
            ) {
                Surface(
                    color = AtyPalette.SurfaceElevated,
                    shape = CircleShape,
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = AtyPalette.AccentCyan,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "尚未连接 Antigravity 桌面端",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AtyPalette.TextPrimary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "在电脑端生成 ATY-Go 配对二维码后扫码连接，即可在手机实时收发桌面会话，并支持安全可控的远程手机操控。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AtyPalette.TextSecondary,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onGoPair,
                    shape = RoundedCornerShape(12.dp),
                ) { Text("前往配对") }
            }
        }
        return
    }

    val queryLower = remember(searchQuery) { searchQuery.trim().lowercase() }

    val filteredConversations = remember(conversations, queryLower) {
        if (queryLower.isEmpty()) conversations
        else conversations.filter { conv ->
            conv.displayTitle.lowercase().contains(queryLower) ||
                conv.summary.lowercase().contains(queryLower) ||
                conv.projectName.lowercase().contains(queryLower)
        }
    }

    val groupedTimeline = remember(filteredConversations) {
        val order = listOf("置顶", "今天", "昨天", "近 7 天", "更早")
        val map = filteredConversations.groupBy { timeBucketLabel(it) }
        order.mapNotNull { label -> map[label]?.let { label to it } }
    }

    val convsByProject = remember(conversations) {
        conversations.filter { it.projectId.isNotBlank() }.groupBy { it.projectId }
    }

    val visibleProjects = remember(projects, convsByProject, queryLower) {
        if (queryLower.isEmpty()) {
            projects.map { it to (convsByProject[it.id].orEmpty()) }
        } else {
            projects.mapNotNull { proj ->
                val allInProj = convsByProject[proj.id].orEmpty()
                val projMatches = proj.name.lowercase().contains(queryLower) ||
                    proj.folderPath.lowercase().contains(queryLower)
                val matchingConvs = if (projMatches) {
                    allInProj
                } else {
                    allInProj.filter {
                        it.displayTitle.lowercase().contains(queryLower) ||
                            it.summary.lowercase().contains(queryLower)
                    }
                }
                if (projMatches || matchingConvs.isNotEmpty()) proj to matchingConvs else null
            }
        }
    }

    val unassignedConversations = remember(filteredConversations) {
        filteredConversations.filter { it.projectId.isBlank() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Plan A: Single ultra-clean filter bar (Search + View Toggle + Refresh)
            // Engine switcher moved to Top Header pill; '+' New Chat moved to bottom-right thumb FAB!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = AtyPalette.Surface,
                    shape = RoundedCornerShape(21.dp),
                    shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
                    border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .atyLiquidGlassRim(cornerRadius = 21.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = AtyPalette.TextMuted,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    if (isCodex) "搜索 Codex…" else "搜索会话或项目…",
                                    color = AtyPalette.TextMuted,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = AtyPalette.TextPrimary,
                                    fontSize = 13.5.sp,
                                ),
                                cursorBrush = SolidColor(AtyPalette.Accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "清除",
                                    tint = AtyPalette.TextMuted,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        } else if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = AtyPalette.Accent,
                            )
                        }
                    }
                }

                // Compact 1-tap View Mode toggle pill (项目 ⇄ 全部)
                Surface(
                    onClick = {
                        viewMode = if (viewMode == SessionViewMode.PROJECTS) {
                            SessionViewMode.TIMELINE
                        } else {
                            SessionViewMode.PROJECTS
                        }
                    },
                    color = AtyPalette.Surface,
                    shape = RoundedCornerShape(21.dp),
                    border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier
                        .height(42.dp)
                        .atyLiquidGlassRim(cornerRadius = 21.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (viewMode == SessionViewMode.PROJECTS) Icons.Outlined.Folder else Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = AtyPalette.Accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (viewMode == SessionViewMode.PROJECTS) "项目" else "全部",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AtyPalette.TextPrimary,
                        )
                    }
                }

                // Compact Refresh circle button
                Surface(
                    onClick = { refreshList() },
                    color = AtyPalette.Surface,
                    shape = CircleShape,
                    border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier
                        .size(42.dp)
                        .atyLiquidGlassRim(cornerRadius = 21.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "刷新",
                            tint = AtyPalette.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (errorMsg != null) {
                Text(
                    text = errorMsg!!,
                    color = AtyPalette.ErrorText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (loading && conversations.isEmpty() && projects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp,
                            color = AtyPalette.AccentCyan,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("正在同步桌面项目与会话…", color = AtyPalette.TextSecondary, fontSize = 13.sp)
                    }
                }
            } else if (viewMode == SessionViewMode.PROJECTS) {
                if (visibleProjects.isEmpty() && unassignedConversations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (searchQuery.isNotBlank()) "没有匹配的项目或会话" else "暂无桌面项目，点击右上角新建会话",
                            color = AtyPalette.TextMuted,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (visibleProjects.isNotEmpty()) {
                            item(key = "projects_card") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "项目列表 · ${visibleProjects.size}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AtyPalette.TextMuted,
                                        modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                                    )
                                    Surface(
                                        color = AtyPalette.Surface,
                                        shape = RoundedCornerShape(18.dp),
                                        shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
                                        border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .atyLiquidGlassRim(cornerRadius = 18.dp),
                                    ) {
                                        Column {
                                            visibleProjects.forEachIndexed { idx, (project, projConvs) ->
                                                if (idx > 0) {
                                                    GlassHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                                }
                                                val expanded = queryLower.isNotEmpty() || project.id in expandedProjectIds
                                                ProjectFolderBlock(
                                                    project = project,
                                                    conversations = projConvs,
                                                    expanded = expanded,
                                                    onToggleExpand = {
                                                        expandedProjectIds = if (project.id in expandedProjectIds) {
                                                            expandedProjectIds - project.id
                                                        } else {
                                                            expandedProjectIds + project.id
                                                        }
                                                    },
                                                    onBrowseFiles = { onBrowseProjectFiles(project) },
                                                    onNewInProject = {
                                                        newDialogProjectId = project.id
                                                        showNewDialog = true
                                                    },
                                                    onOpenConversation = onOpenConversation,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (unassignedConversations.isNotEmpty()) {
                            item(key = "unassigned_convs") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "独立会话 · ${unassignedConversations.size}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AtyPalette.TextMuted,
                                        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                                    )
                                    Surface(
                                        color = AtyPalette.Surface,
                                        shape = RoundedCornerShape(18.dp),
                                        shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
                                        border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .atyLiquidGlassRim(cornerRadius = 18.dp),
                                    ) {
                                        Column {
                                            unassignedConversations.forEachIndexed { idx, conv ->
                                                if (idx > 0) {
                                                    GlassHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                                }
                                                SessionTile(
                                                    conv = conv,
                                                    showProjectTag = false,
                                                    onClick = { onOpenConversation(conv) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (filteredConversations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (searchQuery.isNotBlank()) "没有匹配的会话" else "暂无桌面会话，点击右上角新建",
                            color = AtyPalette.TextMuted,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        groupedTimeline.forEach { (bucket, list) ->
                            item(key = "group_$bucket") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = bucket,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AtyPalette.TextMuted,
                                        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                                    )
                                    Surface(
                                        color = AtyPalette.Surface,
                                        shape = RoundedCornerShape(18.dp),
                                        shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
                                        border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .atyLiquidGlassRim(cornerRadius = 18.dp),
                                    ) {
                                        Column {
                                            list.forEachIndexed { idx, conv ->
                                                if (idx > 0) {
                                                    GlassHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                                }
                                                SessionTile(
                                                    conv = conv,
                                                    showProjectTag = true,
                                                    onClick = { onOpenConversation(conv) },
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

    if (showNewDialog) {
        NewConversationDialog(
            hostConfig = hostConfig,
            engine = activeEngine,
            projects = projects,
            models = currentModels,
            initialProjectId = newDialogProjectId,
            initialModel = if (isCodex) currentPreferredModel else currentPreferredModel.ifBlank { "flash" },
            onDismiss = { showNewDialog = false },
            onCreate = { title, prompt, modelId, targetProjectId, uploadedAtts ->
                showNewDialog = false
                if (isCodex) {
                    AtyAppState.setPreferredCodexModel(modelId)
                } else if (modelId.isNotBlank()) {
                    AtyAppState.setPreferredModel(modelId)
                }
                scope.launch {
                    AtyApiClient.createConversation(
                        cfg = hostConfig,
                        prompt = prompt,
                        title = title,
                        model = if (isCodex) modelId else modelId.ifBlank { "flash" },
                        projectId = targetProjectId,
                        engine = activeEngine,
                        attachments = uploadedAtts,
                    ).fold(
                        onSuccess = { obj ->
                            if (obj.optBoolean("ok", false)) {
                                val newId = obj.optString("conversation_id", "").trim()
                                if (targetProjectId.isNotBlank()) {
                                    expandedProjectIds = expandedProjectIds + targetProjectId
                                }
                                refreshList(activeEngine)
                                if (newId.isNotBlank()) {
                                    val pName = projects.firstOrNull { it.id == targetProjectId }?.name.orEmpty()
                                    val fallbackTitle = prompt.ifBlank {
                                        uploadedAtts.firstOrNull()?.name ?: "新对话"
                                    }
                                    onOpenConversation(
                                        DesktopConversation(
                                            id = newId,
                                            title = title.ifBlank { fallbackTitle.take(36) },
                                            summary = fallbackTitle.take(80),
                                            runState = "RUN_STATE_RUNNING",
                                            updateTime = Instant.now().toString(),
                                            projectId = targetProjectId,
                                            projectName = pName,
                                            engine = activeEngine,
                                        )
                                    )
                                }
                            } else {
                                errorMsg = obj.optString("message", "创建失败")
                            }
                        },
                        onFailure = { err -> errorMsg = err.message },
                    )
                }
            },
        )
    }
}

@Composable
private fun ProjectFolderBlock(
    project: DesktopProject,
    conversations: List<DesktopConversation>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onBrowseFiles: () -> Unit = {},
    onNewInProject: () -> Unit,
    onOpenConversation: (DesktopConversation) -> Unit,
) {
    val hasRunning = conversations.any { it.runState.contains("RUNNING", ignoreCase = true) } || project.runningCount > 0
    val folderIcon = when {
        project.isSidecar -> Icons.Outlined.FolderSpecial
        expanded -> Icons.Rounded.FolderOpen
        else -> Icons.Outlined.Folder
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(start = 15.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = folderIcon,
                contentDescription = null,
                tint = when {
                    hasRunning -> AtyPalette.Accent
                    expanded -> AtyPalette.Accent
                    conversations.isNotEmpty() -> AtyPalette.TextSecondary
                    else -> AtyPalette.TextMuted
                },
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    fontSize = 15.sp,
                    fontWeight = if (expanded || conversations.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                    color = if (expanded) AtyPalette.Accent else if (conversations.isNotEmpty()) AtyPalette.TextPrimary else AtyPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (expanded && project.folderPath.isNotBlank()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = project.folderPath,
                        fontSize = 11.sp,
                        color = AtyPalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hasRunning) {
                PulsingDot(color = AtyPalette.Accent, size = 7.dp)
                Spacer(Modifier.width(8.dp))
            }
            if (conversations.isNotEmpty()) {
                Text(
                    text = "${conversations.size}",
                    fontSize = 12.sp,
                    color = AtyPalette.TextMuted,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            if (project.folderPath.isNotBlank()) {
                IconButton(
                    onClick = onBrowseFiles,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(
                        Icons.Outlined.Description,
                        contentDescription = "浏览 ${project.name} 文件",
                        tint = AtyPalette.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            IconButton(
                onClick = onNewInProject,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "在 ${project.name} 新建会话",
                    tint = AtyPalette.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = AtyPalette.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                if (conversations.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 45.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "该项目暂无会话",
                            fontSize = 13.sp,
                            color = AtyPalette.TextMuted,
                        )
                        Text(
                            text = "在此新建",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AtyPalette.Accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onNewInProject)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    conversations.forEach { conv ->
                        ProjectNestedConversationRow(
                            conv = conv,
                            onClick = { onOpenConversation(conv) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectNestedConversationRow(
    conv: DesktopConversation,
    onClick: () -> Unit,
) {
    val isRunning = conv.runState.contains("RUNNING", ignoreCase = true)
    val relTime = remember(conv.updateTime) { formatCompactProjectTime(conv.updateTime) }
    val cleanTitle = remember(conv.displayTitle) {
        val raw = conv.displayTitle.trim()
        val parts = raw.split(" · ")
        if (parts.size >= 2 && parts[0].isNotBlank()) parts[0].trim() else raw
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 45.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isRunning) {
            PulsingDot(color = AtyPalette.Accent, size = 7.dp)
            Spacer(Modifier.width(8.dp))
        } else if (conv.pinned) {
            Icon(
                Icons.Default.PushPin,
                contentDescription = null,
                tint = AtyPalette.Accent,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = cleanTitle,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Normal,
            color = AtyPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (relTime.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = relTime,
                fontSize = 12.sp,
                color = if (isRunning) AtyPalette.Accent else AtyPalette.TextMuted,
            )
        }
    }
}

@Composable
private fun SessionTile(
    conv: DesktopConversation,
    showProjectTag: Boolean = false,
    onClick: () -> Unit,
) {
    val isRunning = conv.runState.contains("RUNNING", ignoreCase = true)
    val relTime = remember(conv.updateTime) { formatRelativeTime(conv.updateTime) }
    val cleanTitle = remember(conv.displayTitle) {
        val raw = conv.displayTitle.trim()
        val parts = raw.split(" · ")
        if (parts.size >= 2 && parts[0].isNotBlank()) parts[0].trim() else raw
    }
    val subtitle = remember(cleanTitle, conv.summary, conv.projectName, showProjectTag) {
        val s = conv.summary.trim()
        val summaryPart = when {
            s.isNotEmpty() && !s.equals(cleanTitle, ignoreCase = true) && !cleanTitle.contains(s.take(12)) -> s
            else -> ""
        }
        val projPart = if (showProjectTag && conv.projectName.isNotBlank()) conv.projectName else ""
        listOf(projPart, summaryPart).filter { it.isNotBlank() }.joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isRunning || conv.pinned || conv.starred) {
            Box(
                modifier = Modifier.padding(end = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isRunning -> PulsingDot(color = AtyPalette.Accent, size = 8.dp)
                    conv.pinned -> Icon(
                        Icons.Default.PushPin,
                        contentDescription = null,
                        tint = AtyPalette.Accent,
                        modifier = Modifier.size(14.dp),
                    )
                    conv.starred -> Icon(
                        Icons.Default.Star,
                        contentDescription = null,
                        tint = AtyPalette.Warning,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = cleanTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = AtyPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (relTime.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = relTime,
                        fontSize = 12.sp,
                        color = if (isRunning) AtyPalette.Accent else AtyPalette.TextMuted,
                    )
                }
            }
            if (subtitle.isNotEmpty() || isRunning) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (isRunning) "运行中 · ${subtitle.ifBlank { "Antigravity 正在处理" }}" else subtitle,
                    fontSize = 13.sp,
                    color = if (isRunning) AtyPalette.Accent else AtyPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewConversationDialog(
    hostConfig: HostConfig,
    engine: String,
    projects: List<DesktopProject>,
    models: List<DesktopModelOption>,
    initialProjectId: String,
    initialModel: String,
    onDismiss: () -> Unit,
    onCreate: (title: String, prompt: String, modelId: String, projectId: String, attachments: List<UploadedAttachment>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newPrompt by remember { mutableStateOf("") }
    var newTitle by remember { mutableStateOf("") }
    var selectedModel by remember { mutableStateOf(initialModel) }
    var selectedProjectId by remember { mutableStateOf(initialProjectId) }
    var showModelSheet by remember { mutableStateOf(false) }
    var pendingUploads by remember { mutableStateOf<List<LocalPickedFile>>(emptyList()) }

    fun handlePickedUris(uris: List<Uri>, forceImage: Boolean) {
        uris.forEach { uri ->
            val placeholder = LocalPickedFile(
                uri = uri,
                name = "准备上传…",
                mimeType = if (forceImage) "image/*" else "application/octet-stream",
                sizeBytes = 0L,
                isImage = forceImage,
                uploading = true,
            )
            pendingUploads = pendingUploads.filterNot { it.uri == uri } + placeholder
            scope.launch {
                try {
                    val (name, mime, bytes) = readPickedUriBytes(context, uri)
                    val isImg = forceImage || mime.startsWith("image/")
                    pendingUploads = pendingUploads.map {
                        if (it.uri == uri) it.copy(name = name, mimeType = mime, sizeBytes = bytes.size.toLong(), isImage = isImg)
                        else it
                    }
                    AtyApiClient.uploadFile(hostConfig, name, mime, bytes, "").fold(
                        onSuccess = { up ->
                            pendingUploads = pendingUploads.map {
                                if (it.uri == uri) it.copy(uploaded = up, uploading = false, error = null)
                                else it
                            }
                        },
                        onFailure = { err ->
                            pendingUploads = pendingUploads.map {
                                if (it.uri == uri) it.copy(uploading = false, error = err.message ?: "上传失败")
                                else it
                            }
                        },
                    )
                } catch (e: Exception) {
                    pendingUploads = pendingUploads.map {
                        if (it.uri == uri) it.copy(uploading = false, error = e.message ?: "读取失败")
                        else it
                    }
                }
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(6),
        onResult = { uris -> if (uris.isNotEmpty()) handlePickedUris(uris, forceImage = true) },
    )
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) handlePickedUris(uris, forceImage = false) },
    )

    val readyAttachments = pendingUploads.mapNotNull { it.uploaded }
    val anyUploading = pendingUploads.any { it.uploading }
    val modelShort = resolveModelShortLabel(selectedModel, models)
    val canCreate = (newPrompt.isNotBlank() || readyAttachments.isNotEmpty()) && !anyUploading

    // Plan A: Thumb-Zone Bottom Sheet instead of awkward mid-screen AlertDialog
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AtyPalette.SurfaceSolid,
        contentColor = AtyPalette.TextPrimary,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AtySparkGlyph(color = AtyPalette.Accent, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (engine == "codex") "新建 Codex 会话" else "新建 Antigravity 会话",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = AtyPalette.TextPrimary,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = AtyPalette.TextMuted)
                }
            }

            if (projects.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "所属项目",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AtyPalette.TextSecondary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedProjectId.isBlank(),
                            onClick = { selectedProjectId = "" },
                            label = { Text("独立会话", fontSize = 12.sp) },
                        )
                        projects.forEach { proj ->
                            FilterChip(
                                selected = selectedProjectId == proj.id,
                                onClick = { selectedProjectId = proj.id },
                                label = { Text(proj.name, fontSize = 12.sp, maxLines = 1) },
                            )
                        }
                    }
                }
            }

            // Compact Model + Attachments toolbar row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { showModelSheet = true },
                    color = AtyPalette.SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            AtySparkGlyph(color = AtyPalette.Accent, size = 13.dp)
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = modelShort,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AtyPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(Icons.Default.ExpandMore, contentDescription = "选择模型", tint = AtyPalette.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
                Surface(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    color = AtyPalette.SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Image, contentDescription = "传图片", tint = AtyPalette.Accent, modifier = Modifier.size(20.dp))
                    }
                }
                Surface(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    color = AtyPalette.SurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AttachFile, contentDescription = "传文件", tint = AtyPalette.TextSecondary, modifier = Modifier.size(19.dp))
                    }
                }
            }

            PendingAttachmentsStrip(
                items = pendingUploads,
                onRemove = { uri -> pendingUploads = pendingUploads.filterNot { it.uri == uri } },
            )

            OutlinedTextField(
                value = newPrompt,
                onValueChange = { newPrompt = it },
                label = { Text("输入指令或问题") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = newTitle,
                onValueChange = { newTitle = it },
                label = { Text("会话标题（可选）") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Big thumb-friendly glowing gradient Send CTA
            val ctaShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .atyBreathingHalo(
                        color = AtyPalette.Accent,
                        cornerRadius = 16.dp,
                        blurRadius = 14.dp,
                        enabled = canCreate,
                    )
                    .clip(ctaShape)
                    .background(
                        if (canCreate) {
                            Brush.linearGradient(listOf(AtyPalette.Accent, AtyPalette.AccentSecondary))
                        } else {
                            Brush.linearGradient(listOf(AtyPalette.SurfaceElevated, AtyPalette.SurfaceElevated))
                        }
                    )
                    .clickable(enabled = canCreate) {
                        onCreate(newTitle.trim(), newPrompt.trim(), selectedModel, selectedProjectId, readyAttachments)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (anyUploading) "附件上传中…" else "立即创建并发送",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (canCreate) Color.White else AtyPalette.TextMuted,
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showModelSheet) {
        ModelPickerSheet(
            models = models,
            selectedModelId = selectedModel,
            onSelect = { selectedModel = it },
            onDismiss = { showModelSheet = false },
        )
    }
}

// ==================== Conversation Detail Screen (Full-Screen + IME Aware) ====================

@Composable
internal fun ConversationDetailScreen(
    conversation: DesktopConversation,
    onBack: () -> Unit,
    onOpenDashboard: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hostConfig by AtyAppState.hostConfig.collectAsState()
    val connection by AtyAppState.connection.collectAsState()
    val transcriptSteps by AtyAppState.transcriptSteps.collectAsState()
    val activeRunState by AtyAppState.activeRunState.collectAsState()
    val isCodex = conversation.isCodex
    val engineName = if (isCodex) "codex" else "antigravity"
    val engineLabel = if (isCodex) "Codex" else "Antigravity"

    val agyModels by AtyAppState.availableModels.collectAsState()
    val agySelectedModel by AtyAppState.preferredModel.collectAsState()
    val codexModels by AtyAppState.availableCodexModels.collectAsState()
    val codexSelectedModel by AtyAppState.preferredCodexModel.collectAsState()
    val availableModels = if (isCodex) codexModels else agyModels
    val selectedModel = if (isCodex) codexSelectedModel else agySelectedModel
    val quotaSnapshot by AtyAppState.quotaSnapshot.collectAsState()

    var sidecarAvailable by remember { mutableStateOf(connection.sidecarAgentApi) }
    var contextSummary by remember { mutableStateOf(ConversationContextSummary()) }
    var inputText by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var pendingLocal by remember { mutableStateOf<List<PendingLocalMessage>>(emptyList()) }
    var pendingUploads by remember { mutableStateOf<List<LocalPickedFile>>(emptyList()) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showContextSheet by remember { mutableStateOf(false) }

    fun handlePickedUris(uris: List<Uri>, forceImage: Boolean) {
        uris.forEach { uri ->
            val placeholder = LocalPickedFile(
                uri = uri,
                name = "准备上传…",
                mimeType = if (forceImage) "image/*" else "application/octet-stream",
                sizeBytes = 0L,
                isImage = forceImage,
                uploading = true,
            )
            pendingUploads = pendingUploads.filterNot { it.uri == uri } + placeholder
            scope.launch {
                try {
                    val (name, mime, bytes) = readPickedUriBytes(context, uri)
                    val isImg = forceImage || mime.startsWith("image/")
                    pendingUploads = pendingUploads.map {
                        if (it.uri == uri) it.copy(name = name, mimeType = mime, sizeBytes = bytes.size.toLong(), isImage = isImg)
                        else it
                    }
                    AtyApiClient.uploadFile(hostConfig, name, mime, bytes, conversation.id).fold(
                        onSuccess = { up ->
                            pendingUploads = pendingUploads.map {
                                if (it.uri == uri) it.copy(uploaded = up, uploading = false, error = null)
                                else it
                            }
                        },
                        onFailure = { err ->
                            pendingUploads = pendingUploads.map {
                                if (it.uri == uri) it.copy(uploading = false, error = err.message ?: "上传失败")
                                else it
                            }
                        },
                    )
                } catch (e: Exception) {
                    pendingUploads = pendingUploads.map {
                        if (it.uri == uri) it.copy(uploading = false, error = e.message ?: "读取失败")
                        else it
                    }
                }
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(6),
        onResult = { uris -> if (uris.isNotEmpty()) handlePickedUris(uris, forceImage = true) },
    )
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) handlePickedUris(uris, forceImage = false) },
    )

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeVisible = imeBottomPx > 0

    // Handle Android hardware/gesture Back cleanly
    BackHandler {
        AtyForegroundService.wsClient?.subscribeConversation(null)
        AtyAppState.setTranscript(null, emptyList(), "")
        onBack()
    }

    fun refreshTranscript() {
        scope.launch {
            refreshing = true
            AtyApiClient.getTranscript(hostConfig, conversation.id).fold(
                onSuccess = { payload ->
                    sidecarAvailable = payload.sidecarAgentApi
                    contextSummary = payload.contextSummary
                    AtyAppState.setQuotaSnapshot(payload.quota)
                    AtyAppState.setTranscript(conversation.id, payload.steps, payload.runState)
                    val lastStep = payload.steps.maxOfOrNull { it.stepIndex } ?: -1
                    AtyForegroundService.wsClient?.subscribeConversation(conversation.id, lastStep)
                },
                onFailure = { err -> errorMsg = err.message },
            )
            refreshing = false
        }
    }

    LaunchedEffect(conversation.id) {
        pendingLocal = emptyList()
        pendingUploads = emptyList()
        contextSummary = ConversationContextSummary()
        errorMsg = null
        refreshTranscript()
        AtyApiClient.listModels(hostConfig, engine = engineName).onSuccess { (models, q) ->
            if (models.isNotEmpty()) {
                if (isCodex) AtyAppState.setAvailableCodexModels(models)
                else AtyAppState.setAvailableModels(models)
            }
            if (!isCodex) AtyAppState.setQuotaSnapshot(q)
        }
    }

    // Reconcile optimistic pending user messages once the real USER_INPUT arrives from Hub
    LaunchedEffect(transcriptSteps) {
        if (pendingLocal.isNotEmpty()) {
            val recentUsers = transcriptSteps.takeLast(6).filter { it.role == "user" }
            val recentUserTexts = recentUsers.map { cleanUserDisplayText(it.text, it.attachments.isNotEmpty()).trim() }.toSet()
            val recentAttNames = recentUsers.flatMap { it.attachments }.map { it.name }.toSet()
            pendingLocal = pendingLocal.filterNot { p ->
                val textMatch = p.text.isNotBlank() && p.text.trim() in recentUserTexts
                val attMatch = p.attachments.isNotEmpty() && p.attachments.all { it.name in recentAttNames }
                textMatch || (p.text.isBlank() && attMatch)
            }
        }
    }

    val effectiveRunState = activeRunState.ifBlank { conversation.runState }
    val isRunning = effectiveRunState.contains("RUNNING", ignoreCase = true) || sending || pendingLocal.isNotEmpty()

    val totalItemsCount = transcriptSteps.size + pendingLocal.size + (if (isRunning) 1 else 0)

    val showScrollToBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible < info.totalItemsCount - 2
        }
    }

    // Auto-scroll when new messages arrive or keyboard opens
    LaunchedEffect(totalItemsCount, isImeVisible) {
        if (totalItemsCount > 0) {
            delay(40)
            listState.animateScrollToItem(totalItemsCount - 1)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientObsidianBackdrop(
            glowColor = if (isRunning) AtyPalette.Accent else Color(0xFF6366F1),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Borderless translucent Chat Header with soft circular glass buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = {
                        AtyForegroundService.wsClient?.subscribeConversation(null)
                        AtyAppState.setTranscript(null, emptyList(), "")
                        onBack()
                    },
                    color = AtyPalette.Surface.copy(alpha = 0.85f),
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
                        text = conversation.displayTitle,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AtyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    // Plan A: Clickable Model Pill moved cleanly into Chat Header!
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = { showModelSheet = true },
                            color = AtyPalette.Surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, AtyPalette.Accent.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isRunning) {
                                    PulsingDot(color = AtyPalette.Accent, size = 6.dp)
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (connection.connected) AtyPalette.Success else AtyPalette.TextMuted)
                                    )
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = resolveModelShortLabel(selectedModel, availableModels),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isRunning) AtyPalette.Accent else AtyPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 150.dp),
                                )
                                Icon(
                                    Icons.Default.ExpandMore,
                                    contentDescription = "切换模型",
                                    tint = AtyPalette.Accent,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        if (isRunning) {
                            Text(
                                text = "思考中",
                                fontSize = 11.sp,
                                color = AtyPalette.Accent,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                Surface(
                    onClick = { refreshTranscript() },
                    color = AtyPalette.Surface.copy(alpha = 0.85f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, AtyPalette.Hairline),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (refreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = AtyPalette.Primary,
                            )
                        } else {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "刷新消息",
                                tint = AtyPalette.TextSecondary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
            GlassHairline()

            ConversationContextBar(
                summary = contextSummary,
                quota = quotaSnapshot,
                onClick = { showContextSheet = true },
            )
            if (contextSummary.callCount > 0 || quotaSnapshot.primary5hPct >= 0.0) {
                GlassHairline()
            }

        if (!sidecarAvailable) {
            Text(
                text = "提示：向已有桌面会话续发消息需启用 aty-go/hub Sidecar；当前可实时浏览。",
                style = MaterialTheme.typography.labelSmall,
                color = AtyPalette.WarningText,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AtyPalette.WarningBg)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        // Message stream + scroll-to-bottom floating button
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (transcriptSteps.isEmpty() && pendingLocal.isEmpty() && !refreshing) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = AtyPalette.TextMuted,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "发一条消息开始对话",
                            color = AtyPalette.TextMuted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(transcriptSteps, key = { idx, step -> "step_${step.stepIndex}_$idx" }) { _, step ->
                        if (step.role == "user") {
                            UserMessageBubble(
                                text = cleanUserDisplayText(step.text, step.attachments.isNotEmpty()),
                                attachments = step.attachments,
                                hostConfig = hostConfig,
                                timeLabel = formatStepTime(step.createdAt),
                                isPending = false,
                            )
                        } else {
                            AssistantMessageBlock(
                                step = step,
                                hostConfig = hostConfig,
                                onSubmitQuestionAnswer = { answerText ->
                                    if (answerText.isBlank() || sending) return@AssistantMessageBlock
                                    val optimistic = PendingLocalMessage(
                                        id = System.currentTimeMillis(),
                                        text = answerText,
                                        sentAtMs = System.currentTimeMillis(),
                                    )
                                    errorMsg = null
                                    sending = true
                                    pendingLocal = pendingLocal + optimistic
                                    scope.launch {
                                        AtyApiClient.sendMessage(hostConfig, conversation.id, answerText, selectedModel).fold(
                                            onSuccess = { obj ->
                                                if (obj.optBoolean("ok", false)) {
                                                    delay(450)
                                                    AtyApiClient.getTranscript(hostConfig, conversation.id).onSuccess { payload ->
                                                        sidecarAvailable = payload.sidecarAgentApi
                                                        contextSummary = payload.contextSummary
                                                        AtyAppState.setQuotaSnapshot(payload.quota)
                                                        AtyAppState.setTranscript(conversation.id, payload.steps, payload.runState)
                                                        val lastStep = payload.steps.maxOfOrNull { it.stepIndex } ?: -1
                                                        AtyForegroundService.wsClient?.subscribeConversation(conversation.id, lastStep)
                                                    }
                                                } else {
                                                    pendingLocal = pendingLocal.filterNot { it.id == optimistic.id }
                                                    errorMsg = obj.optString("message", obj.optString("error_code", "发送失败"))
                                                }
                                            },
                                            onFailure = { err ->
                                                pendingLocal = pendingLocal.filterNot { it.id == optimistic.id }
                                                errorMsg = err.message
                                            },
                                        )
                                        sending = false
                                    }
                                },
                            )
                        }
                    }

                    items(pendingLocal, key = { "pending_${it.id}" }) { pending ->
                        UserMessageBubble(
                            text = pending.text,
                            attachments = pending.attachments,
                            hostConfig = hostConfig,
                            timeLabel = "发送中…",
                            isPending = true,
                        )
                    }

                    if (isRunning) {
                        item(key = "live_activity") {
                            LiveActivityStrip(
                                label = if (sending) "正在发送到桌面 $engineLabel…" else "$engineLabel 正在思考处理…",
                            )
                        }
                    }
                }
            }

            // Floating scroll-to-bottom pill
            this@Column.AnimatedVisibility(
                visible = showScrollToBottom,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
            ) {
                Surface(
                    onClick = {
                        scope.launch {
                            if (totalItemsCount > 0) {
                                listState.animateScrollToItem(totalItemsCount - 1)
                            }
                        }
                    },
                    color = AtyPalette.SurfaceElevated.copy(alpha = 0.95f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, AtyPalette.HairlineStrong),
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "回到底部",
                            tint = AtyPalette.TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("最新消息", fontSize = 11.sp, color = AtyPalette.TextPrimary)
                    }
                }
            }
        }

        if (errorMsg != null) {
            Text(
                text = errorMsg!!,
                color = AtyPalette.ErrorText,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF450A0A))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        // Floating Composer with Model Picker + Photo/File Upload
        ChatComposer(
            text = inputText,
            onTextChange = { inputText = it },
            placeholder = if (isCodex) "发消息给桌面 Codex…" else "发消息给桌面 Antigravity…",
            modelLabel = resolveModelShortLabel(selectedModel, availableModels),
            onOpenModelPicker = { showModelSheet = true },
            pendingUploads = pendingUploads,
            onRemoveUpload = { uri -> pendingUploads = pendingUploads.filterNot { it.uri == uri } },
            onPickPhotos = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onPickFiles = { filePickerLauncher.launch(arrayOf("*/*")) },
            sending = sending,
            onSend = {
                val prompt = inputText.trim()
                val readyUploads = pendingUploads.mapNotNull { it.uploaded }
                val anyUploading = pendingUploads.any { it.uploading }
                if ((prompt.isEmpty() && readyUploads.isEmpty()) || sending || anyUploading) return@ChatComposer
                val optimisticAtts = readyUploads.map {
                    StepAttachment(
                        name = it.name,
                        path = it.path,
                        mimeType = it.mimeType,
                        isImage = it.isImage,
                        sizeBytes = it.sizeBytes,
                    )
                }
                val optimistic = PendingLocalMessage(
                    id = System.currentTimeMillis(),
                    text = prompt,
                    sentAtMs = System.currentTimeMillis(),
                    attachments = optimisticAtts,
                )
                val savedUploads = pendingUploads
                inputText = ""
                pendingUploads = emptyList()
                errorMsg = null
                sending = true
                pendingLocal = pendingLocal + optimistic
                scope.launch {
                    AtyApiClient.sendMessage(
                        cfg = hostConfig,
                        conversationId = conversation.id,
                        prompt = prompt,
                        model = selectedModel,
                        attachments = readyUploads,
                    ).fold(
                        onSuccess = { obj ->
                            if (obj.optBoolean("ok", false)) {
                                delay(450)
                                AtyApiClient.getTranscript(hostConfig, conversation.id).onSuccess { payload ->
                                    sidecarAvailable = payload.sidecarAgentApi
                                    contextSummary = payload.contextSummary
                                    AtyAppState.setQuotaSnapshot(payload.quota)
                                    AtyAppState.setTranscript(conversation.id, payload.steps, payload.runState)
                                    val lastStep = payload.steps.maxOfOrNull { it.stepIndex } ?: -1
                                    AtyForegroundService.wsClient?.subscribeConversation(conversation.id, lastStep)
                                }
                            } else {
                                pendingLocal = pendingLocal.filterNot { it.id == optimistic.id }
                                inputText = prompt
                                pendingUploads = savedUploads
                                errorMsg = obj.optString("message", obj.optString("error_code", "发送失败"))
                            }
                        },
                        onFailure = { err ->
                            pendingLocal = pendingLocal.filterNot { it.id == optimistic.id }
                            inputText = prompt
                            pendingUploads = savedUploads
                            errorMsg = err.message
                        },
                    )
                    sending = false
                }
            },
        )
        }
    }

    if (showModelSheet) {
        ModelPickerSheet(
            models = availableModels,
            selectedModelId = selectedModel,
            onSelect = {
                if (isCodex) AtyAppState.setPreferredCodexModel(it)
                else AtyAppState.setPreferredModel(it)
            },
            onDismiss = { showModelSheet = false },
        )
    }

    if (showContextSheet) {
        ConversationContextSheet(
            summary = contextSummary,
            quota = quotaSnapshot,
            onSendCompact = {
                if (sending) return@ConversationContextSheet
                val prompt = "/compact"
                val optimistic = PendingLocalMessage(
                    id = System.currentTimeMillis(),
                    text = prompt,
                    sentAtMs = System.currentTimeMillis(),
                )
                errorMsg = null
                sending = true
                pendingLocal = pendingLocal + optimistic
                scope.launch {
                    AtyApiClient.sendMessage(hostConfig, conversation.id, prompt, selectedModel).fold(
                        onSuccess = { obj ->
                            if (obj.optBoolean("ok", false)) {
                                delay(500)
                                refreshTranscript()
                            } else {
                                pendingLocal = pendingLocal.filterNot { it.id == optimistic.id }
                                errorMsg = obj.optString("message", "发送 /compact 失败")
                            }
                        },
                        onFailure = { err ->
                            pendingLocal = pendingLocal.filterNot { it.id == optimistic.id }
                            errorMsg = err.message
                        },
                    )
                    sending = false
                }
            },
            onOpenDashboard = onOpenDashboard,
            onDismiss = { showContextSheet = false },
        )
    }
}

// ==================== Message Bubbles & Markdown Renderer ====================

@Composable
private fun UserMessageBubble(
    text: String,
    attachments: List<StepAttachment>,
    hostConfig: HostConfig,
    timeLabel: String,
    isPending: Boolean,
) {
    val maxBubbleWidth = (LocalConfiguration.current.screenWidthDp * 0.84f).dp
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        if (attachments.isNotEmpty()) {
            Box(modifier = Modifier.widthIn(max = maxBubbleWidth)) {
                StepAttachmentsSection(
                    attachments = attachments,
                    hostConfig = hostConfig,
                    alignEnd = true,
                )
            }
            if (text.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
            }
        }
        if (text.isNotBlank()) {
            val bubbleShape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 6.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp,
            )
            val bubbleAlpha = if (isPending) 0.65f else 0.94f
            Box(
                modifier = Modifier
                    .widthIn(max = maxBubbleWidth)
                    .clip(bubbleShape)
                    .background(
                        Brush.linearGradient(
                            colors = if (AtyPalette.isDark) {
                                listOf(
                                    AtyPalette.Accent.copy(alpha = 0.86f * bubbleAlpha),
                                    AtyPalette.AccentSecondary.copy(alpha = 0.88f * bubbleAlpha),
                                )
                            } else {
                                listOf(
                                    AtyPalette.Accent.copy(alpha = 0.95f * bubbleAlpha),
                                    AtyPalette.AccentSecondary.copy(alpha = 0.95f * bubbleAlpha),
                                )
                            }
                        )
                    )
                    .atyLiquidGlassRim(cornerRadius = 20.dp)
                    .clickable {
                        clipboard.setText(AnnotatedString(text))
                        copied = true
                    },
            ) {
                SelectionContainer {
                    Text(
                        text = text,
                        color = Color.White,
                        fontSize = 15.sp,
                        lineHeight = 23.sp,
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                    )
                }
            }
        }
        if (timeLabel.isNotEmpty() || copied) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (copied) "已复制" else timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (copied) AtyPalette.AccentCyan else AtyPalette.TextMuted,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    step: TranscriptStep,
    hostConfig: HostConfig,
    onSubmitQuestionAnswer: (String) -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    var thinkingExpanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
    ) {
        // Collapsible Thinking Pill (DSH-GO thinking_pill style)
        if (step.thinking.isNotBlank()) {
            Surface(
                color = AtyPalette.Surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AtyPalette.Hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { thinkingExpanded = !thinkingExpanded },
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = AtyPalette.AccentCyan,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "思考过程 (${step.thinking.length} 字)",
                                style = MaterialTheme.typography.labelSmall,
                                color = AtyPalette.TextSecondary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Icon(
                            imageVector = if (thinkingExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = AtyPalette.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    AnimatedVisibility(
                        visible = thinkingExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Text(
                            text = step.thinking,
                            style = MaterialTheme.typography.bodySmall,
                            color = AtyPalette.TextSecondary,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Tool chips strip (DSH-GO tool_row style)
        if (step.tools.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                step.tools.forEach { toolName ->
                    Surface(
                        color = AtyPalette.SurfaceElevated,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Build,
                                contentDescription = null,
                                tint = AtyPalette.AccentCyan,
                                modifier = Modifier.size(11.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = toolName,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = AtyPalette.TextSecondary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Main Markdown Body (clean document-style editorial layout)
        if (step.text.isNotBlank()) {
            SelectionContainer {
                MarkdownContent(
                    markdown = step.text,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Inline PC-generated images (tap to zoom & save) + Downloadable file cards
        if (step.attachments.isNotEmpty()) {
            if (step.text.isNotBlank()) Spacer(Modifier.height(10.dp))
            StepAttachmentsSection(
                attachments = step.attachments,
                hostConfig = hostConfig,
                alignEnd = false,
            )
        }

        // Interactive Question Card (DSH-GO question_card.dart style)
        if (step.questions.isNotEmpty()) {
            if (step.text.isNotBlank()) Spacer(Modifier.height(10.dp))
            QuestionPromptCard(
                questions = step.questions,
                answeredText = step.questionAnswer,
                onSubmitAnswer = onSubmitQuestionAnswer,
            )
        }

        // Turn Footnote + Quick Copy (DSH-GO turn_footnote & message_actions style)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val timeStr = remember(step.createdAt) { formatStepTime(step.createdAt) }
            val modelLabel = remember(step.model) { formatModelLabel(step.model) }
            val metricStr = remember(step.metrics) {
                val m = step.metrics ?: return@remember ""
                val parts = mutableListOf<String>()
                if (m.outputTokens > 0L) parts.add("${formatTokenCount(m.outputTokens)} tok")
                if (m.tokensPerSec > 0.0) parts.add("${m.tokensPerSec.toInt()} t/s")
                parts.joinToString(" · ")
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                AtySparkGlyph(color = AtyPalette.Accent, size = 12.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = listOf(modelLabel, metricStr, timeStr).filter { it.isNotEmpty() }.joinToString(" · "),
                    fontSize = 11.5.sp,
                    color = AtyPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (step.text.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(step.text))
                            copied = true
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = "复制",
                        tint = if (copied) AtyPalette.Success else AtyPalette.TextMuted,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (copied) "已复制" else "复制",
                        fontSize = 11.sp,
                        color = if (copied) AtyPalette.Success else AtyPalette.TextMuted,
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(thickness = 0.5.dp, color = AtyPalette.Hairline.copy(alpha = 0.6f))
    }
}

@Composable
private fun QuestionPromptCard(
    questions: List<QuestionPrompt>,
    answeredText: String,
    onSubmitAnswer: (String) -> Unit,
) {
    val isAnswered = answeredText.isNotBlank()
    var submittedLocally by remember(questions, answeredText) { mutableStateOf(false) }
    var selections by remember(questions) {
        mutableStateOf<Map<Int, Set<String>>>(emptyMap())
    }

    Surface(
        color = AtyPalette.SurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isAnswered) AtyPalette.Hairline else AtyPalette.AccentCyan.copy(alpha = 0.55f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isAnswered) Icons.Default.Check else Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (isAnswered) AtyPalette.Success else AtyPalette.AccentCyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isAnswered) "提问已回答" else "Antigravity 需要你的选择",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isAnswered) AtyPalette.Success else AtyPalette.AccentCyan,
                    )
                }
            }

            questions.forEachIndexed { qIdx, q ->
                Text(
                    text = if (questions.size > 1) "${qIdx + 1}. ${q.question}" else q.question,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = AtyPalette.TextPrimary,
                    lineHeight = 21.sp,
                )

                val picked = selections[qIdx].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    q.options.forEach { rawOpt ->
                        val isRec = rawOpt.startsWith("(Recommended)", ignoreCase = true)
                        val cleanLabel = rawOpt.removePrefix("(Recommended)").trim()
                        val selected = rawOpt in picked
                        Surface(
                            color = when {
                                selected -> AtyPalette.Primary.copy(alpha = 0.24f)
                                else -> AtyPalette.Surface
                            },
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) AtyPalette.Primary else AtyPalette.Hairline,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isAnswered && !submittedLocally) {
                                    val nextSet = if (q.isMultiSelect) {
                                        if (selected) picked - rawOpt else picked + rawOpt
                                    } else {
                                        setOf(rawOpt)
                                    }
                                    selections = selections + (qIdx to nextSet)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(if (q.isMultiSelect) RoundedCornerShape(4.dp) else CircleShape)
                                        .border(
                                            1.5.dp,
                                            if (selected) AtyPalette.AccentCyan else AtyPalette.TextMuted,
                                            if (q.isMultiSelect) RoundedCornerShape(4.dp) else CircleShape,
                                        )
                                        .background(if (selected) AtyPalette.AccentCyan else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = AtyPalette.Canvas,
                                            modifier = Modifier.size(11.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = cleanLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AtyPalette.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isRec) {
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        color = AtyPalette.Primary.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = "推荐",
                                            fontSize = 10.sp,
                                            color = AtyPalette.AccentCyan,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isAnswered) {
                Surface(
                    color = AtyPalette.Surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "已选：$answeredText",
                        style = MaterialTheme.typography.bodySmall,
                        color = AtyPalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            } else {
                val hasSelection = selections.values.any { it.isNotEmpty() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (submittedLocally) {
                        Text(
                            text = "已发送到桌面会话（如电脑端弹窗仍待确认，可在电脑端点击确认）",
                            style = MaterialTheme.typography.labelSmall,
                            color = AtyPalette.AccentCyan,
                        )
                    } else {
                        Button(
                            enabled = hasSelection,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AtyPalette.Primary),
                            onClick = {
                                val summary = questions.mapIndexedNotNull { idx, q ->
                                    val chosen = selections[idx].orEmpty()
                                    if (chosen.isEmpty()) null
                                    else {
                                        val clean = chosen.joinToString("、") { it.removePrefix("(Recommended)").trim() }
                                        if (questions.size > 1) "${idx + 1}. $clean" else clean
                                    }
                                }.joinToString("\n")
                                if (summary.isNotBlank()) {
                                    submittedLocally = true
                                    onSubmitAnswer("我选择：$summary")
                                }
                            },
                        ) {
                            Text("发送选择", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

// ==================== Lightweight Native Markdown & Code Block Renderer ====================

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class CodeFence(val lang: String, val code: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class BulletItem(val marker: String, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    data object Divider : MdBlock()
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    val paraBuf = mutableListOf<String>()

    fun flushPara() {
        if (paraBuf.isNotEmpty()) {
            blocks.add(MdBlock.Paragraph(paraBuf.joinToString("\n")))
            paraBuf.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            blocks.add(MdBlock.CodeFence(lang, codeLines.joinToString("\n")))
            i++
            continue
        }

        if (trimmed.isEmpty()) {
            flushPara()
            i++
            continue
        }

        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            flushPara()
            blocks.add(MdBlock.Divider)
            i++
            continue
        }

        // Skip standalone markdown image lines (rendered as real interactive images in StepAttachmentsSection)
        if (Regex("^!\\[[^\\]]*]\\([^)]+\\)$").matches(trimmed)) {
            flushPara()
            i++
            continue
        }

        val headingMatch = Regex("^(#{1,4})\\s+(.+)$").find(trimmed)
        if (headingMatch != null) {
            flushPara()
            blocks.add(MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2]))
            i++
            continue
        }

        if (trimmed.startsWith(">")) {
            flushPara()
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trim())
                i++
            }
            blocks.add(MdBlock.Quote(quoteLines.joinToString("\n")))
            continue
        }

        val bulletMatch = Regex("^(\\s*[-*•]|\\s*\\d+\\.)\\s+(.+)$").find(line)
        if (bulletMatch != null) {
            flushPara()
            val rawMarker = bulletMatch.groupValues[1].trim()
            val marker = if (rawMarker in listOf("-", "*", "•")) "•" else rawMarker
            blocks.add(MdBlock.BulletItem(marker, bulletMatch.groupValues[2]))
            i++
            continue
        }

        paraBuf.add(line)
        i++
    }
    flushPara()
    return blocks
}

private fun parseInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    inlineCodeInk: Color,
    boldInk: Color,
    linkInk: Color,
    mutedInk: Color,
): AnnotatedString {
    val tokenRegex = Regex("(`[^`]+`|\\*\\*[^*]+\\*\\*|~~[^~]+~~|\\[([^\\]]+)]\\(([^)]+)\\))")
    return buildAnnotatedString {
        var cursor = 0
        for (match in tokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = inlineCodeBg,
                            color = inlineCodeInk,
                            fontSize = 13.sp,
                        )
                    ) {
                        append(" ${token.substring(1, token.length - 1)} ")
                    }
                }
                token.startsWith("**") && token.endsWith("**") -> {
                    // Strip any nested backticks inside bold spans cleanly
                    val inner = token.substring(2, token.length - 2).replace("`", "")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = boldInk)) {
                        append(inner)
                    }
                }
                token.startsWith("~~") && token.endsWith("~~") -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = mutedInk)) {
                        append(token.substring(2, token.length - 2))
                    }
                }
                token.startsWith("[") -> {
                    val label = match.groupValues[2]
                    withStyle(SpanStyle(color = linkInk, fontWeight = FontWeight.Medium)) {
                        append(label)
                    }
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}

@Composable
private fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val codeBg = AtyPalette.InlineCodeBg
    val codeInk = AtyPalette.InlineCodeInk
    val boldInk = AtyPalette.TextPrimary
    val linkInk = AtyPalette.Accent
    val mutedInk = AtyPalette.TextMuted

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val fontSize = when (block.level) {
                        1 -> 18.sp
                        2 -> 16.5.sp
                        else -> 15.5.sp
                    }
                    Text(
                        text = parseInlineMarkdown(block.text, codeBg, codeInk, boldInk, linkInk, mutedInk),
                        color = AtyPalette.TextPrimary,
                        fontSize = fontSize,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = (fontSize.value + 7).sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInlineMarkdown(block.text, codeBg, codeInk, boldInk, linkInk, mutedInk),
                        color = AtyPalette.TextPrimary,
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                    )
                }
                is MdBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = block.marker,
                            color = AtyPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.widthIn(min = 20.dp).padding(top = 1.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg, codeInk, boldInk, linkInk, mutedInk),
                            color = AtyPalette.TextPrimary,
                            fontSize = 15.sp,
                            lineHeight = 24.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AtyPalette.SurfaceElevated)
                            .padding(vertical = 8.dp, horizontal = 12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(AtyPalette.Accent)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg, codeInk, boldInk, linkInk, mutedInk),
                            color = AtyPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontStyle = FontStyle.Italic,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.CodeFence -> {
                    CodeBlockCard(lang = block.lang, code = block.code)
                }
                MdBlock.Divider -> {
                    GlassHairline(modifier = Modifier.padding(vertical = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(lang: String, code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Surface(
        color = AtyPalette.CodeBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AtyPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AtyPalette.Surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = lang.ifBlank { "code" },
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = AtyPalette.TextSecondary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = "复制代码",
                        tint = if (copied) AtyPalette.Success else AtyPalette.TextSecondary,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (copied) "已复制" else "复制",
                        fontSize = 11.sp,
                        color = if (copied) AtyPalette.Success else AtyPalette.TextSecondary,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                val syntaxPalette = currentCodeSyntaxPalette(AtyPalette.isDark)
                val highlightedCode = remember(code, syntaxPalette) {
                    highlightCodeSyntax(code, syntaxPalette)
                }
                Text(
                    text = highlightedCode,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

// ==================== Floating Composer & Live Indicator ====================

@Composable
private fun ChatComposer(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String = "发消息给桌面 Antigravity…",
    modelLabel: String,
    onOpenModelPicker: () -> Unit,
    pendingUploads: List<LocalPickedFile>,
    onRemoveUpload: (Uri) -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    sending: Boolean,
    onSend: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var showQuickPrompts by remember { mutableStateOf(false) }
    var showAttachTray by remember { mutableStateOf(false) }
    val readyCount = pendingUploads.count { it.uploaded != null }
    val anyUploading = pendingUploads.any { it.uploading }
    val canSend = (text.isNotBlank() || readyCount > 0) && !sending && !anyUploading
    val quickPrompts = remember {
        listOf("继续执行", "总结改动", "跑测试验证", "排查报错原因", "打包最新 APK")
    }

    val composerShape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Surface(
            color = AtyPalette.Surface,
            shape = composerShape,
            shadowElevation = if (AtyPalette.isDark) 0.dp else 4.dp,
            border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(
                width = 1.dp,
                color = if (focused) AtyPalette.Accent.copy(alpha = 0.72f) else AtyPalette.HairlineStrong,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .atyLiquidGlassRim(cornerRadius = 26.dp)
                .atyNeonGlowTrail(
                    shape = composerShape,
                    enabled = focused || sending,
                    strokeWidth = 1.75.dp,
                    blurRadius = 10.dp,
                    durationMillis = 2200,
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 9.dp),
            ) {
                if (pendingUploads.isNotEmpty()) {
                    PendingAttachmentsStrip(
                        items = pendingUploads,
                        onRemove = onRemoveUpload,
                        modifier = Modifier.padding(end = 6.dp, bottom = 8.dp),
                    )
                }

                // Expandable Thumb-Friendly Attachment Tray triggered by '+' button
                AnimatedVisibility(
                    visible = showAttachTray,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = {
                                showAttachTray = false
                                onPickPhotos()
                            },
                            color = AtyPalette.SurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, AtyPalette.Hairline),
                            modifier = Modifier.weight(1f).height(44.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Outlined.Image, contentDescription = null, tint = AtyPalette.Accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("相册图片", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AtyPalette.TextPrimary)
                            }
                        }
                        Surface(
                            onClick = {
                                showAttachTray = false
                                onPickFiles()
                            },
                            color = AtyPalette.SurfaceElevated,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, AtyPalette.Hairline),
                            modifier = Modifier.weight(1f).height(44.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = null, tint = AtyPalette.AccentSecondary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("本地文件", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AtyPalette.TextPrimary)
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showQuickPrompts,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(end = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        quickPrompts.forEach { cmd ->
                            Surface(
                                onClick = {
                                    onTextChange(if (text.isBlank()) cmd else "$text $cmd")
                                    showQuickPrompts = false
                                },
                                color = AtyPalette.SurfaceElevated,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, AtyPalette.Accent.copy(alpha = 0.3f)),
                            ) {
                                Text(
                                    text = cmd,
                                    fontSize = 12.sp,
                                    color = AtyPalette.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 10.dp, end = 4.dp),
                ) {
                    if (text.isEmpty()) {
                        Text(
                            text = if (readyCount > 0) "添加说明或直接发送附件…" else placeholder,
                            color = AtyPalette.TextMuted,
                            fontSize = 15.5.sp,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        textStyle = TextStyle(
                            color = AtyPalette.TextPrimary,
                            fontSize = 15.5.sp,
                            lineHeight = 22.sp,
                        ),
                        cursorBrush = SolidColor(AtyPalette.Accent),
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focused = it.isFocused },
                    )
                }

                // Plan A: Uncluttered 3-Button Thumb-Friendly Bottom Action Row (>=42dp targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // '+' Unified Attachment Drawer Button (42dp)
                        Surface(
                            onClick = {
                                showAttachTray = !showAttachTray
                                if (showAttachTray) showQuickPrompts = false
                            },
                            color = if (showAttachTray) AtyPalette.Accent.copy(alpha = 0.22f) else AtyPalette.SurfaceElevated,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (showAttachTray) AtyPalette.Accent else AtyPalette.Hairline),
                            modifier = Modifier.size(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (showAttachTray) Icons.Default.Close else Icons.Default.Add,
                                    contentDescription = "添加图片或文件",
                                    tint = if (showAttachTray) AtyPalette.Accent else AtyPalette.TextPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        // '⚡ 快捷' Pill Button (42dp tall)
                        Surface(
                            onClick = {
                                showQuickPrompts = !showQuickPrompts
                                if (showQuickPrompts) showAttachTray = false
                            },
                            color = if (showQuickPrompts) AtyPalette.Accent.copy(alpha = 0.22f) else AtyPalette.SurfaceElevated,
                            shape = RoundedCornerShape(21.dp),
                            border = BorderStroke(1.dp, if (showQuickPrompts) AtyPalette.Accent else AtyPalette.Hairline),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.Bolt,
                                    contentDescription = "快捷指令",
                                    tint = if (showQuickPrompts) AtyPalette.Accent else AtyPalette.TextSecondary,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "快捷",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (showQuickPrompts) AtyPalette.Accent else AtyPalette.TextPrimary,
                                )
                            }
                        }
                    }

                    // Big Glowing Send Orb (44dp)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .atyBreathingHalo(
                                color = AtyPalette.Accent,
                                cornerRadius = 22.dp,
                                blurRadius = 12.dp,
                                enabled = canSend,
                            )
                            .clip(CircleShape)
                            .then(
                                if (canSend) {
                                    Modifier.background(
                                        Brush.linearGradient(listOf(AtyPalette.Accent, AtyPalette.AccentSecondary))
                                    )
                                } else {
                                    Modifier.background(AtyPalette.SurfaceElevated)
                                }
                            )
                            .clickable(enabled = canSend) { onSend() },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (sending || anyUploading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = if (canSend) Color.White else AtyPalette.Accent,
                            )
                        } else {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "发送",
                                tint = if (canSend) Color.White else AtyPalette.TextMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveActivityStrip(label: String) {
    val pillShape = RoundedCornerShape(16.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(pillShape)
            .background(AtyPalette.Surface)
            .atyLiquidGlassRim(cornerRadius = 16.dp)
            .atyNeonGlowTrail(
                shape = pillShape,
                strokeWidth = 1.6.dp,
                blurRadius = 9.dp,
                trailFraction = 0.30f,
                durationMillis = 1900,
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        PulsingDot(color = AtyPalette.Accent, size = 7.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = AtyPalette.TextSecondary,
            modifier = Modifier.atyShimmer(
                enabled = true,
                shimmerColor = AtyPalette.Accent,
                baseColor = AtyPalette.TextSecondary,
            ),
        )
    }
}

@Composable
private fun PulsingDot(color: Color, size: androidx.compose.ui.unit.Dp) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )
    Box(
        modifier = Modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color)
    )
}
