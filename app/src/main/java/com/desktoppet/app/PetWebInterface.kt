package com.desktoppet.app

import android.content.Context
import android.webkit.JavascriptInterface

class PetWebInterface(private val context: Context) {

    private val prefs get() = context.getSharedPreferences("desktop_pet", Context.MODE_PRIVATE)
    var pendingReminder: String? = null

    @JavascriptInterface
    fun getData(key: String): String {
        return prefs.getString(key, "") ?: ""
    }

    @JavascriptInterface
    fun setData(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
        // Notify service to reload tasks
        ReminderService.reloadTasks(context)
    }

    @JavascriptInterface
    fun showNativeNotification(title: String, body: String) {
        NotificationHelper.show(context, title, body)
    }
}
