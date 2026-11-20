package com.navigationlocker.data

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diario persistente para depurar trayectos reales. El logcat de Android se sobrescribe en
 * minutos; esto sobrevive a reinicios de la app. Escribe muy poco (un evento cada 5-20 s
 * como mucho durante un trayecto), así que no afecta a la batería.
 *
 * Leerlo desde el PC: adb shell run-as com.navigationlocker cat files/trip_log.txt
 */
object TripLog {
    private const val TAG = "TripLog"
    private const val MAX_BYTES = 256 * 1024
    private const val KEEP_LINES = 1500

    private lateinit var file: File
    private val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())

    fun init(context: Context) {
        file = File(context.filesDir, "trip_log.txt")
    }

    @Synchronized
    fun log(message: String) {
        Log.i(TAG, message)
        if (!::file.isInitialized) return
        runCatching {
            file.appendText("${time.format(Date())}  $message\n")
            if (file.length() > MAX_BYTES) {
                file.writeText(file.readLines().takeLast(KEEP_LINES).joinToString("\n", postfix = "\n"))
            }
        }
    }

    @Synchronized
    fun lastLines(count: Int): List<String> =
        if (::file.isInitialized && file.exists()) runCatching { file.readLines().takeLast(count) }.getOrDefault(emptyList())
        else emptyList()

    @Synchronized
    fun clear() {
        if (::file.isInitialized) runCatching { file.writeText("") }
    }
}
