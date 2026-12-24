package ir.kohanfootclinic.test

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.MediaRecorder
import android.os.Environment
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class CallRecordingService : AccessibilityService() {

    private var mediaRecorder: MediaRecorder? = null
    private var isRecording = false
    private var currentFilePath: String? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "START_RECORDING" -> {
                val number = intent.getStringExtra("number") ?: "unknown"
                startRecording(number)
            }
            "STOP_RECORDING" -> {
                stopRecording()
            }
        }
        return START_STICKY
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // فعلاً نیازی نیست
    }

    override fun onInterrupt() {
        stopRecording()
    }

    private fun startRecording(phoneNumber: String) {
        if (isRecording) return

        try {
            val dir = File(getExternalFilesDir(Environment.DIRECTORY_MUSIC), "CallRecordings")
            if (!dir.exists()) {
                dir.mkdirs()
            }

            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val safeNumber = phoneNumber.replace(Regex("[^0-9+]"), "")
            val fileName = "call_${safeNumber}_$timeStamp.m4a"
            currentFilePath = File(dir, fileName).absolutePath

            mediaRecorder = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(currentFilePath)
                prepare()
                start()
            }

            isRecording = true
            Log.d("CallRecording", "شروع ضبط: $currentFilePath")
        } catch (e: Exception) {
            Log.e("CallRecording", "خطا در شروع ضبط", e)
            isRecording = false
            mediaRecorder = null
        }
    }

    private fun stopRecording() {
        if (!isRecording) return

        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
            Log.d("CallRecording", "ضبط متوقف شد: $currentFilePath")
        } catch (e: Exception) {
            Log.e("CallRecording", "خطا در توقف ضبط", e)
        } finally {
            mediaRecorder = null
            isRecording = false
        }
    }

    override fun onDestroy() {
        stopRecording()
        super.onDestroy()
    }
}