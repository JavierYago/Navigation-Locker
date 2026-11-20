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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.navigationlocker.data.DriveStatus
import com.navigationlocker.data.DrivingStateStore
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

@Composable
private fun BlockContent(actions: BlockActions) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val status by DrivingStateStore.status.collectAsStateWithLifecycle()
        var challenge by rememberSaveable { mutableStateOf(false) }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (challenge) {
                // Si el desbloqueo funciona, el servicio quita la capa al ver que ya no hay bloqueo.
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text("🚗", fontSize = 64.sp)
        Text(
            "Estás conduciendo",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            "${status.speedKmh.roundToInt()} km/h" + if (status.simulated) " · simulación" else "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            "Las apps que distraen están bloqueadas hasta que termine el trayecto. " +
                "Las llamadas y la música por el Bluetooth del coche siguen funcionando.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        Button(onClick = actions::dial, modifier = Modifier.fillMaxWidth()) { Text("Teléfono") }
        shortcuts.forEach { app ->
            OutlinedButton(onClick = { actions.openApp(app.pkg) }, modifier = Modifier.fillMaxWidth()) { Text(app.label) }
        }
        OutlinedButton(onClick = actions::goHome, modifier = Modifier.fillMaxWidth()) { Text("Ir a la pantalla de inicio") }

        Spacer(Modifier.height(8.dp))
        if (status.carConnected) {
            Text(
                "Este móvil está conectado al Bluetooth del coche, así que se considera el del conductor " +
                    "y no puede desbloquearse como pasajero.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TextButton(onClick = onPassenger) { Text("Soy pasajero") }
        }

        Button(
            onClick = actions::emergency,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828), contentColor = Color.White),
        ) { Text("Emergencia · 112") }
    }
}
