package com.photobank.vault

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.photobank.vault.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val prefs by lazy { getSharedPreferences("photobank", MODE_PRIVATE) }
    private var running = false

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
        val files = try {
            MediaBank(this).recent()
        } catch (_: Exception) {
            emptyList()
        }
        binding.files.text = if (files.isEmpty()) getString(R.string.empty) else files.joinToString("\n")
    }
}
