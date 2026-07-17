package com.desktoppet.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    lateinit var webView: WebView
    lateinit var webInterface: PetWebInterface

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = WebViewClient()
        }

        webInterface = PetWebInterface(this)
        webView.addJavascriptInterface(webInterface, "AndroidBridge")

        // Forward notification intent
        val msg = intent.getStringExtra("reminder_message")
        if (msg != null) {
            webInterface.pendingReminder = msg
        }

        webView.loadUrl("file:///android_asset/web/index.html")
        setContentView(webView)

        // Start reminder service
        startReminderService()

        // Request notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(this, "需要通知权限才能在后台提醒你哦", Toast.LENGTH_LONG).show()
            }
        }

    private fun startReminderService() {
        val intent = Intent(this, ReminderService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        // Push any pending reminder to the WebView
        webInterface.pendingReminder?.let { msg ->
            webView.evaluateJavascript(
                "if(typeof onNativeReminder==='function') onNativeReminder('${msg.replace("'", "\\'")}');", null
            )
            webInterface.pendingReminder = null
        }
    }
}
