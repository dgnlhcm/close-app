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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val chosen = prefs.getStringSet("apps", emptySet()) ?: emptySet()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        fun button(label: String, onClick: () -> Unit) {
            root.addView(Button(this).apply {
                text = label
                setOnClickListener {
                    try { onClick() } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            })
        }

        button("1. Bật dịch vụ AutoClose trong Trợ năng") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        button("Android 13: nếu bị chặn → Thông tin app → ⋮ → Cho phép cài đặt bị hạn chế") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")))
        }
        button("Tắt Ảnh trong ảnh (PiP) cho từng app") {
            startActivity(Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS"))
        }

        root.addView(TextView(this).apply {
            text = "\nTick app cần hẹn giờ và nhập số phút (app không tick sẽ không bị tính giờ):"
        })

        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName }
            .sortedBy { it.second.lowercase() }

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
            root.addView(row)
            boxes[pkg] = box
            mins[pkg] = min
        }

        setContentView(ScrollView(this).apply {
            addView(root, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })
    }

    override fun onPause() {
        super.onPause()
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
