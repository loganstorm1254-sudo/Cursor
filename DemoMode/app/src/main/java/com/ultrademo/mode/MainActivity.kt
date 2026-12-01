package com.ultrademo.mode

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.getSystemService
import com.ultrademo.mode.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.adbCommand.text = DemoController.ADB_GRANT
        refreshStatus()

        binding.btnEnter.setOnClickListener { runDemo { enterDemo() } }
        binding.btnExit.setOnClickListener { runDemo { exitDemo() } }
        binding.btnApply.setOnClickListener { runDemo { applyLookOnly() } }
        binding.btnCopy.setOnClickListener {
            val cm = getSystemService<ClipboardManager>()
            cm?.setPrimaryClip(ClipData.newPlainText("adb", DemoController.ADB_GRANT))
            Toast.makeText(this, "ADB command copied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        binding.deviceLine.text = DemoController.deviceLabel()
        binding.compatLine.text =
            if (DemoController.isSamsungS23Family()) {
                "Galaxy S23 family detected — forced compatible ✓"
            } else {
                "Forced compatible on this device ✓ (no model blocklist)"
            }

        val hasPerm = DemoController.hasSecureWrite(this)
        val allowed = try {
            DemoController.isAllowed(this)
        } catch (_: Exception) {
            false
        }
        binding.permLine.text = when {
            hasPerm && allowed -> "Permission OK · Demo flag on"
            hasPerm -> "Permission OK · tap Enter Demo Mode"
            else -> "Need one ADB grant (copy command below), then reopen the app"
        }
        binding.permLine.setTextColor(
            getColor(if (hasPerm) R.color.ok else R.color.warn)
        )
    }

    private fun runDemo(block: () -> Unit) {
        try {
            block()
        } catch (se: SecurityException) {
            binding.statusLine.text =
                "Blocked: grant WRITE_SECURE_SETTINGS with the ADB command below, then try again."
            Toast.makeText(this, "Permission missing — use ADB grant", Toast.LENGTH_LONG).show()
            refreshStatus()
        } catch (t: Throwable) {
            binding.statusLine.text = "Error: ${t.message}"
            Toast.makeText(this, t.message ?: "Failed", Toast.LENGTH_LONG).show()
        }
    }

    private fun enterDemo() {
        val clock = binding.clockInput.text?.toString().orEmpty().ifBlank { "1000" }
        val battery = binding.batteryInput.text?.toString()?.toIntOrNull() ?: 100
        val hide = binding.hideNotifications.isChecked
        DemoController.enter(this, clock, battery, hide)
        binding.statusLine.text = "Demo Mode ON — check the status bar (clock/battery/signal)."
        Toast.makeText(this, "Demo Mode entered", Toast.LENGTH_SHORT).show()
        refreshStatus()
    }

    private fun applyLookOnly() {
        val clock = binding.clockInput.text?.toString().orEmpty().ifBlank { "1000" }
        val battery = binding.batteryInput.text?.toString()?.toIntOrNull() ?: 100
        val hide = binding.hideNotifications.isChecked
        DemoController.enableAllowedFlag(this)
        DemoController.applyLook(this, clock, battery, hide)
        binding.statusLine.text = "Status bar look updated."
        refreshStatus()
    }

    private fun exitDemo() {
        DemoController.exit(this)
        binding.statusLine.text = "Demo Mode OFF — status bar back to normal."
        Toast.makeText(this, "Demo Mode exited", Toast.LENGTH_SHORT).show()
        refreshStatus()
    }
}
