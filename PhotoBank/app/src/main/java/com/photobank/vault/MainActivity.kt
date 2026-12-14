package com.photobank.vault

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.photobank.vault.databinding.ActivityMainBinding
import com.photobank.vault.databinding.DialogViewerBinding
import com.photobank.vault.databinding.ItemDateBinding
import com.photobank.vault.databinding.ItemPhotoBinding
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val prefs by lazy { getSharedPreferences("photobank", MODE_PRIVATE) }
    private val thumbs = Executors.newFixedThreadPool(3)
    private val selected = linkedSetOf<Uri>()
    private var items = emptyList<MediaBank.StoredItem>()
    private var running = false
    private var galleryGeneration = 0

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getStringExtra(VaultService.EXTRA_STATUS).orEmpty()
            binding.status.text = status
            val cloud = intent?.getStringExtra(VaultService.EXTRA_CLOUD).orEmpty()
            val local = intent?.getStringExtra(VaultService.EXTRA_LOCAL).orEmpty()
            binding.cloudLink.text = cloud
            binding.localLink.text = local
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
        binding.deleteSelected.setOnClickListener { confirmDeleteSelected() }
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
            binding.cloudLink.text = VaultService.cloudUrl
            binding.localLink.text = VaultService.localUrl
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
        items = try {
            MediaBank(this).items()
        } catch (_: Exception) {
            emptyList()
        }
        selected.retainAll(items.map { it.uri }.toSet())
        binding.files.text = getString(R.string.empty)
        binding.files.visibility = if (items.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        binding.gallery.removeAllViews()
        val generation = ++galleryGeneration
        val gap = (2 * resources.displayMetrics.density).toInt()
        val cell = (resources.displayMetrics.widthPixels - gap * 2) / 3
        items.groupBy { dayOf(it) }.forEach { (day, group) ->
            val header = ItemDateBinding.inflate(layoutInflater, binding.gallery, false)
            header.date.text = labelFor(day)
            binding.gallery.addView(header.root)
            val grid = GridLayout(this).apply {
                columnCount = 3
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            group.forEach { item ->
                val photo = ItemPhotoBinding.inflate(LayoutInflater.from(this), grid, false)
                photo.name.visibility = if (item.video) android.view.View.VISIBLE else android.view.View.GONE
                paintSelection(photo, item)
                photo.thumb.setOnClickListener {
                    if (selected.isEmpty()) showItem(item) else toggle(item)
                }
                photo.thumb.setOnLongClickListener {
                    toggle(item)
                    true
                }
                val params = GridLayout.LayoutParams().apply {
                    width = cell
                    height = cell
                    setMargins(0, 0, gap, gap)
                }
                grid.addView(photo.root, params)
                thumbs.execute {
                    val bitmap = thumbnail(item)
                    runOnUiThread {
                        if (generation == galleryGeneration && bitmap != null) photo.thumb.setImageBitmap(bitmap)
                    }
                }
            }
            binding.gallery.addView(grid)
        }
        renderSelectionBar()
    }

    private fun toggle(item: MediaBank.StoredItem) {
        if (!selected.add(item.uri)) selected.remove(item.uri)
        refreshFiles()
    }

    private fun paintSelection(photo: ItemPhotoBinding, item: MediaBank.StoredItem) {
        val on = item.uri in selected
        photo.check.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
        photo.root.alpha = if (selected.isNotEmpty() && !on) 0.55f else 1f
    }

    private fun renderSelectionBar() {
        binding.selectionBar.visibility = if (selected.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.selectionCount.text = getString(R.string.selected_count, selected.size)
    }

    private fun confirmDeleteSelected() {
        val chosen = items.filter { it.uri in selected }
        if (chosen.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.selected_count, chosen.size))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                chosen.forEach { item ->
                    try {
                        MediaBank(this).delete(item)
                    } catch (_: Exception) {
                    }
                }
                selected.clear()
                refreshFiles()
            }
            .show()
    }

    private fun showItem(item: MediaBank.StoredItem) {
        val viewer = DialogViewerBinding.inflate(layoutInflater)
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(viewer.root)
        viewer.viewerName.text = item.name
        viewer.close.setOnClickListener { dialog.dismiss() }
        viewer.viewerDelete.setOnClickListener {
            dialog.dismiss()
            selected.clear()
            selected.add(item.uri)
            confirmDeleteSelected()
        }
        dialog.show()
        thumbs.execute {
            val bitmap = thumbnail(item, 1600)
            runOnUiThread {
                if (dialog.isShowing && bitmap != null) viewer.full.setImageBitmap(bitmap)
            }
        }
    }

    private fun dayOf(item: MediaBank.StoredItem): LocalDate {
        val seconds = if (item.added > 0) item.added else 0
        return Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()
    }

    private fun labelFor(day: LocalDate): String {
        val today = LocalDate.now()
        return when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> day.format(DateTimeFormatter.ofPattern("d MMMM yyyy"))
        }
    }

    private fun thumbnail(item: MediaBank.StoredItem, edge: Int = 420): Bitmap? {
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
