package com.hlx.atygo

import android.text.InputType
import com.hlx.atygo.control.AppControlPolicy
import com.hlx.atygo.control.AppRulesStore
import com.hlx.atygo.control.AtyAccessibilityService
import com.hlx.atygo.control.AtyNotificationListener
import com.hlx.atygo.control.LocalOcrEngine
import com.hlx.atygo.control.OcrLineRecord
import com.hlx.atygo.control.SensitiveActionGuard
import com.hlx.atygo.control.ShizukuBridge
import com.hlx.atygo.control.UiTreeSerializer
import com.hlx.atygo.model.HostConfig
import com.hlx.atygo.model.PairingPayload
import com.hlx.atygo.net.EndpointManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun pairingPayload_parsesValidJson() {
        val raw = """
            {"v":1,"name":"My-Desktop","lan_url":"http://192.168.1.100:18795/","remote_url":"https://demo.ts.net/","pair_code":"123456","pair_token":"tok_abc123456","fingerprint":"hub01"}
        """.trimIndent()
        val p = PairingPayload.parse(raw)
        assertEquals("My-Desktop", p.hubName)
        assertEquals("http://192.168.1.100:18795", p.lanUrl)
        assertEquals("https://demo.ts.net", p.remoteUrl)
        assertEquals("123456", p.pairCode)
    }

    @Test
    fun endpointManager_ordersAndConvertsToWebSocket() {
        val cfgLanFirst = HostConfig(
            paired = true,
            lanUrl = "http://192.168.1.100:18795/",
            remoteUrl = "https://aty.example.com/",
            preferRemote = false,
        )
        assertEquals(
            listOf("http://192.168.1.100:18795", "https://aty.example.com"),
            EndpointManager.orderedEndpoints(cfgLanFirst),
        )
        assertEquals("ws://192.168.1.100:18795/ws/v1/device", EndpointManager.toWebSocketUrl("192.168.1.100:18795"))
        assertEquals("wss://aty.example.com/ws/v1/device", EndpointManager.toWebSocketUrl("https://aty.example.com/"))

        val cfgRemoteFirst = cfgLanFirst.copy(preferRemote = true)
        assertEquals("https://aty.example.com", EndpointManager.orderedEndpoints(cfgRemoteFirst).first())
    }

    @Test
    fun appRulesAndTieredGuard_enforceHandsOffEveryStepAndTurnGrant() {
        SensitiveActionGuard.clearTurnGrants()

        // Default Alipay -> hard HANDS_OFF block
        val bankEval = SensitiveActionGuard.evaluate("tap", "下一步", "com.eg.android.AlipayGphone")
        assertTrue(bankEval.blockedHard)
        assertFalse(bankEval.allowTurnEligible)

        // Default WeChat -> EVERY_STEP confirmation eligible for ALLOW_TURN
        val wxEval1 = SensitiveActionGuard.evaluate("tap", "查看朋友圈", "com.tencent.mm")
        assertFalse(wxEval1.blockedHard)
        assertTrue(wxEval1.requiresConfirmation)
        assertTrue(wxEval1.allowTurnEligible)

        // Grant turn scope -> subsequent same action in WeChat skips confirmation
        SensitiveActionGuard.grantTurnScope(wxEval1.scopeKey)
        val wxEval2 = SensitiveActionGuard.evaluate("tap", "查看朋友圈", "com.tencent.mm")
        assertFalse(wxEval2.requiresConfirmation)

        // Payment keyword inside WeChat STILL requires per-step confirmation even with turn grant!
        val wxPay = SensitiveActionGuard.evaluate("tap", "确认支付 ¥50", "com.tencent.mm")
        assertTrue(wxPay.requiresConfirmation)
        assertFalse(wxPay.allowTurnEligible)

        // Custom override serialization round-trip
        val overrides = mapOf("com.demo.custom" to AppControlPolicy.HANDS_OFF)
        val roundTrip = AppRulesStore.parseOverrides(AppRulesStore.serializeOverrides(overrides))
        assertEquals(AppControlPolicy.HANDS_OFF, AppRulesStore.resolvePolicy("com.demo.custom", roundTrip))
        SensitiveActionGuard.clearTurnGrants()
    }

    @Test
    fun sensitiveActionGuard_flagsHighRiskAndAllowsSafeActions() {
        assertNotNull(SensitiveActionGuard.findTriggerReason("tap", "立即付款 ¥99", "com.demo.shop"))
        assertNotNull(SensitiveActionGuard.findTriggerReason("tap", "卸载应用", "com.android.settings"))
        assertNotNull(SensitiveActionGuard.findTriggerReason("shizuku_exec", "wm size", "com.android.settings"))
        assertNotNull(SensitiveActionGuard.findTriggerReason("tap", "提交订单", "com.demo.shop", "提交订单,确认发布"))
        assertNull(SensitiveActionGuard.findTriggerReason("tap", "电池用量", "com.android.settings"))
    }

    @Test
    fun localOcr_matchesChineseAndEnglishLines() {
        val lines = listOf(
            OcrLineRecord("ocr1", "WLAN 与互联网", 40, 200, 440, 260, 0.95f),
            OcrLineRecord("ocr2", "Battery & power", 40, 320, 400, 380, 0.92f),
        )
        val hitCn = LocalOcrEngine.findBestMatch(lines, "互联网")
        assertNotNull(hitCn)
        assertEquals(240, hitCn!!.centerX)
        assertEquals(230, hitCn.centerY)

        val hitEn = LocalOcrEngine.findBestMatch(lines, "battery")
        assertNotNull(hitEn)
        assertEquals("ocr2", hitEn!!.id)
    }

    @Test
    fun accessibilityIme_detectsPasswordInputTypes() {
        assertTrue(AtyAccessibilityService.isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(AtyAccessibilityService.isPasswordInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(AtyAccessibilityService.isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL))
    }

    @Test
    fun uiTreeSerializer_masksPasswords() {
        assertEquals(UiTreeSerializer.PASSWORD_MASK, UiTreeSerializer.sanitizeText("mySecret123", isPassword = true))
        assertEquals("WLAN", UiTreeSerializer.sanitizeText("  WLAN \n ", isPassword = false))
    }

    @Test
    fun notificationListener_masksOtpCodes() {
        val masked = AtyNotificationListener.maskOtpIfNeeded("【银行】您的登录验证码为 839201，请勿泄露", true)
        assertFalse(masked.contains("839201"))
        assertTrue(masked.contains("******"))

        val normal = AtyNotificationListener.maskOtpIfNeeded("明天上午 1030 开会", true)
        assertTrue(normal.contains("1030"))
    }

    @Test
    fun shizukuBridge_enforcesStrictAllowlist() {
        assertTrue(ShizukuBridge.isCommandAllowed("dumpsys battery"))
        assertTrue(ShizukuBridge.isCommandAllowed("wm size"))
        assertFalse(ShizukuBridge.isCommandAllowed("rm -rf /sdcard"))
        assertFalse(ShizukuBridge.isCommandAllowed("wm size; id"))
    }
}
