package com.desktoppet.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class SettingsActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("desktop_pet", MODE_PRIVATE) }
    private val tasks = mutableListOf<Pair<String, Int>>()
    private var greeting = "你好，有何指教"
    private var imagePath = ""
    private lateinit var taskContainer: LinearLayout
    private lateinit var imgLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadState()
        setContentView(buildUI())
    }

    private fun buildUI(): View {
        val sv = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        // Greeting
        root.addView(label("单击问候语"))
        val greetEdit = EditText(this).apply {
            setText(greeting); setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFFF5F5F5.toInt())
        }
        root.addView(greetEdit)

        // Image
        root.addView(label("宠物图片"), margin(top = dp(16)))
        val imgRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        imgLabel = TextView(this).apply {
            text = if (imagePath.isEmpty()) "默认 🐱" else "已自定义 ✓"
            textSize = 13f; setTextColor(0xFF999999.toInt()); gravity = Gravity.CENTER_VERTICAL
        }
        val pickBtn = textBtn("选择图片")
        pickBtn.setOnClickListener {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
            }, 1)
        }
        val resetBtn = textBtn("恢复默认")
        resetBtn.setOnClickListener { imagePath = ""; imgLabel.text = "默认 🐱" }
        imgRow.addView(imgLabel, LinearLayout.LayoutParams(0, -2, 1f))
        imgRow.addView(pickBtn); imgRow.addView(resetBtn)
        root.addView(imgRow)

        // Tasks
        root.addView(label("提醒任务列表"), margin(top = dp(16)))
        taskContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(taskContainer)
        refreshTasks()

        val addBtn = textBtn("+ 添加任务").apply {
            setBackgroundColor(0xFF5699E0.toInt()); setTextColor(0xFFFFFFFF.toInt())
        }
        addBtn.setOnClickListener { showTaskDialog(null, -1) }
        root.addView(addBtn)

        // Save
        val saveBtn = textBtn("保存设置").apply {
            setBackgroundColor(0xFF5699E0.toInt()); setTextColor(0xFFFFFFFF.toInt())
        }
        saveBtn.setOnClickListener {
            val newGreeting = greetEdit.text.toString().trim().ifEmpty { "你好，有何指教" }
            saveState(newGreeting)
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
            finish()
        }
        root.addView(saveBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })

        sv.addView(root)
        return sv
    }

    private fun refreshTasks() {
        taskContainer.removeAllViews()
        for ((i, pair) in tasks.withIndex()) {
            val (msg, sec) = pair
            val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
            val timeStr = buildString {
                if (h > 0) append("${h}时")
                if (m > 0) append("${m}分")
                if (s > 0 || isEmpty()) append("${s}秒")
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(6), dp(6))
                setBackgroundColor(0xFFF8F8F8.toInt())
                addView(TextView(this@SettingsActivity).apply {
                    text = "$msg  —  $timeStr"; textSize = 13f; setTextColor(0xFF333333.toInt())
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(textBtn("✎").apply {
                    setOnClickListener { showTaskDialog(pair, i) }
                })
                addView(textBtn("✕").apply {
                    setTextColor(0xFFEE5555.toInt())
                    setOnClickListener {
                        if (tasks.size > 1) { tasks.removeAt(i); refreshTasks() }
                        else toast("至少保留一个任务")
                    }
                })
            }
            taskContainer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }

    private fun showTaskDialog(existing: Pair<String, Int>?, index: Int) {
        val dlg = AlertDialog.Builder(this).create()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        layout.addView(label("提醒文字"))
        val msgEdit = EditText(this).apply { setText(existing?.first ?: "新提醒"); setSingleLine() }
        layout.addView(msgEdit)

        layout.addView(label("提醒间隔"), margin(top = dp(12)))
        val timeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val hVal = existing?.second?.div(3600) ?: 0
        val mVal = (existing?.second?.rem(3600) ?: 0) / 60
        val sVal = (existing?.second ?: 3600) % 60

        val hEdit = numEdit(hVal); val mEdit = numEdit(mVal); val sEdit = numEdit(sVal)
        for ((v, label) in listOf(hEdit to "时", mEdit to "分", sEdit to "秒")) {
            timeRow.addView(v); timeRow.addView(smallLabel(label))
        }

        layout.addView(timeRow)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
            addView(textBtn("取消").apply { setOnClickListener { dlg.dismiss() } })
            addView(textBtn("确定").apply {
                setTextColor(0xFF5699E0.toInt())
                setOnClickListener {
                    val sec = (hEdit.text.toString().toIntOrNull() ?: 0) * 3600 +
                            (mEdit.text.toString().toIntOrNull() ?: 0) * 60 +
                            (sEdit.text.toString().toIntOrNull() ?: 0)
                    val item = msgEdit.text.toString().trim().ifEmpty { "新提醒" } to
                            (if (sec > 0) sec else 60)
                    if (index >= 0) tasks[index] = item else tasks.add(item)
                    refreshTasks()
                    dlg.dismiss()
                }
            })
        }
        layout.addView(btnRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        dlg.setView(layout)
        dlg.show()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK && data?.data != null) {
            try {
                val input = contentResolver.openInputStream(data.data!!)
                val file = File(filesDir, "pet_image.png")
                input?.use { inp -> FileOutputStream(file).use { out -> inp.copyTo(out) } }
                imagePath = file.absolutePath
                imgLabel.text = "已自定义 ✓"
                toast("图片已保存，退出设置后生效")
            } catch (_: Exception) { toast("图片读取失败") }
        }
    }

    // ── helpers ──
    private fun label(s: String) = TextView(this).apply {
        text = s; setTextColor(0xFF555555.toInt()); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
    }
    private fun smallLabel(s: String) = TextView(this).apply {
        text = s; setTextColor(0xFF999999.toInt()); textSize = 12f
    }
    private fun textBtn(s: String) = TextView(this).apply {
        text = s; setTextColor(0xFF666666.toInt()); textSize = 13f
        setPadding(dp(10), dp(5), dp(10), dp(7))
        setBackgroundColor(0xFFEEEEEE.toInt())
        isClickable = true; isFocusable = true
    }
    private fun numEdit(v: Int) = EditText(this).apply {
        setText(v.toString()); setSingleLine(); inputType = InputType.TYPE_CLASS_NUMBER
        setPadding(dp(4), dp(6), dp(4), dp(6))
        gravity = Gravity.CENTER
        setBackgroundColor(0xFFF5F5F5.toInt())
        layoutParams = LinearLayout.LayoutParams(dp(48), -2)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun margin(top: Int = 0, bottom: Int = 0, left: Int = 0, right: Int = 0) =
        ViewGroup.MarginLayoutParams(-2, -2).apply {
            setMargins(left, top, right, bottom)
        }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun loadState() {
        greeting = prefs.getString("greeting", "你好，有何指教") ?: "你好，有何指教"
        imagePath = prefs.getString("custom_image", "") ?: ""
        try {
            val arr = JSONArray(prefs.getString("tasks", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                tasks.add(o.getString("msg") to o.getInt("sec"))
            }
        } catch (_: Exception) {}
        if (tasks.isEmpty()) tasks.add("快去喝水啦！" to 3600)
    }

    private fun saveState(g: String) {
        greeting = g
        prefs.edit()
            .putString("greeting", greeting)
            .putString("custom_image", imagePath)
            .putString("tasks", JSONArray().also { arr ->
                tasks.forEach { arr.put(JSONObject().apply { put("msg", it.first); put("sec", it.second) }) }
            }.toString())
            .apply()
        stopService(Intent(this, FloatingService::class.java))
        startService(Intent(this, FloatingService::class.java))
    }
}
