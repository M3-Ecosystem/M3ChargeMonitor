package com.m3.chargemonitor

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.m3.designsystem.components.M3NavigationBar
import com.m3.designsystem.components.M3NavigationItem
import com.m3.designsystem.theme.ReadYouTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
                    val wantService = ChargeMonitor.state.value.charging || Prefs.autoStart(this@MainActivity)
                    if (wantService && !ChargeMonitor.serviceRunning) {
                        startForegroundService(Intent(this@MainActivity, ChargeService::class.java))
                    }
                    delay(1500)
                }
            }
        }

        setContent {
            ReadYouTheme(darkTheme = isSystemInDarkTheme()) { AppRoot() }
        }
    }
}

private fun requestBatteryExemption(context: Context) {
    val pm = context.getSystemService(PowerManager::class.java) ?: return
    if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            )
        }
    }
}

/** Ouvre les réglages Android de la catégorie « Veille » pour que l'utilisateur puisse la désactiver. */
private fun openWatchChannelSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, AutoStart.WATCH_CHANNEL)
        )
    }
}

@Composable
private fun AppRoot() {
    val ctx = LocalContext.current
    val store = remember { SessionStore.get(ctx) }
    val state by ChargeMonitor.state.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var label by remember { mutableStateOf(Prefs.label(ctx)) }
    var autoStart by remember { mutableStateOf(Prefs.autoStart(ctx)) }
    var sessions by remember { mutableStateOf(emptyList<SessionRecord>()) }
    var labels by remember { mutableStateOf(emptyList<String>()) }
    var reload by remember { mutableIntStateOf(0) }

    var autoLog by remember { mutableStateOf(Prefs.autoLog(ctx)) }
    var batteryExempt by remember { mutableStateOf(true) }
    var pickCharger by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<SessionRecord?>(null) }
    var renaming by remember { mutableStateOf<SessionRecord?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val pm = ctx.getSystemService(PowerManager::class.java)
        while (true) {
            autoLog = Prefs.autoLog(ctx)
            batteryExempt = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true
            delay(2000)
        }
    }

    LaunchedEffect(tab, reload) {
        val (all, names) = withContext(Dispatchers.IO) { store.all() to store.labels() }
        sessions = all
        labels = names
    }

    val navItems = remember {
        listOf(
            M3NavigationItem("Charge", Icons.Outlined.Bolt),
            M3NavigationItem("Historique", Icons.Outlined.History),
            M3NavigationItem("Chargeurs", Icons.Outlined.BarChart),
        )
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> ChargeScreen(
                    s = state,
                    label = label,
                    onPickLabel = { pickCharger = true },
                    autoStart = autoStart,
                    onAutoStart = { on ->
                        autoStart = on
                        Prefs.setAutoStart(ctx, on)
                        if (on) {
                            AutoStart.startWatcher(ctx)
                            requestBatteryExemption(ctx)
                        } else if (!ChargeMonitor.state.value.charging) {
                            AutoStart.stopWatcher(ctx)
                        } else {
                            Prefs.setAutoLog(ctx, "")
                        }
                    },
                    autoLog = autoLog,
                    batteryExempt = batteryExempt,
                    onRequestExemption = { requestBatteryExemption(ctx) },
                    onHideNotification = { openWatchChannelSettings(ctx) },
                )
                1 -> HistoryScreen(sessions) { selected = it; confirmDelete = false }
                else -> CompareScreen(sessions)
            }
        }
        M3NavigationBar(items = navItems, selectedIndex = tab, onItemSelected = { tab = it })
    }

    if (pickCharger) {
        LabelDialog(
            title = "Chargeur et câble",
            current = label,
            suggestions = labels,
            onDismiss = { pickCharger = false },
            onConfirm = { v -> label = v; Prefs.setLabel(ctx, v); pickCharger = false; reload++ },
        )
    }

    selected?.let { r ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (r.label.isEmpty()) "Session sans nom" else r.label) },
            text = { Text("${Format.date(r.startMs)} · ${r.startLevel} % → ${r.endLevel} % · pic ${Format.watts(r.peakW)} W") },
            confirmButton = { TextButton(onClick = { renaming = r; selected = null }) { Text("Nommer") } },
            dismissButton = {
                TextButton(onClick = {
                    if (confirmDelete) {
                        val id = r.id
                        selected = null
                        lifecycleScopeDelete(store, id) { reload++ }
                    } else confirmDelete = true
                }) { Text(if (confirmDelete) "Confirmer la suppression" else "Supprimer") }
            },
        )
    }

    renaming?.let { r ->
        LabelDialog(
            title = "Nommer la session",
            current = r.label,
            suggestions = labels,
            onDismiss = { renaming = null },
            onConfirm = { v ->
                renaming = null
                lifecycleScopeRename(store, r.id, v) { reload++ }
            },
        )
    }
}

private fun lifecycleScopeDelete(store: SessionStore, id: Long, done: () -> Unit) {
    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
        store.delete(id)
        withContext(Dispatchers.Main) { done() }
    }
}

private fun lifecycleScopeRename(store: SessionStore, id: Long, label: String, done: () -> Unit) {
    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
        store.setLabel(id, label)
        withContext(Dispatchers.Main) { done() }
    }
}
