package com.navigationlocker.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.navigationlocker.R
import com.navigationlocker.data.TripHistory
import com.navigationlocker.data.TripRecord
import com.navigationlocker.data.TripStats
import com.navigationlocker.data.UnlockMethod
import kotlinx.coroutines.delay

private const val COLLAPSED_TRIPS = 5
private const val EXPANDED_TRIPS = 100

/** Historial de trayectos: resumen de los últimos 7 días y lista de trayectos. */
@Composable
fun TripHistoryCard() {
    val context = LocalContext.current
    val trips by TripHistory.trips.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Actualiza duraciones de un trayecto en curso.
    LaunchedEffect(trips.firstOrNull()?.isOngoing) {
        while (trips.firstOrNull()?.isOngoing == true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
        now = System.currentTimeMillis()
    }

    SectionCard {
        CardHeader(
            title = "Historial de trayectos",
            icon = painterResource(R.drawable.ic_car),
            subtitle = "Se guarda solo en este móvil. No registra ubicaciones ni rutas.",
        )

        if (trips.isEmpty()) {
            Text(
                "Aún no hay trayectos. Aparecerán aquí cuando la app detecte que vas en coche.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }

        WeekSummary(TripStats.summary(trips, fromMs = now - TripStats.WEEK_MS, nowMs = now))

        Column {
            val shown = trips.take(if (expanded) EXPANDED_TRIPS else COLLAPSED_TRIPS)
            shown.forEachIndexed { index, trip ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TripRow(trip, now, context)
            }
        }
        Row {
            if (trips.size > COLLAPSED_TRIPS) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Ver menos" else "Ver todos (${trips.size})")
                }
            }
            TextButton(onClick = { confirmClear = true }) { Text("Borrar historial") }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("¿Borrar el historial?") },
            text = { Text("Se borrarán todos los trayectos guardados en este móvil. No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    TripHistory.clear()
                    confirmClear = false
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekSummary(summary: com.navigationlocker.data.TripSummary) {
    Text("Últimos 7 días", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        StatTile("${summary.trips}", if (summary.trips == 1) "trayecto" else "trayectos")
        StatTile(TripStats.formatDuration(summary.protectedMs), "protegido")
        StatTile("${summary.blockedAttempts}", "aperturas bloqueadas")
        StatTile("${summary.unlocks}", if (summary.unlocks == 1) "desbloqueo" else "desbloqueos")
    }
}

@Composable
private fun StatTile(value: String, label: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .widthIn(min = 96.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TripRow(trip: TripRecord, now: Long, context: Context) {
    val tones = AppTheme.status
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val day = TripStats.dayLabel(trip.startMs, now)
        val start = TripStats.timeLabel(trip.startMs)
        val end = trip.endMs?.let { "–" + TripStats.timeLabel(it) } ?: ""
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "$day · $start$end · ${TripStats.formatDuration(trip.durationMs(now))}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f, fill = false),
            )
            when {
                trip.isOngoing -> Badge("En curso", tones.ok.accent)
                trip.simulated -> Badge("Prueba", tones.neutral.accent)
                trip.interrupted -> Badge("Interrumpido", tones.pending.accent)
            }
        }
        if (trip.isOngoing && trip.simulated) Badge("Prueba", tones.neutral.accent)

        val blocked = if (trip.blockedAttempts == 0) {
            "Ninguna app bloqueada"
        } else {
            val apps = trip.blockedApps.entries
                .sortedByDescending { it.value }
                .joinToString { (pkg, n) -> if (n > 1) "${appLabel(context, pkg)} ($n)" else appLabel(context, pkg) }
            "${trip.blockedAttempts} ${if (trip.blockedAttempts == 1) "apertura bloqueada" else "aperturas bloqueadas"}: $apps"
        }
        Detail(blocked)

        val unlockAt = trip.unlockAtMs
        if (trip.unlockMethod != null && unlockAt != null) {
            val how = when (trip.unlockMethod) {
                UnlockMethod.CHALLENGE -> "con el reto de pasajero"
                UnlockMethod.PASSENGER_PHONE -> "con la aprobación de un pasajero"
            }
            Detail("Desbloqueado $how tras ${TripStats.formatDuration(unlockAt - trip.startMs)}")
        }
        if (trip.hiddenNotifications > 0) {
            Detail(
                "${trip.hiddenNotifications} ${if (trip.hiddenNotifications == 1) "notificación ocultada" else "notificaciones ocultadas"}",
            )
        }
    }
}

@Composable
private fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
}

private fun appLabel(context: Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)
