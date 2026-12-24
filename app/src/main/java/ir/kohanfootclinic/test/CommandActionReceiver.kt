package ir.kohanfootclinic.test

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import android.util.Log
import ir.kohanfootclinic.test.BuildConfig


class CommandActionReceiver : BroadcastReceiver() {
    private val BASE_URL = BuildConfig.BASE_URL
    private val API_KEY = BuildConfig.API_KEY
    private val DEVICE_ID = BuildConfig.DEVICE_ID
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val cmdId = intent.getIntExtra("cmd_id", -1)
        val number = intent.getStringExtra("number") ?: return
        val body = intent.getStringExtra("body") ?: ""
        val type = intent.getStringExtra("type") ?: return

        when (action) {
            "CONFIRM_COMMAND" -> {
                val ok = if (type == "call") {
                    try {
                        val i = Intent(Intent.ACTION_CALL).apply {
                            data = Uri.parse("tel:$number")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(i)
                        true
                    } catch (e: Exception) { false }
                } else {
                    try {
                        val smsManager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            context.getSystemService(SmsManager::class.java)
                        } else {
                            SmsManager.getDefault()
                        }
                        smsManager?.sendTextMessage(number, null, body, null, null)
                        true
                    } catch (e: Exception) { false }
                }
                // ack با status
                ack(context, cmdId, if (ok) "done" else "failed")
            }
            "REJECT_COMMAND" -> {
                ack(context, cmdId, "rejected")
            }
        }
    }

    private fun ack(context: Context, id: Int, status: String) {
        // می‌توانی با یک Worker کوچک یا OkHttp مستقیم ack بفرستی
        Thread {
            try {
                val client = okhttp3.OkHttpClient()
                val json = """{"id":$id,"status":"$status"}"""
                val body = json.toRequestBody("application/json".toMediaType())
                val req = okhttp3.Request.Builder()
                    .url("https://kohanfootclinic.ir/calls/api/commands/ack/?key=kohan-secret-key-2026-xyz123")                    .addHeader("X-API-KEY", "kohan-secret-key-2026-xyz123")
                    .post(body)
                    .build()
                client.newCall(req).execute().close()
            } catch (_: Exception) {}
        }.start()
    }
}