package com.hlx.atygo.control

import org.json.JSONArray
import org.json.JSONObject

enum class AppControlPolicy(val code: String, val labelZh: String) {
    HANDS_OFF("hands_off", "禁止碰"),
    EVERY_STEP("every_step", "每步确认"),
    AS_USUAL("as_usual", "正常");

    companion object {
        fun fromCode(code: String?): AppControlPolicy =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: AS_USUAL
    }
}

object AppRulesStore {
    val defaultRules: Map<String, AppControlPolicy> = linkedMapOf(
        "com.eg.android.AlipayGphone" to AppControlPolicy.HANDS_OFF,
        "com.unionpay" to AppControlPolicy.HANDS_OFF,
        "com.icbc" to AppControlPolicy.HANDS_OFF,
        "com.chinamworld.main" to AppControlPolicy.HANDS_OFF,
        "com.android.bankabc" to AppControlPolicy.HANDS_OFF,
        "cmb.pb" to AppControlPolicy.HANDS_OFF,
        "com.chinamworld.bocmbci" to AppControlPolicy.HANDS_OFF,
        "com.pingan.paces.ccms" to AppControlPolicy.HANDS_OFF,
        "com.tencent.mm" to AppControlPolicy.EVERY_STEP,
        "com.tencent.mobileqq" to AppControlPolicy.EVERY_STEP,
    )

    fun parseOverrides(jsonText: String): Map<String, AppControlPolicy> {
        if (jsonText.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(jsonText)
            val map = linkedMapOf<String, AppControlPolicy>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next().trim()
                if (pkg.isNotEmpty()) {
                    map[pkg] = AppControlPolicy.fromCode(obj.optString(pkg))
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun serializeOverrides(overrides: Map<String, AppControlPolicy>): String {
        val obj = JSONObject()
        for ((k, v) in overrides) {
            if (k.isNotBlank()) obj.put(k.trim(), v.code)
        }
        return obj.toString()
    }

    fun effectiveRules(overrides: Map<String, AppControlPolicy>): Map<String, AppControlPolicy> {
        val merged = LinkedHashMap(defaultRules)
        merged.putAll(overrides)
        return merged
    }

    fun resolvePolicy(packageName: String, overrides: Map<String, AppControlPolicy>): AppControlPolicy {
        if (packageName.isBlank()) return AppControlPolicy.AS_USUAL
        val merged = effectiveRules(overrides)
        return merged.entries.firstOrNull { it.key.equals(packageName, ignoreCase = true) }?.value
            ?: AppControlPolicy.AS_USUAL
    }

    fun toJsonArray(overrides: Map<String, AppControlPolicy>): JSONArray {
        val arr = JSONArray()
        for ((pkg, policy) in effectiveRules(overrides)) {
            arr.put(
                JSONObject()
                    .put("package", pkg)
                    .put("policy", policy.code)
                    .put("label", policy.labelZh)
                    .put("is_default", defaultRules.containsKey(pkg) && !overrides.containsKey(pkg))
            )
        }
        return arr
    }
}
