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

    private lateinit var webView: WebView
    private lateinit var webInterface: PetWebInterface

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            webView = WebView(this)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.allowFileAccess = true
            webView.settings.mediaPlaybackRequiresUserGesture = false
            webView.webViewClient = WebViewClient()

            webInterface = PetWebInterface(this)
            webView.addJavascriptInterface(webInterface, "AndroidBridge")

            setContentView(webView)

            val msg = intent.getStringExtra("reminder_message")
            if (msg != null) {
                webInterface.pendingReminder = msg
            }

            webView.loadUrl("file:///android_asset/web/index.html")

            // Try to start background service (non-critical)
            try {
                startReminderService()
            } catch (_: Exception) {}
        } catch (e: Exception) {
            Toast.makeText(this, "启动失败: ${e.message}", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        requestNotificationPermission()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                try {
                    requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: Exception) {}
            }
        }
    }

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private fun startReminderService() {
        val intent = Intent(this, ReminderService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        try {
            webInterface.pendingReminder?.let { msg ->
                webView.evaluateJavascript(
                    "if(typeof onNativeReminder==='function')onNativeReminder('${msg.replace("'","\\'")}');",
                    null
                )
                webInterface.pendingReminder = null
            }
        } catch (_: Exception) {}
    }
}
