package ir.kohanfootclinic.test

import android.os.Bundle
import android.widget.Button
import android.widget.Switch
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val switchAuto = findViewById<Switch>(R.id.switchAutoSync)
        val btnSave = findViewById<Button>(R.id.btnSaveSettings)

        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        switchAuto.isChecked = prefs.getBoolean("auto_sync", true)

        btnSave.setOnClickListener {
            val enabled = switchAuto.isChecked
            prefs.edit().putBoolean("auto_sync", enabled).apply()

            if (enabled) {
                val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
                WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                    "sync_call_sms",
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
                Toast.makeText(this, "همگام‌سازی خودکار روشن شد", Toast.LENGTH_SHORT).show()
            } else {
                WorkManager.getInstance(this).cancelUniqueWork("sync_call_sms")
                Toast.makeText(this, "همگام‌سازی خودکار خاموش شد", Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }
}