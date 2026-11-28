package app.emu.cpu

/** Sparse 32-bit memory. Pages appear on write. Unmapped reads are 0. */
class Memory {
    private val pages = HashMap<Int, ByteArray>()

    private fun page(addr: Int, create: Boolean): ByteArray? {
        val base = addr and 0xFFFFF000.toInt()
        val existing = pages[base]
        if (existing != null || !create) return existing
        val fresh = ByteArray(4096)
        pages[base] = fresh
        return fresh
    }

    fun isMapped(addr: Int): Boolean = pages.containsKey(addr and 0xFFFFF000.toInt())

    fun read8(addr: Int): Int {
        val p = page(addr, false) ?: return 0
        return p[addr and 0xFFF].toInt() and 0xFF
    }

    fun write8(addr: Int, value: Int) {
        val p = page(addr, true)!!
        p[addr and 0xFFF] = value.toByte()
    }

    fun read16(addr: Int): Int = read8(addr) or (read8(addr + 1) shl 8)

    fun read32(addr: Int): Int = read16(addr) or (read16(addr + 2) shl 16)

    fun write16(addr: Int, value: Int) {
        write8(addr, value)
        write8(addr + 1, value ushr 8)
    }

    fun write32(addr: Int, value: Int) {
        write16(addr, value)
        write16(addr + 2, value ushr 16)
    }

    fun readCString(addr: Int, max: Int = 512): String {
        if (addr == 0) return ""
        val sb = StringBuilder()
        var a = addr
        repeat(max) {
            val c = read8(a)
            if (c == 0) return sb.toString()
            sb.append(c.toChar())
            a++
        }
        return sb.toString()
    }

    fun writeCString(addr: Int, text: String) {
        for (i in text.indices) write8(addr + i, text[i].code)
        write8(addr + text.length, 0)
    }

    fun writeBytes(addr: Int, data: ByteArray, off: Int = 0, len: Int = data.size) {
        for (i in 0 until len) write8(addr + i, data[off + i].toInt())
    }

    fun readBytes(addr: Int, len: Int): ByteArray {
        val out = ByteArray(len)
        for (i in 0 until len) out[i] = read8(addr + i).toByte()
        return out
    }
}

internal fun Int.hex4() = "%08x".format(this)
