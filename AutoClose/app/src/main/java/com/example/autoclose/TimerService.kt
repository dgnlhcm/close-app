package com.example.autoclose

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

class TimerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var current: String? = null   // app đang được tính giờ
    private var expire: Runnable? = null

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = cancel()
    }

    override fun onServiceConnected() {
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == current) return
        // Bỏ qua thanh thông báo, popup hệ thống, bàn phím (không phải thoát app)
        if (pkg == "com.android.systemui" || pkg == "android" || isKeyboard(pkg)) return

        cancel()
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val chosen = prefs.getStringSet("apps", emptySet()) ?: emptySet()
        if (pkg !in chosen) return

        val minutes = prefs.getInt("min_$pkg", 30)
        current = pkg
        val r = Runnable { fire(pkg) }
        expire = r
        handler.postDelayed(r, minutes * 60_000L)
    }

    private fun isKeyboard(pkg: String): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == pkg }
    }

    private fun cancel() {
        expire?.let { handler.removeCallbacks(it) }
        expire = null
        current = null
    }

    private fun fire(pkg: String) {
        current = null
        expire = null
        // 1. Tạm dừng media
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        // 2. Về Home
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 300)
        // 3. Kill tiến trình (2 lần cho chắc)
        handler.postDelayed({ kill(pkg) }, 1500)
        handler.postDelayed({ kill(pkg) }, 4000)
    }

    private fun kill(pkg: String) {
        (getSystemService(ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        cancel()
        try { unregisterReceiver(screenOff) } catch (_: Exception) {}
        super.onDestroy()
    }
}
