package com.navigationlocker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.navigationlocker.data.DrivePhase
import com.navigationlocker.data.DriveStatus
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.TripLog

/** Simulación + diario. Plegado por defecto: no es una función del día a día. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsCard(status: DriveStatus, refresh: Int) {
    var lines by remember(refresh) { mutableStateOf(TripLog.lastLines(40).reversed()) }
    var showAll by remember { mutableStateOf(false) }

    ExpandableCard(
        title = "Diagnóstico y pruebas",
        subtitle = if (status.simulated) "Prueba de bloqueo en curso" else "Simular un trayecto y revisar el diario",
        icon = vectorPainter(Icons.Filled.Build),
        initiallyExpanded = status.simulated,
    ) {
        Text(
            "Prueba de bloqueo",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "Simula un trayecto para comprobar el bloqueo sin conducir. Es solo una prueba: " +
                "no mide nada real y se detiene cuando tú quieras.",
            style = MaterialTheme.typography.bodyMedium,
        )
        when {
            status.simulated ->
                OutlinedButton(onClick = { DrivingStateStore.stopSimulation() }) { Text("Terminar prueba") }
            // También durante una comprobación (p. ej. una falsa alarma con el móvil quieto).
            status.phase != DrivePhase.DRIVING ->
                OutlinedButton(onClick = { DrivingStateStore.startSimulation() }) { Text("Iniciar prueba de bloqueo") }
            else -> Text(
                "No disponible durante un trayecto real.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
            "Diario de trayectos",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "Eventos recientes, del más nuevo al más antiguo. Se guarda solo en este móvil: " +
                "registra fases y velocidades, no tu ruta ni tu ubicación.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (lines.isEmpty()) {
            Text("El diario está vacío.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                (if (showAll) lines else lines.take(6)).forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { lines = TripLog.lastLines(40).reversed() }) { Text("Actualizar") }
            if (lines.size > 6) {
                TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Ver menos" else "Ver más") }
            }
            TextButton(onClick = {
                TripLog.clear()
                lines = emptyList()
            }) { Text("Borrar diario") }
        }
    }
}

@Composable
fun BatteryCard() {
    ExpandableCard(
        title = "Cómo ahorra batería",
        subtitle = "El GPS solo se enciende durante los trayectos",
        icon = vectorPainter(Icons.Filled.Info),
    ) {
        Text("• En reposo el GPS está apagado. Solo escucha el sensor de actividad de Android, que ya funciona siempre.")
        Text("• Cuando Android detecta un vehículo, enciende el GPS un máximo de 3 minutos para confirmar la velocidad.")
        Text("• Durante el trayecto usa ubicación de bajo consumo cada 20 s, solo para saber cuándo paras.")
        Text("• Al terminar el trayecto se apaga todo y desaparece la notificación.")
        Text("• El bloqueo no hace comprobaciones periódicas: solo reacciona cuando abres una app.")
    }
}
