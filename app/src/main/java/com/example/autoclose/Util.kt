package com.example.autoclose

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import android.provider.Settings

fun hasUsageAccess(ctx: Context): Boolean {
    return try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        ops.checkOpNoThrow("android:get_usage_stats", Process.myUid(), ctx.packageName) ==
            AppOpsManager.MODE_ALLOWED
    } catch (e: Throwable) {
        false
    }
}

fun isAccessibilityOn(ctx: Context): Boolean {
    return try {
        val s = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        s.contains(ctx.packageName + "/")
    } catch (e: Throwable) {
        false
    }
}
