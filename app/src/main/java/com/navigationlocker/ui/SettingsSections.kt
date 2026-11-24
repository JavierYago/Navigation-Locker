package com.navigationlocker.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.navigationlocker.R
import com.navigationlocker.block.AppEntry
import com.navigationlocker.block.InstalledApps
import com.navigationlocker.data.Prefs
import com.navigationlocker.detection.CarDevices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COLLAPSED_APPS = 8
private const val ICON_PX = 96

private class AppRow(val entry: AppEntry, val icon: ImageBitmap?)

private fun loadApps(context: Context, initiallyAllowed: Set<String>): List<AppRow> {
    val pm = context.packageManager
    return InstalledApps.launchable(context)
        .sortedWith(compareByDescending<AppEntry> { it.pkg in initiallyAllowed }.thenBy { it.label.lowercase() })
        .map { entry ->
            val icon = runCatching { pm.getApplicationIcon(entry.pkg).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
            AppRow(entry, icon)
        }
}

/** Aviso de por qué un control no se puede cambiar (con icono, no solo color). */
@Composable
private fun LockedNote(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = AppTheme.status.pending.accent, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AppTheme.status.pending.accent, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun AllowedAppsCard(locked: Boolean) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppRow>?>(null) }
    var allowed by remember { mutableStateOf(Prefs.allowedPackages) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val initiallyAllowed = Prefs.allowedPackages
        apps = withContext(Dispatchers.IO) { loadApps(context, initiallyAllowed) }
    }

    fun toggle(pkg: String) {
        if (locked) return
        allowed = if (pkg in allowed) allowed - pkg else allowed + pkg
        Prefs.allowedPackages = allowed
    }

    SectionCard {
        CardHeader(
            title = "Apps permitidas al conducir",
            icon = vectorPainter(Icons.Filled.Settings),
            subtitle = "Las marcadas se pueden abrir durante un trayecto; el resto se bloquea. " +
                "Teléfono, emergencias, teclado e inicio están siempre permitidos.",
        )
        if (locked) LockedNote("No se puede cambiar durante un trayecto bloqueado.")

        val list = apps
        if (list == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Text("Cargando apps…", style = MaterialTheme.typography.bodyMedium)
            }
            return@SectionCard
        }

        val allowedCount = list.count { it.entry.pkg in allowed }
        Text(
            "$allowedCount permitidas de ${list.size}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (list.size > COLLAPSED_APPS) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Buscar app") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Borrar búsqueda") }
                    }
                },
            )
        }

        val filtered = if (query.isBlank()) list else list.filter { it.entry.label.contains(query.trim(), ignoreCase = true) }
        val shown = if (query.isBlank() && !expanded) filtered.take(COLLAPSED_APPS) else filtered

        if (filtered.isEmpty()) {
            Text("Ninguna app coincide con \"$query\".", style = MaterialTheme.typography.bodyMedium)
        }
        Column {
            shown.forEachIndexed { index, app ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                AppToggleRow(app, checked = app.entry.pkg in allowed, enabled = !locked) { toggle(app.entry.pkg) }
            }
        }
        if (query.isBlank() && list.size > COLLAPSED_APPS) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Mostrar menos" else "Ver todas las apps (${list.size})")
            }
        }
    }
}

@Composable
private fun AppToggleRow(app: AppRow, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val icon = app.icon
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
        } else {
            Box(
                Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(app.entry.label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (checked) "Permitida al conducir" else "Bloqueada al conducir",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun CarDevicesCard(locked: Boolean, refresh: Int) {
    val context = LocalContext.current
    var devices by remember(refresh) { mutableStateOf(CarDevices.list(context)) }

    SectionCard {
        CardHeader(
            title = "Bluetooth del coche",
            icon = painterResource(R.drawable.ic_bluetooth),
            subtitle = "Si el móvil está conectado a un dispositivo marcado como coche, se considera el del " +
                "conductor y no puede desbloquearse como pasajero. Esto no conecta ni desconecta el Bluetooth.",
        )
        if (locked) LockedNote("No se puede cambiar durante un trayecto bloqueado.")

        if (devices.isEmpty()) {
            Text(
                if (CarDevices.hasBluetoothPermission(context)) {
                    "No hay dispositivos emparejados. Conecta el móvil al coche y aparecerá aquí."
                } else {
                    "Activa \"Dispositivos cercanos\" en Preparación para ver tus dispositivos Bluetooth."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column {
            devices.forEachIndexed { index, device ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .toggleable(
                            value = device.isCar,
                            enabled = !locked,
                            role = Role.Switch,
                            onValueChange = {
                                CarDevices.setIsCar(device.address, it)
                                devices = CarDevices.list(context)
                            },
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(device.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (device.connected) "Conectado ahora" else "No conectado",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (device.connected) AppTheme.status.ok.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (device.connected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Considerar coche", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = device.isCar, onCheckedChange = null, enabled = !locked)
                    }
                }
            }
        }
    }
}

fun isXiaomi(): Boolean = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

@Composable
fun XiaomiCard() {
    val context = LocalContext.current
    SectionCard {
        CardHeader(
            title = "Ajustes de Xiaomi",
            icon = vectorPainter(Icons.Filled.Settings),
            subtitle = "Xiaomi cierra las apps en segundo plano y eso detiene el bloqueo. En la pantalla que se abre:",
        )
        Text("1. Activa \"Inicio automático\".", style = MaterialTheme.typography.bodyMedium)
        Text("2. Ahorro de batería → \"Sin restricciones\".", style = MaterialTheme.typography.bodyMedium)
        Text(
            "El consumo sigue siendo mínimo: el GPS solo se enciende en los trayectos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }) { Text("Abrir ajustes de la app") }
    }
}
