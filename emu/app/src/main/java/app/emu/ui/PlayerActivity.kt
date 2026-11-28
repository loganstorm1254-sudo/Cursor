package app.emu.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.emu.ipa.IpaZip
import app.emu.ipa.MachO
import app.emu.ipa.Plist
import app.emu.ipa.asPlistDict
import app.emu.ipa.plistString
import java.io.File
import java.util.zip.ZipFile
import kotlin.concurrent.thread

/**
 * Stages the chosen IPA where touchHLE looks (Android/data/app.emu/files/touchHLE_apps)
 * and opens [TouchHleActivity]. The stock touchHLE Android build has no command line,
 * so the picker there shows this one IPA and a tap boots it.
 */
class PlayerActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var statusView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("ipa")
        val file = path?.let { File(it) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            setPadding(dp(20), dp(28), dp(20), dp(16))
        }
        root.addView(TextView(this).apply {
            text = "‹ Library"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 18f
            setOnClickListener { finish() }
        })
        root.addView(TextView(this).apply {
            text = file?.nameWithoutExtension ?: "emu"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 22f
            setPadding(0, dp(12), 0, 0)
        })
        val status = TextView(this).apply {
            text = "Opening in touchHLE…"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 15f
            setPadding(0, dp(8), 0, 0)
        }
        statusView = status
        root.addView(status)
        root.gravity = Gravity.TOP
        setContentView(root)

        if (file == null || !file.exists()) {
            status.text = "That IPA is no longer in the folder."
            return
        }
        thread(name = "emu-stage") {
            try {
                val reason = refuse(file)
                if (reason != null) {
                    handler.post { status.text = reason }
                    return@thread
                }
                stage(file)
                handler.post {
                    startActivity(Intent(this, TouchHleActivity::class.java))
                    finish()
                }
            } catch (e: Exception) {
                handler.post { status.text = e.message ?: "Could not open that IPA." }
            }
        }
    }

    private fun refuse(file: File): String? {
        ZipFile(file).use { zip ->
            val infoEntry = zip.entries().asSequence().firstOrNull {
                !it.isDirectory && it.name.matches(Regex("Payload/[^/]+\\.app/Info\\.plist"))
            } ?: return "IPA has no Payload/*.app/Info.plist"
            val info = Plist.parse(zip.getInputStream(infoEntry).readBytes()).asPlistDict()
            val exe = info.plistString("CFBundleExecutable") ?: return "Info.plist has no CFBundleExecutable"
            val appDir = infoEntry.name.substringBeforeLast("/") + "/"
            val exeEntry = zip.getEntry(appDir + exe) ?: return "IPA is missing $exe"
            val bin = zip.getInputStream(exeEntry).readBytes()
            if (MachO.encrypted(bin)) {
                return "FairPlay encrypted. emu does not decrypt App Store IPAs. touchHLE needs a decrypted IPA."
            }
        }
        return null
    }

    private fun stage(ipa: File) {
        val apps = File(getExternalFilesDir(null), "touchHLE_apps")
        apps.mkdirs()
        apps.listFiles()?.forEach { child ->
            val game = child.name.endsWith(".ipa", true) || child.name.endsWith(".app", true)
            if (game) child.deleteRecursively()
        }
        val dest = File(apps, ipa.name)
        val patched = runCatching { IpaZip.ensureLibgcc(ipa.readBytes()) }.getOrNull()
        if (patched != null) dest.writeBytes(patched) else ipa.copyTo(dest, overwrite = true)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
