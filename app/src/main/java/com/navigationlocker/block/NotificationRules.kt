package com.navigationlocker.block

import android.app.Notification

/**
 * Qué notificaciones se retiran de la barra mientras conduces. Función pura para poder probarla.
 * Nunca se tocan: llamadas, navegación, alarmas, reproductores y otras notificaciones fijas
 * (no se pueden descartar), ni las de apps permitidas ni las nuestras.
 */
object NotificationRules {
    private val PROTECTED_CATEGORIES = setOf(
        Notification.CATEGORY_CALL,
        Notification.CATEGORY_NAVIGATION,
        Notification.CATEGORY_ALARM,
        Notification.CATEGORY_TRANSPORT,
        Notification.CATEGORY_SERVICE,
    )

    fun shouldHide(
        pkg: String,
        ownPackage: String,
        appAllowed: Boolean,
        clearable: Boolean,
        ongoing: Boolean,
        category: String?,
    ): Boolean = pkg != ownPackage &&
        !appAllowed &&
        clearable &&
        !ongoing &&
        category !in PROTECTED_CATEGORIES
}
