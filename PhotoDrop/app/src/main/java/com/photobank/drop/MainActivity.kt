package com.photobank.drop

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.photobank.drop.databinding.ActivityMainBinding
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val selected = mutableListOf<Uri>()

    private val picker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(40)) { uris ->
        selected.clear()
        selected.addAll(uris)
        binding.selection.text = if (selected.isEmpty()) {
            getString(R.string.status_idle)
        } else {
            "${selected.size} selected"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.pin.setText(getSharedPreferences("photodrop", MODE_PRIVATE).getString("pin", ""))
        binding.pick.setOnClickListener {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }
        binding.send.setOnClickListener { upload() }
    }

    private fun upload() {
        val pin = binding.pin.text?.toString()?.trim().orEmpty()
        if (pin.length < 4) {
            toast(getString(R.string.need_pin))
            return
        }
        if (selected.isEmpty()) {
            toast(getString(R.string.need_files))
            return
        }
        getSharedPreferences("photodrop", MODE_PRIVATE).edit().putString("pin", pin).apply()
        val manual = binding.manualUrl.text?.toString()?.trim().orEmpty()
        binding.send.isEnabled = false
        binding.status.text = "Finding the bank…"
        Thread {
            try {
                val base = manual.ifBlank { BankFinder.find(pin).orEmpty() }.trimEnd('/')
                if (base.isBlank()) error("Photo Bank is offline. Start it on the storage phone.")
                selected.forEachIndexed { index, uri ->
                    runOnUiThread {
                        binding.status.text = "Uploading ${index + 1} of ${selected.size}"
                        binding.progress.progress = ((index * 100) / selected.size)
                    }
                    sendOne(base, pin, uri)
                }
                runOnUiThread {
                    binding.progress.progress = 100
                    binding.status.text = "Uploaded ${selected.size} file(s) to PhotoBank"
                    binding.send.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    binding.status.text = error.message ?: "Upload failed"
                    binding.send.isEnabled = true
                }
            }
        }.start()
    }

    private fun sendOne(base: String, pin: String, uri: Uri) {
        val name = displayName(uri)
        val mime = contentResolver.getType(uri) ?: "application/octet-stream"
        val size = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        val connection = (URL("$base/upload").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 120_000
            setRequestProperty(DropProtocol.PIN_HEADER, pin)
            setRequestProperty(DropProtocol.NAME_HEADER, name)
            setRequestProperty("Content-Type", mime)
            if (size > 0) setFixedLengthStreamingMode(size)
            else setChunkedStreamingMode(64 * 1024)
        }
        contentResolver.openInputStream(uri)?.use { input ->
            connection.outputStream.use { output -> input.copyTo(output) }
        } ?: error("Could not read $name")
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }
            .orEmpty()
        connection.disconnect()
        if (code !in 200..299) error("$name failed: $body")
    }

    private fun displayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                if (!name.isNullOrBlank()) return name
            }
        }
        return "upload-${System.currentTimeMillis()}"
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
