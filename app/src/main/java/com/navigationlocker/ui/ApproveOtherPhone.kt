package com.navigationlocker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.navigationlocker.block.PassengerApproval
import com.navigationlocker.data.TripLog
import kotlinx.coroutines.delay

/**
 * Lado del pasajero: escanea el QR del móvil bloqueado con nuestro lector ([QrScanActivity])
 * y muestra el código de 6 cifras que hay que teclear en él. Es una pantalla de esta app,
 * así que funciona aunque este móvil también esté bloqueado.
 */
@Composable
fun ApproveOtherPhoneCard(carConnected: Boolean) {
    val context = LocalContext.current
    var result by remember { mutableStateOf<PassengerApproval.ScanResult?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult // cancelado
        val r = PassengerApproval.approve(res.data?.getStringExtra(QrScanActivity.EXTRA_QR_TEXT), System.currentTimeMillis())
        TripLog.log(if (r is PassengerApproval.ScanResult.Code) "Código de aprobación generado para otro móvil" else "QR de aprobación no válido")
        result = r
    }

    fun scan() = scanner.launch(Intent(context, QrScanActivity::class.java))

    SectionCard {
        CardHeader(
            title = "¿Vas de pasajero?",
            icon = vectorPainter(Icons.Filled.Person),
            subtitle = "Aprueba el desbloqueo de otro móvil: escanea el QR que muestra y dale el código de 6 cifras.",
        )
        if (carConnected) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = AppTheme.status.pending.accent, modifier = Modifier.size(20.dp))
                Text(
                    "Este móvil está conectado al Bluetooth del coche, así que se considera el del conductor y no puede aprobar desbloqueos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.status.pending.accent,
                )
            }
            return@SectionCard
        }

        when (val r = result) {
            is PassengerApproval.ScanResult.Code -> {
                LaunchedEffect(r) {
                    while (System.currentTimeMillis() < r.expiresAtMs) {
                        now = System.currentTimeMillis()
                        delay(1_000)
                    }
                    result = null
                }
                val secondsLeft = ((r.expiresAtMs - now) / 1_000).coerceAtLeast(0)
                Text("Código para el otro móvil", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    r.code.chunked(3).joinToString(" "),
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Código: " + r.code.toList().joinToString(" ") },
                )
                Text(
                    "Escríbelo en el móvil bloqueado. Caduca en $secondsLeft s.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { result = null }) { Text("Hecho") }
            }
            else -> {
                if (r is PassengerApproval.ScanResult.Invalid) {
                    Text(r.reason, style = MaterialTheme.typography.bodyMedium, color = AppTheme.status.error.accent)
                }
                Button(onClick = ::scan, modifier = Modifier.heightIn(min = 48.dp)) { Text("Escanear QR del otro móvil") }
            }
        }
    }
}
