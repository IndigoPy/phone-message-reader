package ir.kohanfootclinic.test

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.Gson
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import androidx.work.workDataOf
import ir.kohanfootclinic.test.BuildConfig



class MainActivity : AppCompatActivity() {
    private val BASE_URL = BuildConfig.BASE_URL
    private val API_KEY = BuildConfig.API_KEY
    private val DEVICE_ID = BuildConfig.DEVICE_ID
    private val PERMISSIONS = arrayOf(
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_SMS,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.SEND_SMS,
        Manifest.permission.POST_NOTIFICATIONS
        )

    private val REQUEST_CODE = 100
    private lateinit var txtStatus: TextView
    private lateinit var txtLastSync: TextView
    private lateinit var txtDebug: TextView
    private lateinit var txtResult: TextView

    private val client = OkHttpClient()
    private val gson = Gson()

    data class CallLogItem(
        val name: String?,
        val number: String,
        val call_type: String,
        val date: String,
        val duration: Long,
        val device_id: String = BuildConfig.DEVICE_ID
    )

    data class SmsLogItem(
        val name: String?,
        val number: String,
        val sms_type: String,
        val body: String,
        val date: String,
        val device_id: String = BuildConfig.DEVICE_ID
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        txtStatus = findViewById(R.id.txtStatus)
        txtLastSync = findViewById(R.id.txtLastSync)
        txtDebug = findViewById(R.id.txtDebug)
        txtResult = findViewById(R.id.txtResult)

        val btnCheck = findViewById<Button>(R.id.btnCheckPermissions)
        val btnLoadData = findViewById<Button>(R.id.btnLoadData)
        val btnSend = findViewById<Button>(R.id.btnSendToServer)
        val btnForceWorker = findViewById<Button>(R.id.btnForceWorker)
        val btnRefreshDebug = findViewById<Button>(R.id.btnRefreshDebug)
        val btnClearDebug = findViewById<Button>(R.id.btnClearDebug)

        // زمان‌بندی خودکار
        schedulePeriodicSync()

        // نمایش وضعیت WorkManager
        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData("sync_call_sms")
            .observe(this) { workInfos ->
                if (workInfos.isNullOrEmpty()) {
                    txtStatus.text = "WorkManager: زمان‌بندی نشده ❌"
                } else {
                    val info = workInfos[0]
                    txtStatus.text = "WorkManager: ${info.state} | تلاش: ${info.runAttemptCount}"
                }
            }

        btnCheck.setOnClickListener {
            if (hasPermissions()) {
                Toast.makeText(this, "مجوزها داده شده ✅", Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions()
            }
        }

        btnLoadData.setOnClickListener {
            if (hasPermissions()) {
                loadCallLogs()
                loadSms()
            } else {
                Toast.makeText(this, "اول مجوزها رو بده", Toast.LENGTH_SHORT).show()
            }
        }

        btnSend.setOnClickListener {
            if (hasPermissions()) {
                sendDataToServer()
            } else {
                Toast.makeText(this, "اول مجوزها رو بده", Toast.LENGTH_SHORT).show()
            }
        }

        btnForceWorker.setOnClickListener {
            SyncDebug.log(this, "اجرای اجباری Worker توسط کاربر")
            val request = OneTimeWorkRequestBuilder<SyncWorker>().build()
            WorkManager.getInstance(this).enqueue(request)
            Toast.makeText(this, "Worker اجرا شد", Toast.LENGTH_SHORT).show()
            refreshDebug()
        }

        btnRefreshDebug.setOnClickListener {
            refreshDebug()
        }

        btnClearDebug.setOnClickListener {
            SyncDebug.clear(this)
            refreshDebug()
        }

        val btnFullSync = findViewById<Button>(R.id.btnFullSync)

        btnFullSync.setOnClickListener {
            SyncDebug.log(this, "همگام‌سازی کامل شروع شد")
            val data = androidx.work.workDataOf("full_sync" to true)
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(this).enqueue(request)
            Toast.makeText(this, "همگام‌سازی کامل در حال اجرا...", Toast.LENGTH_SHORT).show()
        }

        val btnSettings = findViewById<Button>(R.id.btnSettings)

        btnSettings.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            startActivity(intent)
        }

        if (!hasPermissions()) {
            txtStatus.text = "نیاز به مجوز دارد"
        }

        val intent = Intent(this, CommandPollService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }

        requestIgnoreBatteryOptimizations()
        SyncDebug.log(this, "اپ باز شد")
        refreshDebug()
        SyncDebug.log(this, "DEVICE_ID=$DEVICE_ID | BASE_URL=$BASE_URL")
    }

    override fun onResume() {
        super.onResume()
        val pollIntent = Intent(this, CommandPollService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(pollIntent)
        } else {
            startService(pollIntent)
        }
    }
    private fun schedulePeriodicSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val workRequest = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "sync_call_sms",
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )

        // اجرای فوری برای تست
        val immediateRequest = OneTimeWorkRequestBuilder<SyncWorker>().build()
        WorkManager.getInstance(this).enqueue(immediateRequest)

        // Foreground Service
        val serviceIntent = Intent(this, SyncForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        // AlarmManager پشتیبان
        try {
            val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
            val intent = Intent(this, SyncForegroundService::class.java)
            val pendingIntent = PendingIntent.getService(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val interval = 15 * 60 * 1000L
            alarmManager.setRepeating(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + interval,
                interval,
                pendingIntent
            )
            SyncDebug.log(this, "AlarmManager تنظیم شد")
        } catch (e: Exception) {
            SyncDebug.log(this, "خطا در AlarmManager: ${e.message}")
        }

        SyncDebug.log(this, "زمان‌بندی‌ها تنظیم شدند")
    }

    private fun refreshDebug() {
        txtLastSync.text = SyncDebug.getLastSyncInfo(this)
        txtDebug.text = SyncDebug.getLogs(this)
    }

    private fun hasPermissions(): Boolean {
        return PERMISSIONS.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissions() {
        ActivityCompat.requestPermissions(this, PERMISSIONS, REQUEST_CODE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                Toast.makeText(this, "مجوزها داده شد", Toast.LENGTH_SHORT).show()
                schedulePeriodicSync()
            } else {
                Toast.makeText(this, "مجوزها رد شد", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun getContactName(phoneNumber: String?): String {
        if (phoneNumber.isNullOrBlank()) return "نامشخص"

        val uri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneNumber)
        )
        val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)

        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(0) ?: phoneNumber
            }
        }
        return phoneNumber
    }

    private fun loadCallLogs() {
        val result = StringBuilder()
        result.append("===== آخرین تماس‌ها =====\n\n")

        val cursor: Cursor? = contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            null, null, null,
            CallLog.Calls.DATE + " DESC"
        )

        cursor?.use {
            var count = 0
            while (it.moveToNext() && count < 15) {
                val number = it.getString(it.getColumnIndexOrThrow(CallLog.Calls.NUMBER))
                val type = it.getInt(it.getColumnIndexOrThrow(CallLog.Calls.TYPE))
                val date = it.getLong(it.getColumnIndexOrThrow(CallLog.Calls.DATE))
                val duration = it.getLong(it.getColumnIndexOrThrow(CallLog.Calls.DURATION))
                val name = getContactName(number)

                val typeText = when (type) {
                    CallLog.Calls.INCOMING_TYPE -> "ورودی"
                    CallLog.Calls.OUTGOING_TYPE -> "خروجی"
                    CallLog.Calls.MISSED_TYPE -> "از دست رفته"
                    CallLog.Calls.REJECTED_TYPE -> "رد شده"
                    else -> "نامشخص"
                }

                val dateText = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(date))

                result.append("نام: $name\n")
                result.append("شماره: $number\n")
                result.append("نوع: $typeText\n")
                result.append("زمان: $dateText\n")
                result.append("مدت: $duration ثانیه\n")
                result.append("------------------------\n")
                count++
            }
        }
        txtResult.text = result.toString()
    }

    private fun loadSms() {
        val result = StringBuilder(txtResult.text.toString())
        result.append("\n\n===== آخرین پیامک‌ها =====\n\n")

        val cursor: Cursor? = contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            null, null, null,
            Telephony.Sms.DATE + " DESC"
        )

        cursor?.use {
            var count = 0
            while (it.moveToNext() && count < 15) {
                val address = it.getString(it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS))
                val body = it.getString(it.getColumnIndexOrThrow(Telephony.Sms.BODY))
                val date = it.getLong(it.getColumnIndexOrThrow(Telephony.Sms.DATE))
                val type = it.getInt(it.getColumnIndexOrThrow(Telephony.Sms.TYPE))
                val name = getContactName(address)

                val typeText = if (type == Telephony.Sms.MESSAGE_TYPE_INBOX) "دریافتی" else "ارسالی"
                val dateText = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(date))

                result.append("نام: $name\n")
                result.append("شماره: $address\n")
                result.append("نوع: $typeText\n")
                result.append("زمان: $dateText\n")
                result.append("متن: ${body.take(80)}${if (body.length > 80) "..." else ""}\n")
                result.append("------------------------\n")
                count++
            }
        }
        txtResult.text = result.toString()
    }

    private fun sendDataToServer() {
        Toast.makeText(this, "در حال آماده‌سازی داده‌ها...", Toast.LENGTH_SHORT).show()
        SyncDebug.log(this, "ارسال دستی شروع شد")

        val callLogs = collectCallLogs()
        val smsLogs = collectSmsLogs()

        sendJson("$BASE_URL/calls/api/call-logs/", callLogs) { success, message ->
            runOnUiThread {
                if (success) {
                    Toast.makeText(this, "تماس‌ها ارسال شد ✅", Toast.LENGTH_SHORT).show()
                    SyncDebug.log(this, "ارسال دستی تماس‌ها: موفق")
                } else {
                    Toast.makeText(this, "خطا در ارسال تماس‌ها: $message", Toast.LENGTH_LONG).show()
                    SyncDebug.log(this, "ارسال دستی تماس‌ها: ناموفق - $message")
                }
                refreshDebug()
            }
        }

        sendJson("$BASE_URL/calls/api/sms-logs/", smsLogs) { success, message ->
            runOnUiThread {
                if (success) {
                    Toast.makeText(this, "پیامک‌ها ارسال شد ✅", Toast.LENGTH_SHORT).show()
                    SyncDebug.log(this, "ارسال دستی پیامک‌ها: موفق")
                } else {
                    Toast.makeText(this, "خطا در ارسال پیامک‌ها: $message", Toast.LENGTH_LONG).show()
                    SyncDebug.log(this, "ارسال دستی پیامک‌ها: ناموفق - $message")
                }
                refreshDebug()
            }
        }
    }

    private fun collectCallLogs(): List<CallLogItem> {
        val list = mutableListOf<CallLogItem>()
        val cursor = contentResolver.query(
            CallLog.Calls.CONTENT_URI, null, null, null,
            CallLog.Calls.DATE + " DESC"
        )

        cursor?.use {
            var count = 0
            while (it.moveToNext() && count < 50) {
                val number = it.getString(it.getColumnIndexOrThrow(CallLog.Calls.NUMBER)) ?: continue
                val type = it.getInt(it.getColumnIndexOrThrow(CallLog.Calls.TYPE))
                val date = it.getLong(it.getColumnIndexOrThrow(CallLog.Calls.DATE))
                val duration = it.getLong(it.getColumnIndexOrThrow(CallLog.Calls.DURATION))
                val name = getContactName(number)

                val callType = when (type) {
                    CallLog.Calls.INCOMING_TYPE -> "incoming"
                    CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                    CallLog.Calls.MISSED_TYPE -> "missed"
                    CallLog.Calls.REJECTED_TYPE -> "rejected"
                    else -> "unknown"
                }

                val dateStr = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date(date))
                list.add(CallLogItem(name, number, callType, dateStr, duration))
                count++
            }
        }
        return list
    }

    private fun collectSmsLogs(): List<SmsLogItem> {
        val list = mutableListOf<SmsLogItem>()
        val cursor = contentResolver.query(
            Telephony.Sms.CONTENT_URI, null, null, null,
            Telephony.Sms.DATE + " DESC"
        )

        cursor?.use {
            var count = 0
            while (it.moveToNext() && count < 50) {
                val address = it.getString(it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)) ?: continue
                val body = it.getString(it.getColumnIndexOrThrow(Telephony.Sms.BODY)) ?: ""
                val date = it.getLong(it.getColumnIndexOrThrow(Telephony.Sms.DATE))
                val type = it.getInt(it.getColumnIndexOrThrow(Telephony.Sms.TYPE))
                val name = getContactName(address)

                val smsType = if (type == Telephony.Sms.MESSAGE_TYPE_INBOX) "inbox" else "sent"
                val dateStr = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).format(Date(date))
                list.add(SmsLogItem(name, address, smsType, body, dateStr))
                count++
            }
        }
        return list
    }

    private fun requestIgnoreBatteryOptimizations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
        }
    }

    private fun sendJson(url: String, data: Any, callback: (Boolean, String) -> Unit) {
        val json = gson.toJson(data)
        val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())

        val fullUrl = if (url.contains("?")) {
            "$url&key=$API_KEY"
        } else {
            "$url?key=$API_KEY"
        }

        val request = Request.Builder()
            .url(fullUrl)
            .post(body)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(false, e.message ?: "خطای شبکه")
            }

            override fun onResponse(call: Call, response: Response) {
                if (response.isSuccessful) {
                    callback(true, "OK")
                } else {
                    callback(false, "کد خطا: ${response.code}")
                }
            }
        })
    }
}