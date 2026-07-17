package com.desktoppet.app

import android.animation.ValueAnimator
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

class FloatingService : Service() {

    private val prefs by lazy { getSharedPreferences("desktop_pet", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private var petView: FrameLayout? = null
    private var bubbleView: ViewGroup? = null
    private var petParams: WindowManager.LayoutParams? = null
    private var hasMoved = false
    private var downX = 0f; private var downY = 0f
    private var downTime = 0L
    private var startX = 0; private var startY = 0

    private val tasks = mutableListOf<Task>()
    private val taskElapsed = mutableMapOf<Int, Int>()
    private var greeting = "你好，有何指教"
    private var petW = 80

    data class Task(val message: String, val intervalSecs: Int)

    override fun onCreate() {
        super.onCreate()
        petW = (80 * resources.displayMetrics.density).toInt()
        createChannels()
        loadState()
        startForeground(1, NotificationCompat.Builder(this, CH_SERVICE)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("桌面宠物").setContentText("宠物在屏幕上待命")
            .setOngoing(true)
            .addAction(0, "设置", PendingIntent.getActivity(this, 0,
                Intent(this, SettingsActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "退出", PendingIntent.getService(this, 1,
                Intent(this, FloatingService::class.java).setAction("STOP"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build())
        showPet()
        startTick()
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        intent?.getStringExtra("reminder_message")?.let { showBubble(it) }
        return START_STICKY
    }

    override fun onDestroy() {
        removePet(); removeBubble()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ─── Floating Pet ───
    private fun showPet() {
        removePet()
        val pet = FrameLayout(this)
        pet.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFFFB347.toInt())
            setStroke(dp(3), 0xFFFF8C00.toInt())
        }

        // Custom image or emoji
        val icon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT)
            lp.setMargins(dp(6), dp(6), dp(6), dp(6))
            layoutParams = lp
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setOval(dp(6), dp(6), v.width - dp(6), v.height - dp(6))
                }
            }
        }
        val emoji = TextView(this).apply {
            text = "🐱"
            textSize = 32f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        pet.addView(icon); pet.addView(emoji)
        updatePetAppearance(icon, emoji)
        pet.setOnTouchListener(::onTouch)

        petParams = WindowManager.LayoutParams(
            petW, petW,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("pet_x", 100)
            y = prefs.getInt("pet_y", 400)
        }
        wm.addView(pet, petParams)
        petView = pet
    }

    private fun updatePetAppearance(icon: ImageView, emoji: TextView) {
        val path = prefs.getString("custom_image", "") ?: ""
        if (path.isNotEmpty() && File(path).exists()) {
            icon.setImageURI(android.net.Uri.fromFile(File(path)))
            icon.visibility = View.VISIBLE; emoji.visibility = View.GONE
        } else {
            icon.visibility = View.GONE; emoji.visibility = View.VISIBLE
        }
    }

    private fun onTouch(v: View, e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                hasMoved = false; downX = e.rawX; downY = e.rawY
                startX = petParams!!.x; startY = petParams!!.y; downTime = System.currentTimeMillis()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.rawX - downX).toInt()
                val dy = (e.rawY - downY).toInt()
                if (abs(dx) > 6 || abs(dy) > 6) hasMoved = true
                petParams!!.x = startX + dx; petParams!!.y = startY + dy
                try { wm.updateViewLayout(petView, petParams) } catch (_: Exception) {}
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!hasMoved) {
                    if (System.currentTimeMillis() - downTime > 600) {
                        // Long press → settings
                        startActivity(Intent(this, SettingsActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } else {
                        showBubble(greeting)
                        bouncePet()
                    }
                }
                prefs.edit().putInt("pet_x", petParams!!.x)
                    .putInt("pet_y", petParams!!.y).apply()
                return true
            }
        }
        return false
    }

    private fun removePet() {
        petView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        petView = null; petParams = null
    }

    // ─── Bubble ───
    private fun showBubble(text: String) {
        removeBubble()
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = dp(16).toFloat()
                setStroke(dp(2), 0xFFDDDDDD.toInt())
            }
            addView(TextView(context).apply {
                this.text = text; setTextColor(0xFF333333.toInt())
                textSize = 14f; typeface = Typeface.DEFAULT_BOLD
                maxWidth = dp(220)
            })
            addView(TextView(context).apply {
                this.text = "知道啦"; setTextColor(Color.WHITE); textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(3), dp(14), dp(5))
                background = GradientDrawable().apply {
                    setColor(0xFF5699E0.toInt()); cornerRadius = dp(10).toFloat()
                }
                setOnClickListener { removeBubble() }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END; topMargin = dp(8) })
        }

        // Measure
        bubble.measure(
            View.MeasureSpec.makeMeasureSpec(dp(300), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val bw = bubble.measuredWidth; val bh = bubble.measuredHeight

        val bParams = WindowManager.LayoutParams(
            bw, bh,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (petParams!!.x + petW / 2 - bw / 2).coerceIn(0, resources.displayMetrics.widthPixels - bw)
            y = (petParams!!.y - bh - dp(12)).coerceAtLeast(dp(60))
        }

        wm.addView(bubble, bParams)
        bubbleView = bubble
        handler.postDelayed({ removeBubble() }, 5000)
    }

    private fun removeBubble() {
        bubbleView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubbleView = null
    }

    // ─── Timer ───
    private fun startTick() {
        handler.post(object : Runnable {
            override fun run() {
                try { checkTasks() } catch (_: Exception) {}
                handler.postDelayed(this, 1000)
            }
        })
    }

    private fun checkTasks() {
        if (tasks.isEmpty() || bubbleView != null) return
        for ((i, t) in tasks.withIndex()) {
            val e = (taskElapsed[i] ?: 0) + 1
            taskElapsed[i] = e
            if (e >= t.intervalSecs) {
                taskElapsed[i] = 0
                fireNotification(t.message)
                showBubble(t.message)
                bouncePet()
                break
            }
        }
    }

    private fun fireNotification(msg: String) {
        try {
            val pi = PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("reminder_message", msg)
                }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(this, CH_REMINDER)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("桌面宠物提醒").setContentText(msg)
                .setContentIntent(pi).setAutoCancel(true).build()
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .notify(System.currentTimeMillis().toInt(), n)
        } catch (_: Exception) {}
    }

    private fun bouncePet() {
        petView?.let { v ->
            ValueAnimator.ofFloat(0f, -35f, 0f, -18f, 0f).apply {
                duration = 600
                addUpdateListener { v.translationY = animatedValue as Float }
                start()
            }
        }
    }

    // ─── Persistence ───
    private fun loadState() {
        greeting = prefs.getString("greeting", "你好，有何指教") ?: "你好，有何指教"
        try {
            val json = prefs.getString("tasks", null)
            if (json != null) {
                val arr = JSONArray(json)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    tasks.add(Task(o.getString("msg"), o.getInt("sec")))
                }
            }
        } catch (_: Exception) {}
        if (tasks.isEmpty()) tasks.add(Task("快去喝水啦！", 3600))
    }

    // ─── Utils ───
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            listOf(
                NotificationChannel(CH_SERVICE, "运行状态", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CH_REMINDER, "提醒", NotificationManager.IMPORTANCE_HIGH)
            ).forEach { nm.createNotificationChannel(it) }
        }
    }

    companion object {
        const val CH_SERVICE = "pet_svc"
        const val CH_REMINDER = "pet_rem"
    }
}
