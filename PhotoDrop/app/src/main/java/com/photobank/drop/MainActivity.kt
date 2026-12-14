package com.photobank.drop

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.photobank.drop.databinding.ActivityMainBinding
import java.io.File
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
                    sendOne(base, pin, uri, index, selected.size)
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

    private fun sendOne(base: String, pin: String, uri: Uri, index: Int, total: Int) {
        val name = displayName(uri)
        val mime = mimeOf(uri, name)
        val prepared = prepare(uri, name)
        try {
            val connection = (URL("$base/upload").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 30_000
                readTimeout = 10 * 60 * 1000
                setRequestProperty(DropProtocol.PIN_HEADER, pin)
                setRequestProperty(DropProtocol.NAME_HEADER, name)
                setRequestProperty("Content-Type", mime)
                setRequestProperty("Content-Length", prepared.size.toString())
                setFixedLengthStreamingMode(prepared.size)
            }
            prepared.file.inputStream().use { input ->
                connection.outputStream.use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        sent += count
                        val filePart = if (prepared.size > 0) sent.toDouble() / prepared.size else 1.0
                        val overall = ((index + filePart) * 100.0 / total).toInt().coerceIn(0, 99)
                        runOnUiThread {
                            binding.status.text = "Uploading ${index + 1} of $total"
                            binding.progress.progress = overall
                        }
                    }
                    output.flush()
                }
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }
                .orEmpty()
            connection.disconnect()
            if (code !in 200..299) error("$name failed: ${body.ifBlank { "HTTP $code" }}")
        } finally {
            prepared.file.delete()
        }
    }

    private fun prepare(uri: Uri, name: String): Prepared {
        val file = File.createTempFile("drop", ".bin", cacheDir)
        contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        } ?: error("Could not read $name")
        if (file.length() <= 0L) {
            file.delete()
            error("$name is empty")
        }
        return Prepared(file, file.length())
    }

    private fun mimeOf(uri: Uri, name: String): String {
        val type = contentResolver.getType(uri)
        if (!type.isNullOrBlank() && type != "application/octet-stream") return type
        return when (name.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heif"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            else -> type ?: "application/octet-stream"
        }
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

    private data class Prepared(val file: File, val size: Long)
}
