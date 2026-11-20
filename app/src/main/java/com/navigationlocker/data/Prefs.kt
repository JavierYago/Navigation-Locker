package com.navigationlocker.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.navigationlocker.block.AllowList

/** Ajustes persistentes. SharedPreferences cachea en memoria, así que leer en cada evento es barato. */
object Prefs {
    private const val KEY_ENABLED = "protection_enabled"
    private const val KEY_ALLOWED = "allowed_packages"
    private const val KEY_CARS = "car_addresses"
    private const val KEY_CONNECTED = "connected_devices"
    private const val KEY_KNOWN = "known_devices"

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("navigation_locker", Context.MODE_PRIVATE)
    }

    var protectionEnabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, true)
        set(value) = sp.edit { putBoolean(KEY_ENABLED, value) }

    /** Apps que el usuario permite usar mientras conduce (música, navegación...). */
    var allowedPackages: Set<String>
        get() = sp.getStringSet(KEY_ALLOWED, null)?.toSet() ?: AllowList.DEFAULT_USER_ALLOWED
        set(value) = sp.edit { putStringSet(KEY_ALLOWED, value) }

    /** Direcciones Bluetooth que se consideran "coche". */
    var carAddresses: Set<String>
        get() = sp.getStringSet(KEY_CARS, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_CARS, value) }

    /** Dispositivos Bluetooth conectados ahora mismo. */
    var connectedDevices: Set<String>
        get() = sp.getStringSet(KEY_CONNECTED, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_CONNECTED, value) }

    /** Dispositivos Bluetooth vistos alguna vez: dirección -> nombre. */
    var knownDevices: Map<String, String>
        get() = sp.getStringSet(KEY_KNOWN, emptySet())!!
            .mapNotNull { entry ->
                val parts = entry.split('\t', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()
        set(value) = sp.edit { putStringSet(KEY_KNOWN, value.map { "${it.key}\t${it.value}" }.toSet()) }
}
