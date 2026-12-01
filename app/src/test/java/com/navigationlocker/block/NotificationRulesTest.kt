package com.navigationlocker.block

import android.app.Notification
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {

    private fun hide(
        pkg: String = "com.whatsapp",
        allowed: Boolean = false,
        clearable: Boolean = true,
        ongoing: Boolean = false,
        category: String? = Notification.CATEGORY_MESSAGE,
    ) = NotificationRules.shouldHide(pkg, "com.navigationlocker", allowed, clearable, ongoing, category)

    @Test fun blockedAppMessageIsHidden() = assertTrue(hide())
    @Test fun allowedAppIsKept() = assertFalse(hide(pkg = "com.spotify.music", allowed = true))
    @Test fun ownNotificationsAreKept() = assertFalse(hide(pkg = "com.navigationlocker"))
    @Test fun callsAreKept() = assertFalse(hide(category = Notification.CATEGORY_CALL))
    @Test fun navigationIsKept() = assertFalse(hide(category = Notification.CATEGORY_NAVIGATION))
    @Test fun mediaPlayersAreKept() = assertFalse(hide(pkg = "com.google.android.youtube", ongoing = true, clearable = false))
    @Test fun nonClearableIsKept() = assertFalse(hide(clearable = false))
}
