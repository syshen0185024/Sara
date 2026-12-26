package com.sara.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import org.json.JSONObject

/** Whitelisted actions only. Returns a note to add to the reply. */
fun runTool(c: Context, j: JSONObject): String {
    val arg = j.optString("arg")
    val intent: Intent? = when (j.optString("action")) {
        "open_app" -> {
            val pm = c.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .firstOrNull { arg.isNotBlank() && it.loadLabel(pm).toString().contains(arg, true) }
                ?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) } ?: return " (অ্যাপটি পাইনি)"
        }
        "set_alarm" -> {
            val h = j.optInt("hour", -1); val m = j.optInt("minute", 0)
            if (h !in 0..23 || m !in 0..59) return " (সময়টা বুঝিনি)"
            Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m)
        }
        // Opens a draft; the user presses Send.
        "draft_message" -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", arg)
        // Modern Android does not let apps toggle these silently.
        "wifi" -> Intent(Settings.Panel.ACTION_WIFI)
        "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        else -> null
    }
    if (intent == null) return ""
    if (c !is android.app.Activity && !Settings.canDrawOverlays(c)) return " (ব্যাকগ্রাউন্ড থেকে খুলতে overlay permission দিন)"
    return try { c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "" }
    catch (e: Exception) { " (কাজটি করা যায়নি)" }
}
