package com.hlx.atygo.control

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.hlx.atygo.store.AtyPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedDeque

class AtyNotificationListener : NotificationListenerService() {

    data class NotifItem(
        val pkg: String,
        val title: String,
        val text: String,
        val postTime: Long,
    )

    companion object {
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        private val buffer = ConcurrentLinkedDeque<NotifItem>()
        private val otpRegex = Regex("(?<!\\d)\\d{4,8}(?!\\d)")
        private val otpHintRegex = Regex("(验证码|校验码|动态码|口令|otp|code|verify)", RegexOption.IGNORE_CASE)

        fun maskOtpIfNeeded(text: String, maskEnabled: Boolean): String {
            if (!maskEnabled) return text
            if (!otpHintRegex.containsMatchIn(text)) return text
            return otpRegex.replace(text, "******")
        }

        fun recentJson(limit: Int = 20): JSONArray {
            val mask = AtyPrefs.maskOtpNotifications
            val arr = JSONArray()
            for (item in buffer.take(limit)) {
                arr.put(
                    JSONObject()
                        .put("package", item.pkg)
                        .put("title", maskOtpIfNeeded(item.title, mask))
                        .put("text", maskOtpIfNeeded(item.text, mask))
                        .put("post_time", item.postTime)
                )
            }
            return arr
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _running.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _running.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        buffer.addFirst(NotifItem(sbn.packageName ?: "", title, text, sbn.postTime))
        while (buffer.size > 30) {
            buffer.pollLast()
        }
    }
}
