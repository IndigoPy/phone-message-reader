package ir.kohanfootclinic.test

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.*

object SyncDebug {
    private const val PREF_NAME = "sync_debug"
    private const val KEY_LOGS = "logs"
    private const val MAX_LINES = 40

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    fun log(context: Context, message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val line = "[$time] $message"

        val current = prefs(context).getString(KEY_LOGS, "") ?: ""
        val lines = (current.split("\n") + line).takeLast(MAX_LINES)

        prefs(context).edit()
            .putString(KEY_LOGS, lines.joinToString("\n"))
            .apply()
    }

    fun getLogs(context: Context): String {
        return prefs(context).getString(KEY_LOGS, "هنوز لاگی ثبت نشده") ?: "هنوز لاگی ثبت نشده"
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_LOGS).apply()
    }

    fun setLastSync(context: Context, success: Boolean, detail: String = "") {
        val time = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault()).format(Date())
        prefs(context).edit()
            .putString("last_sync_time", time)
            .putBoolean("last_sync_success", success)
            .putString("last_sync_detail", detail)
            .apply()

        log(context, if (success) "ارسال موفق: $detail" else "ارسال ناموفق: $detail")
    }

    fun getLastSyncInfo(context: Context): String {
        val time = prefs(context).getString("last_sync_time", "هرگز")
        val success = prefs(context).getBoolean("last_sync_success", false)
        val detail = prefs(context).getString("last_sync_detail", "")
        return "آخرین ارسال: $time\nوضعیت: ${if (success) "موفق ✅" else "ناموفق ❌"}\n$detail"
    }

    fun setLastCallSync(context: Context, timestamp: Long) {
        prefs(context).edit().putLong("last_call_sync", timestamp).apply()
    }

    fun getLastCallSync(context: Context): Long {
        return prefs(context).getLong("last_call_sync", 0L)
    }

    fun setLastSmsSync(context: Context, timestamp: Long) {
        prefs(context).edit().putLong("last_sms_sync", timestamp).apply()
    }

    fun getLastSmsSync(context: Context): Long {
        return prefs(context).getLong("last_sms_sync", 0L)
    }

    fun isFirstSync(context: Context): Boolean {
        return getLastCallSync(context) == 0L && getLastSmsSync(context) == 0L
    }
}