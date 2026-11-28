package app.emu.runtime

import app.emu.ipa.IpaZip
import app.emu.ipa.Png

/** Unencrypted armv7 IPA. The bird, pipes, gravity, and flap are guest Thumb code. */
object SampleIpa {
    const val NAME = "Emu Bird.ipa"
    private const val CODE_VA = 0x5000
    private const val TABLE = 0x7800

    fun build(): ByteArray {
        val pool = Pool(0x7000)
        val sel = Sels(
            alloc = pool.cstr("alloc"),
            init = pool.cstr("init"),
            bg = pool.cstr("setBackgroundColor:"),
            frame = pool.cstr("setFrame:"),
            add = pool.cstr("addSubview:"),
            key = pool.cstr("makeKeyAndVisible"),
            link = pool.cstr("displayLinkWithTarget:selector:"),
            run = pool.cstr("addToRunLoop:forMode:"),
            cyan = pool.cstr("cyanColor"),
            yellow = pool.cstr("yellowColor"),
            green = pool.cstr("greenColor"),
            step = pool.cstr("step"),
            did = pool.cstr("application:didFinishLaunchingWithOptions:"),
            touch = pool.cstr("touchesBegan:withEvent:"),
            className = pool.cstr("AppDelegate"),
            empty = pool.cstr("")
        )
        val asm = Asm()
        emit(asm, sel)
        val code = asm.bytes()
        check(code.size <= 0x1800) { "sample code is ${code.size} bytes" }

        val file = ByteArray(0x4800)
        writeMach(file, code.size, asm.index("main"))
        code.copyInto(file, 0x1000)
        pool.bytes.copyInto(file, 0x3000)
        for (i in 0 until 512) {
            put32(file, 0x3800 + i * 4, java.lang.Float.floatToRawIntBits(i.toFloat()))
        }
        writeClasses(file, asm, sel)
        return IpaZip.write(
            mapOf(
                "Payload/EmuBird.app/Info.plist" to INFO.toByteArray(),
                "Payload/EmuBird.app/EmuBird" to file,
                "Payload/EmuBird.app/Icon.png" to birdIcon()
            )
        )
    }

    private fun emit(a: Asm, s: Sels) {
        a.label("main")
        a.push(lr = true)
        a.movs(0, 0)
        a.movs(1, 0)
        a.movs(2, 0)
        a.movImm32(3, s.className)
        a.call(hookAddr(Hook.UI_APP_MAIN))
        a.pop(pc = true)

        a.label("didFinish")
        a.push(4, 5, 6, 7, lr = true)
        a.movReg(4, 0)
        a.movs(0, 180)
        a.strOff(0, 4, 8)
        a.movs(0, 0)
        a.strOff(0, 4, 12)
        a.strOff(0, 4, 28)
        a.movImm32(0, 260)
        a.strOff(0, 4, 16)

        allocInit(a, s, Ids.UIWindow)
        a.movReg(5, 0)
        paint(a, s, 5, s.cyan)

        allocInit(a, s, Ids.UIView)
        a.movReg(6, 0)
        paint(a, s, 6, s.yellow)
        setFrameConst(a, s, 6, 64, 180, 36, 36)
        a.strOff(6, 4, 4)
        addSubview(a, s, 5, 6)

        allocInit(a, s, Ids.UIView)
        a.movReg(7, 0)
        paint(a, s, 7, s.green)
        setFrameConst(a, s, 7, 260, 0, 48, 150)
        a.strOff(7, 4, 20)
        addSubview(a, s, 5, 7)

        allocInit(a, s, Ids.UIView)
        a.movReg(7, 0)
        paint(a, s, 7, s.green)
        setFrameConst(a, s, 7, 260, 310, 48, 170)
        a.strOff(7, 4, 24)
        addSubview(a, s, 5, 7)

        a.movReg(0, 5)
        a.msg(s.key)

        a.movImm32(0, Ids.CADisplayLink)
        a.movReg(2, 4)
        a.movImm32(3, s.step)
        a.msg(s.link)
        a.movReg(6, 0)
        a.movReg(0, 6)
        a.movs(2, 0)
        a.movs(3, 0)
        a.msg(s.run)

        a.movs(0, 1)
        a.pop(4, 5, 6, 7, pc = true)

        a.label("step")
        a.push(4, 5, 6, 7, lr = true)
        a.movReg(4, 0)
        a.ldrOff(6, 4, 12)
        a.ldrOff(0, 4, 28)
        a.cmpImm(0, 0)
        a.beq("noflap")
        a.movs(6, 8)
        a.neg(6, 6)
        a.movs(0, 0)
        a.strOff(0, 4, 28)
        a.label("noflap")
        a.addImm8(6, 1)
        a.ldrOff(5, 4, 8)
        a.addReg(5, 5, 6)
        a.cmpImm(5, 0)
        a.bge("ylo")
        a.movs(5, 0)
        a.movs(6, 0)
        a.label("ylo")
        a.movImm32(0, 430)
        a.cmpReg(5, 0)
        a.ble("yhi")
        a.movReg(5, 0)
        a.movs(6, 0)
        a.label("yhi")
        a.strOff(5, 4, 8)
        a.strOff(6, 4, 12)
        a.ldrOff(3, 4, 16)
        a.subImm8(3, 4)
        a.cmpImm(3, 0)
        a.bge("px")
        a.movImm32(3, 300)
        a.label("px")
        a.strOff(3, 4, 16)

        a.ldrOff(7, 4, 4)
        a.movReg(3, 5)
        setFrameYReg(a, s, 7, 64, 3, 36, 36)
        a.ldrOff(3, 4, 16)
        a.ldrOff(7, 4, 20)
        setFrameXReg(a, s, 7, 3, 0, 48, 150)
        a.ldrOff(3, 4, 16)
        a.ldrOff(7, 4, 24)
        setFrameXReg(a, s, 7, 3, 310, 48, 170)
        a.pop(4, 5, 6, 7, pc = true)

        a.label("touches")
        a.push(4, lr = true)
        a.movReg(4, 0)
        a.movs(0, 1)
        a.strOff(0, 4, 28)
        a.pop(4, pc = true)
    }

    private fun allocInit(a: Asm, s: Sels, cls: Int) {
        a.movImm32(0, cls)
        a.msg(s.alloc)
        a.msg(s.init)
    }

    private fun paint(a: Asm, s: Sels, view: Int, colorSel: Int) {
        a.movImm32(0, Ids.UIColor)
        a.msg(colorSel)
        a.movReg(2, 0)
        a.movReg(0, view)
        a.msg(s.bg)
    }

    private fun addSubview(a: Asm, s: Sels, parent: Int, child: Int) {
        a.movReg(0, parent)
        a.movReg(2, child)
        a.msg(s.add)
    }

    private fun setFrameConst(a: Asm, s: Sels, view: Int, x: Int, y: Int, w: Int, h: Int) {
        a.subSp(4)
        storeFloat(a, 0, x.toFloat())
        storeFloat(a, 1, y.toFloat())
        storeFloat(a, 2, w.toFloat())
        storeFloat(a, 3, h.toFloat())
        a.movReg(0, view)
        a.msg(s.frame)
        a.addSp(4)
    }

    private fun setFrameYReg(a: Asm, s: Sels, view: Int, x: Int, yReg: Int, w: Int, h: Int) {
        a.subSp(4)
        storeFloat(a, 0, x.toFloat())
        storeIndexedFloat(a, 1, yReg)
        storeFloat(a, 2, w.toFloat())
        storeFloat(a, 3, h.toFloat())
        a.movReg(0, view)
        a.msg(s.frame)
        a.addSp(4)
    }

    private fun setFrameXReg(a: Asm, s: Sels, view: Int, xReg: Int, y: Int, w: Int, h: Int) {
        a.subSp(4)
        storeIndexedFloat(a, 0, xReg)
        storeFloat(a, 1, y.toFloat())
        storeFloat(a, 2, w.toFloat())
        storeFloat(a, 3, h.toFloat())
        a.movReg(0, view)
        a.msg(s.frame)
        a.addSp(4)
    }

    private fun storeFloat(a: Asm, word: Int, value: Float) {
        a.movImm32(0, java.lang.Float.floatToRawIntBits(value))
        a.strSp(0, word)
    }

    private fun storeIndexedFloat(a: Asm, word: Int, indexReg: Int) {
        a.movImm32(0, TABLE)
        a.lslImm(2, indexReg, 2)
        a.ldrIndexed(2, 0, 2)
        a.strSp(2, word)
    }

    private fun writeMach(file: ByteArray, codeSize: Int, mainIndex: Int) {
        put32(file, 0, 0xFEEDFACE.toInt())
        put32(file, 4, 12)
        put32(file, 8, 9)
        put32(file, 12, 2)
        put32(file, 16, 2)
        val cmdSize = 56 + 68 * 2 + 24
        put32(file, 20, cmdSize)
        put32(file, 24, 0)
        var o = 28
        put32(file, o, 1)
        put32(file, o + 4, 56 + 68 * 2)
        writeName(file, o + 8, "__TEXT")
        put32(file, o + 24, 0x4000)
        put32(file, o + 28, file.size)
        put32(file, o + 32, 0)
        put32(file, o + 36, file.size)
        put32(file, o + 40, 7)
        put32(file, o + 44, 7)
        put32(file, o + 48, 2)
        o += 56
        writeSection(file, o, "__text", "__TEXT", CODE_VA, codeSize, 0x1000)
        o += 68
        writeSection(file, o, "__objc_classlist", "__DATA", 0x8120, 4, 0x4120)
        o += 68
        put32(file, o, 0x80000028.toInt())
        put32(file, o + 4, 24)
        put32(file, o + 8, 0x1000 + mainIndex * 2)
    }

    private fun writeClasses(file: ByteArray, asm: Asm, s: Sels) {
        val methods = listOf(
            s.did to "didFinish",
            s.step to "step",
            s.touch to "touches"
        )
        put32(file, va(0x8000), 0x8020)
        put32(file, va(0x8004), Ids.NSObject)
        put32(file, va(0x8010), 0x8040)
        put32(file, va(0x8020), 0x8020)
        put32(file, va(0x8024), Ids.NSObject)
        put32(file, va(0x8030), 0x8080)
        put32(file, va(0x8044), 4)
        put32(file, va(0x8048), 32)
        put32(file, va(0x8050), s.className)
        put32(file, va(0x8054), 0x80C0)
        put32(file, va(0x8090), s.className)
        put32(file, va(0x80C0), 12)
        put32(file, va(0x80C4), methods.size)
        methods.forEachIndexed { i, (name, label) ->
            val at = 0x80C8 + i * 12
            put32(file, va(at), name)
            put32(file, va(at + 4), s.empty)
            put32(file, va(at + 8), (CODE_VA + asm.index(label) * 2) or 1)
        }
        put32(file, va(0x8120), 0x8000)
    }

    private fun birdIcon(): ByteArray {
        val w = 48
        val h = 48
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val sky = 0xFF00FFFF.toInt()
            val dx = x - 24
            val dy = y - 26
            px[y * w + x] = if (dx * dx + dy * dy < 110) 0xFFFFFF00.toInt() else sky
        }
        return Png.encode(w, h, px)
    }

    private fun va(addr: Int) = addr - 0x4000

    private fun writeSection(file: ByteArray, at: Int, sect: String, seg: String, addr: Int, size: Int, offset: Int) {
        writeName(file, at, sect)
        writeName(file, at + 16, seg)
        put32(file, at + 32, addr)
        put32(file, at + 36, size)
        put32(file, at + 40, offset)
        put32(file, at + 44, 2)
    }

    private fun writeName(file: ByteArray, at: Int, text: String) {
        val bytes = text.encodeToByteArray()
        bytes.copyInto(file, at, endIndex = minOf(16, bytes.size))
    }

    private fun put32(file: ByteArray, offset: Int, value: Int) {
        file[offset] = value.toByte()
        file[offset + 1] = (value ushr 8).toByte()
        file[offset + 2] = (value ushr 16).toByte()
        file[offset + 3] = (value ushr 24).toByte()
    }

    private class Sels(
        val alloc: Int,
        val init: Int,
        val bg: Int,
        val frame: Int,
        val add: Int,
        val key: Int,
        val link: Int,
        val run: Int,
        val cyan: Int,
        val yellow: Int,
        val green: Int,
        val step: Int,
        val did: Int,
        val touch: Int,
        val className: Int,
        val empty: Int
    )

    private const val INFO = """<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>EmuBird</string>
<key>CFBundleIdentifier</key><string>app.emu.bird</string>
<key>CFBundleDisplayName</key><string>Emu Bird</string>
<key>CFBundleName</key><string>Emu Bird</string>
<key>CFBundleShortVersionString</key><string>1.0</string>
<key>MinimumOSVersion</key><string>3.0</string>
<key>CFBundleIconFile</key><string>Icon.png</string>
</dict></plist>
"""
}

private class Pool(val base: Int) {
    private val raw = ArrayList<Byte>()
    fun cstr(text: String): Int {
        val at = base + raw.size
        text.forEach { raw.add(it.code.toByte()) }
        raw.add(0)
        while (raw.size % 4 != 0) raw.add(0)
        return at
    }
    val bytes: ByteArray get() = raw.toByteArray()
}

private class Asm {
    private val code = ArrayList<Int>()
    private val labels = HashMap<String, Int>()
    private val fixups = ArrayList<Fix>()

    fun label(name: String) { labels[name] = code.size }
    fun index(name: String) = labels.getValue(name)
    private fun h(v: Int) { code.add(v and 0xFFFF) }
    fun movs(rd: Int, imm: Int) { h(0x2000 or (rd shl 8) or (imm and 0xFF)) }
    fun movImm32(rd: Int, value: Int) {
        movw(rd, value and 0xFFFF)
        if ((value ushr 16) != 0) movt(rd, (value ushr 16) and 0xFFFF)
    }
    private fun movw(rd: Int, imm16: Int) { wide(0xF240, rd, imm16) }
    private fun movt(rd: Int, imm16: Int) { wide(0xF2C0, rd, imm16) }
    private fun wide(op: Int, rd: Int, imm16: Int) {
        val i = (imm16 shr 11) and 1
        val imm4 = (imm16 shr 12) and 0xF
        val imm3 = (imm16 shr 8) and 7
        val imm8 = imm16 and 0xFF
        h(op or (i shl 10) or imm4)
        h((imm3 shl 12) or (rd shl 8) or imm8)
    }
    fun movReg(rd: Int, rm: Int) {
        val dn = (rd shr 3) and 1
        h(0x4600 or (dn shl 7) or ((rm and 0xF) shl 3) or (rd and 7))
    }
    fun addImm8(rd: Int, imm: Int) { h(0x3000 or (rd shl 8) or imm) }
    fun subImm8(rd: Int, imm: Int) { h(0x3800 or (rd shl 8) or imm) }
    fun addReg(rd: Int, rn: Int, rm: Int) { h(0x1800 or (rm shl 6) or (rn shl 3) or rd) }
    fun cmpImm(rn: Int, imm: Int) { h(0x2800 or (rn shl 8) or imm) }
    fun cmpReg(rn: Int, rm: Int) { h(0x4280 or (rm shl 3) or rn) }
    fun neg(rd: Int, rm: Int) { h(0x4240 or (rm shl 3) or rd) }
    fun lslImm(rd: Int, rm: Int, sh: Int) { h((sh shl 6) or (rm shl 3) or rd) }
    fun ldrIndexed(rt: Int, rn: Int, rm: Int) { h(0x5800 or (rm shl 6) or (rn shl 3) or rt) }
    fun strOff(rt: Int, rn: Int, bytes: Int) { h(0x6000 or ((bytes / 4) shl 6) or (rn shl 3) or rt) }
    fun ldrOff(rt: Int, rn: Int, bytes: Int) { h(0x6800 or ((bytes / 4) shl 6) or (rn shl 3) or rt) }
    fun strSp(rt: Int, word: Int) { h(0x9000 or (rt shl 8) or word) }
    fun subSp(words: Int) { h(0xB080 or words) }
    fun addSp(words: Int) { h(0xB000 or words) }
    fun push(vararg regs: Int, lr: Boolean = false) {
        var mask = 0
        for (r in regs) mask = mask or (1 shl r)
        h(0xB400 or (if (lr) 0x100 else 0) or mask)
    }
    fun pop(vararg regs: Int, pc: Boolean = false) {
        var mask = 0
        for (r in regs) mask = mask or (1 shl r)
        h(0xBC00 or (if (pc) 0x100 else 0) or mask)
    }
    fun call(addr: Int) { movImm32(12, addr); h(0x4780 or (12 shl 3)) }
    fun msg(selVa: Int) { movImm32(1, selVa); call(hookAddr(Hook.MSG_SEND)) }
    fun beq(target: String) = branch(target, 0)
    fun bge(target: String) = branch(target, 10)
    fun ble(target: String) = branch(target, 13)
    private fun branch(target: String, cond: Int) {
        fixups.add(Fix(code.size, target, cond))
        h(0xD000 or (cond shl 8))
    }
    fun bytes(): ByteArray {
        for (f in fixups) {
            val imm = labels.getValue(f.target) - f.at - 2
            check(imm in -128..127) { "branch $imm to ${f.target}" }
            code[f.at] = 0xD000 or (f.cond shl 8) or (imm and 0xFF)
        }
        val out = ByteArray(code.size * 2)
        for (i in code.indices) {
            out[i * 2] = (code[i] and 0xFF).toByte()
            out[i * 2 + 1] = ((code[i] shr 8) and 0xFF).toByte()
        }
        return out
    }
    private class Fix(val at: Int, val target: String, val cond: Int)
}
