package com.m3.chargemonitor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.m3.designsystem.theme.ReadYouTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Tant que l'écran est visible : on mesure (si le service ne le fait pas) et on lance le service dès que ça charge.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (!ChargeMonitor.serviceRunning) ChargeMonitor.sample(applicationContext)
                    if (ChargeMonitor.state.value.charging && !ChargeMonitor.serviceRunning) {
                        startForegroundService(Intent(this@MainActivity, ChargeService::class.java))
                    }
                    delay(1500)
                }
            }
        }

        setContent {
            ReadYouTheme(darkTheme = isSystemInDarkTheme()) {
                val state by ChargeMonitor.state.collectAsState()
                ChargeScreen(state)
            }
        }
    }
}
