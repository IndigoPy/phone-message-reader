package ir.kohanfootclinic.test

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import ir.kohanfootclinic.test.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CommandPollService : Service() {

    private val BASE_URL = BuildConfig.BASE_URL
    private val API_KEY = BuildConfig.API_KEY
    private val DEVICE_ID = BuildConfig.DEVICE_ID

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val running = AtomicBoolean(false)
    private var lastId = 0
    private var pollThread: Thread? = null

    companion object {
        const val CHANNEL_ID = "poll_channel"
        const val NOTIF_ID = 2002
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, notif("در حال گوش دادن به دستورها..."))
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startPolling()
        return START_STICKY
    }

    private fun startPolling() {
        if (running.get() && pollThread?.isAlive == true) return

        running.set(true)
        pollThread = Thread {
            pollLoop()
        }.also { it.start() }
    }

    private fun pollLoop() {
        SyncDebug.log(this, "pollLoop شروع شد | DEVICE=$DEVICE_ID")

        while (running.get()) {
            try {
                fetchSimpleCommands()
            } catch (e: Exception) {
                SyncDebug.log(this, "خطای poll: ${e.message}")
            }

            try {
                Thread.sleep(3000) // هر ۳ ثانیه
            } catch (_: InterruptedException) {
                break
            }
        }

        SyncDebug.log(this, "pollLoop متوقف شد")
    }

    private fun fetchSimpleCommands() {
        val url = "$BASE_URL/calls/api/commands/?key=$API_KEY"
        // اگر بعداً فیلتر device را روشن کردی:
        // val url = "$BASE_URL/calls/api/commands/?key=$API_KEY&device_id=$DEVICE_ID"

        val request = Request.Builder().url(url).get().build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                SyncDebug.log(this, "commands ناموفق: code=${response.code}")
                return
            }

            val arr = JSONArray(bodyStr)
            for (i in 0 until arr.length()) {
                val cmd = arr.getJSONObject(i)
                val id = cmd.getInt("id")
                if (id <= lastId) continue
                lastId = id

                val type = cmd.getString("command_type")
                val number = cmd.getString("number")
                val smsBody = cmd.optString("body", "")

                val ok = when (type) {
                    "call" -> executeCall(number)
                    "sms" -> executeSms(number, smsBody)
                    else -> false
                }

                ackCommand(id, if (ok) "done" else "failed")
                SyncDebug.log(
                    this,
                    "اجرا $type → $number : ${if (ok) "موفق" else "ناموفق"}"
                )
            }
        }
    }

    private fun executeCall(number: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:$number")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            true
        } catch (e: Exception) {
            SyncDebug.log(this, "خطای تماس: ${e.message}")
            false
        }
    }

    private fun executeSms(number: String, body: String): Boolean {
        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            smsManager?.sendTextMessage(number, null, body, null, null)
            true
        } catch (e: Exception) {
            SyncDebug.log(this, "خطای پیامک: ${e.message}")
            false
        }
    }

    private fun ackCommand(id: Int, status: String) {
        try {
            val json = """{"id":$id,"status":"$status"}"""
            val body = json.toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("$BASE_URL/calls/api/commands/ack/?key=$API_KEY")
                .post(body)
                .build()
            client.newCall(request).execute().close()
        } catch (e: Exception) {
            SyncDebug.log(this, "خطای ack: ${e.message}")
        }
    }

    private fun notif(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("شنود دستورها")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Long Poll",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    override fun onDestroy() {
        running.set(false)
        pollThread?.interrupt()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}