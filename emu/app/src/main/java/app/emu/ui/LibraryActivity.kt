package app.emu.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.emu.R
import app.emu.ipa.IpaZip
import app.emu.runtime.SampleIpa
import java.io.File

/** Shelf of IPAs dropped in Android/data/app.emu/files/ipas. */
class LibraryActivity : AppCompatActivity() {
    private lateinit var folder: File
    private lateinit var grid: GridLayout
    private lateinit var empty: TextView

    private val importIpa = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) import(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        folder = File(getExternalFilesDir(null), "ipas")
        folder.mkdirs()
        File(folder, "README.txt").writeText(
            "Put .ipa files in this folder.\n" +
                "emu lists them and you pick which one to play.\n" +
                "Best results: unencrypted 32-bit IPAs for early iPhone OS and iPod touch\n" +
                "that draw with UIKit (views, images, timers, touches).\n" +
                "App Store IPAs are FairPlay-encrypted. emu does not decrypt them.\n" +
                "OpenGL, SpriteKit, and cocos2d games can boot, but their GL scene is not drawn.\n"
        )
        val sample = File(folder, SampleIpa.NAME)
        if (!sample.exists()) sample.writeBytes(SampleIpa.build())
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            setPadding(dp(20), dp(28), dp(20), dp(16))
        }
        val title = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        title.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_apple_small)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(10) }
        })
        title.addView(TextView(this).apply {
            text = "emu"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 34f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        })
        root.addView(title)
        root.addView(TextView(this).apply {
            text = "early iPhone and iPod"
            setTextColor(0xFF8E8E93.toInt())
            textSize = 14f
            setPadding(0, dp(2), 0, dp(14))
        })
        root.addView(TextView(this).apply {
            text = "Android/data/app.emu/files/ipas"
            setTextColor(0xFFD1D1D6.toInt())
            textSize = 12f
            typeface = Typeface.MONOSPACE
        })
        root.addView(TextView(this).apply {
            text = "Copy an .ipa into that folder, or import one. Tap a title to play it."
            setTextColor(0xFF8E8E93.toInt())
            textSize = 13f
            setPadding(0, dp(8), 0, dp(12))
        })
        val row = LinearLayout(this)
        row.addView(button("Import IPA") { importIpa.launch(arrayOf("*/*")) })
        row.addView(button("Rescan", gapStart = dp(10)) { reload() })
        root.addView(row)
        empty = TextView(this).apply {
            text = "No IPAs yet."
            setTextColor(0xFF8E8E93.toInt())
            setPadding(0, dp(24), 0, 0)
        }
        root.addView(empty)
        grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(0, dp(18), 0, dp(24))
        }
        val scroll = ScrollView(this).apply { addView(grid) }
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        return root
    }

    private fun reload() {
        grid.removeAllViews()
        val ipas = folder.listFiles { f -> f.isFile && f.name.endsWith(".ipa", true) }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        empty.visibility = if (ipas.isEmpty()) View.VISIBLE else View.GONE
        for (file in ipas) {
            val peeked = runCatching { IpaZip.read(file.readBytes()) }.getOrNull()
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setOnClickListener {
                    startActivity(Intent(this@LibraryActivity, PlayerActivity::class.java).putExtra("ipa", file.absolutePath))
                }
                setOnLongClickListener {
                    file.delete()
                    Toast.makeText(this@LibraryActivity, "Removed ${file.name}", Toast.LENGTH_SHORT).show()
                    reload()
                    true
                }
            }
            val icon = ImageView(this).apply {
                val bmp = peeked?.iconPng?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                if (bmp != null) setImageBitmap(bmp) else setImageResource(R.drawable.ic_apple_small)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
            }
            cell.addView(icon)
            cell.addView(TextView(this).apply {
                text = peeked?.displayName ?: file.nameWithoutExtension
                setTextColor(0xFFF5F5F7.toInt())
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            })
            grid.addView(cell, GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }
    }

    private fun import(uri: Uri) {
        val name = queryName(uri) ?: "imported-${System.currentTimeMillis()}.ipa"
        val dest = File(folder, if (name.endsWith(".ipa", true)) name else "$name.ipa")
        contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { input.copyTo(it) }
        }
        Toast.makeText(this, "Added ${dest.name}", Toast.LENGTH_SHORT).show()
        reload()
    }

    private fun queryName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    private fun button(label: String, gapStart: Int = 0, click: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(0xFF000000.toInt())
        setBackgroundColor(0xFFF5F5F7.toInt())
        textSize = 14f
        setPadding(dp(16), dp(10), dp(16), dp(10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = gapStart }
        setOnClickListener { click() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
