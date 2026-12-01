package com.navigationlocker.block

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

private const val HOLD_MS = 5_000L
private const val CODE_ROUNDS = 3
private const val CODE_LENGTH = 4

/**
 * Reto para demostrar que no conduces. No es infalible, pero está pensado para ser
 * imposible de hacer con una mano y sin mirar fijamente la pantalla durante ~20 segundos:
 *  1. Mantener pulsados a la vez dos paneles en los extremos de la pantalla (dos manos).
 *  2. Teclear 3 códigos en un teclado que cambia de orden cada vez (atención visual continua).
 * Un fallo genera un código nuevo.
 */
@Composable
fun PassengerChallenge(onSuccess: () -> Unit, onCancel: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Desbloqueo de pasajero",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text("Cancelar") }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (step) {
                0 -> Intro(onStart = { step = 1 })
                1 -> TwoHandHold(HOLD_MS, onDone = { step = 2 })
                else -> CodeRounds(CODE_ROUNDS, onDone = onSuccess)
            }
        }
    }
}

@Composable
private fun Intro(onStart: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Solo para pasajeros. Si estás conduciendo, no lo intentes.",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Vas a necesitar las dos manos durante unos 20 segundos:\n\n" +
                "1. Mantén pulsados a la vez los dos paneles de los lados.\n" +
                "2. Escribe $CODE_ROUNDS códigos en un teclado que cambia de orden.\n\n" +
                "Si te equivocas, el código cambia. El desbloqueo dura hasta que termine el trayecto.",
        )
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Empezar") }
    }
}

@Composable
private fun TwoHandHold(holdMs: Long, onDone: () -> Unit) {
    var left by remember { mutableStateOf(false) }
    var right by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val done by rememberUpdatedState(onDone)

    LaunchedEffect(left && right) {
        progress = 0f
        if (!(left && right)) return@LaunchedEffect
        val start = SystemClock.elapsedRealtime()
        while (progress < 1f) {
            progress = ((SystemClock.elapsedRealtime() - start) / holdMs.toFloat()).coerceAtMost(1f)
            delay(50)
        }
        done()
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HoldPad(pressed = left, onPressedChange = { left = it }, modifier = Modifier.weight(1f))
        Column(
            Modifier
                .weight(1.3f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (left && right) "Mantén…" else "Pulsa los dos paneles a la vez",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        HoldPad(pressed = right, onPressedChange = { right = it }, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun HoldPad(pressed: Boolean, onPressedChange: (Boolean) -> Unit, modifier: Modifier) {
    val onChange by rememberUpdatedState(onPressedChange)
    Box(
        modifier
            .fillMaxHeight()
            .background(
                if (pressed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(24.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    onChange(true)
                    tryAwaitRelease()
                    onChange(false)
                })
            },
    )
}

@Composable
private fun CodeRounds(rounds: Int, onDone: () -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    var code by remember { mutableStateOf(newCode()) }
    var typed by remember { mutableStateOf("") }
    var keys by remember { mutableStateOf(shuffledKeys()) }
    var failed by remember { mutableStateOf(false) }

    fun onKey(digit: Char) {
        if (code[typed.length] != digit) {
            failed = true
            code = newCode()
            typed = ""
            keys = shuffledKeys()
            return
        }
        typed += digit
        if (typed.length < CODE_LENGTH) return
        if (round + 1 >= rounds) {
            onDone()
        } else {
            round++
            failed = false
            code = newCode()
            typed = ""
            keys = shuffledKeys()
        }
    }

    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Código ${round + 1} de $rounds", style = MaterialTheme.typography.titleMedium)
        Text(code.toList().joinToString(" "), fontSize = 40.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Text(
            (typed + "_".repeat(CODE_LENGTH - typed.length)).toList().joinToString(" "),
            fontSize = 28.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            if (failed) "Fallo: código nuevo." else " ",
            color = MaterialTheme.colorScheme.error,
        )
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                row.forEach { digit ->
                    FilledTonalButton(
                        onClick = { onKey(digit) },
                        modifier = Modifier.size(width = 96.dp, height = 60.dp),
                    ) { Text(digit.toString(), fontSize = 24.sp) }
                }
            }
        }
    }
}

private fun newCode(): String = (1..CODE_LENGTH).map { Random.nextInt(10) }.joinToString("")

private fun shuffledKeys(): List<Char> = ('0'..'9').shuffled()
