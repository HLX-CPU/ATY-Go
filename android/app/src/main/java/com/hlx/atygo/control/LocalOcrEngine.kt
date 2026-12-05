package com.hlx.atygo.control

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

data class OcrLineRecord(
    val id: String,
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

object LocalOcrEngine {
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        origWidth: Int = bitmap.width,
        origHeight: Int = bitmap.height,
        maxItems: Int = 180,
    ): List<OcrLineRecord> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(image).await()
        val scaleX = if (bitmap.width > 0) origWidth.toFloat() / bitmap.width else 1f
        val scaleY = if (bitmap.height > 0) origHeight.toFloat() / bitmap.height else 1f

        val out = mutableListOf<OcrLineRecord>()
        var seq = 1
        for (block in result.textBlocks) {
            for (line in block.lines) {
                if (out.size >= maxItems) break
                val text = line.text.replace("\n", " ").trim()
                val box = line.boundingBox ?: continue
                if (text.isEmpty() || box.width() <= 0 || box.height() <= 0) continue
                out.add(
                    OcrLineRecord(
                        id = "ocr${seq++}",
                        text = text,
                        left = (box.left * scaleX).toInt().coerceAtLeast(0),
                        top = (box.top * scaleY).toInt().coerceAtLeast(0),
                        right = (box.right * scaleX).toInt().coerceAtMost(origWidth),
                        bottom = (box.bottom * scaleY).toInt().coerceAtMost(origHeight),
                        confidence = line.confidence ?: 0f,
                    )
                )
            }
            if (out.size >= maxItems) break
        }
        return out
    }

    fun findBestMatch(lines: List<OcrLineRecord>, query: String): OcrLineRecord? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        return lines.firstOrNull { it.text.lowercase() == q }
            ?: lines.firstOrNull { it.text.lowercase().contains(q) }
            ?: lines.firstOrNull { q.contains(it.text.lowercase()) && it.text.length >= 2 }
    }

    fun toJsonArray(lines: List<OcrLineRecord>): JSONArray {
        val arr = JSONArray()
        for (item in lines) {
            arr.put(
                JSONObject()
                    .put("ocr_id", item.id)
                    .put("text", item.text)
                    .put("bounds", JSONArray().put(item.left).put(item.top).put(item.right).put(item.bottom))
                    .put("center", JSONArray().put(item.centerX).put(item.centerY))
            )
        }
        return arr
    }
}
