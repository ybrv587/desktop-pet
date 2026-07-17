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
    private var tickRunnable: Runnable? = null
    private val taskElapsed = mutableMapOf<Int, Int>() // index → elapsed seconds

    companion object {
        const val CHANNEL_SERVICE = "desktoppet_service"
        const val CHANNEL_REMINDER = "desktoppet_reminder"
        const val NOTIFY_SERVICE_ID = 1
        const val ACTION_RELOAD = "com.desktoppet.app.RELOAD_TASKS"

        fun reloadTasks(context: Context) {
            context.sendBroadcast(Intent(ACTION_RELOAD).setPackage(context.packageName))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        startForeground(NOTIFY_SERVICE_ID, buildServiceNotification())

        val reloadReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                taskElapsed.clear()
            }
        }
        registerReceiver(reloadReceiver, IntentFilter(ACTION_RELOAD), 0)

        startTick()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    private fun startTick() {
        tickRunnable?.let { handler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                tick()
                handler.postDelayed(this, 1000)
            }
        }
        tickRunnable = runnable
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
                break // one at a time
            }
        }
    }

    private fun fireReminder(message: String) {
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
        nm.notify(NOTIFY_SERVICE_ID + 1 + System.currentTimeMillis().toInt() and 0xFFFF, notification)
    }

    private fun loadTasks(): List<Task> {
        val prefs = getSharedPreferences("desktop_pet", Context.MODE_PRIVATE)
        val json = prefs.getString("task_data", null) ?: return defaultTasks()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                Task(
                    message = obj.getString("message"),
                    intervalSecs = obj.getInt("intervalSecs")
                )
            }
        } catch (e: Exception) {
            defaultTasks()
        }
    }

    private fun defaultTasks(): List<Task> {
        return listOf(Task("快去喝水啦！", 3600))
    }

    private fun buildServiceNotification(): Notification {
        return Notification.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("桌面宠物")
            .setContentText("正在运行，按时提醒你")
            .setOngoing(true)
            .build()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            listOf(
                NotificationChannel(CHANNEL_SERVICE, "运行状态", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_REMINDER, "提醒", NotificationManager.IMPORTANCE_HIGH)
            ).forEach { nm.createNotificationChannel(it) }
        }
    }

    override fun onDestroy() {
        tickRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }

    data class Task(val message: String, val intervalSecs: Int)
}
