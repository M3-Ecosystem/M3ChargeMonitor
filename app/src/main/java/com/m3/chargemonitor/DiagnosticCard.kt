package com.m3.chargemonitor

/* MODE DIAGNOSTIC TEMPORAIRE : voir Diagnostic.kt pour savoir comment le retirer. */

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.m3.designsystem.theme.ReadYouShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DiagnosticCard() {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val st by Diagnostic.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    // Resynchronise l'état si l'app a été relancée pendant un enregistrement.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Diagnostic.refresh(ctx) } }

    Surface(color = cs.surfaceContainer, contentColor = cs.onSurface, shape = ReadYouShape.card, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Diagnostic (temporaire)", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                "Enregistre les valeurs brutes d'Android pour vérifier la fiabilité des mesures. Sera retiré ensuite.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            if (st.recording) {
                Text("Enregistrement en cours : ${st.rows} mesures", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Copie de sécurité dans Téléchargements toutes les 5 minutes.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { scope.launch { message = withContext(Dispatchers.IO) { Diagnostic.stop(ctx) } } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Arrêter et exporter") }
            } else {
                Button(
                    onClick = {
                        Diagnostic.start(ctx)
                        message = "Enregistrement démarré. Chaque enregistrement a son propre fichier."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Démarrer l'enregistrement") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { scope.launch { message = withContext(Dispatchers.IO) { Diagnostic.exportCsv(ctx) } } },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Exporter le dernier CSV dans Téléchargements") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { scope.launch { message = withContext(Dispatchers.IO) { Diagnostic.exportProbe(ctx) } } },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Sonder le système (rapport .txt)") }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}
