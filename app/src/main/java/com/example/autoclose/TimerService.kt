package com.example.autoclose

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

class TimerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val ignored = setOf("com.android.systemui", "android")

    // Phiên đếm hiện tại
    private var sessionPkg: String? = null
    private var sessionStart = 0L

    // Sau khi vừa đóng một app, bỏ qua app đó một lúc để không đếm lại ngay
    private var cooldownPkg: String? = null
    private var cooldownUntil = 0L

    private var lastFg: String? = null     // để ghi log khi app trước mặt đổi
    private var accessFg: String? = null   // app trước mặt theo Trợ năng (dự phòng)
    private var usageFg: String? = null    // app trước mặt theo UsageStats
    private var lastTs = 0L
    private var receiverOn = false
    private var focusReq: AudioFocusRequest? = null

    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private val power by lazy { getSystemService(POWER_SERVICE) as PowerManager }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            try {
                when (i?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        BlackBox.log("Tắt màn hình")
                        reset("tắt màn hình")
                        handler.removeCallbacks(tick)
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        BlackBox.log("Bật màn hình")
                        startTicking()
                    }
                }
            } catch (t: Throwable) {
                BlackBox.error("receiver", t)
            }
        }
    }

    // Nhịp kiểm tra mỗi 10 giây khi màn hình sáng
    private val tick = object : Runnable {
        override fun run() {
            evaluate("nhịp")
            try {
                prefs.edit().putLong("alive", System.currentTimeMillis()).apply()
            } catch (t: Throwable) {
                BlackBox.error("ghi alive", t)
            }
            if (power.isInteractive) handler.postDelayed(this, 10_000L)
        }
    }

    private val quick = Runnable { evaluate("sự kiện") }

    override fun onServiceConnected() {
        try {
            BlackBox.init(this)
            BlackBox.log(
                "Dịch vụ KẾT NỐI. Quyền usage: " +
                    (if (hasUsageAccess(this)) "có" else "CHƯA CÓ (dùng cách dự phòng)")
            )
            if (!receiverOn) {
                val f = IntentFilter()
                f.addAction(Intent.ACTION_SCREEN_OFF)
                f.addAction(Intent.ACTION_SCREEN_ON)
                registerReceiver(receiver, f)
                receiverOn = true
            }
            usageFg = null
            lastTs = 0L
            lastFg = null
            startTicking()
        } catch (t: Throwable) {
            BlackBox.error("onServiceConnected", t)
        }
    }

    private fun startTicking() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        try {
            if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
            val pkg = e.packageName?.toString() ?: return
            if (pkg in ignored || isKeyboard(pkg)) return
            accessFg = pkg
            handler.removeCallbacks(quick)
            handler.postDelayed(quick, 400L)
        } catch (t: Throwable) {
            BlackBox.error("onAccessibilityEvent", t)
        }
    }

    private fun isKeyboard(pkg: String): Boolean {
        return try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.any { it.packageName == pkg }
        } catch (t: Throwable) {
            false
        }
    }

    // ---- Bộ não: quyết định đếm / hủy / hết giờ ----
    private fun evaluate(why: String) {
        try {
            if (!power.isInteractive) {
                reset("màn hình tắt")
                return
            }
            val fg = foreground()
            if (fg != lastFg) {
                BlackBox.logV("Trước mặt: " + (fg ?: "(không rõ)") + "  [" + why + "]")
                lastFg = fg
            }
            if (fg == null || fg in ignored) return

            val now = System.currentTimeMillis()
            val chosen = prefs.getStringSet("apps", emptySet()) ?: emptySet()
            val cooling = fg == cooldownPkg && now < cooldownUntil

            if (fg !in chosen || cooling) {
                reset(if (cooling) "vừa đóng xong" else "rời sang $fg")
                return
            }
            if (sessionPkg != fg) {
                startSession(fg, now)
                return
            }
            prefs.edit().putLong("s_seen", now).apply()
            val limit = prefs.getInt("min_$fg", 30) * 60_000L
            if (now - sessionStart >= limit) fire(fg, now - sessionStart)
        } catch (t: Throwable) {
            BlackBox.error("evaluate($why)", t)
        }
    }

    private fun startSession(pkg: String, now: Long) {
        val sp = prefs.getString("s_pkg", null)
        val ss = prefs.getLong("s_start", 0L)
        val seen = prefs.getLong("s_seen", 0L)
        // Khôi phục nếu tiến trình vừa bị hệ thống giết trong lúc đang đếm
        val restored = sp == pkg && ss > 0 && ss <= now && now - seen < 60_000L
        sessionPkg = pkg
        sessionStart = if (restored) ss else now
        prefs.edit()
            .putString("s_pkg", pkg)
            .putLong("s_start", sessionStart)
            .putLong("s_seen", now)
            .apply()
        val mins = prefs.getInt("min_$pkg", 30)
        if (restored) {
            BlackBox.log("Khôi phục đếm $pkg (đã ${(now - ss) / 1000}s, giới hạn $mins phút)")
        } else {
            BlackBox.log("Bắt đầu đếm $pkg ($mins phút)")
        }
    }

    private fun reset(why: String) {
        val p = sessionPkg ?: return
        val secs = (System.currentTimeMillis() - sessionStart) / 1000
        BlackBox.log("Hủy đếm $p: $why (đã đếm ${secs}s)")
        sessionPkg = null
        prefs.edit().remove("s_pkg").remove("s_start").remove("s_seen").apply()
    }

    // ---- Hết giờ: dừng media → Home → kill → kiểm tra lại âm thanh ----
    private fun fire(pkg: String, elapsed: Long) {
        val now = System.currentTimeMillis()
        BlackBox.log(
            "HẾT GIỜ $pkg sau ${elapsed / 1000}s → bắt đầu đóng. Đang phát âm thanh: " +
                audio().isMusicActive
        )
        sessionPkg = null
        prefs.edit().remove("s_pkg").remove("s_start").remove("s_seen").apply()
        cooldownPkg = pkg
        cooldownUntil = now + 25_000L

        pauseMedia()
        handler.postDelayed({
            step("Về Home") {
                BlackBox.log("Bấm Home: " + performGlobalAction(GLOBAL_ACTION_HOME))
            }
        }, 700L)
        handler.postDelayed({
            step("Kill lần 1") {
                kill(pkg, 1)
                BlackBox.log("Còn phát âm thanh: " + audio().isMusicActive)
            }
        }, 2200L)
        handler.postDelayed({
            step("Kill lần 2") {
                kill(pkg, 2)
                BlackBox.log(
                    "Sau ~5s trước mặt: " + (foreground() ?: "(không rõ)") +
                        "; còn phát âm thanh: " + audio().isMusicActive
                )
                releaseFocus()
            }
        }, 5000L)

        // Kiểm tra lại sau 10s, 30s, 60s: còn tiếng thì pause + kill tiếp
        val settled = booleanArrayOf(false)
        var n = 3
        for (d in longArrayOf(10_000L, 30_000L, 60_000L)) {
            val kn = n
            n++
            handler.postDelayed({
                step("Kiểm tra lại +${d / 1000}s") { recheck(pkg, d / 1000, kn, settled) }
            }, d)
        }
    }

    private fun recheck(pkg: String, secs: Long, killNo: Int, settled: BooleanArray) {
        if (settled[0]) return
        if (foreground() == pkg) {
            settled[0] = true
            BlackBox.log("+${secs}s: bạn đã mở lại $pkg → dừng kiểm tra")
            return
        }
        if (!audio().isMusicActive) {
            settled[0] = true
            BlackBox.log("+${secs}s: âm thanh đã tắt → xong")
            return
        }
        BlackBox.log("+${secs}s: VẪN CÒN âm thanh → pause và kill $pkg lại")
        pauseMedia()
        kill(pkg, killNo)
        handler.postDelayed({ step("Nhả audio focus") { releaseFocus() } }, 3000L)
        if (secs >= 60L) {
            BlackBox.log("+${secs}s: vẫn còn âm thanh sau lần kiểm tra cuối (có thể do app khác hoặc hệ thống)")
        }
    }

    private fun pauseMedia() = step("Tạm dừng media") {
        releaseFocus()
        val am = audio()
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { }
            .build()
        focusReq = req
        BlackBox.log("Đã gửi lệnh pause; xin audio focus → kết quả " + am.requestAudioFocus(req) + " (1 = được)")
    }

    private fun releaseFocus() {
        val r = focusReq ?: return
        audio().abandonAudioFocusRequest(r)
        focusReq = null
    }

    private fun kill(pkg: String, n: Int) {
        (getSystemService(ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
        BlackBox.log("Kill tiến trình $pkg (lần $n)")
    }

    private fun audio(): AudioManager = getSystemService(AUDIO_SERVICE) as AudioManager

    private fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            BlackBox.error(name, t)
        }
    }

    // ---- Xác định app đang ở trước mặt ----
    private fun foreground(): String? {
        return if (hasUsageAccess(this)) usageForeground() else accessFg
    }

    private fun usageForeground(): String? {
        val usm = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val from = if (lastTs == 0L) now - 3 * 3600_000L else lastTs
        val events = usm.queryEvents(from, now) ?: return usageFg
        val e = UsageEvents.Event()
        var maxTs = lastTs
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.timeStamp < lastTs) continue
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) usageFg = e.packageName
            if (e.timeStamp > maxTs) maxTs = e.timeStamp
        }
        lastTs = if (maxTs > 0) maxTs else now - 1
        return usageFg
    }

    override fun onInterrupt() {
        BlackBox.log("Dịch vụ bị ngắt (onInterrupt)")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        BlackBox.log("Dịch vụ bị NGẮT KẾT NỐI (onUnbind)")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        BlackBox.log("Dịch vụ bị HỦY (onDestroy)")
        handler.removeCallbacks(tick)
        handler.removeCallbacks(quick)
        if (receiverOn) {
            try { unregisterReceiver(receiver) } catch (t: Throwable) { }
            receiverOn = false
        }
        super.onDestroy()
    }
}
