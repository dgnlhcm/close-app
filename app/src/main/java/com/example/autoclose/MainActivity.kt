package com.example.autoclose

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private val boxes = LinkedHashMap<String, CheckBox>()
    private val mins = LinkedHashMap<String, EditText>()
    @Volatile private var loaded = false
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlackBox.init(this)
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val chosen = prefs.getStringSet("apps", emptySet()) ?: emptySet()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        status = TextView(this)
        root.addView(status)

        fun button(label: String, onClick: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener {
                    try {
                        onClick()
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            })
        }

        button("1. Bật dịch vụ AutoClose trong Trợ năng") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button("2. Cấp quyền Truy cập dữ liệu sử dụng") {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        button("Android 13 bị chặn? → Thông tin app → ⋮ → Cho phép cài đặt bị hạn chế") {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        }
        button("Tắt Ảnh trong ảnh (PiP) cho từng app") {
            startActivity(Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS"))
        }
        button("Hộp đen (xem nhật ký / gửi cho Claude)") {
            startActivity(Intent(this, BlackBoxActivity::class.java))
        }

        root.addView(TextView(this).apply {
            text = "\nTick app cần hẹn giờ và nhập số phút (app không tick sẽ không bị tính giờ):"
        })

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)

        setContentView(ScrollView(this).apply {
            addView(root, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })

        // Tải danh sách app ở luồng nền để không giật
        Thread {
            try {
                val pm = packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val apps = pm.queryIntentActivities(launcher, 0)
                    .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                    .distinctBy { it.first }
                    .filter { it.first != packageName }
                    .sortedBy { it.second.lowercase() }
                runOnUiThread {
                    for ((pkg, label) in apps) {
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        val box = CheckBox(this).apply {
                            text = label
                            isChecked = pkg in chosen
                        }
                        val min = EditText(this).apply {
                            inputType = InputType.TYPE_CLASS_NUMBER
                            setText(prefs.getInt("min_$pkg", 30).toString())
                            minEms = 3
                        }
                        row.addView(box, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                        row.addView(min, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                        row.addView(TextView(this).apply { text = " phút" })
                        listBox.addView(row)
                        boxes[pkg] = box
                        mins[pkg] = min
                    }
                    loaded = true
                }
            } catch (t: Throwable) {
                BlackBox.error("tải danh sách app", t)
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        val acc = isAccessibilityOn(this)
        val age = System.currentTimeMillis() - p.getLong("alive", 0L)
        val svc = when {
            !acc -> "—"
            age < 30_000L -> "đang chạy tốt"
            else -> "KHÔNG phản hồi (hãy tắt rồi bật lại Trợ năng)"
        }
        status.text = "Trợ năng: " + (if (acc) "BẬT" else "TẮT") +
            "\nTruy cập dữ liệu sử dụng: " + (if (hasUsageAccess(this)) "ĐÃ CẤP" else "CHƯA CẤP") +
            "\nDịch vụ: " + svc + "\n"
    }

    override fun onPause() {
        super.onPause()
        if (!loaded) return
        val e = getSharedPreferences("cfg", MODE_PRIVATE).edit()
        val chosen = HashSet<String>()
        for ((pkg, box) in boxes) {
            if (box.isChecked) chosen.add(pkg)
            val m = mins[pkg]?.text?.toString()?.toIntOrNull()?.coerceAtLeast(1) ?: 30
            e.putInt("min_$pkg", m)
        }
        e.putStringSet("apps", chosen).apply()
    }
}
