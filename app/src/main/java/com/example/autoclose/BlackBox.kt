package com.example.autoclose

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Hộp đen: ghi nhật ký giờ:phút:giây vào file riêng của app. */
object BlackBox {
    private val lock = Any()
    private var file: File? = null
    private const val MAX_BYTES = 200_000L

    fun init(ctx: Context) {
        if (file == null) file = File(ctx.applicationContext.filesDir, "blackbox.txt")
    }

    fun fmt(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    fun log(msg: String) {
        try {
            val f = file ?: return
            synchronized(lock) {
                f.appendText(fmt(System.currentTimeMillis()) + "  " + msg + "\n")
                if (f.length() > MAX_BYTES) {
                    val t = f.readText()
                    val cut = t.length / 2
                    val nl = t.indexOf('\n', cut)
                    f.writeText(if (nl >= 0) t.substring(nl + 1) else t.substring(cut))
                }
            }
        } catch (e: Throwable) {
            // không để hộp đen làm sập app
        }
    }

    fun error(msg: String, t: Throwable) {
        log("LỖI: " + msg + " → " + Log.getStackTraceString(t))
    }

    fun read(): String {
        return try {
            val f = file
            if (f != null && f.exists()) synchronized(lock) { f.readText() } else ""
        } catch (e: Throwable) {
            ""
        }
    }

    fun clear() {
        try {
            synchronized(lock) { file?.writeText("") }
        } catch (e: Throwable) {
        }
    }
}
