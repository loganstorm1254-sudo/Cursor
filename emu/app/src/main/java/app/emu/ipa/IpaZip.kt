package app.emu.ipa

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class IpaContents(
    val files: Map<String, ByteArray>,
    val appDir: String,
    val info: Map<String, Any?>,
    val executableName: String,
    val displayName: String,
    val bundleId: String,
    val iconPng: ByteArray?
)

object IpaZip {
    fun read(bytes: ByteArray): IpaContents {
        val files = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && !entry.name.contains("..")) {
                    files[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val infoPath = files.keys.firstOrNull { it.matches(Regex("Payload/[^/]+\\.app/Info\\.plist")) }
            ?: error("IPA has no Payload/*.app/Info.plist")
        val appDir = infoPath.substringBeforeLast("/") + "/"
        val info = Plist.parse(files.getValue(infoPath)).asPlistDict()
        val exe = info.plistString("CFBundleExecutable") ?: error("Info.plist has no CFBundleExecutable")
        val name = info.plistString("CFBundleDisplayName")
            ?: info.plistString("CFBundleName")
            ?: exe
        val bundle = info.plistString("CFBundleIdentifier") ?: exe
        val icon = findIcon(files, appDir, info)
        return IpaContents(files, appDir, info, exe, name, bundle, icon)
    }

    fun write(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** Rewrites the app executable so touchHLE loads its bundled libgcc. */
    fun ensureLibgcc(bytes: ByteArray): ByteArray {
        val contents = read(bytes)
        val path = contents.appDir + contents.executableName
        val exe = contents.files[path] ?: return bytes
        val patched = MachO.ensureLibgcc(exe)
        if (patched.contentEquals(exe)) return bytes
        val files = LinkedHashMap(contents.files)
        files[path] = patched
        return write(files)
    }

    private fun findIcon(files: Map<String, ByteArray>, appDir: String, info: Map<String, Any?>): ByteArray? {
        val names = mutableListOf<String>()
        info.plistString("CFBundleIconFile")?.let { names.add(it) }
        info.plistString("CFBundleIconName")?.let { names.add(it) }
        val icons = info["CFBundleIcons"]?.asPlistDict()
        val primary = icons?.get("CFBundlePrimaryIcon")?.asPlistDict()
        val filesList = primary?.get("CFBundleIconFiles") as? List<*>
        filesList?.forEach { if (it is String) names.add(it) }
        names.add("Icon")
        names.add("icon")
        val candidates = names.flatMap { listOf(it, "$it.png", "$it@2x.png") }
        for (name in candidates) {
            val hit = files[appDir + name] ?: files.entries.firstOrNull {
                it.key.startsWith(appDir) && it.key.substringAfterLast("/").startsWith(name.removeSuffix(".png"))
                    && it.key.endsWith(".png")
            }?.value
            if (hit != null) return hit
        }
        return files.entries.firstOrNull { it.key.startsWith(appDir) && it.key.endsWith(".png") }?.value
    }
}
