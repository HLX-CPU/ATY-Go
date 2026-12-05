package com.hlx.atygo.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hlx.atygo.model.DesktopDirListing
import com.hlx.atygo.model.DesktopFsItem
import com.hlx.atygo.model.DesktopProject
import com.hlx.atygo.model.StepAttachment
import com.hlx.atygo.net.AtyApiClient
import com.hlx.atygo.state.AtyAppState
import kotlinx.coroutines.launch

/**
 * Full-screen Desktop Project File Browser & Syntax-Highlighted Code Viewer
 * inspired by AntigravityMobile's FilesScreen.
 */
@Composable
internal fun ProjectFilesScreen(
    project: DesktopProject,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hostConfig by AtyAppState.hostConfig.collectAsState()

    var currentPath by remember(project.id) { mutableStateOf(project.folderPath) }
    var listing by remember { mutableStateOf<DesktopDirListing?>(null) }
    var loading by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var viewingTextItem by remember { mutableStateOf<DesktopFsItem?>(null) }
    var viewingTextContent by remember { mutableStateOf("") }
    var viewingTextLoading by remember { mutableStateOf(false) }
    var previewImageAtt by remember { mutableStateOf<StepAttachment?>(null) }

    fun loadDir(path: String) {
        if (path.isBlank()) return
        scope.launch {
            loading = true
            errorMsg = null
            AtyApiClient.listDesktopDir(hostConfig, path).fold(
                onSuccess = { dir ->
                    currentPath = dir.path
                    listing = dir
                },
                onFailure = { err -> errorMsg = err.message },
            )
            loading = false
        }
    }

    LaunchedEffect(project.folderPath) {
        loadDir(project.folderPath)
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            uploading = true
            var okCount = 0
            for (uri in uris) {
                try {
                    val (name, mime, bytes) = readPickedUriBytes(context, uri)
                    AtyApiClient.uploadFile(
                        cfg = hostConfig,
                        fileName = name,
                        mimeType = mime,
                        bytes = bytes,
                        targetDir = currentPath,
                    ).onSuccess { okCount++ }
                } catch (e: Exception) {
                    Toast.makeText(context, "上传失败：${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            uploading = false
            if (okCount > 0) {
                Toast.makeText(context, "已上传 $okCount 个文件到电脑目录", Toast.LENGTH_SHORT).show()
                loadDir(currentPath)
            }
        }
    }

    BackHandler {
        when {
            viewingTextItem != null -> viewingTextItem = null
            listing != null && !listing!!.isRoot && listing!!.parent.isNotBlank() -> loadDir(listing!!.parent)
            else -> onBack()
        }
    }

    val activeText = viewingTextItem
    if (activeText != null) {
        CodeFileViewerScreen(
            item = activeText,
            content = viewingTextContent,
            loading = viewingTextLoading,
            onBack = { viewingTextItem = null },
            onDownload = {
                scope.launch {
                    val att = StepAttachment(
                        name = activeText.name,
                        path = activeText.path,
                        mimeType = "text/plain",
                        isImage = false,
                        sizeBytes = activeText.sizeBytes,
                    )
                    AtyApiClient.downloadAttachmentToPhone(context, hostConfig, att, false).fold(
                        onSuccess = { sf -> Toast.makeText(context, "已保存到 ${sf.displayLocation}", Toast.LENGTH_SHORT).show() },
                        onFailure = { err -> Toast.makeText(context, "下载失败：${err.message}", Toast.LENGTH_SHORT).show() },
                    )
                }
            },
        )
        return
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
                    onClick = {
                        val cur = listing
                        if (cur != null && !cur.isRoot && cur.parent.isNotBlank()) {
                            loadDir(cur.parent)
                        } else {
                            onBack()
                        }
                    },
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
                        text = project.name,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = AtyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = currentPath,
                        fontSize = 11.5.sp,
                        color = AtyPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = { if (!uploading) uploadLauncher.launch(arrayOf("*/*")) },
                        color = AtyPalette.Surface,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (uploading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AtyPalette.Accent)
                            } else {
                                Icon(Icons.Default.Upload, contentDescription = "上传到此目录", tint = AtyPalette.Accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Surface(
                        onClick = { loadDir(currentPath) },
                        color = AtyPalette.Surface,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新", tint = AtyPalette.TextPrimary, modifier = Modifier.size(18.dp))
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

            val dir = listing
            if (loading && dir == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AtyPalette.Accent)
                }
            } else if (dir != null) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "dir_card") {
                        Surface(
                            color = AtyPalette.Surface,
                            shape = RoundedCornerShape(18.dp),
                            shadowElevation = if (AtyPalette.isDark) 0.dp else 1.5.dp,
                            border = BorderStroke(1.dp, AtyPalette.Hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                if (!dir.isRoot && dir.parent.isNotBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { loadDir(dir.parent) }
                                            .padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Default.DriveFolderUpload,
                                            contentDescription = "上级目录",
                                            tint = AtyPalette.TextSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = "返回上级目录 (..)",
                                            fontSize = 14.5.sp,
                                            color = AtyPalette.TextSecondary,
                                        )
                                    }
                                    if (dir.items.isNotEmpty()) {
                                        GlassHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }

                                if (dir.items.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("此目录为空", fontSize = 13.5.sp, color = AtyPalette.TextMuted)
                                    }
                                } else {
                                    dir.items.forEachIndexed { idx, item ->
                                        if (idx > 0) {
                                            GlassHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    when {
                                                        item.isDir -> loadDir(item.path)
                                                        item.isImage -> {
                                                            previewImageAtt = StepAttachment(
                                                                name = item.name,
                                                                path = item.path,
                                                                mimeType = "image/*",
                                                                isImage = true,
                                                                sizeBytes = item.sizeBytes,
                                                            )
                                                        }
                                                        item.isText && item.sizeBytes <= 512 * 1024L -> {
                                                            viewingTextItem = item
                                                            viewingTextContent = ""
                                                            viewingTextLoading = true
                                                            scope.launch {
                                                                val att = StepAttachment(
                                                                    name = item.name,
                                                                    path = item.path,
                                                                    isImage = false,
                                                                    sizeBytes = item.sizeBytes,
                                                                )
                                                                AtyApiClient.fetchAttachmentBytes(hostConfig, att).fold(
                                                                    onSuccess = { bytes ->
                                                                        viewingTextContent = bytes.toString(Charsets.UTF_8)
                                                                    },
                                                                    onFailure = { err ->
                                                                        viewingTextContent = "// 读取失败: ${err.message}"
                                                                    },
                                                                )
                                                                viewingTextLoading = false
                                                            }
                                                        }
                                                        else -> {
                                                            scope.launch {
                                                                val att = StepAttachment(
                                                                    name = item.name,
                                                                    path = item.path,
                                                                    isImage = false,
                                                                    sizeBytes = item.sizeBytes,
                                                                )
                                                                Toast.makeText(context, "正在下载 ${item.name}…", Toast.LENGTH_SHORT).show()
                                                                AtyApiClient.downloadAttachmentToPhone(context, hostConfig, att, false).fold(
                                                                    onSuccess = { sf ->
                                                                        Toast.makeText(context, "已下载：${sf.displayLocation}", Toast.LENGTH_SHORT).show()
                                                                        openSavedPhoneFile(context, sf)
                                                                    },
                                                                    onFailure = { err ->
                                                                        Toast.makeText(context, "下载失败：${err.message}", Toast.LENGTH_SHORT).show()
                                                                    },
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                .padding(start = 15.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = when {
                                                    item.isDir -> Icons.Default.Folder
                                                    item.isImage -> Icons.Default.Image
                                                    else -> Icons.Default.Description
                                                },
                                                contentDescription = null,
                                                tint = when {
                                                    item.isDir -> AtyPalette.Accent
                                                    item.isImage -> AtyPalette.Success
                                                    else -> AtyPalette.TextSecondary
                                                },
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    fontSize = 14.5.sp,
                                                    fontWeight = if (item.isDir) FontWeight.Medium else FontWeight.Normal,
                                                    color = AtyPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!item.isDir) {
                                                    val meta = listOf(
                                                        item.ext.uppercase().takeIf { it.isNotBlank() },
                                                        formatFileSize(item.sizeBytes).takeIf { it.isNotBlank() },
                                                    ).filterNotNull().joinToString(" · ")
                                                    if (meta.isNotBlank()) {
                                                        Text(
                                                            text = meta,
                                                            fontSize = 11.5.sp,
                                                            color = AtyPalette.TextMuted,
                                                        )
                                                    }
                                                }
                                            }
                                            if (!item.isDir) {
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            val att = StepAttachment(
                                                                name = item.name,
                                                                path = item.path,
                                                                isImage = item.isImage,
                                                                sizeBytes = item.sizeBytes,
                                                            )
                                                            AtyApiClient.downloadAttachmentToPhone(context, hostConfig, att, item.isImage).fold(
                                                                onSuccess = { sf ->
                                                                    Toast.makeText(context, "已保存：${sf.displayLocation}", Toast.LENGTH_SHORT).show()
                                                                },
                                                                onFailure = { err ->
                                                                    Toast.makeText(context, "下载失败：${err.message}", Toast.LENGTH_SHORT).show()
                                                                },
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Default.Download,
                                                        contentDescription = "下载",
                                                        tint = AtyPalette.TextMuted,
                                                        modifier = Modifier.size(18.dp),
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
    }

    val activePreview = previewImageAtt
    if (activePreview != null) {
        StepAttachmentsSection(
            attachments = emptyList(),
            hostConfig = hostConfig,
        )
        ImageLightboxDialogPublic(
            attachment = activePreview,
            hostConfig = hostConfig,
            onDismiss = { previewImageAtt = null },
        )
    }
}

@Composable
private fun CodeFileViewerScreen(
    item: DesktopFsItem,
    content: String,
    loading: Boolean,
    onBack: () -> Unit,
    onDownload: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val palette = currentCodeSyntaxPalette(AtyPalette.isDark)
    val highlighted = remember(content, palette) {
        highlightCodeSyntax(content, palette)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientObsidianBackdrop(glowColor = AtyPalette.Accent)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = AtyPalette.TextPrimary, modifier = Modifier.size(19.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AtyPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formatFileSize(item.sizeBytes),
                        fontSize = 11.5.sp,
                        color = AtyPalette.TextMuted,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = {
                            clipboard.setText(AnnotatedString(content))
                            Toast.makeText(context, "已复制代码", Toast.LENGTH_SHORT).show()
                        },
                        color = AtyPalette.Surface,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "复制", tint = AtyPalette.TextPrimary, modifier = Modifier.size(17.dp))
                        }
                    }
                    Surface(
                        onClick = onDownload,
                        color = AtyPalette.Surface,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Download, contentDescription = "下载", tint = AtyPalette.Accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            GlassHairline()

            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AtyPalette.Accent)
                }
            } else {
                Surface(
                    color = AtyPalette.CodeBg,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(14.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                text = highlighted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
