package com.navigationlocker.detection

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.bluetooth.BluetoothDevice
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.Prefs
import com.navigationlocker.data.TripLog

data class KnownDevice(val address: String, val name: String, val isCar: Boolean, val connected: Boolean)

/**
 * El móvil conectado al Bluetooth del coche es casi siempre el del conductor.
 * Escuchar conexiones Bluetooth no gasta nada: Android nos avisa, nosotros no preguntamos.
 */
object CarDevices {

    fun isCarClass(c: BluetoothClass): Boolean =
        c.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO &&
            (c.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
                c.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE)

    fun isCarConnected(): Boolean = Prefs.connectedDevices.any { it in Prefs.carAddresses }

    fun onConnected(address: String, name: String, looksLikeCar: Boolean) {
        TripLog.log("Bluetooth conectado: $name (parece coche=$looksLikeCar)")
        remember(address, name, looksLikeCar)
        Prefs.connectedDevices = Prefs.connectedDevices + address
        DrivingStateStore.setCarConnected(isCarConnected())
    }

    fun onDisconnected(address: String) {
        Prefs.connectedDevices = Prefs.connectedDevices - address
        DrivingStateStore.setCarConnected(isCarConnected())
    }

    fun setIsCar(address: String, isCar: Boolean) {
        Prefs.carAddresses = if (isCar) Prefs.carAddresses + address else Prefs.carAddresses - address
        DrivingStateStore.setCarConnected(isCarConnected())
    }

    fun list(context: Context): List<KnownDevice> {
        importBonded(context)
        val cars = Prefs.carAddresses
        val connected = Prefs.connectedDevices
        return Prefs.knownDevices
            .map { (address, name) -> KnownDevice(address, name, address in cars, address in connected) }
            .sortedWith(compareByDescending<KnownDevice> { it.isCar }.thenBy { it.name.lowercase() })
    }

    /** Primera vez que el usuario abre la app: sugerimos como "coche" los emparejados que lo parecen. */
    @SuppressLint("MissingPermission")
    private fun importBonded(context: Context) {
        if (!hasBluetoothPermission(context)) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val bonded = try {
            adapter.bondedDevices
        } catch (e: SecurityException) {
            null
        } ?: return
        bonded.forEach { device ->
            remember(device.address, device.name ?: device.address, device.bluetoothClass?.let(::isCarClass) == true)
        }
    }

    private fun remember(address: String, name: String, looksLikeCar: Boolean) {
        val known = Prefs.knownDevices
        if (address in known) return
        Prefs.knownDevices = known + (address to name)
        if (looksLikeCar) Prefs.carAddresses = Prefs.carAddresses + address
    }

    fun hasBluetoothPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
}

class CarBluetoothReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            ?: return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val name = runCatching { device.name }.getOrNull() ?: device.address
                val looksLikeCar = runCatching { device.bluetoothClass?.let(CarDevices::isCarClass) }.getOrNull() == true
                CarDevices.onConnected(device.address, name, looksLikeCar)
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> CarDevices.onDisconnected(device.address)
        }
    }
}
