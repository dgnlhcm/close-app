package com.example.autoclose

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class BlackBoxActivity : Activity() {

    private lateinit var tv: TextView
    private lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlackBox.init(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        fun btn(label: String, f: () -> Unit) {
            row.addView(
                Button(this).apply {
                    text = label
                    isAllCaps = false
                    setOnClickListener { f() }
                },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            )
        }
        btn("Sao chép") { copy() }
        btn("Chia sẻ") { share() }
        btn("Tải lại") { load() }
        btn("Xóa") { BlackBox.clear(); load() }
        root.addView(row)

        tv = TextView(this).apply {
            setTextIsSelectable(true)
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }
        scroll = ScrollView(this).apply { addView(tv) }
        root.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        load()
    }

    private fun text(max: Int): String {
        val t = BlackBox.read()
        return if (t.length > max) t.takeLast(max) else t
    }

    private fun load() {
        val t = text(40_000)
        tv.text = if (t.isEmpty()) "(chưa có ghi nhận)" else t
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun copy() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("hop-den", text(30_000)))
        Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show()
    }

    private fun share() {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text(30_000))
        }
        startActivity(Intent.createChooser(i, "Gửi nhật ký"))
    }
}
