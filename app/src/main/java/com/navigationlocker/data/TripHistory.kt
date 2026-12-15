package com.navigationlocker.data

import android.content.Context
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Historial de trayectos, guardado solo en este móvil (files/trips.json). Sin ubicaciones.
 *
 * Un trayecto empieza cuando la fase pasa a DRIVING (real o simulada) y termina cuando sale de ella.
 * Todo ocurre en el hilo principal (estado, accesibilidad y notificaciones), así que no hace falta
 * sincronizar. Escribe en disco solo cuando pasa algo, así que no afecta a la batería.
 */
object TripHistory {
    private const val MAX_TRIPS = 300

    private lateinit var file: File
    private val scope = MainScope()

    /** Más reciente primero. */
    private val _trips = MutableStateFlow<List<TripRecord>>(emptyList())
    val trips: StateFlow<List<TripRecord>> = _trips.asStateFlow()

    private var wasUnlocked = false

    fun init(context: Context) {
        file = File(context.filesDir, "trips.json")
        _trips.value = load()
        closeDangling()
        scope.launch { DrivingStateStore.status.collect(::onStatus) }
    }

    // --- Eventos ---

    private fun onStatus(s: DriveStatus) {
        val driving = s.phase == DrivePhase.DRIVING
        val current = ongoing()
        when {
            driving && current == null -> start(s.simulated)
            // Pasar de prueba a trayecto real (o al revés) cuenta como trayectos distintos.
            driving && current != null && current.simulated != s.simulated -> {
                finish()
                start(s.simulated)
            }
            !driving && current != null -> finish()
        }
        if (driving && s.passengerUnlocked && !wasUnlocked) recordUnlock(s.unlockMethod)
        wasUnlocked = driving && s.passengerUnlocked
    }

    fun onBlockedApp(pkg: String) = updateOngoing {
        it.copy(blockedApps = it.blockedApps + (pkg to (it.blockedApps[pkg] ?: 0) + 1), lastEventMs = now())
    }

    fun onNotificationHidden() = updateOngoing {
        it.copy(hiddenNotifications = it.hiddenNotifications + 1, lastEventMs = now())
    }

    fun clear() {
        // El trayecto en curso (si lo hay) se conserva para poder cerrarlo bien.
        _trips.value = listOfNotNull(ongoing())
        save()
        TripLog.log("Historial de trayectos borrado")
    }

    private fun start(simulated: Boolean) {
        val t = now()
        _trips.value = (listOf(TripRecord(startMs = t, simulated = simulated)) + _trips.value).take(MAX_TRIPS)
        save()
    }

    private fun finish() = updateOngoing { it.copy(endMs = now(), lastEventMs = now()) }

    private fun recordUnlock(method: UnlockMethod?) = updateOngoing {
        if (it.unlockMethod != null) it else it.copy(unlockMethod = method, unlockAtMs = now(), lastEventMs = now())
    }

    /** Si la app murió a mitad de trayecto, lo cerramos con el último momento conocido. */
    private fun closeDangling() {
        val dangling = ongoing() ?: return
        replaceOngoing(dangling.copy(endMs = dangling.lastEventMs, interrupted = true))
        save()
    }

    private fun ongoing(): TripRecord? = _trips.value.firstOrNull()?.takeIf { it.isOngoing }

    private inline fun updateOngoing(change: (TripRecord) -> TripRecord) {
        val current = ongoing() ?: return
        replaceOngoing(change(current))
        save()
    }

    private fun replaceOngoing(updated: TripRecord) {
        _trips.value = listOf(updated) + _trips.value.drop(1)
    }

    private fun now() = System.currentTimeMillis()

    // --- Persistencia (JSON sencillo) ---

    private fun save() {
        if (!::file.isInitialized) return
        val array = JSONArray()
        _trips.value.forEach { t ->
            array.put(
                JSONObject().apply {
                    put("start", t.startMs)
                    t.endMs?.let { put("end", it) }
                    put("sim", t.simulated)
                    put("apps", JSONObject().apply { t.blockedApps.forEach { (pkg, n) -> put(pkg, n) } })
                    put("notif", t.hiddenNotifications)
                    t.unlockMethod?.let { put("unlock", it.name) }
                    t.unlockAtMs?.let { put("unlockAt", it) }
                    put("int", t.interrupted)
                    put("last", t.lastEventMs)
                },
            )
        }
        runCatching { file.writeText(array.toString()) }
            .onFailure { TripLog.log("⚠ No se pudo guardar el historial: ${it.message}") }
    }

    private fun load(): List<TripRecord> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val apps = o.optJSONObject("apps")
            TripRecord(
                startMs = o.getLong("start"),
                endMs = if (o.has("end")) o.getLong("end") else null,
                simulated = o.optBoolean("sim"),
                blockedApps = apps?.keys()?.asSequence()?.associateWith { apps.getInt(it) }.orEmpty(),
                hiddenNotifications = o.optInt("notif"),
                unlockMethod = o.optString("unlock").takeIf { it.isNotEmpty() }
                    ?.let { name -> UnlockMethod.entries.firstOrNull { it.name == name } },
                unlockAtMs = if (o.has("unlockAt")) o.getLong("unlockAt") else null,
                interrupted = o.optBoolean("int"),
                lastEventMs = o.optLong("last", o.getLong("start")),
            )
        }
    }.getOrElse {
        TripLog.log("⚠ No se pudo leer el historial: ${it.message}")
        emptyList()
    }
}
