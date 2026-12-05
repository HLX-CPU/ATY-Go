package com.hlx.atygo.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hlx.atygo.control.ApprovalDecision
import com.hlx.atygo.control.SensitiveActionGuard
import kotlinx.coroutines.delay

class ConfirmActionActivity : ComponentActivity() {
    private var requestId: String = ""
    private var resolved: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getStringExtra("request_id") ?: ""
        val action = intent.getStringExtra("action") ?: "操作"
        val reason = intent.getStringExtra("reason") ?: "敏感操作需要确认"
        val detail = intent.getStringExtra("detail") ?: ""
        val allowTurnEligible = intent.getBooleanExtra("allow_turn_eligible", false)

        setContent {
            var countdown by remember { mutableIntStateOf(30) }
            LaunchedEffect(Unit) {
                while (countdown > 0) {
                    delay(1000)
                    countdown--
                }
                finishWith(ApprovalDecision.DENY)
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1E293B),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "⚠️ 操控安全确认",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFBBF24),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "触发原因：$reason",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFF8FAFC),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "请求动作：$action\n详情：$detail",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "${countdown} 秒内未确认将自动拒绝。",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = { finishWith(ApprovalDecision.DENY) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("拒绝")
                            }
                            Button(
                                onClick = { finishWith(ApprovalDecision.ALLOW_ONCE) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF2563EB),
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("仅本次")
                            }
                            if (allowTurnEligible) {
                                Button(
                                    onClick = { finishWith(ApprovalDecision.ALLOW_TURN) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFD97706),
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("本轮允许")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun finishWith(decision: ApprovalDecision) {
        if (!resolved) {
            resolved = true
            SensitiveActionGuard.resolveApproval(requestId, decision)
        }
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!resolved && requestId.isNotBlank()) {
            resolved = true
            SensitiveActionGuard.resolveApproval(requestId, ApprovalDecision.DENY)
        }
    }
}
