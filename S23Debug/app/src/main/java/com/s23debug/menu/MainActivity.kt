package com.s23debug.menu

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.s23debug.menu.databinding.ActivityMainBinding
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val adapter = MenuAdapter(
        onAction = { onAction(it) },
        onToggle = { id, on -> onToggle(id, on) },
        onInfo = { label, value -> copy("$label: $value") },
    )
    private val io = Executors.newSingleThreadExecutor()
    private var snapshot: Snapshot? = null
    private var root = false
    private var loading = true
    private var query = ""
    private var loadGen = 0
    private var powerBusy = false

    private val phonePerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) reload() else toast("Carrier details stay hidden.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.filter.doAfterTextChanged {
            query = it?.toString().orEmpty()
            render()
        }
        render()
        reload()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun reload() {
        val gen = ++loadGen
        loading = true
        render()
        io.execute {
            val snap = DeviceInfo.collect(applicationContext)
            runOnUiThread {
                if (gen != loadGen || isDestroyed) return@runOnUiThread
                snapshot = snap
                root = snap.root
                loading = false
                render()
            }
        }
    }

    private fun render() {
        val phone = snapshot?.info?.firstOrNull { it.first == "Phone" }?.second
        val rootText = when {
            snapshot == null -> "Root: …"
            root -> "Root: yes"
            else -> "Root: no"
        }
        val helper = if (DebugAccessibilityService.enabled(this)) "Screen helper: on" else "Screen helper: off"
        val secure = if (SecureToggles.canWriteSecure(this)) "Secure settings: granted" else "Secure settings: adb grant"
        binding.status.text = "${phone ?: "Galaxy S23 Ultra toolkit"}\n$rootText · $helper · $secure"
        val info = when {
            snapshot != null -> snapshot!!.info
            loading -> listOf("Status" to "Reading device…")
            else -> emptyList()
        }
        val toggles = runCatching { SecureToggles.read(this) }.getOrElse { ToggleState.defaults() }
        val minHz = Settings.System.getInt(contentResolver, "min_refresh_rate", -1)
        val peakHz = Settings.System.getInt(contentResolver, "peak_refresh_rate", -1)
        val entries = MenuCatalog.build(info, toggles, root, minHz, peakHz)
        adapter.submit(MenuFilter.apply(entries, query))
    }

    private fun onAction(id: ActionId) {
        PowerOp.from(id)?.let { power(it); return }
        when (id) {
            ActionId.REFRESH -> reload()
            ActionId.COPY_REPORT -> copy(snapshot?.report ?: "Still reading the phone.")
            ActionId.SHARE_REPORT -> share(snapshot?.report)
            ActionId.COPY_PROPS -> copy(snapshot?.props?.ifBlank { null } ?: "No properties yet.")
            ActionId.COPY_ADB -> showAdbGrant()
            ActionId.LOGCAT -> logcat()
            ActionId.ANIM_OFF -> animations("0")
            ActionId.ANIM_ON -> animations("1")
            ActionId.CARRIER -> phonePerm.launch(android.Manifest.permission.READ_PHONE_STATE)
            ActionId.ENABLE_A11Y -> DebugAccessibilityService.openSettings(this)
            ActionId.POWER_DIALOG -> global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            ActionId.LOCK -> global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            ActionId.SCREENSHOT -> global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            ActionId.NOTIFICATIONS -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            ActionId.QUICK_SETTINGS -> global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            ActionId.RECENTS -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
            ActionId.HOME -> global(AccessibilityService.GLOBAL_ACTION_HOME)
            ActionId.HZ_ADAPTIVE -> refresh(24, 120, "Adaptive refresh is 24–120 Hz.")
            ActionId.HZ_120 -> refresh(120, 120, "Refresh rate locked to 120 Hz.")
            ActionId.HZ_60 -> refresh(60, 60, "Refresh rate locked to 60 Hz.")
            ActionId.HW_TEST,
            ActionId.TEST_MENU,
            ActionId.SERVICE_MODE,
            ActionId.USB,
            ActionId.VERSION,
            ActionId.BATTERY_MENU,
            ActionId.SYSDUMP,
            ActionId.TOUCH,
            ActionId.CAMERA,
            ActionId.AUDIO,
            ActionId.WIFI_INFO,
            -> toast(SamsungMenus.open(this, id))
            else -> {
                if (!Shortcuts.open(this, id)) {
                    val extra = if (id == ActionId.DEV_OPTIONS) {
                        " Turn Developer options on from About phone → Software information → Build number."
                    } else {
                        ""
                    }
                    toast("Couldn't open that page on this software.$extra")
                }
            }
        }
    }

    private fun power(op: PowerOp) {
        if (powerBusy) return
        confirm(op.title, op.warning) {
            powerBusy = true
            toast("Working…")
            io.execute {
                val result = PowerActions.run(applicationContext, op)
                runOnUiThread {
                    powerBusy = false
                    if (isDestroyed) return@runOnUiThread
                    when {
                        result.ok -> toast(if (op == PowerOp.SYSTEMUI) "SystemUI restarted." else "Sent.")
                        result.needsRoot -> needsRootDialog(result.detail)
                        else -> alert(op.title, result.detail)
                    }
                }
            }
        }
    }

    private fun onToggle(id: ToggleId, wantOn: Boolean) {
        if ((id == ToggleId.ADB || id == ToggleId.ADB_WIFI) && wantOn) {
            val title = if (id == ToggleId.ADB) "Turn on USB debugging?" else "Turn on wireless debugging?"
            val body = if (id == ToggleId.ADB) {
                "A computer you plug in can run commands on this phone."
            } else {
                "This opens a debugging port on your Wi-Fi. Turn it off when you are done."
            }
            confirm(title, body, "Turn on") { writeToggle(id, true) }
            render()
            return
        }
        writeToggle(id, wantOn)
    }

    private fun writeToggle(id: ToggleId, on: Boolean) {
        val bit = if (on) 1 else 0
        val result = when (id) {
            ToggleId.SHOW_TOUCHES -> SecureToggles.putSystem(this, "show_touches", bit)
            ToggleId.POINTER -> SecureToggles.putSystem(this, "pointer_location", bit)
            ToggleId.STAY_AWAKE -> SecureToggles.putGlobal(
                this,
                Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
                if (on) 7 else 0,
            )
            ToggleId.ALWAYS_FINISH -> SecureToggles.putGlobal(this, Settings.Global.ALWAYS_FINISH_ACTIVITIES, bit)
            ToggleId.ADB -> SecureToggles.putGlobal(this, Settings.Global.ADB_ENABLED, bit)
            ToggleId.ADB_WIFI -> SecureToggles.putGlobal(this, "adb_wifi_enabled", bit)
            ToggleId.LAYOUT -> SecureToggles.putGlobal(this, "debug_layout", bit)
        }
        afterWrite(result)
        render()
    }

    private fun animations(scale: String) {
        if (!SecureToggles.canWriteSecure(this)) {
            showAdbGrant()
            return
        }
        val keys = listOf(
            Settings.Global.WINDOW_ANIMATION_SCALE,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            Settings.Global.ANIMATOR_DURATION_SCALE,
        )
        val failed = keys.any { SecureToggles.putGlobalString(this, it, scale) !is SecureToggles.WriteResult.Ok }
        toast(if (failed) "Could not update animations." else if (scale == "0") "Animations off." else "Animations on.")
    }

    private fun refresh(min: Int, peak: Int, done: String) {
        val result = SecureToggles.refreshRate(this, min, peak)
        afterWrite(result)
        if (result is SecureToggles.WriteResult.Ok) toast(done)
        render()
    }

    private fun afterWrite(result: SecureToggles.WriteResult) {
        when (result) {
            SecureToggles.WriteResult.Ok -> Unit
            SecureToggles.WriteResult.NeedsSecureGrant -> showAdbGrant()
            SecureToggles.WriteResult.NeedsSystemGrant -> {
                toast("Allow Modify system settings for S23 Debug.")
                runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:$packageName"),
                        ),
                    )
                }
            }
            is SecureToggles.WriteResult.Failed -> toast(result.message)
        }
    }

    private fun global(action: Int) {
        if (!DebugAccessibilityService.enabled(this)) {
            toast("Turn on S23 Debug under Accessibility, then try again.")
            DebugAccessibilityService.openSettings(this)
            return
        }
        if (!DebugAccessibilityService.perform(action)) {
            toast("Couldn't do that. Turn the screen helper off and on, then try again.")
        }
    }

    private fun logcat() {
        toast("Reading logs…")
        io.execute {
            val command = "logcat -d -t 250"
            val result = if (root) {
                Shell.run(command, asRoot = true, timeoutMs = 8000)
            } else {
                Shell.run(command, asRoot = false, timeoutMs = 8000)
            }
            val text = result.out.ifBlank { result.err }.ifBlank {
                "No lines. Recent Android versions only return this app's own logs unless READ_LOGS is granted."
            }
            runOnUiThread { if (!isDestroyed) showText("Logcat", text) }
        }
    }

    private fun showAdbGrant() {
        val cmd = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        MaterialAlertDialogBuilder(this)
            .setTitle("One-time adb grant")
            .setMessage("USB debugging has to be on. Plug the phone in, or use Wireless debugging, then run:\n\n$cmd")
            .setNegativeButton("Close", null)
            .setPositiveButton("Copy command") { _, _ -> copy(cmd) }
            .show()
    }

    private fun needsRootDialog(detail: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Needs root")
            .setMessage("$detail\n\nWithout root you can still open the system power menu for restart and power off.")
            .setNegativeButton("Close", null)
            .setPositiveButton("Power menu") { _, _ -> global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) }
            .show()
    }

    private fun confirm(title: String, message: String, label: String = "Do it", block: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(label) { _, _ -> block() }
            .show()
    }

    private fun alert(title: String, message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showText(title: String, text: String) {
        val view = TextView(this).apply {
            this.text = text
            setTextIsSelectable(true)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val scroll = ScrollView(this).apply {
            addView(view)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (420 * resources.displayMetrics.density).toInt(),
            )
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("Copy") { _, _ -> copy(text) }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun share(text: String?) {
        if (text.isNullOrBlank()) {
            toast("Still reading the phone.")
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "S23 Debug report")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share report"))
    }

    private fun copy(text: String) {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("S23 Debug", text))
        toast("Copied")
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
