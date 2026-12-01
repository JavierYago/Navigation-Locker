package com.navigationlocker.block

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.navigationlocker.data.DriveStatus
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.TripLog
import com.navigationlocker.data.UnlockMethod
import com.navigationlocker.ui.AppTheme
import kotlinx.coroutines.delay

private enum class PassengerScreen { OPTIONS, PHONE_APPROVAL, LOCAL_CHALLENGE }

/**
 * Flujo "Desbloquear como pasajero" dentro de la capa de bloqueo.
 *  - Aprobación desde el móvil de otra persona (QR + código): vale siempre, incluso para el móvil del conductor.
 *  - Reto en este móvil (~20 s, dos manos): no disponible si está conectado al Bluetooth del coche.
 */
@Composable
fun PassengerFlow(status: DriveStatus, actions: BlockActions, onClose: () -> Unit) {
    var screen by remember { mutableStateOf(PassengerScreen.OPTIONS) }
    val context = LocalContext.current
    when (screen) {
        PassengerScreen.OPTIONS -> PassengerOptions(
            carConnected = status.carConnected,
            onPhone = { screen = PassengerScreen.PHONE_APPROVAL },
            onChallenge = { screen = PassengerScreen.LOCAL_CHALLENGE },
            onApproveOther = { actions.openApp(context.packageName) },
            onBack = onClose,
        )
        PassengerScreen.PHONE_APPROVAL -> PhoneApprovalScreen(onBack = { screen = PassengerScreen.OPTIONS })
        PassengerScreen.LOCAL_CHALLENGE -> LocalChallengeScreen(onBack = { screen = PassengerScreen.OPTIONS })
    }
}

@Composable
private fun FlowColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
private fun FlowTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.semantics { heading() },
    )
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun PassengerOptions(
    carConnected: Boolean,
    onPhone: () -> Unit,
    onChallenge: () -> Unit,
    onApproveOther: () -> Unit,
    onBack: () -> Unit,
) {
    FlowColumn {
        Spacer(Modifier.height(8.dp))
        FlowTitle("Desbloquear como pasajero")
        Text(
            "Elige cómo demostrar que no conduces.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OptionCard(
            title = "Con el móvil de un pasajero",
            badge = "Recomendado · funciona en marcha",
            body = "Otra persona con Navigation Locker escanea un código y te da 6 cifras.",
            onClick = onPhone,
        )
        OptionCard(
            title = "Reto en este móvil",
            badge = "Unos 20 segundos · con las dos manos",
            body = if (carConnected) {
                "No disponible: este móvil está conectado al Bluetooth del coche, así que se considera el del conductor."
            } else {
                "Mantén pulsados dos paneles a la vez y escribe 3 códigos en un teclado que cambia de orden."
            },
            enabled = !carConnected,
            onClick = onChallenge,
        )
        OptionCard(
            title = "Quiero aprobar otro móvil",
            badge = null,
            body = "Abre Navigation Locker para escanear el QR del móvil de otra persona.",
            onClick = onApproveOther,
        )
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Volver") }
    }
}

@Composable
private fun OptionCard(title: String, badge: String?, body: String, enabled: Boolean = true, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.6f
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            if (badge != null) {
                Text(badge, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = AppTheme.status.neutral.accent.copy(alpha = alpha))
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
        }
    }
}

// ---------------------------------------------------------------------------------------------

private const val CODE_LENGTH = 6

@Composable
private fun PhoneApprovalScreen(onBack: () -> Unit) {
    var challenge by remember { mutableStateOf(PassengerApproval.newChallenge(System.currentTimeMillis())) }
    var typed by remember { mutableStateOf("") }
    var attempts by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Renueva el QR al caducar (cada reto vale 2 minutos).
    LaunchedEffect(challenge) {
        while (true) {
            now = System.currentTimeMillis()
            if (now > challenge.expiresAtMs) {
                challenge = PassengerApproval.newChallenge(now)
                typed = ""
                attempts = 0
                message = "El código caducó: se ha generado un QR nuevo."
            }
            delay(1_000)
        }
    }
    val qr = remember(challenge) { QrCode.bitmap(challenge.toQrText(), 720).asImageBitmap() }

    fun onDigit(digit: Char) {
        if (typed.length >= CODE_LENGTH) return
        typed += digit
        if (typed.length < CODE_LENGTH) return
        if (PassengerApproval.verify(challenge, typed, System.currentTimeMillis())) {
            // La capa desaparece sola al dejar de bloquear.
            DrivingStateStore.unlockForPassenger(UnlockMethod.PASSENGER_PHONE)
            return
        }
        attempts++
        typed = ""
        TripLog.log("Código de pasajero incorrecto ($attempts/${PassengerApproval.MAX_ATTEMPTS})")
        if (attempts >= PassengerApproval.MAX_ATTEMPTS) {
            challenge = PassengerApproval.newChallenge(System.currentTimeMillis())
            attempts = 0
            message = "Demasiados intentos: se ha generado un QR nuevo."
        } else {
            message = "Código incorrecto. Quedan ${PassengerApproval.MAX_ATTEMPTS - attempts} intentos."
        }
    }

    FlowColumn {
        FlowTitle("Aprobación de un pasajero")
        Text(
            "1. El pasajero abre Navigation Locker y pulsa \"Escanear QR del otro móvil\".\n" +
                "2. Escanea este código.\n" +
                "3. Escribe aquí las 6 cifras que le aparecen.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(
                qr,
                contentDescription = "Código QR para que lo escanee el pasajero",
                modifier = Modifier
                    .size(220.dp)
                    .background(Color.White, RoundedCornerShape(12.dp))
                    .padding(6.dp),
            )
        }
        val secondsLeft = ((challenge.expiresAtMs - now) / 1_000).coerceAtLeast(0)
        Text(
            "Caduca en $secondsLeft s",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        CodeSlots(typed)
        // Siempre ocupa su sitio (aunque esté vacío) para que el teclado no se mueva al aparecer un aviso.
        Text(
            message ?: " ",
            color = AppTheme.status.pending.accent,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        NumericKeypad(onDigit = ::onDigit, onDelete = { typed = typed.dropLast(1) })
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Volver") }
    }
}

@Composable
private fun CodeSlots(typed: String) {
    val shown = (0 until CODE_LENGTH).joinToString(" ") { i -> typed.getOrNull(i)?.toString() ?: "_" }
    Text(
        shown,
        fontSize = 32.sp,
        fontFamily = FontFamily.Monospace,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Código: ${typed.length} de $CODE_LENGTH cifras escritas" },
    )
}

/** Teclado propio: la capa no puede recibir el teclado del sistema (no tiene foco). */
@Composable
private fun NumericKeypad(onDigit: (Char) -> Unit, onDelete: () -> Unit) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { d -> KeyButton(d.toString(), Modifier.weight(1f)) { onDigit(d) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            KeyButton("0", Modifier.weight(1f)) { onDigit('0') }
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Borrar") }
        }
    }
}

@Composable
private fun KeyButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 56.dp)) {
        Text(label, fontSize = 22.sp)
    }
}

// ---------------------------------------------------------------------------------------------

@Composable
private fun LocalChallengeScreen(onBack: () -> Unit) {
    // Mismo reto parado o en marcha (decisión de producto). Si este móvil está conectado al
    // Bluetooth del coche, la opción ni se ofrece y además unlockForPassenger lo deniega.
    PassengerChallenge(
        onSuccess = { DrivingStateStore.unlockForPassenger(UnlockMethod.CHALLENGE) },
        onCancel = onBack,
    )
}
