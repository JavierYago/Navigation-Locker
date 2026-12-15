package com.navigationlocker.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import com.navigationlocker.R
import com.navigationlocker.block.AllowList
import com.navigationlocker.block.BlockerAccessibilityService
import com.navigationlocker.data.DrivePhase
import com.navigationlocker.data.DriveStatus
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.detection.ActivityTransitions
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { NavigationLockerTheme { MainScreen() } }
    }
}

// ---------------------------------------------------------------------------------------------
// Estado de protección: se calcula con el estado REAL (servicio conectado + permisos esenciales),
// no solo con el interruptor.
// ---------------------------------------------------------------------------------------------

private enum class Protection { DISABLED, ATTENTION, READY, CHECKING, ACTIVE, PASSENGER }

private fun protectionOf(status: DriveStatus, blockerRunning: Boolean, essentialsReady: Boolean): Protection = when {
    !status.protectionEnabled -> Protection.DISABLED
    // Tiene prioridad sobre cualquier otro estado: sin servicio o sin permisos esenciales no hay protección.
    !blockerRunning || !essentialsReady -> Protection.ATTENTION
    status.phase == DrivePhase.DRIVING && status.passengerUnlocked -> Protection.PASSENGER
    status.isBlocking -> Protection.ACTIVE
    status.phase == DrivePhase.CONFIRMING -> Protection.CHECKING
    else -> Protection.READY
}

// ---------------------------------------------------------------------------------------------
// Pasos de preparación (mismos permisos y flujos de solicitud que antes).
// ---------------------------------------------------------------------------------------------

private class SetupStep(
    val title: String,
    val description: String,
    val icon: SetupIcon,
    val done: Boolean,
    /** Sin él la protección no funciona (se muestra "Atención requerida"). */
    val essential: Boolean,
    val actionLabel: String,
    /** Texto de estado si no está listo ("Pendiente" o "Detenido"). */
    val pendingLabel: String = "Pendiente",
    val action: () -> Unit,
)

private enum class SetupIcon { LOCATION, CAR, NOTIFICATIONS, BLUETOOTH, LOCK }

@Composable
private fun SetupIcon.painter(): Painter = when (this) {
    SetupIcon.LOCATION -> vectorPainter(Icons.Filled.LocationOn)
    SetupIcon.CAR -> painterResource(R.drawable.ic_car)
    SetupIcon.NOTIFICATIONS -> vectorPainter(Icons.Filled.Notifications)
    SetupIcon.BLUETOOTH -> painterResource(R.drawable.ic_bluetooth)
    SetupIcon.LOCK -> vectorPainter(Icons.Filled.Lock)
}

private fun openAppSettings(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
)

private fun openAccessibilitySettings(context: Context) =
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

@Composable
private fun rememberSetupSteps(refresh: Int, blockerRunning: Boolean, onChanged: () -> Unit): List<SetupStep> {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    fun has(permission: String) = Setup.granted(context, permission)

    // Leer `refresh` hace que se recalcule al volver a la app (p. ej. desde Ajustes).
    return remember(refresh, blockerRunning) {
        val accessibilityEnabled = Setup.accessibilityEnabled(context)
        buildList {
            add(
                SetupStep(
                    title = "Ubicación precisa",
                    description = "Mide la velocidad. Solo se usa durante un trayecto.",
                    icon = SetupIcon.LOCATION,
                    done = has(Manifest.permission.ACCESS_FINE_LOCATION),
                    essential = true,
                    actionLabel = "Permitir",
                ) {
                    permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(
                    SetupStep(
                        title = "Ubicación todo el tiempo",
                        description = "Mide la velocidad con la pantalla apagada. Elige \"Permitir todo el tiempo\".",
                        icon = SetupIcon.LOCATION,
                        done = has(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                        essential = true,
                        actionLabel = "Permitir",
                    ) {
                        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) {
                            permissions.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        } else {
                            openAppSettings(context)
                        }
                    },
                )
                add(
                    SetupStep(
                        title = "Actividad física",
                        description = "Android avisa cuando vas en un vehículo, sin tener el GPS encendido.",
                        icon = SetupIcon.CAR,
                        done = has(Manifest.permission.ACTIVITY_RECOGNITION),
                        essential = true,
                        actionLabel = "Permitir",
                    ) { permissions.launch(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)) },
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(
                    SetupStep(
                        title = "Notificaciones",
                        description = "Aviso discreto mientras dura un trayecto.",
                        icon = SetupIcon.NOTIFICATIONS,
                        done = has(Manifest.permission.POST_NOTIFICATIONS),
                        essential = false,
                        actionLabel = "Permitir",
                    ) { permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) },
                )
            }
            add(
                SetupStep(
                    title = "Acceso a notificaciones",
                    description = "Mientras conduces, oculta y silencia las notificaciones de las apps bloqueadas " +
                        "para que no se pueda responder desde la barra. Al terminar verás un resumen.",
                    icon = SetupIcon.NOTIFICATIONS,
                    done = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
                    essential = false,
                    actionLabel = "Abrir ajustes",
                ) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(
                    SetupStep(
                        title = "Dispositivos cercanos",
                        description = "Detecta si el móvil está conectado al Bluetooth del coche.",
                        icon = SetupIcon.BLUETOOTH,
                        done = has(Manifest.permission.BLUETOOTH_CONNECT),
                        essential = false,
                        actionLabel = "Permitir",
                    ) { permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT)) },
                )
            }
            add(
                SetupStep(
                    title = STEP_BLOCKER,
                    description = if (accessibilityEnabled && !blockerRunning) {
                        "Activado pero detenido por el sistema. Desactívalo y vuelve a activarlo."
                    } else {
                        "Bloquea las apps. Solo comprueba qué app se abre, nunca su contenido. " +
                            "Si aparece \"Ajuste restringido\": Ajustes > Apps > Navigation Locker > ⋮ > Permitir ajustes restringidos."
                    },
                    icon = SetupIcon.LOCK,
                    done = accessibilityEnabled && blockerRunning,
                    essential = true,
                    actionLabel = "Abrir ajustes",
                    pendingLabel = if (accessibilityEnabled && !blockerRunning) "Detenido" else "Pendiente",
                ) { openAccessibilitySettings(context) },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pantalla principal: estado → preparación → ajustes → diagnóstico y ayuda.
// ---------------------------------------------------------------------------------------------

private const val SETUP_ITEM_INDEX = 2

@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val status by DrivingStateStore.status.collectAsStateWithLifecycle()
    val blockerRunning by BlockerAccessibilityService.running.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refresh++
        AllowList.invalidate()
        ActivityTransitions.register(context)
    }

    val steps = rememberSetupSteps(refresh, blockerRunning, onChanged = { refresh++ })
    val essentialsReady = steps.filter { it.essential && it.title != STEP_BLOCKER }.all { it.done }
    val protection = protectionOf(status, blockerRunning, essentialsReady)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header() }
            item {
                StatusHero(
                    status = status,
                    protection = protection,
                    blockerRunning = blockerRunning,
                    accessibilityEnabled = Setup.accessibilityEnabled(context),
                    firstMissing = steps.firstOrNull { it.essential && !it.done },
                    onReviewSetup = { scope.launch { listState.animateScrollToItem(SETUP_ITEM_INDEX) } },
                )
            }
            item { SetupSection(steps) }
            item { ApproveOtherPhoneCard(carConnected = status.carConnected) }
            item { TripHistoryCard() }

            item { SectionTitle("Ajustes") }
            item { AllowedAppsCard(locked = status.isBlocking) }
            item { CarDevicesCard(locked = status.isBlocking, refresh = refresh) }
            if (isXiaomi()) item { XiaomiCard() }

            item { SectionTitle("Diagnóstico y ayuda") }
            item { DiagnosticsCard(status, refresh) }
            item { BatteryCard() }
        }
    }
}

private const val STEP_BLOCKER = "Servicio de bloqueo (accesibilidad)"

@Composable
private fun Header() {
    Row(
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_shield_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(32.dp),
        )
        Column {
            Text(
                "Navigation Locker",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "Protección al conducir",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tarjeta principal de estado
// ---------------------------------------------------------------------------------------------

private class HeroContent(val title: String, val body: String, val tone: StatusTone, val icon: Painter)

@Composable
private fun heroContent(
    protection: Protection,
    status: DriveStatus,
    blockerRunning: Boolean,
    accessibilityEnabled: Boolean,
    firstMissing: SetupStep?,
): HeroContent {
    val tones = AppTheme.status
    return when (protection) {
        Protection.DISABLED -> HeroContent(
            "Protección desactivada",
            if (status.phase == DrivePhase.IDLE) {
                "No se bloqueará ninguna app al conducir. Actívala con el interruptor de abajo."
            } else {
                "Hay un trayecto en curso, pero no se está bloqueando nada."
            },
            tones.neutral,
            vectorPainter(Icons.Filled.Info),
        )
        Protection.ATTENTION -> when {
            !blockerRunning && accessibilityEnabled -> HeroContent(
                "El bloqueo no está funcionando",
                "El servicio de accesibilidad está detenido. Pasa si el sistema cierra la app (por ejemplo, " +
                    "al deslizarla en Recientes). Entra en Accesibilidad > Aplicaciones descargadas > " +
                    "Navigation Locker, desactívalo y vuelve a activarlo.",
                tones.error,
                vectorPainter(Icons.Filled.Warning),
            )
            !blockerRunning -> HeroContent(
                "Falta activar el servicio de bloqueo",
                "Sin el servicio de accesibilidad no se puede bloquear ninguna app.",
                tones.error,
                vectorPainter(Icons.Filled.Warning),
            )
            else -> HeroContent(
                "Atención: falta un permiso",
                "Sin \"${firstMissing?.title ?: "un permiso esencial"}\" la app no puede detectar los trayectos.",
                tones.pending,
                vectorPainter(Icons.Filled.Warning),
            )
        }
        Protection.READY -> HeroContent(
            "Protección lista",
            "Esperando un trayecto. El bloqueo se activa solo cuando Android detecta que vas en coche.",
            tones.ok,
            painterResource(R.drawable.ic_shield_check),
        )
        Protection.CHECKING -> HeroContent(
            "Comprobando trayecto",
            "Android ha detectado un vehículo. Se confirma con la velocidad antes de bloquear.",
            tones.pending,
            painterResource(R.drawable.ic_car),
        )
        Protection.ACTIVE -> HeroContent(
            if (status.simulated) "Bloqueo activo (prueba)" else "Protección activa",
            if (status.simulated) {
                "Simulación de prueba, no es un trayecto real. Abre otra app para ver el bloqueo."
            } else {
                "Trayecto en curso: las apps que distraen están bloqueadas."
            },
            tones.ok,
            vectorPainter(Icons.Filled.Lock),
        )
        Protection.PASSENGER -> HeroContent(
            "Desbloqueado por pasajero",
            "Las apps están disponibles hasta que termine este trayecto.",
            tones.neutral,
            vectorPainter(Icons.Filled.Person),
        )
    }
}

@Composable
private fun StatusHero(
    status: DriveStatus,
    protection: Protection,
    blockerRunning: Boolean,
    accessibilityEnabled: Boolean,
    firstMissing: SetupStep?,
    onReviewSetup: () -> Unit,
) {
    val context = LocalContext.current
    val content = heroContent(protection, status, blockerRunning, accessibilityEnabled, firstMissing)
    val tone = content.tone

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = tone.container,
        contentColor = tone.onContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Estado: icono + título + explicación, leídos juntos por TalkBack y anunciados al cambiar.
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                },
            ) {
                CircleIcon(content.icon, background = tone.accent, tint = MaterialTheme.colorScheme.surface)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (status.simulated) {
                        Text(
                            "PRUEBA · SIMULACIÓN",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = tone.onContainer,
                        )
                    }
                    Text(content.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(content.body, style = MaterialTheme.typography.bodyMedium)
                    speedText(status)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }

            when {
                protection == Protection.ATTENTION && !blockerRunning ->
                    Button(
                        onClick = { openAccessibilitySettings(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = tone.accent, contentColor = MaterialTheme.colorScheme.surface),
                    ) { Text("Abrir Accesibilidad") }
                protection == Protection.ATTENTION ->
                    Button(
                        onClick = onReviewSetup,
                        colors = ButtonDefaults.buttonColors(containerColor = tone.accent, contentColor = MaterialTheme.colorScheme.surface),
                    ) { Text("Revisar configuración") }
            }

            if (status.simulated) {
                OutlinedButton(onClick = { DrivingStateStore.stopSimulation() }) { Text("Terminar prueba") }
            }

            HorizontalDivider(color = tone.onContainer.copy(alpha = 0.15f))
            ProtectionSwitch(status)
        }
    }
}

/** No mostramos "0 km/h" como si fuera una medición: sin trayecto no hay velocidad. */
private fun speedText(status: DriveStatus): String? = when {
    status.phase == DrivePhase.IDLE -> null
    status.simulated -> "Velocidad simulada: ${status.speedKmh.roundToInt()} km/h"
    status.speedKmh < 1f && status.phase == DrivePhase.CONFIRMING -> "Midiendo velocidad…"
    else -> "Velocidad aproximada: ${status.speedKmh.roundToInt()} km/h"
}

@Composable
private fun ProtectionSwitch(status: DriveStatus) {
    val locked = status.isBlocking
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = status.protectionEnabled,
                enabled = !locked,
                role = Role.Switch,
                onValueChange = { DrivingStateStore.setProtectionEnabled(it) },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Protección al conducir", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    locked -> "No se puede desactivar durante un trayecto bloqueado."
                    status.protectionEnabled -> "Bloquea las apps que distraen cuando vas en coche."
                    else -> "Desactivada: no se bloqueará nada."
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(
            checked = status.protectionEnabled,
            onCheckedChange = null, // la fila completa es el control (área táctil grande)
            enabled = !locked,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Preparación guiada
// ---------------------------------------------------------------------------------------------

@Composable
private fun SetupSection(steps: List<SetupStep>) {
    val doneCount = steps.count { it.done }
    val allDone = doneCount == steps.size
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val tones = AppTheme.status

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Preparación",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Text(
                "$doneCount de ${steps.size} listos",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = { doneCount / steps.size.toFloat() },
            color = if (allDone) tones.ok.accent else tones.pending.accent,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "$doneCount de ${steps.size} pasos listos" },
        )

        if (allDone && !showCompleted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tones.ok.accent)
                Text("Configuración completa", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { showCompleted = true }) { Text("Ver pasos") }
            }
            return@SectionCard
        }

        // Pendientes primero.
        steps.sortedBy { it.done }.forEach { step -> SetupRow(step) }
        if (allDone) {
            TextButton(onClick = { showCompleted = false }) { Text("Ocultar pasos") }
        }
    }
}

@Composable
private fun SetupRow(step: SetupStep) {
    val tones = AppTheme.status
    val tone = if (step.done) tones.ok else if (step.pendingLabel == "Detenido") tones.error else tones.pending
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = if (step.done) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(step.icon.painter(), contentDescription = null, tint = tone.accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(step.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (step.done) "Listo" else step.pendingLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = tone.accent,
                )
                if (!step.done) {
                    Text(step.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Acción debajo del texto: no se comprime con descripciones largas ni con letra grande.
            if (!step.done) {
                FilledTonalButton(onClick = step.action, modifier = Modifier.padding(top = 6.dp)) { Text(step.actionLabel) }
            }
        }
        if (step.done) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tones.ok.accent)
        }
    }
}
