package com.navigationlocker.block

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.navigationlocker.R
import com.navigationlocker.data.DriveStatus
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.ui.AppTheme
import com.navigationlocker.ui.CircleIcon
import com.navigationlocker.ui.NavigationLockerTheme
import kotlin.math.roundToInt

/** Acciones de la pantalla de bloqueo; las implementa el servicio de accesibilidad. */
interface BlockActions {
    fun dial()
    fun emergency()
    fun openApp(pkg: String)
    fun goHome()
}

/**
 * Pantalla "Estás conduciendo" dibujada como capa del servicio de accesibilidad
 * (TYPE_ACCESSIBILITY_OVERLAY) encima de la app bloqueada.
 *
 * ¿Por qué una capa y no una Activity? Algunos fabricantes (Xiaomi, Oppo, Vivo, Huawei…)
 * impiden abrir pantallas desde segundo plano. Las capas de accesibilidad no necesitan
 * ningún permiso extra y funcionan en todos los móviles.
 */
class BlockOverlay(private val service: AccessibilityService, private val actions: BlockActions) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null

    val isShowing: Boolean get() = view != null

    fun show() {
        if (view != null) return
        val owner = OverlayOwner().also { it.start() }
        val composeView = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { BlockContent(actions) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Sin foco: no roba el teclado ni el botón Atrás, pero sí recibe los toques y tapa la app.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        windowManager.addView(composeView, params)
        view = composeView
        this.owner = owner
    }

    fun hide() {
        view?.let { runCatching { windowManager.removeView(it) } }
        owner?.destroy()
        view = null
        owner = null
    }
}

/** Ciclo de vida mínimo para que Compose funcione fuera de una Activity. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun start() {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

/** Rojo de emergencia fijo (contraste 6,5:1 con texto blanco) en tema claro y oscuro. */
private val EmergencyRed = Color(0xFFB42318)
private val ActionHeight = 56.dp

@Composable
private fun BlockContent(actions: BlockActions) {
    // Siempre en tema oscuro: menos deslumbrante en el coche, sobre todo de noche.
    NavigationLockerTheme(darkTheme = true) {
        val status by DrivingStateStore.status.collectAsStateWithLifecycle()
        var challenge by rememberSaveable { mutableStateOf(false) }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (challenge) {
                // Comportamiento sin cambios. Si el desbloqueo funciona, el servicio quita la capa.
                PassengerChallenge(
                    onSuccess = { if (!DrivingStateStore.unlockForPassenger()) challenge = false },
                    onCancel = { challenge = false },
                )
            } else {
                BlockScreen(status, actions, onPassenger = { challenge = true })
            }
        }
    }
}

@Composable
private fun BlockScreen(status: DriveStatus, actions: BlockActions, onPassenger: () -> Unit) {
    val context = LocalContext.current
    val shortcuts = remember { InstalledApps.allowedShortcuts(context) }
    val tone = AppTheme.status.neutral

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        CircleIcon(painterResource(R.drawable.ic_car), background = tone.container, tint = tone.accent, size = 72.dp)
        Text(
            "Estás conduciendo",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "Las apps que distraen están bloqueadas hasta que acabe el trayecto.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val detail = when {
            status.simulated -> "Prueba de bloqueo (simulación)"
            status.speedKmh >= 1f -> "Velocidad aproximada: ${status.speedKmh.roundToInt()} km/h"
            else -> null
        }
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.labelLarge, color = tone.accent, textAlign = TextAlign.Center)
        }

        Spacer(Modifier.height(12.dp))

        // Acciones permitidas: grandes y claras.
        Button(
            onClick = actions::dial,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ActionHeight),
        ) {
            Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text("Teléfono")
        }
        shortcuts.forEach { app ->
            OutlinedButton(
                onClick = { actions.openApp(app.pkg) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ActionHeight),
            ) { Text(app.label) }
        }
        OutlinedButton(
            onClick = actions::goHome,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ActionHeight),
        ) {
            Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text("Pantalla de inicio")
        }

        Spacer(Modifier.height(8.dp))
        if (status.carConnected) {
            Text(
                "Este móvil está conectado al Bluetooth del coche: se considera el del conductor " +
                    "y no puede desbloquearse como pasajero.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TextButton(onClick = onPassenger) { Text("Soy pasajero") }
        }

        // Rótulo honesto: ACTION_DIAL abre el marcador con el 112 escrito, no llama directamente.
        Button(
            onClick = actions::emergency,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ActionHeight),
            colors = ButtonDefaults.buttonColors(containerColor = EmergencyRed, contentColor = Color.White),
        ) {
            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Emergencias: abrir marcador con 112", textAlign = TextAlign.Center)
                Text("Tú confirmas la llamada", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            }
        }
    }
}
