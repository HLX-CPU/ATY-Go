package com.hlx.atygo.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hlx.atygo.model.DesktopModelOption
import com.hlx.atygo.model.HostConfig
import com.hlx.atygo.model.StepAttachment
import com.hlx.atygo.model.UploadedAttachment
import com.hlx.atygo.net.AtyApiClient
import com.hlx.atygo.net.SavedPhoneFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal data class LocalPickedFile(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isImage: Boolean,
    val uploaded: UploadedAttachment? = null,
    val uploading: Boolean = false,
    val error: String? = null,
)

private object DesktopImageCache {
    private val cache = LruCache<String, ImageBitmap>(48)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }
    fun put(key: String, bmp: ImageBitmap) = synchronized(cache) { cache.put(key, bmp) }
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes < 1024L -> "${bytes} B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

internal fun resolveModelShortLabel(modelId: String, models: List<DesktopModelOption>): String {
    val clean = modelId.trim()
    if (clean.isEmpty()) return "默认"
    models.firstOrNull { it.id == clean }?.let { return it.label }
    return when (clean.lowercase()) {
        "pro" -> "Pro 档位"
        "flash" -> "Flash 档位"
        "flash_lite" -> "Flash Lite"
        else -> clean.take(24)
    }
}

internal suspend fun readPickedUriBytes(context: Context, uri: Uri): Triple<String, String, ByteArray> =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "upload.bin"
        var reportedSize = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    val n = c.getString(nameIdx)
                    if (!n.isNullOrBlank()) displayName = n
                }
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                    reportedSize = c.getLong(sizeIdx)
                }
            }
        }
        val maxBytes = 50L * 1024L * 1024L
        if (reportedSize > maxBytes) {
            throw IllegalArgumentException("文件超过 50MB 限制（${formatFileSize(reportedSize)}）")
        }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("无法读取所选文件")
        if (bytes.size.toLong() > maxBytes) {
            throw IllegalArgumentException("文件超过 50MB 限制")
        }
        Triple(displayName, mime, bytes)
    }

internal fun openSavedPhoneFile(context: Context, saved: SavedPhoneFile) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(saved.uri, saved.mimeType.ifBlank { "*/*" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "打开 ${saved.displayName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(context, "已保存到 ${saved.displayLocation}", Toast.LENGTH_LONG).show()
    }
}

// ==================== Model Picker Bottom Sheet ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelPickerSheet(
    models: List<DesktopModelOption>,
    selectedModelId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var customModelInput by remember { mutableStateOf("") }

    val grouped = remember(models) {
        models.groupBy { it.group.ifBlank { "桌面模型" } }.toList()
    }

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
                .verticalScroll(rememberScrollState())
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
                        text = "选择 Antigravity 模型",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = AtyPalette.TextPrimary,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = AtyPalette.TextMuted)
                }
            }

            grouped.forEach { (groupName, items) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = groupName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AtyPalette.TextMuted,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    Surface(
                        color = AtyPalette.SurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            items.forEachIndexed { idx, opt ->
                                if (idx > 0) {
                                    GlassHairline(modifier = Modifier.padding(horizontal = 14.dp))
                                }
                                val selected = opt.id == selectedModelId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelect(opt.id)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = opt.label,
                                            fontSize = 14.5.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) AtyPalette.Accent else AtyPalette.TextPrimary,
                                        )
                                        val sub = listOf(
                                            opt.description,
                                            opt.resetIn.takeIf { it.isNotBlank() && opt.remainingPct in 0.0..99.9 },
                                            opt.id.takeIf { it.isNotBlank() && it != opt.label },
                                        )
                                            .filterNotNull()
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                        if (sub.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = sub,
                                                fontSize = 11.5.sp,
                                                color = AtyPalette.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (opt.remainingPct >= 0.0) {
                                        val qCol = quotaToneColor(opt.remainingPct)
                                        Surface(
                                            color = qCol.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(999.dp),
                                        ) {
                                            Text(
                                                text = "${opt.remainingPct.toInt()}%",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = FontFamily.Monospace,
                                                color = qCol,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = "已选中",
                                            tint = AtyPalette.Accent,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom model ID fallback
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "自定义模型 ID（可选）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AtyPalette.TextMuted,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = customModelInput,
                        onValueChange = { customModelInput = it },
                        placeholder = { Text("如 gemini-4-neon-high", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = customModelInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            onSelect(customModelInput.trim())
                            onDismiss()
                        },
                    ) { Text("使用") }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

// ==================== Message Attachments: Image Grid + Downloadable Files ====================

@Composable
internal fun StepAttachmentsSection(
    attachments: List<StepAttachment>,
    hostConfig: HostConfig,
    alignEnd: Boolean = false,
) {
    if (attachments.isEmpty()) return
    val images = remember(attachments) { attachments.filter { it.isImage } }
    val files = remember(attachments) { attachments.filterNot { it.isImage } }
    var previewImage by remember { mutableStateOf<StepAttachment?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (images.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                images.forEach { img ->
                    RemoteImageThumbnail(
                        attachment = img,
                        hostConfig = hostConfig,
                        single = images.size == 1,
                        onClick = { previewImage = img },
                    )
                }
            }
        }
        if (files.isNotEmpty()) {
            val priorityExts = remember { setOf("apk", "pdf", "docx", "doc", "xlsx", "xls", "pptx", "ppt", "zip", "rar", "7z", "csv", "html") }
            val orderedFiles = remember(files) {
                files.sortedByDescending { f ->
                    val ext = f.name.substringAfterLast('.', "").lowercase()
                    if (ext in priorityExts) 1 else 0
                }
            }
            var showAllFiles by remember(orderedFiles) { mutableStateOf(false) }
            val visibleFiles = if (showAllFiles || orderedFiles.size <= 3) orderedFiles else orderedFiles.take(3)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                visibleFiles.forEach { file ->
                    DownloadableFileCard(
                        attachment = file,
                        hostConfig = hostConfig,
                    )
                }
                if (orderedFiles.size > 3) {
                    Surface(
                        onClick = { showAllFiles = !showAllFiles },
                        color = AtyPalette.SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AtyPalette.Hairline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (showAllFiles) "收起部分文件" else "展开其余 ${orderedFiles.size - 3} 个文件",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AtyPalette.TextSecondary,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (showAllFiles) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = AtyPalette.TextMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val activePreview = previewImage
    if (activePreview != null) {
        ImageLightboxDialog(
            attachment = activePreview,
            hostConfig = hostConfig,
            onDismiss = { previewImage = null },
        )
    }
}

@Composable
private fun RemoteImageThumbnail(
    attachment: StepAttachment,
    hostConfig: HostConfig,
    single: Boolean,
    onClick: () -> Unit,
) {
    val cacheKey = remember(attachment.path, attachment.url) {
        "thumb:${attachment.path.ifBlank { attachment.url }}"
    }
    var bitmap by remember(cacheKey) { mutableStateOf(DesktopImageCache.get(cacheKey)) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey, hostConfig.lanUrl, hostConfig.remoteUrl) {
        if (bitmap == null) {
            failed = false
            AtyApiClient.fetchAttachmentBytes(hostConfig, attachment, maxWidth = 840).fold(
                onSuccess = { bytes ->
                    val decoded = withContext(Dispatchers.Default) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                    if (decoded != null) {
                        DesktopImageCache.put(cacheKey, decoded)
                        bitmap = decoded
                    } else {
                        failed = true
                    }
                },
                onFailure = { failed = true },
            )
        }
    }

    val boxModifier = if (single) {
        Modifier
            .widthIn(min = 160.dp, max = 260.dp)
            .heightIn(min = 120.dp, max = 260.dp)
    } else {
        Modifier
            .size(148.dp)
    }

    Surface(
        color = AtyPalette.SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AtyPalette.Hairline),
        modifier = boxModifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                bitmap != null -> {
                    Image(
                        bitmap = bitmap!!,
                        contentDescription = attachment.name,
                        contentScale = if (single) ContentScale.Fit else ContentScale.Crop,
                        modifier = if (single) {
                            Modifier
                                .widthIn(min = 160.dp, max = 260.dp)
                                .heightIn(min = 120.dp, max = 260.dp)
                        } else {
                            Modifier.fillMaxSize()
                        },
                    )
                }
                failed -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Icon(
                            Icons.Default.BrokenImage,
                            contentDescription = null,
                            tint = AtyPalette.TextMuted,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = attachment.name,
                            fontSize = 11.sp,
                            color = AtyPalette.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                else -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = AtyPalette.Accent,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ImageLightboxDialogPublic(
    attachment: StepAttachment,
    hostConfig: HostConfig,
    onDismiss: () -> Unit,
) = ImageLightboxDialog(attachment = attachment, hostConfig = hostConfig, onDismiss = onDismiss)

@Composable
private fun ImageLightboxDialog(
    attachment: StepAttachment,
    hostConfig: HostConfig,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fullKey = remember(attachment.path, attachment.url) {
        "full:${attachment.path.ifBlank { attachment.url }}"
    }
    val thumbKey = remember(attachment.path, attachment.url) {
        "thumb:${attachment.path.ifBlank { attachment.url }}"
    }
    var bitmap by remember(fullKey) {
        mutableStateOf(DesktopImageCache.get(fullKey) ?: DesktopImageCache.get(thumbKey))
    }
    var loadingFull by remember(fullKey) { mutableStateOf(DesktopImageCache.get(fullKey) == null) }
    var saving by remember { mutableStateOf(false) }
    var savedFile by remember { mutableStateOf<SavedPhoneFile?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(fullKey) {
        if (DesktopImageCache.get(fullKey) == null) {
            loadingFull = true
            AtyApiClient.fetchAttachmentBytes(hostConfig, attachment, maxWidth = 1920).onSuccess { bytes ->
                val decoded = withContext(Dispatchers.Default) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
                if (decoded != null) {
                    DesktopImageCache.put(fullKey, decoded)
                    bitmap = decoded
                }
            }
            loadingFull = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF50B0B0E)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                Offset(offset.x + pan.x, offset.y + pan.y)
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap!!,
                        contentDescription = attachment.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y,
                            ),
                    )
                }
                if (loadingFull && bitmap == null) {
                    CircularProgressIndicator(color = Color.White)
                }
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = attachment.name,
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Surface(
                    onClick = onDismiss,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                }
            }

            // Bottom action bar: Save to Gallery / Open
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val saved = savedFile
                if (saved != null) {
                    Button(
                        onClick = { openSavedPhoneFile(context, saved) },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF16A34A),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("已存相册 · 查看")
                    }
                } else {
                    Button(
                        enabled = !saving,
                        onClick = {
                            saving = true
                            scope.launch {
                                AtyApiClient.downloadAttachmentToPhone(
                                    context = context,
                                    cfg = hostConfig,
                                    attachment = attachment,
                                    saveToGallery = true,
                                ).fold(
                                    onSuccess = { sf ->
                                        savedFile = sf
                                        Toast.makeText(context, "已保存到相册：${sf.displayLocation}", Toast.LENGTH_SHORT).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(context, "保存失败：${err.message}", Toast.LENGTH_SHORT).show()
                                    },
                                )
                                saving = false
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF111827),
                        ),
                    ) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (saving) "保存中…" else "保存到相册")
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadableFileCard(
    attachment: StepAttachment,
    hostConfig: HostConfig,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var savedFile by remember { mutableStateOf<SavedPhoneFile?>(null) }

    val ext = remember(attachment.name) {
        attachment.name.substringAfterLast('.', "").uppercase().take(5).ifBlank { "FILE" }
    }
    val sizeLabel = remember(attachment.sizeBytes) { formatFileSize(attachment.sizeBytes) }

    Surface(
        color = AtyPalette.Surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AtyPalette.Hairline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !downloading) {
                val sf = savedFile
                if (sf != null) {
                    openSavedPhoneFile(context, sf)
                } else {
                    downloading = true
                    scope.launch {
                        AtyApiClient.downloadAttachmentToPhone(
                            context = context,
                            cfg = hostConfig,
                            attachment = attachment,
                            saveToGallery = false,
                        ).fold(
                            onSuccess = { downloaded ->
                                savedFile = downloaded
                                Toast.makeText(context, "已下载到 ${downloaded.displayLocation}", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(context, "下载失败：${err.message}", Toast.LENGTH_SHORT).show()
                            },
                        )
                        downloading = false
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = AtyPalette.SurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AtyPalette.Hairline),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = ext,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = AtyPalette.Accent,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.name,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = AtyPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = when {
                    savedFile != null -> "已保存到 Download/ATY-Go · 点击打开"
                    downloading -> "正在从电脑下载…"
                    sizeLabel.isNotBlank() -> "$sizeLabel · 点击下载到手机"
                    else -> "点击下载到手机"
                }
                Text(
                    text = sub,
                    fontSize = 11.5.sp,
                    color = if (savedFile != null) AtyPalette.Success else AtyPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                downloading -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = AtyPalette.Accent,
                )
                savedFile != null -> Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "打开文件",
                    tint = AtyPalette.Success,
                    modifier = Modifier.size(18.dp),
                )
                else -> Icon(
                    Icons.Default.Download,
                    contentDescription = "下载文件",
                    tint = AtyPalette.Accent,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

// ==================== Pending Upload Chips Strip ====================

@Composable
internal fun PendingAttachmentsStrip(
    items: List<LocalPickedFile>,
    onRemove: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            Surface(
                color = AtyPalette.SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (item.error != null) AtyPalette.Danger else AtyPalette.Hairline,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        item.uploading -> CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 1.8.dp,
                            color = AtyPalette.Accent,
                        )
                        item.isImage -> Icon(
                            Icons.Default.Image,
                            contentDescription = null,
                            tint = AtyPalette.Accent,
                            modifier = Modifier.size(15.dp),
                        )
                        else -> Icon(
                            Icons.Default.Description,
                            contentDescription = null,
                            tint = AtyPalette.TextSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(modifier = Modifier.widthIn(max = 150.dp)) {
                        Text(
                            text = item.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AtyPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = when {
                            item.error != null -> item.error
                            item.uploading -> "上传电脑中…"
                            item.uploaded != null -> "${formatFileSize(item.uploaded.sizeBytes)} · 已就绪"
                            else -> formatFileSize(item.sizeBytes)
                        }
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                fontSize = 10.5.sp,
                                color = if (item.error != null) AtyPalette.ErrorText else AtyPalette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = { onRemove(item.uri) },
                        modifier = Modifier.size(22.dp),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "移除",
                            tint = AtyPalette.TextMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
