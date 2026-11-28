package app.emu.ipa

import app.emu.cpu.Memory

data class MachSection(
    val seg: String,
    val sect: String,
    val addr: Int,
    val size: Int
)

data class MachImage(
    val entry: Int,
    val encrypted: Boolean,
    val arch: String,
    val dylibs: List<String>,
    val sections: List<MachSection>,
    val base: Int
)

object MachO {
    private const val MH_MAGIC = 0xFEEDFACE.toInt()
    private const val MH_MAGIC_64 = 0xFEEDFACF.toInt()
    private const val CPU_ARM = 12
    private const val CPU_ARM64 = 0x0100000C
    private const val LC_SEGMENT = 0x1
    private const val LC_SYMTAB = 0x2
    private const val LC_UNIXTHREAD = 0x5
    private const val LC_LOAD_DYLIB = 0xC
    private const val LC_LOAD_WEAK_DYLIB = 0x18
    private const val LC_ENCRYPTION_INFO = 0x21
    private const val LC_ENCRYPTION_INFO_64 = 0x2C
    private const val LC_DYLD_INFO = 0x22
    private const val LC_DYLD_INFO_ONLY = 0x80000022.toInt()
    private const val LC_MAIN = 0x80000028.toInt()

    fun load(bytes: ByteArray, mem: Memory, resolve: (String) -> Int): MachImage {
        val slice = pickSlice(bytes)
        val file = slice.bytes
        val magic = u32(file, 0)
        if (magic == MH_MAGIC_64) {
            return MachImage(0, false, "arm64", emptyList(), emptyList(), 0)
        }
        if (magic != MH_MAGIC) error("Not a 32-bit Mach-O")
        val cputype = u32(file, 4)
        val ncmds = u32(file, 16)
        var off = 28
        var entry = 0
        var entryIsOffset = false
        var entryThumb = true
        var encrypted = false
        val dylibs = mutableListOf<String>()
        val sections = mutableListOf<MachSection>()
        val segments = mutableListOf<Segment>()
        var rebaseOff = 0
        var rebaseSize = 0
        var bindOff = 0
        var bindSize = 0
        var lazyOff = 0
        var lazySize = 0
        val arch = if (cputype == CPU_ARM) "arm" else "cpu-$cputype"
        for (i in 0 until ncmds) {
            val cmd = u32(file, off)
            val size = u32(file, off + 4)
            when (cmd) {
                LC_SEGMENT -> {
                    val name = cstr(file, off + 8, 16)
                    val vmaddr = u32(file, off + 24)
                    val vmsize = u32(file, off + 28)
                    val fileoff = u32(file, off + 32)
                    val filesize = u32(file, off + 36)
                    val nsects = u32(file, off + 48)
                    segments.add(Segment(name, vmaddr, vmsize, fileoff, filesize))
                    val copy = minOf(filesize, file.size - fileoff).coerceAtLeast(0)
                    if (copy > 0 && vmaddr != 0) {
                        mem.writeBytes(vmaddr, file, fileoff, copy)
                    }
                    var s = off + 56
                    repeat(nsects) {
                        val sn = cstr(file, s, 16)
                        val sg = cstr(file, s + 16, 16)
                        val addr = u32(file, s + 32)
                        val sz = u32(file, s + 36)
                        sections.add(MachSection(sg, sn, addr, sz))
                        s += 68
                    }
                }
                LC_MAIN -> {
                    entry = u32(file, off + 8)
                    entryIsOffset = true
                }
                LC_UNIXTHREAD -> {
                    val count = u32(file, off + 12)
                    if (entry == 0 && count >= 16) {
                        entry = u32(file, off + 16 + 15 * 4)
                        val cpsr = if (count >= 17) u32(file, off + 16 + 16 * 4) else 0x20
                        entryThumb = (entry and 1) != 0 || (cpsr and 0x20) != 0
                    }
                }
                LC_ENCRYPTION_INFO, LC_ENCRYPTION_INFO_64 -> if (u32(file, off + 16) != 0) encrypted = true
                LC_LOAD_DYLIB, LC_LOAD_WEAK_DYLIB -> {
                    val nameOff = u32(file, off + 8)
                    dylibs.add(cstr(file, off + nameOff, 200))
                }
                LC_DYLD_INFO, LC_DYLD_INFO_ONLY -> {
                    rebaseOff = u32(file, off + 8)
                    rebaseSize = u32(file, off + 12)
                    bindOff = u32(file, off + 16)
                    bindSize = u32(file, off + 20)
                    lazyOff = u32(file, off + 32)
                    lazySize = u32(file, off + 36)
                }
            }
            off += size
        }
        val base = segments.firstOrNull { it.name == "__TEXT" }?.vmaddr ?: 0x4000
        if (entryIsOffset) entry = base + entry
        if (!encrypted && rebaseSize > 0) {
            applyRebase(file, rebaseOff, rebaseSize, segments, mem, 0)
        }
        if (!encrypted && bindSize > 0) applyBind(file, bindOff, bindSize, segments, mem, resolve)
        if (!encrypted && lazySize > 0) applyBind(file, lazyOff, lazySize, segments, mem, resolve)
        val thumbEntry = when {
            entry == 0 -> 0
            entryThumb -> entry or 1
            else -> entry and 1.inv()
        }
        return MachImage(thumbEntry, encrypted, arch, dylibs, sections, base)
    }

    private data class Segment(val name: String, val vmaddr: Int, val vmsize: Int, val fileoff: Int, val filesize: Int)

    private class Slice(val bytes: ByteArray, val arch: String)

    private fun pickSlice(bytes: ByteArray): Slice {
        if (bytes.size >= 8 && bytes[0] == 0xCA.toByte() && bytes[1] == 0xFE.toByte()) {
            val n = be32(bytes, 4)
            var best: Slice? = null
            for (i in 0 until n) {
                val o = 8 + i * 20
                val cpu = be32(bytes, o)
                val offset = be32(bytes, o + 8)
                val size = be32(bytes, o + 12)
                if (offset < 0 || size < 0 || offset + size > bytes.size) continue
                val slice = bytes.copyOfRange(offset, offset + size)
                if (cpu == CPU_ARM) return Slice(slice, "arm")
                if (cpu == CPU_ARM64 && best == null) best = Slice(slice, "arm64")
            }
            return best ?: error("Fat binary has no ARM slice")
        }
        val magic = if (bytes.size >= 4) u32(bytes, 0) else 0
        val arch = if (magic == MH_MAGIC_64) "arm64" else "arm"
        return Slice(bytes, arch)
    }

    private fun applyRebase(file: ByteArray, off: Int, size: Int, segs: List<Segment>, mem: Memory, slide: Int) {
        if (size <= 0) return
        var i = off
        val end = off + size
        var seg = 0
        var addr = segs.firstOrNull()?.vmaddr ?: 0
        while (i < end) {
            val op = file[i].toInt() and 0xFF
            i++
            val imm = op and 0xF
            val cursor = intArrayOf(i)
            when (op and 0xF0) {
                0x00 -> return
                0x10 -> Unit
                0x20 -> {
                    seg = imm
                    addr = (segs.getOrNull(seg)?.vmaddr ?: 0) + ulebAt(file, cursor)
                }
                0x30 -> addr += ulebAt(file, cursor)
                0x40 -> addr += imm * 4
                0x50 -> repeat(imm) { mem.write32(addr, mem.read32(addr) + slide); addr += 4 }
                0x60 -> repeat(ulebAt(file, cursor)) { mem.write32(addr, mem.read32(addr) + slide); addr += 4 }
                0x70 -> {
                    mem.write32(addr, mem.read32(addr) + slide)
                    addr += 4 + ulebAt(file, cursor)
                }
                0x80 -> {
                    val times = ulebAt(file, cursor)
                    val skip = ulebAt(file, cursor)
                    repeat(times) {
                        mem.write32(addr, mem.read32(addr) + slide)
                        addr += 4 + skip
                    }
                }
            }
            i = cursor[0]
        }
    }

    private fun applyBind(
        file: ByteArray,
        off: Int,
        size: Int,
        segs: List<Segment>,
        mem: Memory,
        resolve: (String) -> Int
    ) {
        if (size <= 0) return
        var i = off
        val end = off + size
        var seg = 0
        var addr = 0
        var name = ""
        var addend = 0
        while (i < end) {
            val op = file[i].toInt() and 0xFF
            i++
            val imm = op and 0xF
            val cursor = intArrayOf(i)
            fun doBind() {
                val target = resolve(name) + addend
                mem.write32(addr, target)
            }
            when (op and 0xF0) {
                0x00 -> return
                0x10, 0x20, 0x30, 0x50 -> if ((op and 0xF0) == 0x20) ulebAt(file, cursor)
                0x40 -> {
                    val start = cursor[0]
                    while (cursor[0] < file.size && file[cursor[0]].toInt() != 0) cursor[0]++
                    name = file.copyOfRange(start, cursor[0]).decodeToString()
                    if (cursor[0] < file.size) cursor[0]++
                }
                0x60 -> addend = slebAt(file, cursor).toInt()
                0x70 -> {
                    seg = imm
                    addr = (segs.getOrNull(seg)?.vmaddr ?: 0) + ulebAt(file, cursor)
                }
                0x80 -> addr += ulebAt(file, cursor)
                0x90 -> { doBind(); addr += 4 }
                0xA0 -> { doBind(); addr += 4 + ulebAt(file, cursor) }
                0xB0 -> { doBind(); addr += 4 + imm * 4 }
                0xC0 -> {
                    val times = ulebAt(file, cursor)
                    val skip = ulebAt(file, cursor)
                    repeat(times) { doBind(); addr += 4 + skip }
                }
            }
            i = cursor[0]
        }
    }

    private fun ulebAt(b: ByteArray, i: IntArray): Int {
        var result = 0
        var shift = 0
        while (i[0] < b.size) {
            val byte = b[i[0]].toInt() and 0xFF
            i[0]++
            result = result or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) break
            shift += 7
        }
        return result
    }

    private fun slebAt(b: ByteArray, i: IntArray): Long {
        var result = 0L
        var shift = 0
        var byte: Int
        do {
            byte = b[i[0]].toInt() and 0xFF
            i[0]++
            result = result or ((byte.toLong() and 0x7F) shl shift)
            shift += 7
        } while (byte and 0x80 != 0 && i[0] < b.size)
        if (shift < 64 && (byte and 0x40) != 0) result = result or (-1L shl shift)
        return result
    }

    private fun u32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)

    private fun be32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun cstr(b: ByteArray, o: Int, max: Int): String {
        val sb = StringBuilder()
        for (i in 0 until max) {
            if (o + i >= b.size) break
            val c = b[o + i].toInt() and 0xFF
            if (c == 0) break
            sb.append(c.toChar())
        }
        return sb.toString()
    }
}
