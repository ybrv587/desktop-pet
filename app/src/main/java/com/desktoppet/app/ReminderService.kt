package com.desktoppet.app

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject

class ReminderService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val taskElapsed = mutableMapOf<Int, Int>()

    companion object {
        const val CHANNEL_SERVICE = "desktoppet_service"
        const val CHANNEL_REMINDER = "desktoppet_reminder"
        const val NOTIFY_SERVICE_ID = 1
        const val ACTION_RELOAD = "com.desktoppet.app.RELOAD_TASKS"

        fun reloadTasks(context: Context) {
            try {
                context.sendBroadcast(Intent(ACTION_RELOAD).setPackage(context.packageName))
            } catch (_: Exception) {}
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            createChannels()
            startForeground(NOTIFY_SERVICE_ID, buildServiceNotification())
        } catch (_: Exception) {}

        try {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    taskElapsed.clear()
                }
            }
            registerReceiver(receiver, IntentFilter(ACTION_RELOAD), 0)
        } catch (_: Exception) {}

        startTick()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    private fun startTick() {
        val runnable = object : Runnable {
            override fun run() {
                try { tick() } catch (_: Exception) {}
                handler.postDelayed(this, 1000)
            }
        }
        handler.post(runnable)
    }

    private fun tick() {
        val tasks = loadTasks()
        if (tasks.isEmpty()) return

        for ((i, task) in tasks.withIndex()) {
            val elapsed = (taskElapsed[i] ?: 0) + 1
            taskElapsed[i] = elapsed
            if (elapsed >= task.intervalSecs) {
                taskElapsed[i] = 0
                fireReminder(task.message)
                break
            }
        }
    }

    private fun fireReminder(message: String) {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("reminder_message", message)
            }
            val pending = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = Notification.Builder(this, CHANNEL_REMINDER)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("桌面宠物提醒")
                .setContentText(message)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(System.currentTimeMillis().toInt(), notification)
        } catch (_: Exception) {}
    }

    private fun loadTasks(): List<Task> {
        return try {
            val json = getSharedPreferences("desktop_pet", Context.MODE_PRIVATE)
                .getString("task_data", null) ?: return defaultTasks()
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                Task(obj.getString("message"), obj.getInt("intervalSecs"))
            }
        } catch (_: Exception) {
            defaultTasks()
        }
    }

    private fun defaultTasks() = listOf(Task("快去喝水啦！", 3600))

    private fun buildServiceNotification(): Notification {
        return Notification.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("桌面宠物")
            .setContentText("正在运行中")
            .setOngoing(true)
            .build()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_SERVICE, "运行状态", NotificationManager.IMPORTANCE_LOW)
                )
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_REMINDER, "提醒通知", NotificationManager.IMPORTANCE_HIGH)
                )
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    data class Task(val message: String, val intervalSecs: Int)
}
