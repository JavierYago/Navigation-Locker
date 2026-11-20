package com.navigationlocker.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.navigationlocker.block.AllowList
import com.navigationlocker.block.AppEntry
import com.navigationlocker.block.BlockerAccessibilityService
import com.navigationlocker.block.InstalledApps
import com.navigationlocker.data.DrivePhase
import com.navigationlocker.data.DriveStatus
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.Prefs
import com.navigationlocker.data.TripLog
import com.navigationlocker.detection.ActivityTransitions
import com.navigationlocker.detection.CarDevices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NavigationLockerTheme { MainScreen() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val status by DrivingStateStore.status.collectAsStateWithLifecycle()
    val blockerRunning by BlockerAccessibilityService.running.collectAsStateWithLifecycle()
    // Se incrementa al volver a la app (p. ej. desde Ajustes) para releer permisos.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refresh++
        AllowList.invalidate()
        ActivityTransitions.register(context)
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Navigation Locker") }) }) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (status.protectionEnabled && !blockerRunning) item { BlockerDownCard() }
            item { StatusCard(status) }
            item { SetupCard(refresh, blockerRunning, onChanged = { refresh++ }) }
            if (isXiaomi()) item { XiaomiCard() }
            item { AllowedAppsCard(locked = status.isBlocking) }
            item { CarDevicesCard(locked = status.isBlocking, refresh = refresh) }
            item { TripLogCard(refresh) }
            item { BatteryCard() }
        }
    }
}

@Composable
private fun StatusCard(status: DriveStatus) {
    val (title, color) = when {
        status.isBlocking -> "Conduciendo: apps bloqueadas" to MaterialTheme.colorScheme.errorContainer
        status.phase == DrivePhase.DRIVING && status.passengerUnlocked ->
            "En coche: desbloqueado por pasajero" to MaterialTheme.colorScheme.tertiaryContainer
        status.phase == DrivePhase.DRIVING -> "En coche (protección desactivada)" to MaterialTheme.colorScheme.surfaceVariant
        status.phase == DrivePhase.CONFIRMING ->
            "Vehículo detectado, comprobando velocidad…" to MaterialTheme.colorScheme.secondaryContainer
        else -> "En reposo" to MaterialTheme.colorScheme.primaryContainer
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (status.phase != DrivePhase.IDLE) {
                Text("Velocidad: ${status.speedKmh.roundToInt()} km/h" + if (status.simulated) " (simulada)" else "")
            }
            Text(if (status.carConnected) "Conectado al Bluetooth del coche" else "Sin Bluetooth de coche conectado")

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = status.protectionEnabled,
                    onCheckedChange = { DrivingStateStore.setProtectionEnabled(it) },
                    enabled = !status.isBlocking,
                )
                Spacer(Modifier.width(12.dp))
                Text("Protección activada")
            }

            when {
                status.simulated -> Button(onClick = { DrivingStateStore.stopSimulation() }) { Text("Terminar simulación") }
                status.phase == DrivePhase.IDLE ->
                    OutlinedButton(onClick = { DrivingStateStore.startSimulation() }) { Text("Simular conducción (prueba)") }
            }
            if (status.simulated) {
                Text(
                    "Abre ahora otra app (WhatsApp, Instagram…) para ver el bloqueo.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun BlockerDownCard() {
    val context = LocalContext.current
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⚠ El bloqueo NO está funcionando", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "El servicio de accesibilidad está detenido. Pasa si el sistema cierra la app (por ejemplo, " +
                    "al deslizarla en Recientes). Entra en Accesibilidad > Aplicaciones descargadas > " +
                    "Navigation Locker, desactívalo y vuelve a activarlo.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text("Abrir Accesibilidad", color = MaterialTheme.colorScheme.onError)
            }
        }
    }
}

private fun isXiaomi(): Boolean =
    Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

@Composable
private fun XiaomiCard() {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ajustes de Xiaomi (importante)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Xiaomi cierra las apps en segundo plano para ahorrar batería y eso detiene el bloqueo. " +
                    "En la pantalla que se abre:",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("1. Activa \"Inicio automático\".", style = MaterialTheme.typography.bodySmall)
            Text("2. Ahorro de batería → \"Sin restricciones\".", style = MaterialTheme.typography.bodySmall)
            Text(
                "Nuestro consumo sigue siendo mínimo: el GPS solo se enciende en los trayectos.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }) { Text("Abrir ajustes de la app") }
        }
    }
}

private class SetupItem(val title: String, val description: String, val done: Boolean, val action: () -> Unit)

@Composable
private fun SetupCard(refresh: Int, blockerRunning: Boolean, onChanged: () -> Unit) {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    fun has(permission: String) = Setup.granted(context, permission)
    fun openAppSettings() = context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )

    // Leer `refresh` hace que esta tarjeta se recalcule al volver a la app.
    val items = remember(refresh, blockerRunning) {
        val accessibilityEnabled = Setup.accessibilityEnabled(context)
        buildList {
            add(
                SetupItem(
                    "Ubicación precisa",
                    "Para medir la velocidad. Solo se usa durante un trayecto.",
                    has(Manifest.permission.ACCESS_FINE_LOCATION),
                ) {
                    permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(
                    SetupItem(
                        "Ubicación: permitir todo el tiempo",
                        "Para medir la velocidad con la pantalla apagada. Elige \"Permitir todo el tiempo\".",
                        has(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                    ) {
                        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) {
                            permissions.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        } else {
                            openAppSettings()
                        }
                    },
                )
                add(
                    SetupItem(
                        "Actividad física",
                        "Android avisa cuando vas en un vehículo. Es lo que permite no tener el GPS encendido.",
                        has(Manifest.permission.ACTIVITY_RECOGNITION),
                    ) { permissions.launch(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)) },
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(
                    SetupItem(
                        "Notificaciones",
                        "Aviso discreto mientras dura un trayecto (Android lo exige).",
                        has(Manifest.permission.POST_NOTIFICATIONS),
                    ) { permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) },
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(
                    SetupItem(
                        "Dispositivos cercanos",
                        "Para saber si el móvil está conectado al Bluetooth del coche (= móvil del conductor).",
                        has(Manifest.permission.BLUETOOTH_CONNECT),
                    ) { permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT)) },
                )
            }
            add(
                SetupItem(
                    "Servicio de accesibilidad",
                    if (accessibilityEnabled && !blockerRunning) {
                        "Está activado pero detenido por el sistema. Desactívalo y vuelve a activarlo."
                    } else {
                        "Es lo que bloquea las apps. Solo mira qué app se abre, nunca su contenido. " +
                            "Si aparece \"Ajuste restringido\": Ajustes > Apps > Navigation Locker > ⋮ > Permitir ajustes restringidos."
                    },
                    accessibilityEnabled && blockerRunning,
                ) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            )
        }
    }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val pending = items.count { !it.done }
            Text("Configuración", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                if (pending == 0) "Todo listo." else "Faltan $pending pasos.",
                style = MaterialTheme.typography.bodySmall,
            )
            items.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontWeight = FontWeight.SemiBold)
                        Text(item.description, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (item.done) {
                        Text("✓", color = Color(0xFF2E7D32), style = MaterialTheme.typography.titleLarge)
                    } else {
                        Button(onClick = item.action) { Text("Activar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllowedAppsCard(locked: Boolean) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var allowed by remember { mutableStateOf(Prefs.allowedPackages) }
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val initiallyAllowed = Prefs.allowedPackages
        apps = withContext(Dispatchers.IO) {
            InstalledApps.launchable(context)
                .sortedWith(compareByDescending<AppEntry> { it.pkg in initiallyAllowed }.thenBy { it.label.lowercase() })
        }
    }

    fun toggle(pkg: String) {
        if (locked) return
        allowed = if (pkg in allowed) allowed - pkg else allowed + pkg
        Prefs.allowedPackages = allowed
    }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Apps permitidas al conducir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Teléfono, emergencias, teclado y pantalla de inicio están siempre permitidos. " +
                    "Las llamadas y la música por el Bluetooth del coche funcionan siempre.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (locked) {
                Text("No se puede cambiar mientras conduces.", color = MaterialTheme.colorScheme.error)
            }
            val list = apps
            if (list == null) {
                CircularProgressIndicator(Modifier.padding(8.dp))
            } else {
                val shown = if (expanded) list else list.take(8)
                shown.forEach { app ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !locked) { toggle(app.pkg) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = app.pkg in allowed, onCheckedChange = { toggle(app.pkg) }, enabled = !locked)
                        Text(app.label)
                    }
                }
                if (list.size > 8) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Ver menos" else "Ver todas (${list.size})")
                    }
                }
            }
        }
    }
}

@Composable
private fun CarDevicesCard(locked: Boolean, refresh: Int) {
    val context = LocalContext.current
    var devices by remember(refresh) { mutableStateOf(CarDevices.list(context)) }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Bluetooth del coche", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Si el móvil está conectado a uno de estos coches se considera el del conductor " +
                    "y no puede desbloquearse con el reto de pasajero.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (devices.isEmpty()) {
                Text(
                    if (CarDevices.hasBluetoothPermission(context)) {
                        "No hay dispositivos emparejados. Conecta el móvil al coche y aparecerá aquí."
                    } else {
                        "Activa \"Dispositivos cercanos\" para ver tus dispositivos Bluetooth."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            devices.forEach { device ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(device.name)
                        Text(
                            if (device.connected) "Conectado ahora" else "No conectado",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text("Es un coche", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = device.isCar,
                        onCheckedChange = {
                            CarDevices.setIsCar(device.address, it)
                            devices = CarDevices.list(context)
                        },
                        enabled = !locked,
                    )
                }
            }
        }
    }
}

@Composable
private fun TripLogCard(refresh: Int) {
    var lines by remember(refresh) { mutableStateOf(TripLog.lastLines(40).reversed()) }
    var expanded by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Diario de trayectos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Lo que ha detectado la app, empezando por lo más reciente. Sirve para revisar una prueba en coche.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (lines.isEmpty()) {
                Text("Vacío.", style = MaterialTheme.typography.bodySmall)
            } else {
                (if (expanded) lines else lines.take(6)).forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
            Row {
                TextButton(onClick = { lines = TripLog.lastLines(40).reversed() }) { Text("Actualizar") }
                if (lines.size > 6) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Ver menos" else "Ver más") }
                }
                TextButton(onClick = {
                    TripLog.clear()
                    lines = emptyList()
                }) { Text("Borrar") }
            }
        }
    }
}

@Composable
private fun BatteryCard() {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Cómo ahorra batería", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("• En reposo el GPS está apagado. Solo escucha el sensor de actividad de Android, que ya funciona siempre.")
            Text("• Cuando Android detecta un vehículo, enciende el GPS un máximo de 3 minutos para confirmar la velocidad.")
            Text("• Durante el trayecto usa ubicación de bajo consumo cada 20 s, solo para saber cuándo paras.")
            Text("• Al terminar el trayecto se apaga todo y desaparece la notificación.")
            Text("• El bloqueo no hace comprobaciones periódicas: solo reacciona cuando abres una app.")
        }
    }
}
