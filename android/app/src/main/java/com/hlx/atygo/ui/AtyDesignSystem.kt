package com.hlx.atygo.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hlx.atygo.store.AtyPrefs

/**
 * Curated multi-spectrum accent themes for ATY-Go HyperFX Studio.
 */
internal enum class AtyThemePreset(
    val id: String,
    val label: String,
    val lightAccent: Color,
    val darkAccent: Color,
    val secondaryAccent: Color,
    val tertiaryAccent: Color,
    val lightCanvasTint: Color,
    val darkCanvasTint: Color,
) {
    CYBER_NEON(
        id = "cyber_neon",
        label = "赛博霓虹",
        lightAccent = Color(0xFF0891B2),
        darkAccent = Color(0xFF22D3EE),
        secondaryAccent = Color(0xFF818CF8),
        tertiaryAccent = Color(0xFFF472B6),
        lightCanvasTint = Color(0xFFF1F7FA),
        darkCanvasTint = Color(0xFF080C17),
    ),
    QUANTUM_VIOLET(
        id = "quantum_violet",
        label = "量子紫晶",
        lightAccent = Color(0xFF7C3AED),
        darkAccent = Color(0xFFA855F7),
        secondaryAccent = Color(0xFF38BDF8),
        tertiaryAccent = Color(0xFFEC4899),
        lightCanvasTint = Color(0xFFF6F3FA),
        darkCanvasTint = Color(0xFF0C0918),
    ),
    ANTIGRAVITY_TEAL(
        id = "antigravity_teal",
        label = "极光青",
        lightAccent = Color(0xFF0D9488),
        darkAccent = Color(0xFF2DD4BF),
        secondaryAccent = Color(0xFF38BDF8),
        tertiaryAccent = Color(0xFF818CF8),
        lightCanvasTint = Color(0xFFF4F8F7),
        darkCanvasTint = Color(0xFF091214),
    ),
    INDIGO_SILK(
        id = "indigo_silk",
        label = "靛蓝瓷",
        lightAccent = Color(0xFF4F46E5),
        darkAccent = Color(0xFF818CF8),
        secondaryAccent = Color(0xFF22D3EE),
        tertiaryAccent = Color(0xFFC084FC),
        lightCanvasTint = Color(0xFFF5F6FA),
        darkCanvasTint = Color(0xFF0C0F1A),
    ),
    CLAUDE_WARM(
        id = "claude_warm",
        label = "熔岩金",
        lightAccent = Color(0xFFC2653A),
        darkAccent = Color(0xFFFB923C),
        secondaryAccent = Color(0xFFFACC15),
        tertiaryAccent = Color(0xFFF43F5E),
        lightCanvasTint = Color(0xFFF8F5F1),
        darkCanvasTint = Color(0xFF140D0A),
    ),
    OCEAN_COBALT(
        id = "ocean_cobalt",
        label = "深海蓝",
        lightAccent = Color(0xFF0284C7),
        darkAccent = Color(0xFF38BDF8),
        secondaryAccent = Color(0xFF2DD4BF),
        tertiaryAccent = Color(0xFF6366F1),
        lightCanvasTint = Color(0xFFF3F7FA),
        darkCanvasTint = Color(0xFF08101C),
    ),
    SAKURA_ROSE(
        id = "sakura_rose",
        label = "绯樱霓虹",
        lightAccent = Color(0xFFDB2777),
        darkAccent = Color(0xFFF472B6),
        secondaryAccent = Color(0xFFA855F7),
        tertiaryAccent = Color(0xFF38BDF8),
        lightCanvasTint = Color(0xFFF9F4F6),
        darkCanvasTint = Color(0xFF140B14),
    ),
    DYNAMIC_YOU(
        id = "dynamic_you",
        label = "壁纸色",
        lightAccent = Color(0xFF0D9488),
        darkAccent = Color(0xFF2DD4BF),
        secondaryAccent = Color(0xFF818CF8),
        tertiaryAccent = Color(0xFF38BDF8),
        lightCanvasTint = Color(0xFFF6F6F3),
        darkCanvasTint = Color(0xFF0B0E16),
    );

    companion object {
        fun fromId(id: String): AtyThemePreset = entries.firstOrNull { it.id == id } ?: CYBER_NEON
    }
}

internal object AtyThemeState {
    var isDark by mutableStateOf(true)
        private set
    var preset by mutableStateOf(AtyThemePreset.CYBER_NEON)
        private set
    var shaderPreset by mutableStateOf(AtyShaderPreset.SPECTRAL_AURORA)
        private set
    var fxLiquidGlass by mutableStateOf(true)
        private set
    var fxNeonGlow by mutableStateOf(true)
        private set
    var fxParticles by mutableStateOf(true)
        private set
    var dynamicLightAccent by mutableStateOf(Color(0xFF0D9488))
        private set
    var dynamicDarkAccent by mutableStateOf(Color(0xFF2DD4BF))
        private set

    fun syncFromPrefs() {
        isDark = runCatching { AtyPrefs.darkTheme }.getOrDefault(true)
        preset = runCatching { AtyThemePreset.fromId(AtyPrefs.themePreset) }.getOrDefault(AtyThemePreset.CYBER_NEON)
        shaderPreset = runCatching { AtyShaderPreset.fromId(AtyPrefs.fxShaderPreset) }.getOrDefault(AtyShaderPreset.SPECTRAL_AURORA)
        fxLiquidGlass = runCatching { AtyPrefs.fxLiquidGlass }.getOrDefault(true)
        fxNeonGlow = runCatching { AtyPrefs.fxNeonGlow }.getOrDefault(true)
        fxParticles = runCatching { AtyPrefs.fxParticles }.getOrDefault(true)
    }

    fun syncDynamicColors(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                dynamicLightAccent = dynamicLightColorScheme(context).primary
                dynamicDarkAccent = dynamicDarkColorScheme(context).primary
            }
        }
    }

    fun applyDarkMode(dark: Boolean) {
        isDark = dark
        runCatching { AtyPrefs.darkTheme = dark }
    }

    fun toggle() {
        applyDarkMode(!isDark)
    }

    fun applyPreset(next: AtyThemePreset) {
        preset = next
        runCatching { AtyPrefs.themePreset = next.id }
    }

    fun applyShaderPreset(next: AtyShaderPreset) {
        shaderPreset = next
        runCatching { AtyPrefs.fxShaderPreset = next.id }
    }

    fun applyLiquidGlass(enabled: Boolean) {
        fxLiquidGlass = enabled
        runCatching { AtyPrefs.fxLiquidGlass = enabled }
    }

    fun applyNeonGlow(enabled: Boolean) {
        fxNeonGlow = enabled
        runCatching { AtyPrefs.fxNeonGlow = enabled }
    }

    fun applyParticles(enabled: Boolean) {
        fxParticles = enabled
        runCatching { AtyPrefs.fxParticles = enabled }
    }
}

/**
 * Adaptive Liquid-Glass semantic palette synced with GPU shaders & multi-spectrum neon accents.
 */
internal object AtyPalette {
    val isDark: Boolean get() = AtyThemeState.isDark
    val preset: AtyThemePreset get() = AtyThemeState.preset
    private val glassOn: Boolean get() = AtyThemeState.fxLiquidGlass && AtyThemeState.shaderPreset != AtyShaderPreset.MINIMAL_CLEAN

    val Canvas: Color
        get() = if (isDark) preset.darkCanvasTint else preset.lightCanvasTint
    val Surface: Color
        get() = when {
            isDark && glassOn -> Color(0xB8111625)
            isDark -> Color(0xFF171B26)
            glassOn -> Color(0xCCFFFFFF)
            else -> Color(0xFFFFFFFF)
        }
    val SurfaceSolid: Color get() = if (isDark) Color(0xFF131826) else Color(0xFFFFFFFF)
    val SurfaceElevated: Color
        get() = when {
            isDark && glassOn -> Color(0xC21A2136)
            isDark -> Color(0xFF212636)
            glassOn -> Color(0xB8F1F5FA)
            else -> Color(0xFFF0F1EE)
        }
    val SurfaceCard: Color get() = Surface
    val UserBubble: Color get() = if (isDark) Color(0xFF1E2942) else Color(0xFF18181B)
    val OnUserBubble: Color get() = Color(0xFFFFFFFF)
    val CodeBg: Color get() = if (isDark) Color(0xD90A0D16) else Color(0xE8F3F5F9)
    val InlineCodeBg: Color get() = if (isDark) Color(0x2622D3EE) else Color(0x14000000)
    val InlineCodeInk: Color get() = if (isDark) Color(0xFFE4F4F8) else Color(0xFF27272A)

    val Hairline: Color
        get() = when {
            isDark && glassOn -> Color(0x2EFFFFFF)
            isDark -> Color(0x1AFFFFFF)
            glassOn -> Color(0x260F172A)
            else -> Color(0x12000000)
        }
    val HairlineSubtle: Color get() = if (isDark) Color(0x16FFFFFF) else Color(0x0E000000)
    val HairlineStrong: Color get() = if (isDark) Color(0x3DFFFFFF) else Color(0x24000000)

    val Primary: Color get() = if (isDark) Color(0xFFF4F6FA) else Color(0xFF141722)
    val OnPrimary: Color get() = if (isDark) Color(0xFF0C101B) else Color(0xFFFFFFFF)

    val Accent: Color
        get() = if (preset == AtyThemePreset.DYNAMIC_YOU) {
            if (isDark) AtyThemeState.dynamicDarkAccent else AtyThemeState.dynamicLightAccent
        } else {
            if (isDark) preset.darkAccent else preset.lightAccent
        }
    val AccentSecondary: Color get() = preset.secondaryAccent
    val AccentTertiary: Color get() = preset.tertiaryAccent
    val AccentCyan: Color get() = Accent

    val TextPrimary: Color get() = if (isDark) Color(0xFFF4F6FB) else Color(0xFF12151E)
    val TextSecondary: Color get() = if (isDark) Color(0xFFB4BCD0) else Color(0xFF525866)
    val TextMuted: Color get() = if (isDark) Color(0xFF838DA6) else Color(0xFF7B8294)

    val Success: Color get() = if (isDark) Color(0xFF34D399) else Color(0xFF10B981)
    val Danger: Color get() = Color(0xFFF43F5E)
    val DangerSurface: Color get() = if (isDark) Color(0x2EF43F5E) else Color(0x16F43F5E)
    val Warning: Color get() = Color(0xFFF59E0B)
    val WarningBg: Color get() = if (isDark) Color(0x28F59E0B) else Color(0x1AF59E0B)
    val WarningText: Color get() = if (isDark) Color(0xFFFDE68A) else Color(0xFFB45309)
    val ErrorText: Color get() = if (isDark) Color(0xFFFDA4AF) else Color(0xFFBE123C)
}

/**
 * Silky diagonal Shimmer modifier adapted from RikkaHub for AI thinking & streaming indicators.
 */
@Composable
internal fun Modifier.atyShimmer(
    enabled: Boolean,
    shimmerColor: Color = AtyPalette.Accent.copy(alpha = 0.92f),
    baseColor: Color = LocalContentColor.current.copy(alpha = 0.58f),
    durationMillis: Int = 1250,
): Modifier = composed {
    if (!enabled) return@composed this
    var size by remember { mutableStateOf(IntSize.Zero) }
    val transition = rememberInfiniteTransition(label = "atyShimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "atyShimmerProgress",
    )
    val colors = remember(shimmerColor, baseColor) {
        listOf(baseColor, shimmerColor, AtyPalette.AccentSecondary.copy(alpha = 0.85f), baseColor)
    }
    this
        .onGloballyPositioned { size = it.size }
        .graphicsLayer { alpha = 0.99f }
        .drawWithContent {
            drawContent()
            if (size.width <= 0 || size.height <= 0) return@drawWithContent
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val band = (w * 0.50f).coerceAtLeast(70f)
            val startX = (w + band * 2) * progress - band
            val brush = Brush.linearGradient(
                colors = colors,
                start = Offset(startX, 0f),
                end = Offset(startX + band, h * 0.35f),
                tileMode = TileMode.Clamp,
            )
            drawRect(brush = brush, blendMode = BlendMode.SrcAtop)
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemePaletteSheet(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AtyThemeState.syncDynamicColors(context)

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
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = AtyPalette.Accent,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "炫酷特效 & 主题工坊",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = AtyPalette.TextPrimary,
                        )
                        Text(
                            text = "AGSL GPU 着色器 · 液态玻璃 · 霓虹流光",
                            fontSize = 11.sp,
                            color = AtyPalette.TextMuted,
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = AtyPalette.TextMuted)
                }
            }

            // 1. Live GPU Shader Background Picker (7 Presets from HypnoticCanvas & Shady)
            Text(
                text = "GPU 动态特效背景（实时切换）",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AtyPalette.TextSecondary,
            )

            val shaderRows = AtyShaderPreset.entries.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shaderRows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { sp ->
                            val selected = AtyThemeState.shaderPreset == sp
                            val cardShape = RoundedCornerShape(15.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clip(cardShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = sp.previewColors.map { it.copy(alpha = if (selected) 0.92f else 0.52f) }
                                        )
                                    )
                                    .border(
                                        width = if (selected) 1.75.dp else 1.dp,
                                        color = if (selected) Color.White.copy(alpha = 0.9f) else AtyPalette.Hairline,
                                        shape = cardShape,
                                    )
                                    .atyNeonGlowTrail(
                                        shape = cardShape,
                                        primaryColor = sp.previewColors.first(),
                                        secondaryColor = sp.previewColors.last(),
                                        enabled = selected,
                                        strokeWidth = 1.5.dp,
                                        blurRadius = 6.dp,
                                    )
                                    .clickable { AtyThemeState.applyShaderPreset(sp) }
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = sp.label,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                        Text(
                                            text = sp.subtitle,
                                            fontSize = 10.5.sp,
                                            color = Color.White.copy(alpha = 0.82f),
                                        )
                                    }
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.25f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 2. FX Layer Toggles (Prismal Liquid Glass / ShadowGlow Neon Trail / Particle Field)
            Surface(
                color = AtyPalette.SurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, AtyPalette.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    FxToggleRow(
                        icon = Icons.Rounded.BlurOn,
                        title = "液态玻璃质感（Prismal）",
                        subtitle = "卡片通透折射 + 45° 高光切边",
                        checked = AtyThemeState.fxLiquidGlass,
                        onCheckedChange = { AtyThemeState.applyLiquidGlass(it) },
                    )
                    GlassHairline()
                    FxToggleRow(
                        icon = Icons.Rounded.Bolt,
                        title = "霓虹流光边框（ShadowGlow）",
                        subtitle = "输入栏、导航栏与运行卡片环绕光束",
                        checked = AtyThemeState.fxNeonGlow,
                        onCheckedChange = { AtyThemeState.applyNeonGlow(it) },
                    )
                    GlassHairline()
                    FxToggleRow(
                        icon = Icons.Rounded.Grain,
                        title = "悬浮星尘粒子场",
                        subtitle = "柔和漂浮光晕粒子覆盖背景",
                        checked = AtyThemeState.fxParticles,
                        onCheckedChange = { AtyThemeState.applyParticles(it) },
                    )
                }
            }

            // 3. Light / Dark switcher
            Surface(
                color = AtyPalette.SurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AtyPalette.Hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        true to ("深邃暗夜 · 推荐" to Icons.Rounded.DarkMode),
                        false to ("轻盈瓷白" to Icons.Rounded.LightMode),
                    ).forEach { (darkOpt, meta) ->
                        val selected = AtyThemeState.isDark == darkOpt
                        Surface(
                            onClick = { AtyThemeState.applyDarkMode(darkOpt) },
                            color = if (selected) AtyPalette.Accent.copy(alpha = if (AtyPalette.isDark) 0.24f else 0.14f) else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                            border = if (selected) BorderStroke(1.dp, AtyPalette.Accent.copy(alpha = 0.65f)) else null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    meta.second,
                                    contentDescription = null,
                                    tint = if (selected) AtyPalette.Accent else AtyPalette.TextMuted,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = meta.first,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) AtyPalette.TextPrimary else AtyPalette.TextMuted,
                                )
                            }
                        }
                    }
                }
            }

            // 4. 8 Multi-Spectrum Theme Swatches (4 rows x 2 columns)
            Text(
                text = "霓虹光晕配色（同步驱动着色器与气泡渐变）",
                fontSize = 12.sp,
                color = AtyPalette.TextMuted,
            )

            val rows = AtyThemePreset.entries.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowPresets.forEach { item ->
                            val selected = AtyThemeState.preset == item
                            val swatchColor = if (item == AtyThemePreset.DYNAMIC_YOU) {
                                if (AtyThemeState.isDark) AtyThemeState.dynamicDarkAccent else AtyThemeState.dynamicLightAccent
                            } else {
                                if (AtyThemeState.isDark) item.darkAccent else item.lightAccent
                            }
                            Surface(
                                onClick = { AtyThemeState.applyPreset(item) },
                                color = if (selected) swatchColor.copy(alpha = 0.18f) else AtyPalette.SurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) swatchColor else AtyPalette.Hairline,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(listOf(swatchColor, item.secondaryAccent))
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = item.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = AtyPalette.TextPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun FxToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) AtyPalette.Accent else AtyPalette.TextMuted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = AtyPalette.TextPrimary,
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AtyPalette.TextMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AtyPalette.Accent,
                uncheckedThumbColor = AtyPalette.TextMuted,
                uncheckedTrackColor = AtyPalette.Surface,
            ),
        )
    }
}

/**
 * Full-screen GPU AGSL Shader + Adaptive Contrast Scrim + Starlight Particle Field backdrop.
 */
@Composable
internal fun AmbientObsidianBackdrop(
    glowColor: Color,
    modifier: Modifier = Modifier,
) {
    val animatedGlow by animateColorAsState(
        targetValue = glowColor,
        animationSpec = tween(durationMillis = 480),
        label = "ambientGlow",
    )
    val isDark = AtyPalette.isDark
    val shaderPreset = AtyThemeState.shaderPreset

    Box(modifier = modifier.fillMaxSize()) {
        AtyLiveShaderCanvas(
            preset = shaderPreset,
            colorA = animatedGlow,
            colorB = AtyPalette.AccentSecondary,
            colorC = AtyPalette.AccentTertiary,
            isDark = isDark,
            modifier = Modifier.fillMaxSize(),
        )
        // Subtle legibility scrim so text & cards pop cleanly over vivid shaders
        if (shaderPreset != AtyShaderPreset.MINIMAL_CLEAN) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = if (isDark) {
                                listOf(
                                    Color(0x3D060914),
                                    Color(0x5A060914),
                                    Color(0x6E060914),
                                )
                            } else {
                                listOf(
                                    Color(0x45FFFFFF),
                                    Color(0x5CFFFFFF),
                                    Color(0x6EFFFFFF),
                                )
                            }
                        )
                    )
            )
        }
        if (AtyThemeState.fxParticles && shaderPreset != AtyShaderPreset.MINIMAL_CLEAN) {
            AmbientStarlightOverlay(
                colorA = animatedGlow,
                colorB = AtyPalette.AccentSecondary,
                isDark = isDark,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Animated holographic orbital brand emblem with dual counter-rotating plasma rings & pulsing star core.
 */
@Composable
internal fun AtyBrandEmblem(
    accentColor: Color = AtyPalette.Accent,
    size: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    val secondary = AtyPalette.AccentSecondary
    val tertiary = AtyPalette.AccentTertiary
    val sparkColor = if (AtyPalette.isDark) Color.White else AtyPalette.TextPrimary
    val animateFx = AtyThemeState.fxNeonGlow || AtyThemeState.shaderPreset != AtyShaderPreset.MINIMAL_CLEAN

    val transition = rememberInfiniteTransition(label = "emblemOrbit")
    val orbitDeg by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "emblemDeg",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "emblemPulse",
    )

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val cx = w / 2f
        val cy = this.size.height / 2f
        val r = w * 0.42f

        // Ambient neon plasma aura behind emblem
        if (animateFx) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.42f * pulse),
                        secondary.copy(alpha = 0.16f * pulse),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = w * 0.62f,
                ),
                radius = w * 0.62f,
                center = Offset(cx, cy),
            )
        }

        // Outer rotating spectrum orbital ring
        rotate(degrees = if (animateFx) orbitDeg else 0f, pivot = Offset(cx, cy)) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        accentColor,
                        secondary,
                        tertiary.copy(alpha = 0.35f),
                        Color.Transparent,
                        accentColor,
                    )
                ),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = w * 0.085f, cap = StrokeCap.Round),
            )
        }

        // Inner counter-rotating subtle accent ring
        rotate(degrees = if (animateFx) -orbitDeg * 1.4f else 45f, pivot = Offset(cx, cy)) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        secondary.copy(alpha = 0.72f),
                        Color.Transparent,
                        accentColor.copy(alpha = 0.55f),
                    )
                ),
                radius = r * 0.70f,
                center = Offset(cx, cy),
                style = Stroke(width = w * 0.045f, cap = StrokeCap.Round),
            )
        }

        // Crisp 4-point star core
        val s = w * 0.23f * (if (animateFx) (0.94f + 0.08f * pulse) else 1f)
        val inner = s * 0.28f
        val path = Path().apply {
            moveTo(cx, cy - s)
            quadraticTo(cx, cy - inner, cx + s, cy)
            quadraticTo(cx + inner, cy, cx, cy + s)
            quadraticTo(cx, cy + inner, cx - s, cy)
            quadraticTo(cx - inner, cy, cx, cy - s)
            close()
        }
        drawPath(path = path, color = sparkColor)
    }
}

@Composable
internal fun AtySparkGlyph(
    color: Color = AtyPalette.Accent,
    size: Dp = 13.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val s = this.size.width * 0.46f
        val inner = s * 0.28f
        val path = Path().apply {
            moveTo(cx, cy - s)
            quadraticTo(cx, cy - inner, cx + s, cy)
            quadraticTo(cx + inner, cy, cx, cy + s)
            quadraticTo(cx, cy + inner, cx - s, cy)
            quadraticTo(cx - inner, cy, cx, cy - s)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    containerColor: Color = AtyPalette.Surface,
    neonTrail: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val elev = if (AtyPalette.isDark) 0.dp else 3.dp
    Surface(
        color = containerColor,
        shape = shape,
        shadowElevation = elev,
        border = if (AtyThemeState.fxLiquidGlass) null else BorderStroke(1.dp, AtyPalette.Hairline),
        modifier = modifier
            .fillMaxWidth()
            .atyLiquidGlassRim(cornerRadius = cornerRadius)
            .atyNeonGlowTrail(shape = shape, enabled = neonTrail),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content,
        )
    }
}

internal data class DockTabItem(
    val label: String,
    val icon: ImageVector,
)

@Composable
internal fun FloatingGlassDock(
    items: List<DockTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockShape = RoundedCornerShape(30.dp)
    val dockBg = if (AtyPalette.isDark) Color(0xCC0E1322) else Color(0xDCFFFFFF)
    val activeTint = Color.White
    val inactiveTint = AtyPalette.TextMuted

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .shadow(
                    elevation = if (AtyPalette.isDark) 16.dp else 14.dp,
                    shape = dockShape,
                    ambientColor = AtyPalette.Accent.copy(alpha = 0.45f),
                    spotColor = AtyPalette.AccentSecondary.copy(alpha = 0.45f),
                    clip = false,
                )
                .clip(dockShape)
                .background(dockBg)
                .atyLiquidGlassRim(cornerRadius = 30.dp)
                .atyNeonGlowTrail(
                    shape = dockShape,
                    strokeWidth = 1.4.dp,
                    blurRadius = 9.dp,
                    trailFraction = 0.22f,
                    durationMillis = 3600,
                )
                .padding(horizontal = 5.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, item ->
                val selected = idx == selectedIndex
                val tintColor by animateColorAsState(
                    targetValue = if (selected) activeTint else inactiveTint,
                    animationSpec = tween(200),
                    label = "dockTint",
                )
                val pillShape = RoundedCornerShape(24.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .atyBreathingHalo(
                            color = AtyPalette.Accent,
                            cornerRadius = 24.dp,
                            blurRadius = 12.dp,
                            enabled = selected,
                        )
                        .clip(pillShape)
                        .then(
                            if (selected) {
                                Modifier.background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            AtyPalette.Accent,
                                            AtyPalette.AccentSecondary,
                                        )
                                    )
                                )
                            } else {
                                Modifier.background(Color.Transparent)
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tintColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = item.label,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = tintColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FloatingSplitIslandDock(
    items: List<DockTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    fabIcon: ImageVector,
    fabContentDescription: String,
    fabAccentPrimary: Color = AtyPalette.Accent,
    fabAccentSecondary: Color = AtyPalette.AccentSecondary,
    onFabClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockShape = RoundedCornerShape(31.dp)
    val dockBg = if (AtyPalette.isDark) Color(0xD40D1221) else Color(0xE6FFFFFF)
    val activeTint = Color.White
    val inactiveTint = AtyPalette.TextMuted

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Compact 3-Tab Liquid Glass Capsule
        Row(
            modifier = Modifier
                .weight(1f)
                .height(62.dp)
                .shadow(
                    elevation = if (AtyPalette.isDark) 16.dp else 14.dp,
                    shape = dockShape,
                    ambientColor = AtyPalette.Accent.copy(alpha = 0.42f),
                    spotColor = AtyPalette.AccentSecondary.copy(alpha = 0.42f),
                    clip = false,
                )
                .clip(dockShape)
                .background(dockBg)
                .atyLiquidGlassRim(cornerRadius = 31.dp)
                .atyNeonGlowTrail(
                    shape = dockShape,
                    strokeWidth = 1.35.dp,
                    blurRadius = 8.dp,
                    trailFraction = 0.22f,
                    durationMillis = 3800,
                )
                .padding(horizontal = 5.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, item ->
                val selected = idx == selectedIndex
                val tintColor by animateColorAsState(
                    targetValue = if (selected) activeTint else inactiveTint,
                    animationSpec = tween(200),
                    label = "splitDockTint",
                )
                val pillShape = RoundedCornerShape(26.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .atyBreathingHalo(
                            color = AtyPalette.Accent,
                            cornerRadius = 26.dp,
                            blurRadius = 11.dp,
                            enabled = selected,
                        )
                        .clip(pillShape)
                        .then(
                            if (selected) {
                                Modifier.background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            AtyPalette.Accent,
                                            AtyPalette.AccentSecondary,
                                        )
                                    )
                                )
                            } else {
                                Modifier.background(Color.Transparent)
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tintColor,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = item.label,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = tintColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Right: Independent Contextual Glowing Primary FAB (Thumb-Zone Ergonomic Anchor)
        Box(
            modifier = Modifier
                .size(62.dp)
                .atyBreathingHalo(
                    color = fabAccentPrimary,
                    cornerRadius = 31.dp,
                    blurRadius = 18.dp,
                )
                .shadow(
                    elevation = 14.dp,
                    shape = CircleShape,
                    ambientColor = fabAccentPrimary.copy(alpha = 0.6f),
                    spotColor = fabAccentSecondary.copy(alpha = 0.6f),
                    clip = false,
                )
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(fabAccentPrimary, fabAccentSecondary)
                    )
                )
                .atyLiquidGlassRim(
                    cornerRadius = 31.dp,
                    accentColor = Color.White,
                    secondaryColor = fabAccentPrimary,
                )
                .atyNeonGlowTrail(
                    shape = CircleShape,
                    primaryColor = Color.White,
                    secondaryColor = fabAccentPrimary,
                    strokeWidth = 1.6.dp,
                    blurRadius = 8.dp,
                    trailFraction = 0.28f,
                    durationMillis = 2800,
                )
                .clickable(onClick = onFabClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = fabIcon,
                contentDescription = fabContentDescription,
                tint = Color.White,
                modifier = Modifier.size(27.dp),
            )
        }
    }
}

/**
 * iOS Control Center / Nothing OS style modular Bento Grid toggle tile.
 */
@Composable
internal fun BentoToggleTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activePrimary: Color = AtyPalette.Accent,
    activeSecondary: Color = AtyPalette.AccentSecondary,
    trailingBadge: String = "",
) {
    val shape = RoundedCornerShape(22.dp)
    val bgBrush = if (active) {
        Brush.linearGradient(
            colors = if (AtyPalette.isDark) {
                listOf(
                    activePrimary.copy(alpha = 0.30f),
                    activeSecondary.copy(alpha = 0.16f),
                )
            } else {
                listOf(
                    activePrimary.copy(alpha = 0.20f),
                    activeSecondary.copy(alpha = 0.10f),
                )
            }
        )
    } else {
        Brush.linearGradient(
            colors = listOf(AtyPalette.Surface, AtyPalette.Surface)
        )
    }

    Box(
        modifier = modifier
            .height(106.dp)
            .clip(shape)
            .background(bgBrush)
            .border(
                width = if (active) 1.3.dp else 1.dp,
                color = if (active) activePrimary.copy(alpha = 0.65f) else AtyPalette.Hairline,
                shape = shape,
            )
            .atyLiquidGlassRim(
                cornerRadius = 22.dp,
                accentColor = if (active) activePrimary else AtyPalette.Accent,
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) {
                                Brush.linearGradient(listOf(activePrimary, activeSecondary))
                            } else {
                                Brush.linearGradient(listOf(AtyPalette.SurfaceElevated, AtyPalette.SurfaceElevated))
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (active) Color.White else AtyPalette.TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
                if (trailingBadge.isNotBlank()) {
                    Surface(
                        color = if (active) activePrimary.copy(alpha = 0.24f) else AtyPalette.SurfaceElevated,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = trailingBadge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) activePrimary else AtyPalette.TextMuted,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (active) activePrimary else AtyPalette.HairlineStrong),
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AtyPalette.TextPrimary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) activePrimary else AtyPalette.TextMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EnginePickerSheet(
    activeEngine: String,
    hostLabel: String,
    connected: Boolean,
    onSelectEngine: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "切换 AI 引擎",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = AtyPalette.TextPrimary,
                    )
                    Text(
                        text = if (connected) "已连接 · $hostLabel" else hostLabel,
                        fontSize = 11.5.sp,
                        color = if (connected) AtyPalette.Success else AtyPalette.TextMuted,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = AtyPalette.TextMuted)
                }
            }

            listOf(
                Triple("antigravity", "✦ Antigravity", "主力桌面代理 · 支持手机远程操控、多模态与实时额度监控"),
                Triple("codex", "⌘ Codex", "OpenAI Codex Desktop · 与电脑端侧边栏实时双向同步"),
            ).forEach { (engId, title, desc) ->
                val selected = activeEngine == engId
                val cardShape = RoundedCornerShape(18.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(
                            if (selected) {
                                Brush.linearGradient(
                                    listOf(
                                        AtyPalette.Accent.copy(alpha = 0.24f),
                                        AtyPalette.AccentSecondary.copy(alpha = 0.14f),
                                    )
                                )
                            } else {
                                Brush.linearGradient(listOf(AtyPalette.SurfaceElevated, AtyPalette.SurfaceElevated))
                            }
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) AtyPalette.Accent else AtyPalette.Hairline,
                            shape = cardShape,
                        )
                        .atyNeonGlowTrail(
                            shape = cardShape,
                            enabled = selected,
                            strokeWidth = 1.4.dp,
                            blurRadius = 7.dp,
                        )
                        .clickable {
                            onSelectEngine(engId)
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) AtyPalette.Accent else AtyPalette.TextPrimary,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = desc,
                                fontSize = 12.sp,
                                color = AtyPalette.TextSecondary,
                                lineHeight = 17.sp,
                            )
                        }
                        if (selected) {
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(listOf(AtyPalette.Accent, AtyPalette.AccentSecondary))
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun GlassHairline(modifier: Modifier = Modifier) {
    HorizontalDivider(
        thickness = 0.75.dp,
        color = AtyPalette.HairlineSubtle,
        modifier = modifier,
    )
}
