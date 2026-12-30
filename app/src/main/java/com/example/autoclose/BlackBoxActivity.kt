package com.example.autoclose

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BlackBoxActivity : Activity() {

    private lateinit var tv: TextView
    private lateinit var scroll: ScrollView
    private lateinit var spinner: Spinner
    private var days: List<String> = emptyList()
    private var current: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlackBox.init(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        spinner = Spinner(this)
        root.addView(spinner, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, f: () -> Unit) {
            row.addView(
                Button(this).apply {
                    text = label
                    textSize = 12f
                    isAllCaps = false
                    setOnClickListener { f() }
                },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            )
        }
        btn("Tải lại") { reloadDays(current) }
        btn("Sao chép") { copy() }
        btn("Chia sẻ") { share() }
        btn("Xóa ngày") { deleteDay() }
        root.addView(row)

        val cb = CheckBox(this).apply {
            text = "Ghi chi tiết app trước mặt (log dài hơn)"
            isChecked = BlackBox.verbose
            setOnCheckedChangeListener { _, checked ->
                BlackBox.verbose = checked
                getSharedPreferences("cfg", MODE_PRIVATE).edit()
                    .putBoolean("verbose", checked).apply()
            }
        }
        root.addView(cb)

        tv = TextView(this).apply {
            setTextIsSelectable(true)
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }
        scroll = ScrollView(this).apply { addView(tv) }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                current = days.getOrNull(pos)
                load()
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        reloadDays(null)
    }

    private fun reloadDays(keep: String?) {
        days = BlackBox.days()
        val labels = days.map { label(it) }
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        val idx = if (keep != null) days.indexOf(keep) else -1
        if (days.isNotEmpty()) spinner.setSelection(if (idx >= 0) idx else 0)
        current = days.getOrNull(if (idx >= 0) idx else 0)
        load()
    }

    private fun label(d: String): String {
        if (d == "cu") return "Nhật ký cũ (trước khi chia ngày)"
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val now = System.currentTimeMillis()
        return when (d) {
            f.format(Date(now)) -> "Hôm nay · $d"
            f.format(Date(now - 86_400_000L)) -> "Hôm qua · $d"
            else -> d
        }
    }

    private fun load() {
        val d = current
        val t = if (d == null) "" else BlackBox.read(d)
        tv.text = when {
            t.isEmpty() -> "(ngày này chưa có ghi nhận)"
            t.length > 100_000 ->
                "…(đã cắt bớt phần đầu; Sao chép/Chia sẻ vẫn lấy đủ)\n" + t.takeLast(100_000)
            else -> t
        }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun payload(max: Int): String {
        val d = current ?: return ""
        val t = BlackBox.read(d)
        val body = if (t.length > max) t.takeLast(max) else t
        val title = if (d == "cu") "nhật ký cũ" else "ngày $d"
        return "=== AutoClose 2.1 — $title ===\n$body"
    }

    private fun copy() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("hop-den", payload(300_000)))
        Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show()
    }

    private fun share() {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, payload(150_000))
        }
        startActivity(Intent.createChooser(i, "Gửi nhật ký"))
    }

    private fun deleteDay() {
        val d = current ?: return
        AlertDialog.Builder(this)
            .setMessage("Xóa nhật ký " + label(d) + "?")
            .setPositiveButton("Xóa") { _, _ ->
                BlackBox.deleteDay(d)
                reloadDays(null)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }
}
