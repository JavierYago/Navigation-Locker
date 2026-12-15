package com.navigationlocker

import android.app.Application
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.Prefs
import com.navigationlocker.data.TripHistory
import com.navigationlocker.data.TripLog
import com.navigationlocker.detection.ActivityTransitions
import com.navigationlocker.detection.Notifications

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        TripLog.init(this)
        TripLog.log("App iniciada")
        DrivingStateStore.init()
        TripHistory.init(this)
        Notifications.createChannel(this)
        // Registrar la detección de vehículo es barato y Android la olvida tras reinicios/actualizaciones.
        ActivityTransitions.register(this)
    }
}
