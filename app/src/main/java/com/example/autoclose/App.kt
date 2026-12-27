package com.example.autoclose

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.Process

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        BlackBox.init(this)

        // Ghi lại mọi lỗi làm sập app trước khi hệ thống đóng tiến trình
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            BlackBox.error("SẬP APP (luồng ${thread.name})", e)
            old?.uncaughtException(thread, e)
        }

        BlackBox.log("Tiến trình app KHỞI ĐỘNG (pid ${Process.myPid()})")
        logExitReasons()
    }

    // Android 11+: cho biết tiến trình lần trước chết vì lý do gì
    private fun logExitReasons() {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            val sp = getSharedPreferences("cfg", MODE_PRIVATE)
            val last = sp.getLong("last_exit_ts", 0L)
            var newest = last
            val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val list = am.getHistoricalProcessExitReasons(packageName, 0, 8).sortedBy { it.timestamp }
            for (i in list) {
                if (i.timestamp <= last) continue
                if (i.timestamp > newest) newest = i.timestamp
                BlackBox.log(
                    "Tiến trình trước đó chết lúc " + BlackBox.fmt(i.timestamp) + ": " +
                        reasonName(i.reason) + " — " + (i.description ?: "")
                )
            }
            if (newest != last) sp.edit().putLong("last_exit_ts", newest).apply()
        } catch (t: Throwable) {
            BlackBox.error("đọc lý do tiến trình chết", t)
        }
    }

    private fun reasonName(r: Int): String = when (r) {
        1 -> "tự thoát"
        2 -> "bị tín hiệu kill"
        3 -> "THIẾU RAM"
        4 -> "CRASH (Java)"
        5 -> "CRASH (native)"
        6 -> "ANR (treo)"
        7 -> "lỗi khởi tạo"
        8 -> "đổi quyền"
        9 -> "dùng tài nguyên quá mức"
        10 -> "người dùng yêu cầu"
        11 -> "người dùng buộc dừng"
        12 -> "phụ thuộc chết"
        13 -> "khác (thường do hãng máy/hệ thống giết)"
        14 -> "đóng băng (freezer)"
        else -> "không rõ ($r)"
    }
}
