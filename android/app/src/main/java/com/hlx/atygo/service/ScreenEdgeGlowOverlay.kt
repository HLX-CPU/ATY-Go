package com.hlx.atygo.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.provider.Settings
import android.view.View
import android.view.WindowManager

class ScreenEdgeGlowOverlay(private val context: Context) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var glowView: GlowBorderView? = null
    private var animator: ValueAnimator? = null

    fun show() {
        if (glowView != null) return
        if (!Settings.canDrawOverlays(context)) return

        val view = GlowBorderView(context)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        try {
            windowManager.addView(view, params)
            glowView = view
            animator = ValueAnimator.ofFloat(0.35f, 0.92f).apply {
                duration = 1100L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener { anim ->
                    view.glowAlpha = anim.animatedValue as Float
                    view.invalidate()
                }
                start()
            }
        } catch (_: Exception) {
            glowView = null
        }
    }

    fun hide() {
        animator?.cancel()
        animator = null
        val v = glowView ?: return
        try {
            windowManager.removeView(v)
        } catch (_: Exception) {
        }
        glowView = null
    }

    private class GlowBorderView(context: Context) : View(context) {
        var glowAlpha: Float = 0.65f
        private val density = context.resources.displayMetrics.density
        private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 10f * density
            color = Color.parseColor("#38BDF8")
        }
        private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
            color = Color.parseColor("#93C5FD")
        }
        private val rect = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pad = 4f * density
            rect.set(pad, pad, width - pad, height - pad)
            outerPaint.alpha = (glowAlpha * 110).toInt().coerceIn(20, 160)
            innerPaint.alpha = (glowAlpha * 210).toInt().coerceIn(50, 230)
            val radius = 26f * density
            canvas.drawRoundRect(rect, radius, radius, outerPaint)
            canvas.drawRoundRect(rect, radius, radius, innerPaint)
        }
    }
}
