package com.hlx.atygo.control

import com.hlx.atygo.model.UiNodeRecord
import org.json.JSONArray
import org.json.JSONObject

object UiTreeSerializer {
    const val PASSWORD_MASK = "***[密码已保护]***"

    fun sanitizeText(raw: String?, isPassword: Boolean): String {
        if (isPassword) return PASSWORD_MASK
        val cleaned = (raw ?: "").replace("\n", " ").trim()
        return if (cleaned.length > 140) cleaned.take(140) + "…" else cleaned
    }

    fun shouldKeepNode(
        text: String,
        contentDesc: String,
        clickable: Boolean,
        editable: Boolean,
        scrollable: Boolean,
        includeNonInteractive: Boolean,
    ): Boolean {
        if (clickable || editable || scrollable) return true
        if (text.isNotEmpty() || contentDesc.isNotEmpty()) return true
        return includeNonInteractive
    }

    fun toJsonArray(nodes: List<UiNodeRecord>): JSONArray {
        val arr = JSONArray()
        for (n in nodes) {
            val obj = JSONObject()
                .put("node_id", n.nodeId)
                .put("class", n.className.substringAfterLast('.'))
                .put("bounds", JSONArray().put(n.left).put(n.top).put(n.right).put(n.bottom))
                .put("center", JSONArray().put(n.centerX).put(n.centerY))
            if (n.text.isNotEmpty()) obj.put("text", n.text)
            if (n.contentDesc.isNotEmpty()) obj.put("desc", n.contentDesc)
            if (n.viewId.isNotEmpty()) obj.put("view_id", n.viewId.substringAfterLast('/'))
            if (n.clickable) obj.put("clickable", true)
            if (n.editable) obj.put("editable", true)
            if (n.scrollable) obj.put("scrollable", true)
            if (n.focused) obj.put("focused", true)
            if (n.password) obj.put("password", true)
            arr.put(obj)
        }
        return arr
    }
}
