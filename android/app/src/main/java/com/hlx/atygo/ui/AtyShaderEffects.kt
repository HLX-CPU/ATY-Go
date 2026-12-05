package com.hlx.atygo.ui

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.PathMeasure
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Open-source GPU AGSL Shader & Visual FX Engine distilled from:
 * - mikepenz/HypnoticCanvas (SpectralAurora, MeshGradient, BlackCherryCosmos, GoldenMagma, IceReflection)
 * - drinkthestars/shady (WarpSpeedShader)
 * - styropyr0/PrismalAGSL (Liquid Glass 45° directional specular rim & frosted sheen)
 * - StarkDroid/compose-ShadowGlow (PathMeasure + BlurMaskFilter animated neon light-trail border)
 */
internal enum class AtyShaderPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val previewColors: List<Color>,
) {
    SPECTRAL_AURORA(
        id = "spectral_aurora",
        label = "极光光谱",
        subtitle = "流光丝带",
        previewColors = listOf(Color(0xFF06B6D4), Color(0xFF6366F1), Color(0xFFEC4899)),
    ),
    MESH_AURORA(
        id = "mesh_aurora",
        label = "流体网格",
        subtitle = "3D 噪点云",
        previewColors = listOf(Color(0xFF14B8A6), Color(0xFF3B82F6), Color(0xFF8B5CF6)),
    ),
    COSMOS_NEBULA(
        id = "cosmos_nebula",
        label = "深空星云",
        subtitle = "星际星尘",
        previewColors = listOf(Color(0xFF0F172A), Color(0xFF7C3AED), Color(0xFFF43F5E)),
    ),
    WARP_STARFIELD(
        id = "warp_starfield",
        label = "星际跃迁",
        subtitle = "光速星轨",
        previewColors = listOf(Color(0xFF020617), Color(0xFF0EA5E9), Color(0xFF38BDF8)),
    ),
    LIQUID_MAGMA(
        id = "liquid_magma",
        label = "液态流金",
        subtitle = "丝绸流体",
        previewColors = listOf(Color(0xFF1C100B), Color(0xFFEA580C), Color(0xFFFBBF24)),
    ),
    ICE_CRYSTAL(
        id = "ice_crystal",
        label = "冰晶极光",
        subtitle = "冷光折射",
        previewColors = listOf(Color(0xFF082F49), Color(0xFF22D3EE), Color(0xFFA5F3FC)),
    ),
    MINIMAL_CLEAN(
        id = "minimal_clean",
        label = "极简静谧",
        subtitle = "低耗静态",
        previewColors = listOf(Color(0xFF18181B), Color(0xFF27272A), Color(0xFF3F3F46)),
    );

    companion object {
        fun fromId(id: String): AtyShaderPreset = entries.firstOrNull { it.id == id } ?: SPECTRAL_AURORA
    }
}

// ==================== Hardware AGSL Runtime Shaders (API 33+) ====================

private const val AGSL_SPECTRAL_AURORA = """
uniform float uTime;
uniform float2 uResolution;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;
uniform float uIsDark;

half4 main(float2 p) {
    float2 uv = p / max(uResolution, float2(1.0));
    half3 baseTop = uIsDark > 0.5 ? half3(0.024, 0.030, 0.075) : half3(0.92, 0.96, 0.99);
    half3 baseBot = uIsDark > 0.5 ? half3(0.035, 0.045, 0.105) : half3(0.95, 0.93, 0.99);
    half3 col = mix(baseTop, baseBot, uv.y);

    float wave = 0.5 + 0.25 * sin(uv.x * 6.5 + uTime * 0.55) + 0.14 * sin(uv.x * 13.0 - uTime * 0.35);
    float energy = 0.25 + 0.75 * exp(-pow((uv.x - (0.35 + 0.25 * sin(uTime * 0.25))) * 3.0, 2.0));

    for (int i = 0; i < 4; i++) {
        float layer = float(i);
        float center = 0.36 + (wave - 0.5) * 0.22 + sin(uv.x * 4.2 + uTime * 0.65 + layer * 0.85) * 0.11;
        center += (layer - 1.5) * 0.085;
        float dist = abs(uv.y - center);
        float core = exp(-dist / (0.016 + energy * 0.022));
        float bloom = exp(-dist / (0.11 + energy * 0.10));
        float t = fract(uv.x * 0.65 + layer * 0.24 + uTime * 0.04);
        half3 tint = t < 0.5
            ? mix(half3(uColorA), half3(uColorB), t * 2.0)
            : mix(half3(uColorB), half3(uColorC), (t - 0.5) * 2.0);
        float strength = uIsDark > 0.5 ? 1.0 : 0.42;
        col += tint * (core * 0.38 + bloom * 0.16) * (0.45 + energy * 0.55) * strength;
    }

    float bottomGlow = exp(-abs(uv.y - 0.86) * 7.5) * (uIsDark > 0.5 ? 0.16 : 0.09);
    col += mix(half3(uColorA), half3(uColorC), uv.x) * bottomGlow;
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

private const val AGSL_MESH_AURORA = """
uniform float uTime;
uniform float2 uResolution;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;
uniform float uIsDark;

float4 permute(float4 x) { return mod(((x * 34.0) + 1.0) * x, 289.0); }
float4 taylorInvSqrt(float4 r) { return 1.79284291400159 - 0.85373472095314 * r; }

float snoise(float3 v) {
    const float2 C = float2(1.0 / 6.0, 1.0 / 3.0);
    const float4 D = float4(0.0, 0.5, 1.0, 2.0);
    float3 i = floor(v + dot(v, C.yyy));
    float3 x0 = v - i + dot(i, C.xxx);
    float3 g = step(x0.yzx, x0.xyz);
    float3 l = 1.0 - g;
    float3 i1 = min(g.xyz, l.zxy);
    float3 i2 = max(g.xyz, l.zxy);
    float3 x1 = x0 - i1 + C.xxx;
    float3 x2 = x0 - i2 + C.yyy;
    float3 x3 = x0 - D.yyy;
    i = mod(i, 289.0);
    float4 p = permute(permute(permute(
        i.z + float4(0.0, i1.z, i2.z, 1.0))
        + i.y + float4(0.0, i1.y, i2.y, 1.0))
        + i.x + float4(0.0, i1.x, i2.x, 1.0));
    float n_ = 1.0 / 7.0;
    float3 ns = n_ * D.wyz - D.xzx;
    float4 j = p - 49.0 * floor(p * ns.z * ns.z);
    float4 x_ = floor(j * ns.z);
    float4 y_ = floor(j - 7.0 * x_);
    float4 x = x_ * ns.x + ns.yyyy;
    float4 y = y_ * ns.x + ns.yyyy;
    float4 h = 1.0 - abs(x) - abs(y);
    float4 b0 = float4(x.xy, y.xy);
    float4 b1 = float4(x.zw, y.zw);
    float4 s0 = floor(b0) * 2.0 + 1.0;
    float4 s1 = floor(b1) * 2.0 + 1.0;
    float4 sh = -step(h, float4(0.0));
    float4 a0 = b0.xzyw + s0.xzyw * sh.xxyy;
    float4 a1 = b1.xzyw + s1.xzyw * sh.zzww;
    float3 p0 = float3(a0.xy, h.x);
    float3 p1 = float3(a0.zw, h.y);
    float3 p2 = float3(a1.xy, h.z);
    float3 p3 = float3(a1.zw, h.w);
    float4 norm = taylorInvSqrt(float4(dot(p0,p0), dot(p1,p1), dot(p2,p2), dot(p3,p3)));
    p0 *= norm.x; p1 *= norm.y; p2 *= norm.z; p3 *= norm.w;
    float4 m = max(0.6 - float4(dot(x0,x0), dot(x1,x1), dot(x2,x2), dot(x3,x3)), 0.0);
    m = m * m;
    return 42.0 * dot(m * m, float4(dot(p0,x0), dot(p1,x1), dot(p2,x2), dot(p3,x3)));
}

half4 main(float2 fragCoord) {
    float mr = max(min(uResolution.x, uResolution.y), 1.0);
    float2 uv = (fragCoord * 1.7 - uResolution.xy) / mr;
    float2 base = uv * 0.55;
    float t = uTime * 0.28;

    half3 bg = uIsDark > 0.5 ? half3(0.035, 0.042, 0.082) : half3(0.94, 0.96, 0.99);
    float n1 = smoothstep(0.02, 0.65, snoise(float3(base.x * 0.6 + t * 0.35, base.y * 0.9, t * 0.4 + 1.0)));
    float n2 = smoothstep(0.02, 0.72, snoise(float3(base.x * 0.5 - t * 0.25, base.y * 0.8 + 0.4, t * 0.35 + 5.0)));
    float n3 = smoothstep(0.05, 0.78, snoise(float3(base.x * 0.7, base.y * 0.7 - t * 0.3, t * 0.45 + 9.0)));

    float weight = uIsDark > 0.5 ? 0.58 : 0.26;
    half3 col = mix(bg, half3(uColorA), n1 * weight);
    col = mix(col, half3(uColorB), n2 * weight * 0.95);
    col = mix(col, half3(uColorC), n3 * weight * 0.80);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

private const val AGSL_COSMOS_NEBULA = """
uniform float uTime;
uniform float2 uResolution;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;
uniform float uIsDark;

float field(float3 p) {
    float accum = 0.0;
    float prev = 0.0;
    float tw = 0.0;
    for (int i = 0; i < 6; i++) {
        float mag = max(dot(p, p), 0.08);
        p = abs(p) / mag + float3(-0.5, -0.78 + 0.08 * sin(uTime * 0.25), -1.1 + 0.22 * cos(uTime * 0.18));
        float w = exp(-float(i) / 6.0);
        accum += w * exp(-6.5 * pow(abs(mag - prev), 2.1));
        tw += w;
        prev = mag;
    }
    return max(0.0, 4.8 * accum / max(tw, 0.001) - 0.68);
}

half4 main(float2 fragCoord) {
    float2 uv = (2.0 * fragCoord - uResolution) / max(uResolution.x, uResolution.y);
    float a = uTime * 0.045;
    float c = cos(a), s = sin(a);
    float2 ruv = float2(c * uv.x - s * uv.y, s * uv.x + c * uv.y);

    float3 p = float3(ruv * 1.15, 0.35 + uTime * 0.03);
    float3 p2 = float3(ruv * 1.85 + float2(0.3, -0.2), -0.4 + uTime * 0.02);
    float f1 = field(p);
    float f2 = field(p2);

    half3 darkBase = half3(0.022, 0.025, 0.062);
    half3 lightBase = half3(0.93, 0.94, 0.99);
    half3 base = uIsDark > 0.5 ? darkBase : lightBase;

    half3 nebula = half3(uColorA) * pow(f1, 1.35) * 0.42
                 + half3(uColorB) * pow(f2, 1.45) * 0.38
                 + half3(uColorC) * (f1 * f2) * 0.28;
    float factor = uIsDark > 0.5 ? 1.0 : 0.38;
    half3 col = uIsDark > 0.5 ? (base + nebula * factor) : mix(base, base * 0.85 + nebula, 0.55);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

private const val AGSL_WARP_STARFIELD = """
uniform float uTime;
uniform float2 uResolution;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;
uniform float uIsDark;

half4 main(float2 fragCoord) {
    float2 uv = (fragCoord / max(uResolution, float2(1.0))) * 2.0 - 1.0;
    uv.x *= uResolution.x / max(uResolution.y, 1.0);
    float t = uTime * 1.8;
    float s = 0.0;
    float v = 0.0;
    float3 acc = float3(0.0);
    float3 init = float3(sin(t * 0.14) * 0.28, 0.25 - cos(t * 0.19) * 0.24, t * 0.045);

    for (int r = 0; r < 34; r++) {
        float3 p = init + s * float3(uv * 0.65, 0.06);
        p.z = fract(p.z);
        for (int i = 0; i < 6; i++) {
            p = abs(p * 1.98) / max(dot(p, p), 0.08) - 0.88;
        }
        v += pow(dot(p, p), 0.65) * 0.055;
        float blend = clamp(s * 0.9, 0.0, 1.0);
        float3 tint = mix(uColorA, mix(uColorB, uColorC, blend), blend);
        acc += tint * v * 0.00145;
        s += 0.032;
    }

    half3 base = uIsDark > 0.5 ? half3(0.020, 0.026, 0.060) : half3(0.92, 0.95, 0.99);
    half3 glow = half3(clamp(acc, 0.0, 1.0));
    half3 col = uIsDark > 0.5 ? (base + glow * 0.85) : mix(base, base * 0.86 + glow, 0.45);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

private const val AGSL_LIQUID_MAGMA = """
uniform float uTime;
uniform float2 uResolution;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;
uniform float uIsDark;

float hash21(float2 p) {
    return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453123);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = rot * p * 2.05 + float2(13.2, 7.8);
        a *= 0.52;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float mr = max(min(uResolution.x, uResolution.y), 1.0);
    float2 st = (fragCoord * 2.0 - uResolution) / mr * 1.1;
    float t = uTime * 0.24;

    float2 q = float2(fbm(st + float2(0.0, t)), fbm(st + float2(5.2, 1.3 - t * 0.7)));
    float2 r = float2(fbm(st + 2.2 * q + float2(1.7, 9.2) + 0.35 * t), fbm(st + 2.2 * q + float2(8.3, 2.8) - 0.28 * t));
    float f = fbm(st + 1.8 * r);

    half3 darkBase = half3(0.045, 0.025, 0.032);
    half3 lightBase = half3(0.98, 0.95, 0.92);
    half3 c1 = mix(half3(uColorA), half3(uColorB), smoothstep(0.2, 0.75, f));
    half3 c2 = mix(c1, half3(uColorC), smoothstep(0.45, 0.95, length(q)));

    float ridge = pow(clamp(f, 0.0, 1.0), 1.9);
    half3 col = uIsDark > 0.5
        ? mix(darkBase, c2, ridge * 0.88)
        : mix(lightBase, c2, ridge * 0.34);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

private const val AGSL_ICE_CRYSTAL = """
uniform float uTime;
uniform float2 uResolution;
uniform float3 uColorA;
uniform float3 uColorB;
uniform float3 uColorC;
uniform float uIsDark;

float hash21(float2 p) { return fract(sin(dot(p, float2(-0.82, -0.84))) * 4757.153); }

float noise(float2 st) {
    float2 i = floor(st);
    float2 f = smoothstep(float2(0.0), float2(1.0), fract(st));
    return mix(
        mix(hash21(i), hash21(i + float2(1.0, 0.0)), f.x),
        mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), f.x),
        f.y
    );
}

half4 main(float2 fragCoord) {
    float mr = max(min(uResolution.x, uResolution.y), 1.0);
    float2 st = (fragCoord * 2.0 - uResolution) / mr * 0.65;
    float2 coord = st * 1.4;
    float t = uTime * 0.32;
    for (int i = 0; i < 3; i++) {
        float l = length(coord);
        coord.x += sin(coord.y + t) * 0.95;
        coord.y += cos(coord.x + t + cos(l)) * 0.65;
    }
    float shimmer = 0.5 + 0.5 * cos(length(coord) * 2.2 - t * 1.5);
    float frost = noise(st * 4.5 + coord * 0.35);

    half3 base = uIsDark > 0.5 ? half3(0.025, 0.055, 0.095) : half3(0.92, 0.97, 1.00);
    half3 crystal = mix(half3(uColorA), half3(uColorB), shimmer);
    crystal = mix(crystal, half3(uColorC), frost * 0.55);

    float mixAmt = uIsDark > 0.5 ? (0.35 + shimmer * 0.45) : (0.14 + shimmer * 0.20);
    half3 col = mix(base, crystal, mixAmt);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

private fun agslSourceFor(preset: AtyShaderPreset): String? = when (preset) {
    AtyShaderPreset.SPECTRAL_AURORA -> AGSL_SPECTRAL_AURORA
    AtyShaderPreset.MESH_AURORA -> AGSL_MESH_AURORA
    AtyShaderPreset.COSMOS_NEBULA -> AGSL_COSMOS_NEBULA
    AtyShaderPreset.WARP_STARFIELD -> AGSL_WARP_STARFIELD
    AtyShaderPreset.LIQUID_MAGMA -> AGSL_LIQUID_MAGMA
    AtyShaderPreset.ICE_CRYSTAL -> AGSL_ICE_CRYSTAL
    AtyShaderPreset.MINIMAL_CLEAN -> null
}

/**
 * Fullscreen live GPU shader canvas (Android 13+ AGSL RuntimeShader; silky Canvas fallback on Android 11-12).
 */
@Composable
internal fun AtyLiveShaderCanvas(
    preset: AtyShaderPreset,
    colorA: Color,
    colorB: Color,
    colorC: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val agsl = remember(preset) { agslSourceFor(preset) }
    if (agsl == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(AtyPalette.Canvas)
                .background(
                    Brush.radialGradient(
                        colors = listOf(colorA.copy(alpha = if (isDark) 0.16f else 0.10f), Color.Transparent),
                        center = Offset(540f, 0f),
                        radius = 980f,
                    )
                )
        )
        return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslShaderCanvasApi33(
            agsl = agsl,
            colorA = colorA,
            colorB = colorB,
            colorC = colorC,
            isDark = isDark,
            modifier = modifier,
        )
    } else {
        FallbackAuroraCanvas(
            colorA = colorA,
            colorB = colorB,
            colorC = colorC,
            isDark = isDark,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslShaderCanvasApi33(
    agsl: String,
    colorA: Color,
    colorB: Color,
    colorC: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val runtimeShader = remember(agsl) {
        runCatching { RuntimeShader(agsl) }.getOrNull()
    }
    if (runtimeShader == null) {
        FallbackAuroraCanvas(colorA, colorB, colorC, isDark, modifier)
        return
    }

    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(agsl) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSec = ((now - startNanos) / 1_000_000_000f) % 3600f
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        runtimeShader.setFloatUniform("uTime", timeSec)
        runtimeShader.setFloatUniform("uResolution", w, h)
        runtimeShader.setFloatUniform("uColorA", colorA.red, colorA.green, colorA.blue)
        runtimeShader.setFloatUniform("uColorB", colorB.red, colorB.green, colorB.blue)
        runtimeShader.setFloatUniform("uColorC", colorC.red, colorC.green, colorC.blue)
        runtimeShader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
        drawRect(brush = ShaderBrush(runtimeShader))
    }
}

@Composable
private fun FallbackAuroraCanvas(
    colorA: Color,
    colorB: Color,
    colorC: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "fallbackAurora")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auroraPhase",
    )
    val base = if (isDark) Color(0xFF0A0D18) else Color(0xFFF2F6FA)
    val orbAlpha = if (isDark) 0.32f else 0.18f

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(base)
        val cx1 = size.width * (0.25f + 0.25f * sin(phase))
        val cy1 = size.height * (0.22f + 0.12f * cos(phase * 0.7f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colorA.copy(alpha = orbAlpha), Color.Transparent),
                center = Offset(cx1, cy1),
                radius = size.maxDimension * 0.58f,
            ),
            radius = size.maxDimension * 0.58f,
            center = Offset(cx1, cy1),
        )
        val cx2 = size.width * (0.78f + 0.20f * cos(phase * 0.9f))
        val cy2 = size.height * (0.58f + 0.16f * sin(phase * 0.8f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colorB.copy(alpha = orbAlpha * 0.9f), Color.Transparent),
                center = Offset(cx2, cy2),
                radius = size.maxDimension * 0.54f,
            ),
            radius = size.maxDimension * 0.54f,
            center = Offset(cx2, cy2),
        )
        val cx3 = size.width * (0.45f + 0.28f * sin(phase * 1.1f + 1.5f))
        val cy3 = size.height * (0.85f + 0.08f * cos(phase))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colorC.copy(alpha = orbAlpha * 0.75f), Color.Transparent),
                center = Offset(cx3, cy3),
                radius = size.maxDimension * 0.48f,
            ),
            radius = size.maxDimension * 0.48f,
            center = Offset(cx3, cy3),
        )
    }
}

// ==================== Ambient Starlight Particle Field ====================

private data class StarSeed(
    val xFrac: Float,
    val yFrac: Float,
    val speed: Float,
    val radiusDp: Float,
    val phase: Float,
    val driftAmp: Float,
    val tintIndex: Int,
)

@Composable
internal fun AmbientStarlightOverlay(
    colorA: Color,
    colorB: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val seeds = remember {
        List(26) { idx ->
            val a = ((idx * 37 + 13) % 97) / 97f
            val b = ((idx * 53 + 29) % 89) / 89f
            StarSeed(
                xFrac = a,
                yFrac = b,
                speed = 0.012f + (idx % 5) * 0.0055f,
                radiusDp = 1.4f + (idx % 4) * 0.95f,
                phase = idx * 0.9f,
                driftAmp = 10f + (idx % 6) * 5f,
                tintIndex = idx % 3,
            )
        }
    }

    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                t = ((now - start) / 1_000_000_000f) % 3600f
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val baseAlpha = if (isDark) 0.72f else 0.42f
        for (seed in seeds) {
            val yNorm = ((seed.yFrac - t * seed.speed) % 1f + 1f) % 1f
            val x = seed.xFrac * size.width + sin(t * 0.7f + seed.phase) * seed.driftAmp
            val y = yNorm * size.height
            val twinkle = 0.42f + 0.58f * (0.5f + 0.5f * sin(t * 2.1f + seed.phase))
            val r = seed.radiusDp.dp.toPx()
            val c = when (seed.tintIndex) {
                0 -> colorA
                1 -> colorB
                else -> if (isDark) Color.White else colorA
            }
            // Soft radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.copy(alpha = baseAlpha * twinkle * 0.55f), Color.Transparent),
                    center = Offset(x, y),
                    radius = r * 4.2f,
                ),
                radius = r * 4.2f,
                center = Offset(x, y),
            )
            // Crisp core star
            drawCircle(
                color = c.copy(alpha = baseAlpha * twinkle),
                radius = r,
                center = Offset(x, y),
            )
        }
    }
}

// ==================== Prismal-Inspired Liquid Glass Rim & Sheen ====================

/**
 * Translucent Liquid Glass bevel highlight inspired by styropyr0/PrismalAGSL:
 * - Upper-surface glass gloss sheen
 * - 45° directional specular catchlight rim (bright top-left -> luminous accent bottom-right)
 */
internal fun Modifier.atyLiquidGlassRim(
    cornerRadius: Dp = 18.dp,
    accentColor: Color = AtyPalette.Accent,
    secondaryColor: Color = AtyPalette.AccentSecondary,
    isDark: Boolean = AtyPalette.isDark,
    enabled: Boolean = AtyThemeState.fxLiquidGlass,
): Modifier {
    if (!enabled) return this
    return this.drawWithCache {
        val radPx = cornerRadius.toPx()
        val strokePx = 1.15.dp.toPx()
        val rimBrush = Brush.linearGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.44f),
                    accentColor.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.06f),
                    secondaryColor.copy(alpha = 0.34f),
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.92f),
                    accentColor.copy(alpha = 0.32f),
                    Color.White.copy(alpha = 0.35f),
                    secondaryColor.copy(alpha = 0.28f),
                )
            },
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        val sheenBrush = Brush.verticalGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.11f),
                    Color.White.copy(alpha = 0.02f),
                    Color.Transparent,
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.48f),
                    Color.White.copy(alpha = 0.06f),
                    Color.Transparent,
                )
            },
            startY = 0f,
            endY = size.height * 0.48f,
        )
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = sheenBrush,
                topLeft = Offset.Zero,
                size = Size(size.width, size.height * 0.55f),
                cornerRadius = CornerRadius(radPx, radPx),
            )
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size((size.width - strokePx).coerceAtLeast(1f), (size.height - strokePx).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(radPx, radPx),
                style = Stroke(width = strokePx),
            )
        }
    }
}

// ==================== ShadowGlow-Inspired Animated Neon Light-Trail Border ====================

private fun Outline.toNativePath(): AndroidPath = when (this) {
    is Outline.Rectangle -> AndroidPath().apply {
        addRect(rect.left, rect.top, rect.right, rect.bottom, AndroidPath.Direction.CW)
    }
    is Outline.Rounded -> AndroidPath().apply {
        addRoundRect(
            roundRect.left,
            roundRect.top,
            roundRect.right,
            roundRect.bottom,
            floatArrayOf(
                roundRect.topLeftCornerRadius.x, roundRect.topLeftCornerRadius.y,
                roundRect.topRightCornerRadius.x, roundRect.topRightCornerRadius.y,
                roundRect.bottomRightCornerRadius.x, roundRect.bottomRightCornerRadius.y,
                roundRect.bottomLeftCornerRadius.x, roundRect.bottomLeftCornerRadius.y,
            ),
            AndroidPath.Direction.CW,
        )
    }
    is Outline.Generic -> AndroidPath(path.asAndroidPath())
}

/**
 * Orbiting neon laser beam + soft blurred glow halo along any Compose Shape contour.
 * Directly adapted from StarkDroid/compose-ShadowGlow `drawGlowTrailAlongShape`.
 */
internal fun Modifier.atyNeonGlowTrail(
    shape: Shape,
    primaryColor: Color = AtyPalette.Accent,
    secondaryColor: Color = AtyPalette.AccentSecondary,
    enabled: Boolean = true,
    strokeWidth: Dp = 1.75.dp,
    blurRadius: Dp = 10.dp,
    trailFraction: Float = 0.28f,
    durationMillis: Int = 2600,
): Modifier = composed {
    if (!enabled || !AtyThemeState.fxNeonGlow) return@composed this

    val transition = rememberInfiniteTransition(label = "neonTrail")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "neonTrailProgress",
    )

    val glowPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.STROKE
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
        }
    }
    val corePaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.STROKE
            strokeCap = AndroidPaint.Cap.ROUND
            strokeJoin = AndroidPaint.Join.ROUND
        }
    }
    val segmentA = remember { AndroidPath() }
    val segmentB = remember { AndroidPath() }

    this.drawWithContent {
        drawContent()
        if (size.width <= 2f || size.height <= 2f) return@drawWithContent
        val outline = shape.createOutline(size, layoutDirection, this)
        val fullPath = outline.toNativePath()
        val measure = PathMeasure(fullPath, false)
        val totalLen = measure.length
        if (totalLen <= 1f) return@drawWithContent

        val segLen = totalLen * trailFraction.coerceIn(0.06f, 0.45f)
        val strokePx = strokeWidth.toPx()
        val blurPx = blurRadius.toPx().coerceAtLeast(1f)

        fun extract(startFrac: Float, dst: AndroidPath) {
            dst.reset()
            val start = (startFrac * totalLen) % totalLen
            val end = start + segLen
            if (end <= totalLen) {
                measure.getSegment(start, end, dst, true)
            } else {
                measure.getSegment(start, totalLen, dst, true)
                measure.getSegment(0f, end - totalLen, dst, true)
            }
        }

        extract(progress, segmentA)
        extract((progress + 0.5f) % 1f, segmentB)

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            // Outer blurred bloom pass
            glowPaint.strokeWidth = strokePx * 2.6f
            glowPaint.maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            glowPaint.color = primaryColor.copy(alpha = 0.65f).toArgb()
            nc.drawPath(segmentA, glowPaint)

            glowPaint.color = secondaryColor.copy(alpha = 0.58f).toArgb()
            nc.drawPath(segmentB, glowPaint)

            // Crisp razor-bright inner beam pass
            corePaint.strokeWidth = strokePx
            corePaint.color = primaryColor.copy(alpha = 0.95f).toArgb()
            nc.drawPath(segmentA, corePaint)

            corePaint.color = secondaryColor.copy(alpha = 0.90f).toArgb()
            nc.drawPath(segmentB, corePaint)
        }
    }
}

/**
 * Breathing radial neon shadow under-glow beneath focal buttons & pills.
 */
internal fun Modifier.atyBreathingHalo(
    color: Color = AtyPalette.Accent,
    cornerRadius: Dp = 18.dp,
    blurRadius: Dp = 18.dp,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || !AtyThemeState.fxNeonGlow) return@composed this
    val transition = rememberInfiniteTransition(label = "breathingHalo")
    val pulse by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathingHaloPulse",
    )
    val paint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.FILL
        }
    }
    this.drawBehind {
        val radPx = cornerRadius.toPx()
        val blurPx = blurRadius.toPx().coerceAtLeast(1f)
        paint.color = color.copy(alpha = pulse * (if (AtyPalette.isDark) 0.55f else 0.35f)).toArgb()
        paint.maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(
                2f,
                4f,
                (size.width - 2f).coerceAtLeast(3f),
                (size.height + 2f).coerceAtLeast(5f),
                radPx,
                radPx,
                paint,
            )
        }
    }
}
