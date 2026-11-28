package app.emu.ipa

import app.emu.cpu.Memory

data class MachSection(
    val seg: String,
    val sect: String,
    val addr: Int,
    val size: Int,
    val flags: Int = 0,
    val reserved1: Int = 0
)

data class MachImage(
    val entry: Int,
    val encrypted: Boolean,
    val arch: String,
    val dylibs: List<String>,
    val sections: List<MachSection>,
    val base: Int,
    val lazyBind: ByteArray = ByteArray(0),
    val segmentVmaddrs: IntArray = IntArray(0),
    val objcClasses: IntArray = IntArray(0),
    val objcClassNames: Array<String> = emptyArray()
)

object MachO {
    private const val MH_MAGIC = 0xFEEDFACE.toInt()
    private const val MH_MAGIC_64 = 0xFEEDFACF.toInt()
    private const val CPU_ARM = 12
    private const val CPU_ARM64 = 0x0100000C
    private const val LC_SEGMENT = 0x1
    private const val LC_SYMTAB = 0x2
    private const val LC_DYSYMTAB = 0xB
    private const val LC_UNIXTHREAD = 0x5
    private const val LC_LOAD_DYLIB = 0xC
    private const val LC_LOAD_WEAK_DYLIB = 0x18
    private const val LC_LOAD_WEAK_DYLIB_REQ = 0x80000018.toInt()
    private const val LC_REEXPORT_DYLIB = 0x8000001F.toInt()
    private const val LC_LOAD_UPWARD_DYLIB = 0x80000023.toInt()
    private const val LC_ENCRYPTION_INFO = 0x21
    private const val LC_ENCRYPTION_INFO_64 = 0x2C
    private const val LC_DYLD_INFO = 0x22
    private const val LC_DYLD_INFO_ONLY = 0x80000022.toInt()
    private const val LC_MAIN = 0x80000028.toInt()

    /** True when the ARM slice has a non-zero FairPlay cryptid. Does not map the binary. */
    fun encrypted(bytes: ByteArray): Boolean {
        if (bytes.size < 28) return false
        val file = try {
            pickSlice(bytes).bytes
        } catch (_: Exception) {
            return false
        }
        if (file.size < 28) return false
        val magic = u32(file, 0)
        if (magic != MH_MAGIC && magic != MH_MAGIC_64) return false
        val ncmds = u32(file, 16)
        var off = if (magic == MH_MAGIC_64) 32 else 28
        repeat(ncmds) {
            if (off + 8 > file.size) return false
            val cmd = u32(file, off)
            val size = u32(file, off + 4)
            if (size < 8 || off + size > file.size) return false
            if ((cmd == LC_ENCRYPTION_INFO || cmd == LC_ENCRYPTION_INFO_64) && u32(file, off + 16) != 0) {
                return true
            }
            off += size
        }
        return false
    }

    /**
     * touchHLE only loads dylibs named by the app executable. C++ games import
     * `__Unwind_SjLj_Register` from libstdc++, which needs `/usr/lib/libgcc_s.1.dylib`.
     * Adding that load command lets touchHLE map the bundled libgcc instead of
     * panicking on the first unwind call.
     */
    fun ensureLibgcc(bytes: ByteArray): ByteArray {
        if (bytes.size >= 8 && bytes[0] == 0xCA.toByte() && bytes[1] == 0xFE.toByte()) {
            val out = bytes.copyOf()
            val n = be32(out, 4)
            for (i in 0 until n) {
                val o = 8 + i * 20
                if (o + 20 > out.size) break
                if (be32(out, o) != CPU_ARM) continue
                val offset = be32(out, o + 8)
                val size = be32(out, o + 12)
                if (offset < 0 || size < 32 || offset + size > out.size) continue
                val slice = out.copyOfRange(offset, offset + size)
                val patched = addLibgcc(slice) ?: continue
                patched.copyInto(out, offset)
            }
            return out
        }
        return addLibgcc(bytes.copyOf()) ?: bytes
    }

    private fun addLibgcc(file: ByteArray): ByteArray? {
        if (file.size < 32 || u32(file, 0) != MH_MAGIC || u32(file, 4) != CPU_ARM) return null
        val ncmds = u32(file, 16)
        val sizeofcmds = u32(file, 20)
        if (ncmds <= 0 || sizeofcmds < 8 || 28 + sizeofcmds > file.size) return null
        if (namesLibgcc(file, ncmds)) return null
        val cmd = libgccCommand()
        val at = 28 + sizeofcmds
        if (at + cmd.size > file.size) return null
        val limit = nextFileContent(file, ncmds, sizeofcmds)
        if (limit < at + cmd.size) return null
        for (i in cmd.indices) if (file[at + i].toInt() != 0) return null
        cmd.copyInto(file, at)
        putU32(file, 16, ncmds + 1)
        putU32(file, 20, sizeofcmds + cmd.size)
        return file
    }

    private fun namesLibgcc(file: ByteArray, ncmds: Int): Boolean {
        var off = 28
        repeat(ncmds) {
            if (off + 8 > file.size) return false
            val cmd = u32(file, off)
            val size = u32(file, off + 4)
            if (size < 8 || off + size > file.size) return false
            if (cmd == LC_LOAD_DYLIB || cmd == LC_LOAD_WEAK_DYLIB || cmd == LC_LOAD_WEAK_DYLIB_REQ ||
                cmd == LC_REEXPORT_DYLIB || cmd == LC_LOAD_UPWARD_DYLIB
            ) {
                val nameOff = u32(file, off + 8)
                if (nameOff in 0 until size && cstr(file, off + nameOff, size - nameOff).contains("libgcc")) {
                    return true
                }
            }
            off += size
        }
        return false
    }

    private fun nextFileContent(file: ByteArray, ncmds: Int, sizeofcmds: Int): Int {
        val end = 28 + sizeofcmds
        var next = file.size
        var off = 28
        repeat(ncmds) {
            if (off + 8 > file.size) return end
            val cmd = u32(file, off)
            val size = u32(file, off + 4)
            if (size < 8 || off + size > file.size) return end
            if (cmd == LC_SEGMENT && size >= 56) {
                val fileoff = u32(file, off + 32)
                val filesize = u32(file, off + 36)
                val nsects = u32(file, off + 48)
                if (fileoff >= end && filesize > 0) next = minOf(next, fileoff)
                var s = off + 56
                val sectEnd = minOf(off + size, file.size)
                repeat(nsects) {
                    if (s + 68 > sectEnd) return@repeat
                    val sectSize = u32(file, s + 36)
                    val sectOff = u32(file, s + 40)
                    if (sectSize > 0 && sectOff > end) next = minOf(next, sectOff)
                    s += 68
                }
            }
            off += size
        }
        return next
    }

    private fun libgccCommand(): ByteArray {
        val path = "/usr/lib/libgcc_s.1.dylib".toByteArray(Charsets.UTF_8)
        val aligned = (path.size + 1 + 3) and 3.inv()
        val cmd = ByteArray(24 + aligned)
        putU32(cmd, 0, LC_LOAD_DYLIB)
        putU32(cmd, 4, cmd.size)
        putU32(cmd, 8, 24)
        path.copyInto(cmd, 24)
        return cmd
    }

    private fun putU32(b: ByteArray, o: Int, v: Int) {
        b[o] = v.toByte()
        b[o + 1] = (v ushr 8).toByte()
        b[o + 2] = (v ushr 16).toByte()
        b[o + 3] = (v ushr 24).toByte()
    }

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
        val sizeofcmds = u32(file, 20)
        var off = 28
        var entry = 0
        var entryIsOffset = false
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
        var weakOff = 0
        var weakSize = 0
        var symOff = 0
        var nsyms = 0
        var strOff = 0
        var strSize = 0
        var indirectOff = 0
        var nindirect = 0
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
                    if (copy > 0) mem.writeBytes(vmaddr, file, fileoff, copy)
                    var s = off + 56
                    repeat(nsects) {
                        val sn = cstr(file, s, 16)
                        val sg = cstr(file, s + 16, 16)
                        val addr = u32(file, s + 32)
                        val sz = u32(file, s + 36)
                        val flags = u32(file, s + 56)
                        val reserved1 = u32(file, s + 60)
                        sections.add(MachSection(sg, sn, addr, sz, flags, reserved1))
                        s += 68
                    }
                }
                LC_MAIN -> {
                    entry = u32(file, off + 8)
                    entryIsOffset = true
                }
                LC_UNIXTHREAD -> {
                    val count = u32(file, off + 12)
                    if (entry == 0 && count >= 16) entry = u32(file, off + 16 + 15 * 4)
                }
                LC_SYMTAB -> {
                    symOff = u32(file, off + 8)
                    nsyms = u32(file, off + 12)
                    strOff = u32(file, off + 16)
                    strSize = u32(file, off + 20)
                }
                LC_DYSYMTAB -> {
                    indirectOff = u32(file, off + 56)
                    nindirect = u32(file, off + 60)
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
                    weakOff = u32(file, off + 24)
                    weakSize = u32(file, off + 28)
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
        if (!encrypted) {
            bindIndirect(file, sections, symOff, nsyms, strOff, strSize, indirectOff, nindirect, mem, resolve)
            if (bindSize > 0) applyBind(file, bindOff, bindSize, segments, mem, resolve, stopOnDone = true)
            if (weakSize > 0) applyBind(file, weakOff, weakSize, segments, mem, resolve, stopOnDone = true)
            if (lazySize > 0) applyBind(file, lazyOff, lazySize, segments, mem, resolve, stopOnDone = false)
        }
        val text = sections.find { it.sect == "__text" }
        val headerEnd = base + 28 + sizeofcmds
        val entryPc = entry and 1.inv()
        if (text != null && (entry == 0 || mem.read32(entryPc) == MH_MAGIC || entryPc < headerEnd)) {
            entry = maxOf(text.addr, headerEnd)
        }
        val thumbEntry = if (entry == 0) 0 else entry or 1
        val lazy = if (lazySize > 0 && lazyOff >= 0 && lazyOff + lazySize <= file.size) {
            file.copyOfRange(lazyOff, lazyOff + lazySize)
        } else ByteArray(0)
        val classes = definedClasses(file, symOff, nsyms, strOff, strSize)
        return MachImage(
            thumbEntry, encrypted, arch, dylibs, sections, base, lazy,
            segments.map { it.vmaddr }.toIntArray(),
            classes.addrs, classes.names
        )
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

    fun bindLazyAt(lazy: ByteArray, offset: Int, segVmaddrs: IntArray, mem: Memory, resolve: (String) -> Int): Int {
        if (offset < 0 || offset >= lazy.size) return 0
        val segs = segVmaddrs.map { Segment("", it, 0, 0, 0) }
        var bound = 0
        applyBind(lazy, offset, lazy.size - offset, segs, mem, resolve, stopOnDone = true) { bound = it }
        return bound
    }

    private fun bindIndirect(
        file: ByteArray,
        sections: List<MachSection>,
        symOff: Int,
        nsyms: Int,
        strOff: Int,
        strSize: Int,
        indirectOff: Int,
        nindirect: Int,
        mem: Memory,
        resolve: (String) -> Int
    ) {
        if (nindirect <= 0 || nsyms <= 0 || strSize <= 0) return
        for (sect in sections) {
            val type = sect.flags and 0xFF
            if (type != 6 && type != 7) continue
            val count = sect.size / 4
            for (i in 0 until count) {
                val slot = sect.reserved1 + i
                if (slot < 0 || slot >= nindirect) continue
                val indirectAt = indirectOff + slot * 4
                if (indirectAt < 0 || indirectAt + 4 > file.size) continue
                val idx = u32(file, indirectAt)
                if ((idx and 0xF0000000.toInt()) != 0 || idx >= nsyms) continue
                val nlistAt = symOff + idx * 12
                if (nlistAt < 0 || nlistAt + 4 > file.size) continue
                val strx = u32(file, nlistAt)
                if (strx <= 0 || strx >= strSize) continue
                val name = cstr(file, strOff + strx, 300)
                if (name.isEmpty()) continue
                mem.write32(sect.addr + i * 4, resolve(name))
            }
        }
    }

    private fun applyBind(
        file: ByteArray,
        off: Int,
        size: Int,
        segs: List<Segment>,
        mem: Memory,
        resolve: (String) -> Int,
        stopOnDone: Boolean,
        onBind: (Int) -> Unit = {}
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
                onBind(target)
            }
            when (op and 0xF0) {
                0x00 -> if (stopOnDone) return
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

    private class ClassSyms(val addrs: IntArray, val names: Array<String>)

    private fun definedClasses(file: ByteArray, symOff: Int, nsyms: Int, strOff: Int, strSize: Int): ClassSyms {
        if (nsyms <= 0 || strSize <= 0 || symOff < 0) return ClassSyms(IntArray(0), emptyArray())
        val addrs = ArrayList<Int>()
        val names = ArrayList<String>()
        val limit = nsyms.coerceAtMost(400_000)
        val marker = "OBJC_CLASS_\$_"
        for (i in 0 until limit) {
            val at = symOff + i * 12
            if (at < 0 || at + 12 > file.size) break
            val strx = u32(file, at)
            val ntype = file[at + 4].toInt() and 0xFF
            if ((ntype and 0x0e) != 0x0e) continue
            if (strx <= 0 || strx >= strSize) continue
            val symbol = cstr(file, strOff + strx, 240)
            val mark = symbol.indexOf(marker)
            if (mark < 0 || symbol.contains("METACLASS")) continue
            val addr = u32(file, at + 8)
            val name = symbol.substring(mark + marker.length)
            if (addr != 0 && name.isNotEmpty()) {
                addrs.add(addr)
                names.add(name)
            }
        }
        return ClassSyms(addrs.toIntArray(), names.toTypedArray())
    }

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
