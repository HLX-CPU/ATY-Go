package com.hlx.atygo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.hlx.atygo.service.AtyForegroundService
import com.hlx.atygo.state.AtyAppState
import com.hlx.atygo.ui.AtyGoRoot
import com.hlx.atygo.ui.AtyThemeState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {

    private val scannedPayload = mutableStateOf<String?>(null)

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        if (!result.contents.isNullOrBlank()) {
            scannedPayload.value = result.contents
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        AtyThemeState.syncFromPrefs()
        AtyThemeState.syncDynamicColors(this)
        val startDark = AtyThemeState.isDark
        enableEdgeToEdge(
            statusBarStyle = if (startDark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = if (startDark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        AtyForegroundService.startService(this, AtyForegroundService.ACTION_START)
        handleIncomingIntent(intent)

        setContent {
            val dark = AtyThemeState.isDark
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                )
            }
            AtyGoRoot(
                onRequestScanQr = { launchQrScanner() },
                externalScanPayload = scannedPayload.value,
                onClearExternalScan = { scannedPayload.value = null },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        AtyAppState.setAppInForeground(true)
    }

    override fun onPause() {
        AtyAppState.setAppInForeground(false)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val pairJson = intent?.getStringExtra("pair_json")
        if (!pairJson.isNullOrBlank()) {
            scannedPayload.value = pairJson
        }
        val toggleStop = intent?.getBooleanExtra("set_emergency_stop", false)
        if (intent?.hasExtra("set_emergency_stop") == true && toggleStop != null) {
            AtyAppState.setEmergencyStopped(toggleStop)
            AtyForegroundService.wsClient?.pushStateUpdate()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("请扫描桌面 ATY-Go 配对二维码")
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
        qrLauncher.launch(options)
    }
}
