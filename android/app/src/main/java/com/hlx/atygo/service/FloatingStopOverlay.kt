package com.hlx.atygo.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.hlx.atygo.MainActivity
import com.hlx.atygo.model.AuditEntry
import com.hlx.atygo.state.AtyAppState
import kotlin.math.abs

enum class IslandMode {
    CAPSULE,
    CARD,
    BALL,
}

class FloatingStopOverlay(
    private val context: Context,
    private val onToggleStop: () -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var mode: IslandMode = IslandMode.BALL
    private var lastStopped = false
    private var lastLabel = "待命中"
    private var lastLogs: List<AuditEntry> = emptyList()

    private val fadeBallRunnable = Runnable {
        if (mode == IslandMode.BALL && !lastStopped) {
            rootView?.alpha = 0.55f
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (rootView != null) return
        if (!Settings.canDrawOverlays(context)) return

        val density = context.resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            elevation = 12f
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (4 * density).toInt()
            y = (280 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var longPressTriggered = false
        val longPressRunnable = Runnable {
            longPressTriggered = true
            onToggleStop()
        }

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    container.alpha = 1f
                    mainHandler.removeCallbacks(fadeBallRunnable)
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    longPressTriggered = false
                    if (mode == IslandMode.BALL) {
                        mainHandler.postDelayed(longPressRunnable, 800L)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - event.rawX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    params.x = (initialX + dx).coerceAtLeast(0)
                    params.y = (initialY + dy).coerceAtLeast(24)
                    try {
                        windowManager.updateViewLayout(container, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (moved) {
                        val screenW = context.resources.displayMetrics.widthPixels
                        if (mode == IslandMode.CAPSULE && (params.x < 16 || params.x > screenW - 140)) {
                            mode = IslandMode.BALL
                            rebuildContent()
                        }
                    } else if (!longPressTriggered) {
                        if (mode == IslandMode.BALL) {
                            mode = IslandMode.CAPSULE
                            rebuildContent()
                        }
                    }
                    scheduleBallFadeIfNeeded()
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(container, params)
            rootView = container
            layoutParams = params
            lastStopped = AtyAppState.emergencyStopped.value
            lastLabel = AtyAppState.currentActionLabel.value
            lastLogs = AtyAppState.auditLogs.value
            rebuildContent()
        } catch (_: Exception) {
            rootView = null
        }
    }

    fun setMode(newMode: IslandMode) {
        mode = newMode
        rootView?.post { rebuildContent() }
    }

    fun refreshState(stopped: Boolean, actionLabel: String, logs: List<AuditEntry> = lastLogs) {
        lastStopped = stopped
        lastLabel = actionLabel
        lastLogs = logs
        rootView?.post { rebuildContent() }
    }

    private fun scheduleBallFadeIfNeeded() {
        mainHandler.removeCallbacks(fadeBallRunnable)
        if (mode == IslandMode.BALL && !lastStopped) {
            mainHandler.postDelayed(fadeBallRunnable, 3000L)
        } else {
            rootView?.alpha = 1f
        }
    }

    private fun rebuildContent() {
        val container = rootView ?: return
        val density = context.resources.displayMetrics.density
        container.removeAllViews()
        container.alpha = 1f

        when (mode) {
            IslandMode.BALL -> {
                val sizePx = (42 * density).toInt()
                container.setPadding(0, 0, 0, 0)
                container.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (lastStopped) Color.parseColor("#DC2626") else Color.parseColor("#18181B"))
                    setStroke((1.5f * density).toInt(), Color.parseColor(if (lastStopped) "#FCA5A5" else "#3F3F46"))
                }
                val ballText = TextView(context).apply {
                    text = if (lastStopped) "⛔" else "ATY"
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                }
                container.addView(ballText)
                scheduleBallFadeIfNeeded()
            }

            IslandMode.CAPSULE -> {
                val padH = (12 * density).toInt()
                val padV = (7 * density).toInt()
                container.setPadding(padH, padV, padH, padV)
                container.background = createPillBackground(lastStopped, 999f)

                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val statusText = TextView(context).apply {
                    text = if (lastStopped) "⛔ 已急停" else "🟢 ATY · $lastLabel"
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    setPadding(0, 0, (10 * density).toInt(), 0)
                    setOnClickListener {
                        mode = IslandMode.CARD
                        rebuildContent()
                    }
                }
                val pauseBtn = makeChipButton(if (lastStopped) "恢复" else "急停", if (lastStopped) "#16A34A" else "#DC2626") {
                    onToggleStop()
                }
                val ballBtn = makeChipButton("球", "#334155") {
                    mode = IslandMode.BALL
                    rebuildContent()
                }
                row.addView(statusText)
                row.addView(pauseBtn)
                row.addView(space(6))
                row.addView(ballBtn)
                container.addView(row)
            }

            IslandMode.CARD -> {
                val pad = (12 * density).toInt()
                container.setPadding(pad, pad, pad, pad)
                container.background = createPillBackground(lastStopped, 18f * density)

                val header = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val title = TextView(context).apply {
                    text = if (lastStopped) "⛔ ATY-Go 已急停" else "🟢 ATY-Go · $lastLabel"
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val collapseBtn = makeChipButton("收起", "#334155") {
                    mode = IslandMode.CAPSULE
                    rebuildContent()
                }
                header.addView(title)
                header.addView(space(8))
                header.addView(collapseBtn)
                container.addView(header)

                // Recent steps summary
                val recent = lastLogs.take(4)
                val bodyText = if (recent.isEmpty()) {
                    "等待桌面 Antigravity 指令…"
                } else {
                    recent.joinToString("\n") { "• ${it.action} [${it.status}] ${it.detail.take(28)}" }
                }
                val stepsView = TextView(context).apply {
                    text = bodyText
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 11f
                    setPadding(0, (6 * density).toInt(), 0, (8 * density).toInt())
                    maxWidth = (240 * density).toInt()
                }
                container.addView(stepsView)

                val actions = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val stopBtn = makeChipButton(if (lastStopped) "恢复操控" else "⛔ 一键急停", if (lastStopped) "#16A34A" else "#DC2626") {
                    onToggleStop()
                }
                val backBtn = makeChipButton("回 ATY-Go", "#27272A") {
                    val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    mode = IslandMode.CAPSULE
                    rebuildContent()
                }
                val toBallBtn = makeChipButton("缩成球", "#475569") {
                    mode = IslandMode.BALL
                    rebuildContent()
                }
                actions.addView(stopBtn)
                actions.addView(space(6))
                actions.addView(backBtn)
                actions.addView(space(6))
                actions.addView(toBallBtn)
                container.addView(actions)
            }
        }
    }

    private fun makeChipButton(label: String, bgHex: String, onClick: () -> Unit): TextView {
        val density = context.resources.displayMetrics.density
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.parseColor(bgHex))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun space(dp: Int): View {
        val density = context.resources.displayMetrics.density
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams((dp * density).toInt(), 1)
        }
    }

    fun hide() {
        mainHandler.removeCallbacks(fadeBallRunnable)
        val v = rootView ?: return
        try {
            windowManager.removeView(v)
        } catch (_: Exception) {
        }
        rootView = null
        layoutParams = null
    }

    private fun createPillBackground(stopped: Boolean, cornerRadiusPx: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusPx
            setColor(if (stopped) Color.parseColor("#991B1B") else Color.parseColor("#18181B"))
            setStroke(2, Color.parseColor(if (stopped) "#F87171" else "#3F3F46"))
        }
    }
}
