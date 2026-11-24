package com.navigationlocker.block

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import com.navigationlocker.data.Prefs

data class AppEntry(val pkg: String, val label: String)

object AllowList {

    /** Apps permitidas por defecto (el usuario puede cambiarlas): navegación, música, asistente, Android Auto. */
    val DEFAULT_USER_ALLOWED = setOf(
        "com.google.android.apps.maps",
        "com.waze",
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.amazon.mp3",
        "deezer.android.app",
        "com.apple.android.music",
        "com.google.android.projection.gearhead",
        "com.google.android.googlequicksearchbox",
    )

    /** Siempre permitidas: llamadas (también emergencias), sistema y diálogos de permisos. */
    private val ALWAYS = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.android.incallui",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
    )

    /** Ventanas que aparecen "encima" de una app (teclado, barra de notificaciones): no cambian la app real. */
    private val OVERLAY_PACKAGES = setOf("com.android.systemui")

    @Volatile
    private var systemCache: Set<String>? = null
    @Volatile
    private var imeCache: Set<String>? = null

    fun isAllowed(context: Context, pkg: String): Boolean =
        pkg !in NEVER_ALLOWED && (pkg in systemAllowed(context) || pkg in Prefs.allowedPackages)

    fun isSystemAllowed(context: Context, pkg: String): Boolean = pkg in systemAllowed(context)

    fun isOverlay(context: Context, pkg: String): Boolean = pkg in OVERLAY_PACKAGES || pkg in imes(context)

    /** Llamar si cambian el launcher, el teclado o el marcador por defecto. */
    fun invalidate() {
        systemCache = null
        imeCache = null
    }

    private fun systemAllowed(context: Context): Set<String> = systemCache ?: buildSet {
        addAll(ALWAYS)
        add(context.packageName)
        addAll(homePackages(context))
        addAll(imes(context))
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }
            .getOrNull()?.let(::add)
    }.also { systemCache = it }

    private fun imes(context: Context): Set<String> = imeCache ?: runCatching {
        context.getSystemService(InputMethodManager::class.java).inputMethodList.map { it.packageName }.toSet()
    }.getOrDefault(emptySet()).also { imeCache = it }

    /**
     * Ajustes del sistema nunca se permite al conducir: desde ahí se podría desactivar el bloqueo.
     * Ojo: Ajustes declara una pantalla de inicio de reserva (FallbackHome), así que sin esta
     * exclusión se colaba como si fuera un launcher.
     */
    private val NEVER_ALLOWED = setOf("com.android.settings")

    /** Solo el launcher predeterminado (no todo lo que declare CATEGORY_HOME). */
    @Suppress("DEPRECATION")
    private fun homePackages(context: Context): Set<String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val default = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        // Sin launcher predeterminado, Android devuelve su selector ("android"): usamos todos los candidatos.
        val candidates = if (default != null && default != "android") {
            setOf(default)
        } else {
            pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.toSet()
        }
        return candidates - NEVER_ALLOWED
    }
}

object InstalledApps {

    /** Apps con icono en el launcher, para elegir cuáles se permiten al conducir. */
    @Suppress("DEPRECATION")
    fun launchable(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.pkg }
            .filter { !AllowList.isSystemAllowed(context, it.pkg) }
    }

    /** Apps permitidas e instaladas, para los accesos directos de la pantalla de bloqueo. */
    fun allowedShortcuts(context: Context): List<AppEntry> {
        val pm = context.packageManager
        return Prefs.allowedPackages
            .filter { pm.getLaunchIntentForPackage(it) != null }
            .mapNotNull { pkg ->
                runCatching { AppEntry(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()) }.getOrNull()
            }
            .sortedBy { it.label.lowercase() }
    }
}
