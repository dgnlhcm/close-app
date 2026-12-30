package com.example.autoclose

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Hộp đen: mỗi ngày một file, giữ 7 ngày gần nhất. */
object BlackBox {
    private val lock = Any()
    private var dir: File? = null
    private const val MAX_BYTES = 300_000L
    private const val KEEP_DAYS = 7
    private var lastPruneDay = ""
    private val dayRegex = Regex("\\d{4}-\\d{2}-\\d{2}")

    /** true = ghi thêm các dòng "Trước mặt: ..." (log dài hơn) */
    @Volatile var verbose = false

    fun init(ctx: Context) {
        if (dir != null) return
        try {
            val app = ctx.applicationContext
            val d = File(app.filesDir, "blackbox")
            d.mkdirs()
            dir = d
            verbose = app.getSharedPreferences("cfg", Context.MODE_PRIVATE)
                .getBoolean("verbose", false)
            // Chuyển nhật ký cũ (một file duy nhất) sang mục "Nhật ký cũ"
            val old = File(app.filesDir, "blackbox.txt")
            if (old.exists()) old.renameTo(File(d, "cu.txt"))
        } catch (e: Throwable) {
            // không để hộp đen làm sập app
        }
    }

    fun fmt(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    private fun dayName(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    private fun hms(ms: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ms))

    fun log(msg: String) {
        try {
            val d = dir ?: return
            val now = System.currentTimeMillis()
            synchronized(lock) {
                val day = dayName(now)
                val f = File(d, "$day.txt")
                f.appendText(hms(now) + "  " + msg + "\n")
                if (f.length() > MAX_BYTES) {
                    val t = f.readText()
                    val cut = t.length / 2
                    val nl = t.indexOf('\n', cut)
                    f.writeText(if (nl >= 0) t.substring(nl + 1) else t.substring(cut))
                }
                if (day != lastPruneDay) {
                    lastPruneDay = day
                    prune(d, now)
                }
            }
        } catch (e: Throwable) {
            // không để hộp đen làm sập app
        }
    }

    /** Chỉ ghi khi bật chế độ chi tiết */
    fun logV(msg: String) {
        if (verbose) log(msg)
    }

    fun error(msg: String, t: Throwable) {
        log("LỖI: " + msg + " → " + Log.getStackTraceString(t))
    }

    private fun prune(d: File, now: Long) {
        val cutoff = dayName(now - (KEEP_DAYS - 1) * 86_400_000L)
        for (f in d.listFiles() ?: return) {
            val name = f.name.removeSuffix(".txt")
            if (dayRegex.matches(name) && name < cutoff) f.delete()
        }
    }

    /** Danh sách ngày: hôm nay trước, rồi lùi dần; "cu" = nhật ký cũ (nếu có) */
    fun days(): List<String> {
        val d = dir ?: return emptyList()
        val names = HashSet<String>()
        for (f in d.listFiles() ?: emptyArray()) {
            val n = f.name.removeSuffix(".txt")
            if (dayRegex.matches(n)) names.add(n)
        }
        names.add(dayName(System.currentTimeMillis()))
        val list = names.sortedDescending().toMutableList()
        if (File(d, "cu.txt").exists()) list.add("cu")
        return list
    }

    private fun valid(day: String) = day == "cu" || dayRegex.matches(day)

    fun read(day: String): String {
        return try {
            val d = dir
            if (d == null || !valid(day)) return ""
            val f = File(d, "$day.txt")
            if (f.exists()) synchronized(lock) { f.readText() } else ""
        } catch (e: Throwable) {
            ""
        }
    }

    fun deleteDay(day: String) {
        try {
            val d = dir
            if (d == null || !valid(day)) return
            synchronized(lock) { File(d, "$day.txt").delete() }
        } catch (e: Throwable) {
        }
    }
}
