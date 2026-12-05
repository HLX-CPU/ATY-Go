package com.hlx.atygo.control

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Base64
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.hlx.atygo.state.AtyAppState
import org.json.JSONObject
import java.io.ByteArrayOutputStream

object BackgroundDisplayManager {
    private const val DISPLAY_NAME = "ATY-Go-BgDisplay"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var widthPx: Int = 720
    private var heightPx: Int = 1440
    private var densityDpi: Int = 320

    @Volatile
    private var latestBitmap: Bitmap? = null
    @Volatile
    private var lastFrameMs: Long = 0L

    private var previewRoot: LinearLayout? = null
    private var previewImage: ImageView? = null
    private var previewExpanded: Boolean = false

    val isActive: Boolean
        get() = virtualDisplay != null

    val displayId: Int
        get() = virtualDisplay?.display?.displayId ?: -1

    val isPreviewVisible: Boolean
        get() = previewRoot != null

    fun startDisplay(
        context: Context,
        width: Int = 720,
        height: Int = 1440,
        dpi: Int = 320,
    ): Result<JSONObject> {
        if (virtualDisplay != null) {
            return Result.success(statusJson())
        }
        return try {
            widthPx = width.coerceIn(480, 1080)
            heightPx = height.coerceIn(800, 2400)
            densityDpi = dpi.coerceIn(160, 480)

            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val reader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 2)
            reader.setOnImageAvailableListener({ r ->
                val img = try {
                    r.acquireLatestImage()
                } catch (_: Throwable) {
                    null
                } ?: return@setOnImageAvailableListener
                try {
                    // Throttle frame copy to ~5fps to avoid UI jank/GC pressure
                    val now = System.currentTimeMillis()
                    if (now - lastFrameMs < 180L && latestBitmap != null) {
                        return@setOnImageAvailableListener
                    }
                    lastFrameMs = now
                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * widthPx
                    val fullBmp = Bitmap.createBitmap(
                        widthPx + rowPadding / pixelStride,
                        heightPx,
                        Bitmap.Config.ARGB_8888,
                    )
                    fullBmp.copyPixelsFromBuffer(buffer)
                    val cropped = if (rowPadding > 0) {
                        Bitmap.createBitmap(fullBmp, 0, 0, widthPx, heightPx).also { fullBmp.recycle() }
                    } else {
                        fullBmp
                    }
                    // Never manually recycle previous Bitmap while ImageView/RenderThread may still draw it (Android 11+ GC frees it safely)
                    latestBitmap = cropped
                    previewImage?.setImageBitmap(cropped)
                } catch (_: Throwable) {
                } finally {
                    img.close()
                }
            }, mainHandler)

            val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
            val vd = dm.createVirtualDisplay(DISPLAY_NAME, widthPx, heightPx, densityDpi, reader.surface, flags)
            imageReader = reader
            virtualDisplay = vd
            AtyAppState.setBackgroundDisplayState(active = true, displayId = vd.display.displayId, preview = isPreviewVisible)
            Result.success(statusJson())
        } catch (e: Exception) {
            stopDisplay(context)
            Result.failure(e)
        }
    }

    fun stopDisplay(context: Context? = null) {
        if (context != null) hidePreview(context)
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
        latestBitmap = null
        lastFrameMs = 0L
        AtyAppState.setBackgroundDisplayState(active = false, displayId = -1, preview = false)
    }

    fun showPreview(context: Context): Boolean {
        if (previewRoot != null) return true
        if (!Settings.canDrawOverlays(context)) return false
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density

        val iv = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor("#020617"))
            val bmp = latestBitmap
            if (bmp != null && !bmp.isRecycled) setImageBitmap(bmp)
        }
        val title = TextView(context).apply {
            text = "后台屏 #${displayId} · 点图缩放"
            setTextColor(Color.WHITE)
            textSize = 10f
            setPadding((6 * density).toInt(), (4 * density).toInt(), (6 * density).toInt(), (4 * density).toInt())
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                setColor(Color.parseColor("#0F172A"))
                setStroke(2, Color.parseColor("#38BDF8"))
            }
            addView(title)
            addView(iv, LinearLayout.LayoutParams((110 * density).toInt(), (210 * density).toInt()))
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            x = (10 * density).toInt()
        }

        iv.setOnClickListener {
            previewExpanded = !previewExpanded
            val lp = iv.layoutParams
            lp.width = ((if (previewExpanded) 170 else 110) * density).toInt()
            lp.height = ((if (previewExpanded) 320 else 210) * density).toInt()
            iv.layoutParams = lp
            try {
                wm.updateViewLayout(container, params)
            } catch (_: Exception) {
            }
        }

        return try {
            wm.addView(container, params)
            previewRoot = container
            previewImage = iv
            AtyAppState.setBackgroundDisplayState(active = isActive, displayId = displayId, preview = true)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hidePreview(context: Context) {
        val v = previewRoot ?: return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
        previewRoot = null
        previewImage = null
        AtyAppState.setBackgroundDisplayState(active = isActive, displayId = displayId, preview = false)
    }

    fun launchPackageOnDisplay(context: Context, packageName: String): Result<JSONObject> {
        val did = displayId
        if (did < 0) return Result.failure(IllegalStateException("后台虚拟屏尚未启动"))
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return Result.failure(IllegalArgumentException("应用 $packageName 无启动入口"))

        // 1. Prefer Shizuku shell (`am start --display <id>`) when authorized to bypass ActivityOptions Permission Denial
        if (ShizukuBridge.isAuthorized()) {
            val component = launchIntent.component?.flattenToShortString()
            val cmd = if (!component.isNullOrBlank()) {
                arrayOf("am", "start", "--display", did.toString(), "-n", component)
            } else {
                arrayOf("monkey", "-p", packageName, "-c", "android.intent.category.LAUNCHER", "1")
            }
            val shRes = ShizukuBridge.execShell(cmd)
            if (shRes.isSuccess) {
                val sr = shRes.getOrThrow()
                if (sr.exitCode == 0 && !sr.stderr.contains("Error", ignoreCase = true) && !sr.stdout.contains("Error:", ignoreCase = true)) {
                    return Result.success(
                        JSONObject()
                            .put("package", packageName)
                            .put("display_id", did)
                            .put("mode", "shizuku_am_start")
                            .put("output", sr.stdout.take(240))
                    )
                }
            }
        }

        // 2. Fallback to ActivityOptions.launchDisplayId
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        return try {
            val opts = ActivityOptions.makeBasic()
            opts.launchDisplayId = did
            context.startActivity(launchIntent, opts.toBundle())
            Result.success(
                JSONObject()
                    .put("package", packageName)
                    .put("display_id", did)
                    .put("mode", "activity_options_launch_display")
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun tapOnDisplay(x: Int, y: Int, longPress: Boolean = false): Result<JSONObject> {
        val did = displayId
        if (did < 0) return Result.failure(IllegalStateException("后台虚拟屏尚未启动"))
        val cmd = if (longPress) {
            arrayOf("input", "-d", did.toString(), "swipe", x.toString(), y.toString(), x.toString(), y.toString(), "650")
        } else {
            arrayOf("input", "-d", did.toString(), "tap", x.toString(), y.toString())
        }
        return ShizukuBridge.execShell(cmd).map { sr ->
            if (sr.exitCode != 0) throw IllegalStateException(sr.stderr.ifBlank { "input tap exit=${sr.exitCode}" })
            JSONObject()
                .put("display_id", did)
                .put("x", x)
                .put("y", y)
                .put("long_press", longPress)
                .put("mode", "shizuku_input_display")
        }
    }

    fun swipeOnDisplay(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 320): Result<JSONObject> {
        val did = displayId
        if (did < 0) return Result.failure(IllegalStateException("后台虚拟屏尚未启动"))
        val cmd = arrayOf(
            "input", "-d", did.toString(), "swipe",
            x1.toString(), y1.toString(), x2.toString(), y2.toString(),
            durationMs.coerceIn(100, 2000).toString(),
        )
        return ShizukuBridge.execShell(cmd).map { sr ->
            if (sr.exitCode != 0) throw IllegalStateException(sr.stderr.ifBlank { "input swipe exit=${sr.exitCode}" })
            JSONObject()
                .put("display_id", did)
                .put("mode", "shizuku_input_display")
        }
    }

    fun captureFrameCopy(): Bitmap? {
        val bmp = latestBitmap ?: return null
        if (bmp.isRecycled) return null
        return bmp.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun captureScreenshotBase64(quality: Int = 75): Result<JSONObject> {
        val bmp = captureFrameCopy() ?: return Result.failure(IllegalStateException("后台虚拟屏暂无已渲染帧，请先启动应用到后台屏"))
        return try {
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 95), baos)
            val bytes = baos.toByteArray()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            Result.success(
                JSONObject()
                    .put("display_id", displayId)
                    .put("mime_type", "image/jpeg")
                    .put("width", bmp.width)
                    .put("height", bmp.height)
                    .put("byte_size", bytes.size)
                    .put("image_base64", b64)
            )
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    fun statusJson(): JSONObject {
        return JSONObject()
            .put("active", isActive)
            .put("display_id", displayId)
            .put("width", widthPx)
            .put("height", heightPx)
            .put("dpi", densityDpi)
            .put("android14_plus", Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            .put("has_frame", latestBitmap != null && latestBitmap?.isRecycled == false)
            .put("preview_visible", isPreviewVisible)
            .put("shizuku_authorized", ShizukuBridge.isAuthorized())
            .put("self_adb", SelfAdbManager.statusJson())
    }
}
