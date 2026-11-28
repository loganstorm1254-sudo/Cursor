package app.emu.cpu

/**
 * ARMv7 Thumb-2 interpreter aimed at early iPhone / iPod touch binaries.
 * Hook functions live at 0xF0000000 + id*2. The low bit of a branch target
 * selects Thumb, which is how iOS calls imported functions.
 */
class ArmCpu(val mem: Memory) {
    val r = IntArray(16)
    var pc: Int = 0
    var thumb: Boolean = true
    var lr: Int
        get() = r[14]
        set(value) { r[14] = value }

    private var n = false
    private var z = true
    private var c = false
    private var v = false
    private var it = 0
    private val s = FloatArray(32)
    private var fn = false
    private var fz = false
    private var fc = false
    private var fv = false

    var halt: String? = null
    var onHook: ((Int) -> Unit)? = null

    fun setS(i: Int, value: Float) { s[i] = value }
    fun getS(i: Int): Float = s[i]

    fun getD(i: Int): Double {
        val lo = s[i * 2].toRawBits().toLong() and 0xFFFFFFFFL
        val hi = s[i * 2 + 1].toRawBits().toLong() and 0xFFFFFFFFL
        return Double.fromBits((hi shl 32) or lo)
    }

    fun setD(i: Int, value: Double) {
        val bits = value.toRawBits()
        s[i * 2] = Float.fromBits(bits.toInt())
        s[i * 2 + 1] = Float.fromBits((bits ushr 32).toInt())
    }

    fun branchTo(addr: Int) {
        thumb = (addr and 1) == 1
        pc = addr and 1.inv()
    }

    fun returnToCaller() = branchTo(lr)

    fun snap(): Snap = Snap(
        r.copyOf(), pc, thumb, n, z, c, v, it, s.copyOf(), halt
    )

    fun restore(s: Snap) {
        s.regs.copyInto(r)
        pc = s.pc
        thumb = s.thumb
        n = s.n; z = s.z; c = s.c; v = s.v
        it = s.it
        s.singles.copyInto(this.s)
        halt = s.halt
    }

    fun run(max: Int = 1_000_000) {
        var steps = 0
        while (steps < max && halt == null && pc != SENTINEL) {
            step()
            steps++
        }
        if (steps >= max && halt == null && pc != SENTINEL) {
            halt = "Stopped after $max instructions at ${pc.hex4()}"
        }
    }

    fun step() {
        if (halt != null || pc == SENTINEL) return
        if ((pc ushr 24) == 0xF0) {
            onHook?.invoke((pc - 0xF0000000.toInt()) ushr 1)
            return
        }
        if (!thumb) {
            halt = "ARM mode at ${pc.hex4()} is not supported. Early iPhone apps are Thumb."
            return
        }
        val wasIt = it != 0
        val execute = !wasIt || condPass(it ushr 4)
        val insn = pc
        val hw = mem.read16(pc)
        val wide = (hw and 0xF800) >= 0xE800
        pc += if (wide) 4 else 2
        if (execute) {
            try {
                if (!wide) exec16(hw, insn) else exec32(hw, mem.read16(insn + 2), insn)
            } catch (e: Throwable) {
                halt = "Fault at ${insn.hex4()}: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        if (wasIt) advanceIt()
    }

    private fun advanceIt() {
        if ((it and 7) == 0) it = 0
        else it = (it and 0xE0) or ((it shl 1) and 0x1F)
    }

    private fun condPass(cc: Int): Boolean = when (cc and 0xF) {
        0 -> z
        1 -> !z
        2 -> c
        3 -> !c
        4 -> n
        5 -> !n
        6 -> v
        7 -> !v
        8 -> c && !z
        9 -> !c || z
        10 -> n == v
        11 -> n != v
        12 -> !z && n == v
        13 -> z || n != v
        14 -> true
        else -> false
    }

    private fun setNZ(result: Int) {
        n = result < 0
        z = result == 0
    }

    private fun addFlags(a: Int, b: Int, carry: Int = 0): Int {
        val sum = (a.toLong() and 0xFFFFFFFFL) + (b.toLong() and 0xFFFFFFFFL) + carry
        val result = sum.toInt()
        setNZ(result)
        c = sum > 0xFFFFFFFFL
        v = ((a xor result) and (b xor result)) < 0
        return result
    }

    private fun subFlags(a: Int, b: Int, carry: Int = 1): Int {
        // carry 1 means no borrow (ARM C is NOT borrow)
        val bb = (b.toLong() and 0xFFFFFFFFL) + (1 - carry)
        val sum = (a.toLong() and 0xFFFFFFFFL) - bb
        val result = sum.toInt()
        setNZ(result)
        c = sum >= 0
        v = ((a xor b) and (a xor result)) < 0
        return result
    }

    private fun logicFlags(result: Int) {
        setNZ(result)
    }

    private fun pcImm(insn: Int): Int = (insn + 4) and 3.inv()

    private fun reg(i: Int, insn: Int): Int = if (i == 15) pcImm(insn) else r[i]

    private fun writeReg(i: Int, value: Int) {
        if (i == 15) branchTo(value) else r[i] = value
    }

    private fun exec16(hw: Int, insn: Int) {
        when {
            (hw and 0xF800) == 0x0000 || (hw and 0xF800) == 0x0800 || (hw and 0xF800) == 0x1000 -> {
                val kind = (hw shr 11) and 3
                val imm5 = (hw shr 6) and 0x1F
                val rm = (hw shr 3) and 7
                val rd = hw and 7
                val amount = if (imm5 == 0 && kind != 0) 32 else imm5
                val result = shiftImm(r[rm], kind, amount, true)
                r[rd] = result
                logicFlags(result)
            }
            (hw and 0xF800) == 0x1800 -> {
                val isImm = (hw and 0x400) != 0
                val isSub = (hw and 0x200) != 0
                val rd = hw and 7
                val rn = (hw shr 3) and 7
                val src = if (isImm) (hw shr 6) and 7 else r[(hw shr 6) and 7]
                val result = if (isSub) subFlags(r[rn], src) else addFlags(r[rn], src)
                r[rd] = result
            }
            (hw and 0xE000) == 0x2000 -> {
                val op = (hw shr 11) and 3
                val rd = (hw shr 8) and 7
                val imm = hw and 0xFF
                when (op) {
                    0 -> { r[rd] = imm; logicFlags(imm) }
                    1 -> subFlags(r[rd], imm)
                    2 -> r[rd] = addFlags(r[rd], imm)
                    else -> r[rd] = subFlags(r[rd], imm)
                }
            }
            (hw and 0xFC00) == 0x4000 -> execData16(hw)
            (hw and 0xFC00) == 0x4400 -> execSpecial16(hw, insn)
            (hw and 0xF800) == 0x4800 -> {
                val rt = (hw shr 8) and 7
                val imm = (hw and 0xFF) shl 2
                r[rt] = mem.read32(pcImm(insn) + imm)
            }
            (hw and 0xF000) == 0x5000 -> execLoadStoreReg16(hw)
            (hw and 0xE000) == 0x6000 -> {
                val op = (hw shr 11) and 3
                val imm5 = (hw shr 6) and 0x1F
                val rn = (hw shr 3) and 7
                val rt = hw and 7
                when (op) {
                    0 -> mem.write32(r[rn] + imm5 * 4, r[rt])
                    1 -> r[rt] = mem.read32(r[rn] + imm5 * 4)
                    2 -> mem.write8(r[rn] + imm5, r[rt])
                    else -> r[rt] = mem.read8(r[rn] + imm5)
                }
            }
            (hw and 0xF800) == 0x8000 -> {
                val imm5 = (hw shr 6) and 0x1F
                val rn = (hw shr 3) and 7
                val rt = hw and 7
                mem.write16(r[rn] + imm5 * 2, r[rt])
            }
            (hw and 0xF800) == 0x8800 -> {
                val imm5 = (hw shr 6) and 0x1F
                val rn = (hw shr 3) and 7
                val rt = hw and 7
                r[rt] = mem.read16(r[rn] + imm5 * 2)
            }
            (hw and 0xF000) == 0x9000 -> {
                val load = (hw and 0x800) != 0
                val rt = (hw shr 8) and 7
                val addr = r[13] + (hw and 0xFF) * 4
                if (load) r[rt] = mem.read32(addr) else mem.write32(addr, r[rt])
            }
            (hw and 0xF800) == 0xA000 -> {
                val rd = (hw shr 8) and 7
                r[rd] = pcImm(insn) + (hw and 0xFF) * 4
            }
            (hw and 0xF800) == 0xA800 -> {
                val rd = (hw shr 8) and 7
                r[rd] = r[13] + (hw and 0xFF) * 4
            }
            (hw and 0xFF00) == 0xB000 -> {
                val imm = (hw and 0x7F) * 4
                if ((hw and 0x80) != 0) r[13] -= imm else r[13] += imm
            }
            (hw and 0xFD00) == 0xB100 || (hw and 0xFD00) == 0xB900 -> {
                val rn = hw and 7
                val imm = (((hw shr 9) and 1) shl 5 or ((hw shr 3) and 0x1F)) shl 1
                val nonzero = (hw and 0x800) != 0
                val take = if (nonzero) r[rn] != 0 else r[rn] == 0
                if (take) pc = insn + 4 + imm
            }
            (hw and 0xFF00) == 0xB200 -> {
                val op = (hw shr 6) and 3
                val rm = (hw shr 3) and 7
                val rd = hw and 7
                val v = r[rm]
                r[rd] = when (op) {
                    0 -> (v shl 16) shr 16
                    1 -> (v shl 24) shr 24
                    2 -> v and 0xFFFF
                    else -> v and 0xFF
                }
            }
            (hw and 0xFE00) == 0xB400 -> push16(hw and 0xFF, (hw and 0x100) != 0)
            (hw and 0xFE00) == 0xBC00 -> pop16(hw and 0xFF, (hw and 0x100) != 0)
            (hw and 0xFF00) == 0xBA00 -> {
                val op = (hw shr 6) and 3
                val rm = (hw shr 3) and 7
                val rd = hw and 7
                val v = r[rm]
                r[rd] = when (op) {
                    0 -> Integer.reverseBytes(v)
                    1 -> ((v and 0xFF00) ushr 8) or ((v and 0xFF) shl 8) or
                        ((v ushr 16) and 0xFF00) or ((v ushr 16) and 0xFF shl 8)
                    else -> ((v shl 16) shr 16).let { (it shl 24) ushr 16 or ((it ushr 8) and 0xFF) }
                        .let { ((v and 0xFF) shl 8) or ((v shr 8) and 0xFF) }
                }
                if (op == 1) {
                    val lo = ((v and 0xFF) shl 8) or ((v shr 8) and 0xFF)
                    val hi = ((v ushr 16) and 0xFF shl 8) or ((v ushr 24) and 0xFF)
                    r[rd] = (hi shl 16) or (lo and 0xFFFF)
                } else if (op == 3) {
                    val half = ((v and 0xFF) shl 8) or ((v shr 8) and 0xFF)
                    r[rd] = (half shl 16) shr 16
                }
            }
            (hw and 0xFF00) == 0xBF00 -> {
                if ((hw and 0xF) != 0) it = hw and 0xFF
            }
            (hw and 0xF800) == 0xC000 -> block16(hw, false)
            (hw and 0xF800) == 0xC800 -> block16(hw, true)
            (hw and 0xF000) == 0xD000 -> {
                val cc = (hw shr 8) and 0xF
                if (cc == 0xF) {
                    halt = "svc #${hw and 0xFF} at ${insn.hex4()}"
                } else if (cc != 0xE && condPass(cc)) {
                    val imm = (hw and 0xFF).toByte().toInt()
                    pc = insn + 4 + imm * 2
                }
            }
            (hw and 0xF800) == 0xE000 -> {
                var imm = hw and 0x7FF
                if (imm and 0x400 != 0) imm = imm or 0xFFFFF800.toInt()
                pc = insn + 4 + imm * 2
            }
            else -> halt = "Unknown Thumb instruction %04x at %s".format(hw, insn.hex4())
        }
    }

    private fun execData16(hw: Int) {
        val op = (hw shr 6) and 0xF
        val rm = (hw shr 3) and 7
        val rd = hw and 7
        val a = r[rd]
        val b = r[rm]
        when (op) {
            0 -> { r[rd] = a and b; logicFlags(r[rd]) }
            1 -> { r[rd] = a xor b; logicFlags(r[rd]) }
            2 -> r[rd] = shiftImm(a, 0, b and 0xFF, true).also { logicFlags(it) }
            3 -> r[rd] = shiftImm(a, 1, b and 0xFF, true).also { logicFlags(it) }
            4 -> r[rd] = shiftImm(a, 2, b and 0xFF, true).also { logicFlags(it) }
            5 -> r[rd] = addFlags(a, b, if (c) 1 else 0)
            6 -> r[rd] = subFlags(a, b, if (c) 1 else 0)
            7 -> r[rd] = shiftImm(a, 3, b and 0xFF, true).also { logicFlags(it) }
            8 -> logicFlags(a and b)
            9 -> r[rd] = subFlags(0, b)
            10 -> subFlags(a, b)
            11 -> addFlags(a, b)
            12 -> { r[rd] = a or b; logicFlags(r[rd]) }
            13 -> { r[rd] = a * b; logicFlags(r[rd]) }
            14 -> { r[rd] = a and b.inv(); logicFlags(r[rd]) }
            else -> { r[rd] = b.inv(); logicFlags(r[rd]) }
        }
    }

    private fun execSpecial16(hw: Int, insn: Int) {
        val op = (hw shr 8) and 3
        val rm = (hw shr 3) and 0xF
        val rd = (hw and 7) or (((hw shr 7) and 1) shl 3)
        when (op) {
            0 -> writeReg(rd, reg(rd, insn) + reg(rm, insn))
            1 -> subFlags(reg(rd, insn), reg(rm, insn))
            2 -> writeReg(rd, reg(rm, insn))
            else -> {
                if ((hw and 0x80) != 0) lr = pc or 1
                branchTo(r[rm])
            }
        }
    }

    private fun execLoadStoreReg16(hw: Int) {
        val op = (hw shr 9) and 7
        val rm = (hw shr 6) and 7
        val rn = (hw shr 3) and 7
        val rt = hw and 7
        val addr = r[rn] + r[rm]
        when (op) {
            0 -> mem.write32(addr, r[rt])
            1 -> mem.write16(addr, r[rt])
            2 -> mem.write8(addr, r[rt])
            3 -> r[rt] = (mem.read8(addr).toByte()).toInt()
            4 -> r[rt] = mem.read32(addr)
            5 -> r[rt] = mem.read16(addr)
            6 -> r[rt] = mem.read8(addr)
            else -> r[rt] = (mem.read16(addr).toShort()).toInt()
        }
    }

    private fun push16(mask: Int, withLr: Boolean) {
        var count = Integer.bitCount(mask)
        if (withLr) count++
        var addr = r[13] - count * 4
        r[13] = addr
        for (i in 0..7) if ((mask and (1 shl i)) != 0) {
            mem.write32(addr, r[i]); addr += 4
        }
        if (withLr) mem.write32(addr, lr)
    }

    private fun pop16(mask: Int, withPc: Boolean) {
        var addr = r[13]
        for (i in 0..7) if ((mask and (1 shl i)) != 0) {
            r[i] = mem.read32(addr); addr += 4
        }
        if (withPc) {
            val dest = mem.read32(addr); addr += 4
            r[13] = addr
            branchTo(dest)
        } else r[13] = addr
    }

    private fun block16(hw: Int, load: Boolean) {
        val rn = (hw shr 8) and 7
        val mask = hw and 0xFF
        val count = Integer.bitCount(mask)
        val base = r[rn]
        var addr = base
        if (!load) {
            for (i in 0..7) if ((mask and (1 shl i)) != 0) {
                mem.write32(addr, if (i == rn) base else r[i])
                addr += 4
            }
            r[rn] = base + count * 4
        } else {
            for (i in 0..7) if ((mask and (1 shl i)) != 0) {
                r[i] = mem.read32(addr)
                addr += 4
            }
            if ((mask and (1 shl rn)) == 0) r[rn] = base + count * 4
        }
    }

    private fun shiftImm(value: Int, kind: Int, amount: Int, setCarry: Boolean): Int {
        if (amount == 0) return value
        return when (kind) {
            0 -> {
                if (amount >= 32) {
                    if (setCarry) c = amount == 32 && (value and 1) != 0
                    0
                } else {
                    if (setCarry) c = ((value ushr (32 - amount)) and 1) != 0
                    value shl amount
                }
            }
            1 -> {
                if (amount >= 32) {
                    if (setCarry) c = amount == 32 && value < 0
                    0
                } else {
                    if (setCarry) c = ((value ushr (amount - 1)) and 1) != 0
                    value ushr amount
                }
            }
            2 -> {
                if (amount >= 32) {
                    if (setCarry) c = value < 0
                    value shr 31
                } else {
                    if (setCarry) c = ((value shr (amount - 1)) and 1) != 0
                    value shr amount
                }
            }
            else -> {
                val a = amount and 31
                if (a == 0) {
                    if (setCarry) c = value < 0
                    value
                } else {
                    if (setCarry) c = ((value ushr (a - 1)) and 1) != 0
                    value.rotateRight(a)
                }
            }
        }
    }

    private fun exec32(hw1: Int, hw2: Int, insn: Int) {
        val branchTag = hw2 and 0xD000
        if ((hw1 and 0xF800) == 0xF000 &&
            (branchTag == 0xD000 || branchTag == 0xC000 || branchTag == 0x9000 || branchTag == 0x8000)
        ) {
            execBranch32(hw1, hw2, insn, branchTag)
            return
        }
        when (hw1 and 0xFBF0) {
            0xF240 -> { writeWide(hw1, hw2, false); return }
            0xF2C0 -> { writeWide(hw1, hw2, true); return }
            0xF200 -> { addSubWide(hw1, hw2, insn, false); return }
            0xF2A0 -> { addSubWide(hw1, hw2, insn, true); return }
        }
        if ((hw1 and 0xFFF0) == 0xF8D0 || (hw1 and 0xFFF0) == 0xF8C0 ||
            (hw1 and 0xFFF0) == 0xF890 || (hw1 and 0xFFF0) == 0xF880 ||
            (hw1 and 0xFFF0) == 0xF8B0 || (hw1 and 0xFFF0) == 0xF8A0 ||
            (hw1 and 0xFFF0) == 0xF850 || (hw1 and 0xFFF0) == 0xF840 ||
            (hw1 and 0xFFF0) == 0xF810 || (hw1 and 0xFFF0) == 0xF800 ||
            (hw1 and 0xFFF0) == 0xF830 || (hw1 and 0xFFF0) == 0xF820
        ) {
            execLoadStore32(hw1, hw2, insn)
            return
        }
        if ((hw1 and 0xFF80) == 0xFB00) {
            execMulDiv(hw1, hw2)
            return
        }
        if ((hw1 and 0xFFF0) == 0xFAB0 && (hw2 and 0xF0F0) == 0xF080) {
            val rd = (hw2 shr 8) and 0xF
            val rm = hw2 and 0xF
            r[rd] = if (r[rm] == 0) 32 else Integer.numberOfLeadingZeros(r[rm])
            return
        }
        if ((hw1 and 0xFFF0) == 0xE8D0 && (hw2 and 0xFFE0) == 0xF000) {
            val rn = hw1 and 0xF
            val rm = hw2 and 0xF
            val base = if (rn == 15) pcImm(insn) else r[rn]
            val half = if ((hw2 and 0x10) != 0) mem.read16(base + r[rm] * 2) else mem.read8(base + r[rm])
            pc = insn + 4 + half * 2
            return
        }
        if ((hw1 and 0xF800) == 0xE800 && (hw1 and 0x400) == 0) {
            execBlock32(hw1, hw2, insn)
            return
        }
        if (execVfp(hw1, hw2, insn)) return
        if ((hw1 and 0xF800) == 0xF000 && (hw1 and 0x200) == 0 && (hw2 and 0x8000) == 0) {
            execAluImm(hw1, hw2, insn)
            return
        }
        if ((hw1 and 0xFE00) == 0xEA00 && (hw2 and 0x8000) == 0) {
            execAluReg(hw1, hw2, insn)
            return
        }
        if ((hw1 and 0xFFF0) == 0xF3A0 || (hw1 and 0xFFF0) == 0xF3B0) return
        halt = "Unknown Thumb-2 %04x %04x at %s".format(hw1, hw2, insn.hex4())
    }

    private fun execBranch32(hw1: Int, hw2: Int, insn: Int, tag: Int) {
        val s = (hw1 shr 10) and 1
        val j1 = (hw2 shr 13) and 1
        val j2 = (hw2 shr 11) and 1
        if (tag == 0x8000) {
            val cond = (hw1 shr 6) and 0xF
            val imm6 = hw1 and 0x3F
            val imm11 = hw2 and 0x7FF
            var imm = (s shl 20) or (j2 shl 19) or (j1 shl 18) or (imm6 shl 12) or (imm11 shl 1)
            if (s == 1) imm = imm or 0xFFE00000.toInt()
            if (condPass(cond)) pc = insn + 4 + imm
            return
        }
        val i1 = 1 xor (j1 xor s)
        val i2 = 1 xor (j2 xor s)
        if (tag == 0x9000) {
            val imm10 = hw1 and 0x3FF
            val imm11 = hw2 and 0x7FF
            var imm = (s shl 24) or (i1 shl 23) or (i2 shl 22) or (imm10 shl 12) or (imm11 shl 1)
            if (s == 1) imm = imm or 0xFE000000.toInt()
            pc = insn + 4 + imm
            return
        }
        val imm10 = hw1 and 0x3FF
        val imm11 = hw2 and 0x7FF
        var imm = (s shl 24) or (i1 shl 23) or (i2 shl 22) or (imm10 shl 12) or (imm11 shl 1)
        if (s == 1) imm = imm or 0xFE000000.toInt()
        lr = (insn + 4) or 1
        val target = insn + 4 + imm
        if (tag == 0xC000) {
            thumb = false
            pc = target and 3.inv()
        } else {
            pc = target and 1.inv()
        }
    }

    private fun wideImm(hw1: Int, hw2: Int): Pair<Int, Int> {
        val i = (hw1 shr 10) and 1
        val imm4 = hw1 and 0xF
        val imm3 = (hw2 shr 12) and 7
        val rd = (hw2 shr 8) and 0xF
        val imm8 = hw2 and 0xFF
        val imm16 = (imm4 shl 12) or (i shl 11) or (imm3 shl 8) or imm8
        return rd to imm16
    }

    private fun writeWide(hw1: Int, hw2: Int, top: Boolean) {
        val (rd, imm16) = wideImm(hw1, hw2)
        if (top) r[rd] = (r[rd] and 0xFFFF) or (imm16 shl 16)
        else r[rd] = imm16
    }

    private fun addSubWide(hw1: Int, hw2: Int, insn: Int, sub: Boolean) {
        val rn = hw1 and 0xF
        val i = (hw1 shr 10) and 1
        val imm3 = (hw2 shr 12) and 7
        val rd = (hw2 shr 8) and 0xF
        val imm12 = (i shl 11) or (imm3 shl 8) or (hw2 and 0xFF)
        val base = if (rn == 15) pcImm(insn) else r[rn]
        writeReg(rd, if (sub) base - imm12 else base + imm12)
    }

    private fun execLoadStore32(hw1: Int, hw2: Int, insn: Int) {
        val rn = hw1 and 0xF
        val prefix = hw1 and 0xFFF0
        val rt = (hw2 shr 12) and 0xF
        val base0 = if (rn == 15) pcImm(insn) else r[rn]
        if (prefix == 0xF8D0 || prefix == 0xF8C0 || prefix == 0xF890 ||
            prefix == 0xF880 || prefix == 0xF8B0 || prefix == 0xF8A0
        ) {
            val addr = base0 + (hw2 and 0xFFF)
            access(prefix, rt, addr, insn)
            return
        }
        if ((hw2 and 0x800) != 0) {
            val p = (hw2 shr 10) and 1
            val u = (hw2 shr 9) and 1
            val w = (hw2 shr 8) and 1
            val imm = hw2 and 0xFF
            val off = if (u == 1) imm else -imm
            val addr = if (p == 1) base0 + off else base0
            access(prefix, rt, addr, insn)
            if (w == 1 && rn != 15) r[rn] = if (p == 1) addr else base0 + off
            return
        }
        val rm = hw2 and 0xF
        val shift = (hw2 shr 4) and 3
        val addr = base0 + (r[rm] shl shift)
        access(prefix, rt, addr, insn)
    }

    private fun access(prefix: Int, rt: Int, addr: Int, insn: Int) {
        when (prefix) {
            0xF8C0, 0xF840 -> mem.write32(addr, reg(rt, insn))
            0xF8D0, 0xF850 -> writeReg(rt, mem.read32(addr))
            0xF880, 0xF800 -> mem.write8(addr, reg(rt, insn))
            0xF890, 0xF810 -> writeReg(rt, mem.read8(addr))
            0xF8A0, 0xF820 -> mem.write16(addr, reg(rt, insn))
            0xF8B0, 0xF830 -> writeReg(rt, mem.read16(addr))
        }
    }

    private fun execMulDiv(hw1: Int, hw2: Int) {
        val rn = hw1 and 0xF
        val ra = (hw2 shr 12) and 0xF
        val rd = (hw2 shr 8) and 0xF
        val rm = hw2 and 0xF
        val op = hw1 and 0xFFF0
        try {
            when (op) {
                0xFBB0 -> r[rd] = if (r[rm] == 0) 0 else (r[rn].toUInt() / r[rm].toUInt()).toInt()
                0xFB90 -> r[rd] = if (r[rm] == 0) 0 else {
                    if (r[rn] == Int.MIN_VALUE && r[rm] == -1) Int.MIN_VALUE else r[rn] / r[rm]
                }
                else -> {
                    val prod = (r[rn].toLong() * r[rm].toLong()).toInt()
                    r[rd] = when {
                        ra == 15 -> prod
                        (hw2 and 0x10) != 0 -> r[ra] - prod
                        else -> r[ra] + prod
                    }
                }
            }
        } catch (_: ArithmeticException) {
            r[rd] = 0
        }
    }

    private fun execBlock32(hw1: Int, hw2: Int, insn: Int) {
        val p = (hw1 shr 8) and 1
        val u = (hw1 shr 7) and 1
        val w = (hw1 shr 5) and 1
        val load = (hw1 and 0x10) != 0
        val rn = hw1 and 0xF
        val list = hw2
        val count = Integer.bitCount(list)
        val base = if (rn == 15) pcImm(insn) else r[rn]
        val start = when {
            u == 1 && p == 0 -> base
            u == 1 && p == 1 -> base + 4
            u == 0 && p == 1 -> base - count * 4
            else -> base - count * 4 + 4
        }
        var addr = start
        if (!load) {
            for (i in 0..15) if ((list and (1 shl i)) != 0) {
                val value = when (i) {
                    15 -> (insn + 4) or 1
                    rn -> base
                    else -> r[i]
                }
                mem.write32(addr, value)
                addr += 4
            }
        } else {
            var pcValue: Int? = null
            for (i in 0..15) if ((list and (1 shl i)) != 0) {
                val value = mem.read32(addr)
                if (i == 15) pcValue = value else r[i] = value
                addr += 4
            }
            if (w == 1 && (list and (1 shl rn)) == 0) {
                r[rn] = if (u == 1) base + count * 4 else base - count * 4
            }
            if (pcValue != null) branchTo(pcValue)
            return
        }
        if (w == 1) r[rn] = if (u == 1) base + count * 4 else base - count * 4
    }

    private fun thumbExpand(i: Int, imm3: Int, imm8: Int): Int {
        val imm12 = (i shl 11) or (imm3 shl 8) or imm8
        if ((imm12 ushr 10) == 0) {
            val lo = imm12 and 0xFF
            return when ((imm12 shr 8) and 3) {
                0 -> lo
                1 -> lo or (lo shl 16)
                2 -> (lo shl 8) or (lo shl 24)
                else -> lo * 0x01010101
            }
        }
        val unrot = 0x80 or (imm12 and 0x7F)
        val rot = (imm12 shr 7) and 0x1F
        return Integer.rotateRight(unrot, rot)
    }

    private fun execAluImm(hw1: Int, hw2: Int, insn: Int) {
        val op = (hw1 shr 5) and 0xF
        val set = (hw1 and 0x10) != 0
        val rn = hw1 and 0xF
        val rd = (hw2 shr 8) and 0xF
        val imm = thumbExpand((hw1 shr 10) and 1, (hw2 shr 12) and 7, hw2 and 0xFF)
        val a = if (rn == 15) {
            if (op == 2 || op == 3) 0 else pcImm(insn)
        } else r[rn]
        applyAlu(op, set, rd, a, imm)
    }

    private fun execAluReg(hw1: Int, hw2: Int, insn: Int) {
        val op = (hw1 shr 5) and 0xF
        val set = (hw1 and 0x10) != 0
        val rn = hw1 and 0xF
        val rd = (hw2 shr 8) and 0xF
        val imm3 = (hw2 shr 12) and 7
        val imm2 = (hw2 shr 6) and 3
        val type = (hw2 shr 4) and 3
        val rm = hw2 and 0xF
        val amount = imm2 or (imm3 shl 2)
        val shifted = shiftImm(reg(rm, insn), type, amount, set)
        val a = if (rn == 15) {
            if (op == 2 || op == 3) 0 else pcImm(insn)
        } else r[rn]
        applyAlu(op, set, rd, a, shifted)
    }

    private fun applyAlu(op: Int, set: Boolean, rd: Int, a: Int, b: Int) {
        val compare = rd == 15 && set
        fun write(result: Int, logic: Boolean) {
            if (logic && set) logicFlags(result)
            if (!compare) writeReg(rd, result)
        }
        when (op) {
            0 -> write(a and b, true)
            1 -> write(a and b.inv(), true)
            2 -> write(a or b, true)
            3 -> write(a or b.inv(), true)
            4 -> write(a xor b, true)
            8 -> {
                val result = if (set) addFlags(a, b) else a + b
                if (!compare) writeReg(rd, result)
            }
            10 -> {
                val result = if (set) addFlags(a, b, if (c) 1 else 0) else a + b + if (c) 1 else 0
                if (!compare) writeReg(rd, result)
            }
            11 -> {
                val result = if (set) subFlags(a, b, if (c) 1 else 0) else a - b - if (c) 0 else 1
                if (!compare) writeReg(rd, result)
            }
            13 -> {
                val result = if (set) subFlags(a, b) else a - b
                if (!compare) writeReg(rd, result)
            }
            14 -> {
                val result = if (set) subFlags(b, a) else b - a
                if (!compare) writeReg(rd, result)
            }
            else -> halt = "ALU op $op not implemented"
        }
    }

    private fun execVfp(hw1: Int, hw2: Int, insn: Int): Boolean {
        if ((hw1 and 0xFF30) == 0xED10 || (hw1 and 0xFF30) == 0xED00) {
            if ((hw2 and 0xE00) != 0xA00) return false
            vldrStr(hw1, hw2, insn, (hw1 and 0x10) != 0)
            return true
        }
        if ((hw1 and 0xFE00) == 0xEC00 && (hw1 and 0x20) != 0 && (hw2 and 0xE00) == 0xA00) {
            vldmStm(hw1, hw2, insn)
            return true
        }
        if ((hw1 and 0xFF00) == 0xEC00 && (hw2 and 0xFF0) == 0xB10) {
            vmovDouble(hw1, hw2)
            return true
        }
        if ((hw1 and 0xFF00) != 0xEE00) return false
        if ((hw1 and 0xFFF0) == 0xEEF0 && (hw2 and 0xFFF) == 0xA10) {
            n = fn; z = fz; c = fc; v = fv
            return true
        }
        if ((hw2 and 0xFF0) == 0xA10 && (hw1 and 0xFEF0) == 0xEE00) {
            val sn = ((hw1 and 0xF) shl 1) or ((hw2 shr 7) and 1)
            val rt = (hw2 shr 12) and 0xF
            if ((hw1 and 0x10) != 0) r[rt] = s[sn].toRawBits() else s[sn] = Float.fromBits(r[rt])
            return true
        }
        val masked = hw1 and 0xFFBF
        if (masked == 0xEEB8 || masked == 0xEEBD || masked == 0xEEB7 || masked == 0xEEB4) {
            vcvtCmp(hw1, hw2, masked)
            return true
        }
        val op = hw1 and 0xFFB0
        if (op == 0xEE30 || op == 0xEE20 || op == 0xEE80) {
            vOp(hw1, hw2, op)
            return true
        }
        return false
    }

    private fun vldrStr(hw1: Int, hw2: Int, insn: Int, load: Boolean) {
        val rn = hw1 and 0xF
        val u = (hw1 shr 7) and 1
        val d = (hw1 shr 6) and 1
        val vd = (hw2 shr 12) and 0xF
        val off = (hw2 and 0xFF) shl 2
        val base = if (rn == 15) pcImm(insn) else r[rn]
        val addr = if (u == 1) base + off else base - off
        val single = (hw2 and 0x100) == 0
        if (single) {
            val sd = (vd shl 1) or d
            if (load) s[sd] = Float.fromBits(mem.read32(addr)) else mem.write32(addr, s[sd].toRawBits())
        } else {
            val dd = (d shl 4) or vd
            if (load) {
                s[dd * 2] = Float.fromBits(mem.read32(addr))
                s[dd * 2 + 1] = Float.fromBits(mem.read32(addr + 4))
            } else {
                mem.write32(addr, s[dd * 2].toRawBits())
                mem.write32(addr + 4, s[dd * 2 + 1].toRawBits())
            }
        }
    }

    private fun vldmStm(hw1: Int, hw2: Int, insn: Int) {
        val p = (hw1 shr 8) and 1
        val u = (hw1 shr 7) and 1
        val d = (hw1 shr 6) and 1
        val w = (hw1 shr 5) and 1
        val load = (hw1 and 0x10) != 0
        val rn = hw1 and 0xF
        val vd = (hw2 shr 12) and 0xF
        val imm8 = hw2 and 0xFF
        val single = (hw2 and 0x100) == 0
        val base = if (rn == 15) pcImm(insn) else r[rn]
        val start = if (u == 0 && p == 1) base - imm8 * 4 else base
        var addr = start
        val count = if (single) imm8 else imm8 / 2
        val first = if (single) (vd shl 1) or d else (d shl 4) or vd
        for (i in 0 until count) {
            if (single) {
                if (load) s[first + i] = Float.fromBits(mem.read32(addr))
                else mem.write32(addr, s[first + i].toRawBits())
                addr += 4
            } else {
                if (load) {
                    s[(first + i) * 2] = Float.fromBits(mem.read32(addr))
                    s[(first + i) * 2 + 1] = Float.fromBits(mem.read32(addr + 4))
                } else {
                    mem.write32(addr, s[(first + i) * 2].toRawBits())
                    mem.write32(addr + 4, s[(first + i) * 2 + 1].toRawBits())
                }
                addr += 8
            }
        }
        if (w == 1 && rn != 15) {
            r[rn] = if (u == 1) base + imm8 * 4 else base - imm8 * 4
        }
    }

    private fun vmovDouble(hw1: Int, hw2: Int) {
        val rt = (hw2 shr 12) and 0xF
        val rt2 = hw1 and 0xF
        val dm = ((hw2 shr 5) and 1 shl 4) or (hw2 and 0xF)
        val toCore = (hw1 and 0x10) != 0
        if (toCore) {
            r[rt] = s[dm * 2].toRawBits()
            r[rt2] = s[dm * 2 + 1].toRawBits()
        } else {
            s[dm * 2] = Float.fromBits(r[rt])
            s[dm * 2 + 1] = Float.fromBits(r[rt2])
        }
    }

    private fun regsS(hw1: Int, hw2: Int): Triple<Int, Int, Int> {
        val d = (hw1 shr 6) and 1
        val vd = (hw2 shr 12) and 0xF
        val n = (hw2 shr 7) and 1
        val vn = hw1 and 0xF
        val m = (hw2 shr 5) and 1
        val vm = hw2 and 0xF
        return Triple((vd shl 1) or d, (vn shl 1) or n, (vm shl 1) or m)
    }

    private fun regsD(hw1: Int, hw2: Int): Triple<Int, Int, Int> {
        val d = (hw1 shr 6) and 1
        val vd = (hw2 shr 12) and 0xF
        val n = (hw2 shr 7) and 1
        val vn = hw1 and 0xF
        val m = (hw2 shr 5) and 1
        val vm = hw2 and 0xF
        return Triple((d shl 4) or vd, (n shl 4) or vn, (m shl 4) or vm)
    }

    private fun vOp(hw1: Int, hw2: Int, op: Int) {
        val sz = (hw2 and 0x100) != 0
        val sub = (hw2 and 0x40) != 0
        if (!sz) {
            val (dd, dn, dm) = regsS(hw1, hw2)
            val a = s[dn]
            val b = s[dm]
            s[dd] = when (op) {
                0xEE30 -> if (sub) a - b else a + b
                0xEE20 -> a * b
                else -> if (b == 0f) Float.NaN else a / b
            }
        } else {
            val (dd, dn, dm) = regsD(hw1, hw2)
            val a = getD(dn)
            val b = getD(dm)
            setD(dd, when (op) {
                0xEE30 -> if (sub) a - b else a + b
                0xEE20 -> a * b
                else -> if (b == 0.0) Double.NaN else a / b
            })
        }
    }

    private fun vcvtCmp(hw1: Int, hw2: Int, masked: Int) {
        val (dd, _, dm) = regsS(hw1, hw2)
        when (masked) {
            0xEEB8 -> s[dd] = Float.fromBits(s[dm].toRawBits()).let { s[dm].toRawBits().toFloat() }
            0xEEBD -> s[dd] = Float.fromBits(s[dm].toInt())
            0xEEB7 -> {
                if ((hw2 and 0x100) == 0) setD(dd shr 1, s[dm].toDouble())
                else s[dd] = getD(dm shr 1).toFloat()
            }
            0xEEB4 -> {
                val a = s[dd]
                val b = if ((hw2 and 0x10000) == 0 && (hw2 and 0x40) == 0) 0f else s[dm]
                fn = false; fz = false; fc = false; fv = false
                if (a.isNaN() || b.isNaN()) { fc = true; fv = true }
                else if (a == b) { fz = true; fc = true }
                else if (a < b) fn = true
                else fc = true
            }
        }
    }

    data class Snap(
        val regs: IntArray,
        val pc: Int,
        val thumb: Boolean,
        val n: Boolean,
        val z: Boolean,
        val c: Boolean,
        val v: Boolean,
        val it: Int,
        val singles: FloatArray,
        val halt: String?
    )

    companion object {
        const val SENTINEL = 0xE0000000.toInt()
    }
}
