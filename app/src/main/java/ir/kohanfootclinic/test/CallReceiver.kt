package ir.kohanfootclinic.test

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

class CallReceiver : BroadcastReceiver() {

    companion object {
        private var lastState = TelephonyManager.EXTRA_STATE_IDLE
        private var isIncoming = false
        private var savedNumber: String? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        when (stateStr) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                isIncoming = true
                savedNumber = number
                lastState = stateStr
                Log.d("CallReceiver", "زنگ می‌خورد: $number")
            }

            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                // تماس وصل شد (چه ورودی چه خروجی)
                if (lastState != TelephonyManager.EXTRA_STATE_OFFHOOK) {
                    Log.d("CallReceiver", "تماس وصل شد - شروع ضبط")
                    // ارسال دستور شروع ضبط
                    val startIntent = Intent(context, CallRecordingService::class.java).apply {
                        action = "START_RECORDING"
                        putExtra("number", savedNumber ?: number ?: "unknown")
                    }
                    context.startService(startIntent)
                }
                lastState = stateStr
            }

            TelephonyManager.EXTRA_STATE_IDLE -> {
                // تماس قطع شد
                if (lastState == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                    Log.d("CallReceiver", "تماس قطع شد - توقف ضبط")
                    val stopIntent = Intent(context, CallRecordingService::class.java).apply {
                        action = "STOP_RECORDING"
                    }
                    context.startService(stopIntent)

                    // همزمان همگام‌سازی داده‌ها
                    val workRequest = OneTimeWorkRequestBuilder<SyncWorker>().build()
                    WorkManager.getInstance(context).enqueue(workRequest)
                }
                lastState = stateStr
                savedNumber = null
            }
        }
    }
}