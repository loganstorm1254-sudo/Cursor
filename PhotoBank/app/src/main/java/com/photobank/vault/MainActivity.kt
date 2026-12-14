package com.photobank.vault

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.view.LayoutInflater
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.photobank.vault.databinding.ActivityMainBinding
import com.photobank.vault.databinding.ItemPhotoBinding
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val prefs by lazy { getSharedPreferences("photobank", MODE_PRIVATE) }
    private val thumbs = Executors.newFixedThreadPool(2)
    private var running = false
    private var galleryGeneration = 0

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getStringExtra(VaultService.EXTRA_STATUS).orEmpty()
            binding.status.text = status
            val cloud = intent?.getStringExtra(VaultService.EXTRA_CLOUD).orEmpty()
            val local = intent?.getStringExtra(VaultService.EXTRA_LOCAL).orEmpty()
            binding.cloudLink.text = if (cloud.isBlank()) "" else "Cloud link\n$cloud"
            binding.localLink.text = if (local.isBlank()) "" else "Same Wi-Fi\n$local"
            running = status == VaultService.STATUS_LIVE || status == VaultService.STATUS_STARTING
            binding.toggle.text = if (running) getString(R.string.stop) else getString(R.string.start)
            refreshFiles()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val saved = prefs.getString("pin", null) ?: BankProtocol.newPin().also {
            prefs.edit().putString("pin", it).apply()
        }
        binding.pin.setText(saved)
        binding.toggle.setOnClickListener {
            if (running) stopBank() else startBank()
        }
        refreshFiles()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(VaultService.ACTION_STATE)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        if (VaultService.cloudUrl.isNotBlank()) {
            binding.status.text = VaultService.STATUS_LIVE
            binding.cloudLink.text = "Cloud link\n${VaultService.cloudUrl}"
            binding.localLink.text = "Same Wi-Fi\n${VaultService.localUrl}"
            running = true
            binding.toggle.text = getString(R.string.stop)
        }
        refreshFiles()
    }

    override fun onStop() {
        unregisterReceiver(stateReceiver)
        super.onStop()
    }

    override fun onDestroy() {
        thumbs.shutdownNow()
        super.onDestroy()
    }

    private fun startBank() {
        val pin = binding.pin.text?.toString()?.trim().orEmpty()
        if (pin.length < 4) {
            binding.status.text = "PIN needs at least 4 characters"
            return
        }
        prefs.edit().putString("pin", pin).apply()
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.READ_MEDIA_IMAGES
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.READ_MEDIA_VIDEO
            }
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), 9)
        binding.status.text = VaultService.STATUS_STARTING
        running = true
        binding.toggle.text = getString(R.string.stop)
        val intent = Intent(this, VaultService::class.java).putExtra(VaultService.EXTRA_PIN, pin)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopBank() {
        startService(Intent(this, VaultService::class.java).setAction(VaultService.ACTION_STOP))
        running = false
        binding.toggle.text = getString(R.string.start)
        binding.status.text = VaultService.STATUS_IDLE
        binding.cloudLink.text = ""
        binding.localLink.text = ""
    }

    private fun refreshFiles() {
        val items = try {
            MediaBank(this).items()
        } catch (_: Exception) {
            emptyList()
        }
        binding.files.text = if (items.isEmpty()) getString(R.string.empty) else "${items.size} stored"
        binding.grid.removeAllViews()
        val generation = ++galleryGeneration
        val width = (resources.displayMetrics.widthPixels - 48) / 3
        items.forEach { item ->
            val cell = ItemPhotoBinding.inflate(LayoutInflater.from(this), binding.grid, false)
            cell.name.text = if (item.video) "${getString(R.string.video_mark)} · ${item.name}" else item.name
            cell.delete.setOnClickListener { confirmDelete(item) }
            cell.thumb.setOnClickListener { showItem(item) }
            val params = GridLayout.LayoutParams().apply {
                this.width = width
                height = GridLayout.LayoutParams.WRAP_CONTENT
            }
            binding.grid.addView(cell.root, params)
            thumbs.execute {
                val bitmap = thumbnail(item)
                runOnUiThread {
                    if (generation == galleryGeneration && bitmap != null) cell.thumb.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun confirmDelete(item: MediaBank.StoredItem) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(item.name)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                val deleted = try {
                    MediaBank(this).delete(item)
                } catch (_: Exception) {
                    false
                }
                Toast.makeText(this, if (deleted) R.string.delete_done else R.string.delete_failed, Toast.LENGTH_SHORT).show()
                refreshFiles()
            }
            .show()
    }

    private fun showItem(item: MediaBank.StoredItem) {
        val image = ImageView(this).apply {
            adjustViewBounds = true
            setPadding(24, 24, 24, 24)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(item.name)
            .setView(image)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.delete) { _, _ -> confirmDelete(item) }
            .show()
        thumbs.execute {
            val bitmap = thumbnail(item, 1280)
            runOnUiThread {
                if (dialog.isShowing && bitmap != null) image.setImageBitmap(bitmap)
            }
        }
    }

    private fun thumbnail(item: MediaBank.StoredItem, edge: Int = 320): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                contentResolver.loadThumbnail(item.uri, Size(edge, edge), null)
            } else {
                contentResolver.openInputStream(item.uri)?.use { input ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(input, null, bounds)
                    var sample = 1
                    val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                    while (longest / sample > edge) sample *= 2
                    contentResolver.openInputStream(item.uri)?.use { again ->
                        BitmapFactory.decodeStream(again, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
