package app.emu

import app.emu.cpu.ArmCpu
import app.emu.cpu.Memory
import app.emu.ipa.IpaZip
import app.emu.ipa.MachO
import app.emu.ipa.Plist
import app.emu.ipa.Png
import app.emu.ipa.asPlistDict
import app.emu.runtime.Gles
import app.emu.runtime.Machine
import app.emu.runtime.SampleIpa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmuTest {
    @Test
    fun armSumFromGcc() {
        val cpu = runArm(
            word(
                0xe3500000.toInt(), 0xd3a00000.toInt(), 0xd12fff1e.toInt(), 0xe1a02000.toInt(),
                0xe3a00000.toInt(), 0xe3a01001.toInt(), 0xe0800001.toInt(), 0xe2811001.toInt(),
                0xe1510002.toInt(), 0xdafffffb.toInt(), 0xe12fff1e.toInt()
            ),
            r0 = 10
        )
        assertNull(cpu.halt)
        assertEquals(55, cpu.r[0])
        assertEquals(ArmCpu.SENTINEL, cpu.pc)
    }

    @Test
    fun armVfpAndInterworking() {
        val fadd = runArm(word(0xee300a20.toInt(), 0xee200a20.toInt(), 0xe12fff1e.toInt()), s0 = 1.5f, s1 = 2f)
        assertNull(fadd.halt)
        assertEquals(7f, fadd.getS(0), 0.001f)

        val neg = runArm(word(0xe3500000.toInt(), 0xb2600000.toInt(), 0xe12fff1e.toInt()), r0 = -5)
        assertEquals(5, neg.r[0])

        val mem = Memory()
        val cpu = ArmCpu(mem)
        val arm = word(0xe92d4000.toInt(), 0xfa0003fd.toInt(), 0xe2800001.toInt(), 0xe8bd8000.toInt())
        val thumb = hw(0x2007, 0x4770)
        mem.writeBytes(0x2000, arm)
        mem.writeBytes(0x3000, thumb)
        cpu.pc = 0x2000
        cpu.thumb = false
        cpu.lr = ArmCpu.SENTINEL
        cpu.r[13] = 0x70000000
        cpu.run(100)
        assertNull(cpu.halt)
        assertEquals(8, cpu.r[0])
    }

    @Test
    fun armPushAndLiteralPool() {
        val pushed = runArm(
            word(0xe92d4010.toInt(), 0xe1a04000.toInt(), 0xe2844001.toInt(), 0xe1a00004.toInt(), 0xe8bd8010.toInt()),
            r0 = 41
        )
        assertNull(pushed.halt)
        assertEquals(42, pushed.r[0])

        val load = runArm(word(0xe59f0000.toInt(), 0xe12fff1e.toInt(), 0x11223344))
        assertEquals(0x11223344, load.r[0])
    }

    @Test
    fun armMovwExtendAndDivide() {
        val wide = runArm(word(0xe3010000.toInt(), 0xe3400002.toInt(), 0xe12fff1e.toInt()))
        assertNull(wide.halt)
        assertEquals(0x00021000, wide.r[0])

        val uxtb = armWith(word(0xe6ef1072.toInt(), 0xe12fff1e.toInt()), r2 = 0xABCDE1F2.toInt())
        assertEquals(0xF2, uxtb.r[1])
        val sxtb = armWith(word(0xe6af1072.toInt(), 0xe12fff1e.toInt()), r2 = 0xF2)
        assertEquals(-14, sxtb.r[1])
        val added = armWith(word(0xe6a01072.toInt(), 0xe12fff1e.toInt()), r0 = 5, r2 = 0x180)
        assertEquals(5 + (-128), added.r[1])

        val rev = armWith(word(0xe6bf1f32.toInt(), 0xe12fff1e.toInt()), r2 = 0x12345678)
        assertEquals(0x78563412, rev.r[1])
        val field = armWith(word(0xe7a71252.toInt(), 0xe12fff1e.toInt()), r2 = 0xAB0)
        assertEquals(0xFFFFFFAB.toInt(), field.r[1])
        val cleared = armWith(word(0xe7cb121f.toInt(), 0xe12fff1e.toInt()), r1 = -1)
        assertEquals(0xFFFFF00F.toInt(), cleared.r[1])

        val div = armWith(word(0xe711f312.toInt(), 0xe12fff1e.toInt()), r2 = -7, r3 = 2)
        assertNull(div.halt)
        assertEquals(-3, div.r[1])
    }

    @Test
    fun armEntryUsesCpsrThumbBit() {
        val mem = Memory()
        val image = MachO.load(threadState(pc = 0x2000, cpsr = 0), mem) { 0 }
        assertEquals(0x2001, image.entry)
    }

    @Test
    fun lazyBindContinuesPastEachDone() {
        val opcodes = byteArrayOf(
            0x70, 0x00,
            0x40, '_'.code.toByte(), 'm'.code.toByte(), 'a'.code.toByte(), 'l'.code.toByte(), 'l'.code.toByte(), 'o'.code.toByte(), 'c'.code.toByte(), 0,
            0x90.toByte(),
            0x00,
            0x70, 0x04,
            0x40, '_'.code.toByte(), 'f'.code.toByte(), 'r'.code.toByte(), 'e'.code.toByte(), 'e'.code.toByte(), 0,
            0x90.toByte(),
            0x00
        )
        val file = lazyMacho(opcodes)
        val mem = Memory()
        MachO.load(file, mem) { name ->
            when (name.removePrefix("_")) {
                "malloc" -> 0x1111
                "free" -> 0x2222
                else -> 0
            }
        }
        assertEquals(0x1111, mem.read32(0x8000))
        assertEquals(0x2222, mem.read32(0x8004))
    }

    @Test
    fun thumbSumFromGcc() {
        // gcc -mthumb -mcpu=cortex-a9 -O2
        val cpu = run(
            hw(0x2800, 0xdd07, 0x1c42, 0x2301, 0x2000, 0x4418, 0x3301, 0x4293, 0xd1fb, 0x4770, 0x2000, 0x4770),
            r0 = 10
        )
        assertNull(cpu.halt)
        assertEquals(55, cpu.r[0])
        assertEquals(ArmCpu.SENTINEL, cpu.pc)
    }

    @Test
    fun vfpAddFromGcc() {
        val cpu = run(hw(0xee70, 0x0aa0, 0xee30, 0x0a80, 0x4770), s0 = 1.5f, s1 = 2f)
        assertNull(cpu.halt)
        assertEquals(5.5f, cpu.getS(0), 0.001f)
    }

    @Test
    fun itBlockNegatesNegatives() {
        val neg = run(hw(0x2800, 0xbfb8, 0x4240, 0x4770), r0 = -5)
        assertEquals(5, neg.r[0])
        val pos = run(hw(0x2800, 0xbfb8, 0x4240, 0x4770), r0 = 5)
        assertEquals(5, pos.r[0])
    }

    @Test
    fun movwMovt() {
        val cpu = run(hw(0xF241, 0x2034, 0xF6CA, 0x30CD, 0x4770))
        assertEquals(0xABCD1234.toInt(), cpu.r[0])
    }

    @Test
    fun binaryAndXmlPlist() {
        val bin = Plist.parse(hex(
            "62706c6973743030d401020304050607085f1013434642756e646c65446973706c61794e616d65" +
                "5f1012434642756e646c654964656e74696669657254466c6167514e58456d752042697264" +
                "5e6170702e656d752e73616d706c650910030811273c41434c5b5c0000000000000101" +
                "00000000000000090000000000000000000000000000005e"
        )).asPlistDict()
        assertEquals("Emu Bird", bin["CFBundleDisplayName"])
        assertEquals("app.emu.sample", bin["CFBundleIdentifier"])
        assertEquals(true, bin["Flag"])
        assertEquals(3L, bin["N"])
        val xml = Plist.parse(
            """
            <plist version="1.0"><dict>
            <key>CFBundleExecutable</key><string>EmuBird</string>
            </dict></plist>
            """.trimIndent().toByteArray()
        ).asPlistDict()
        assertEquals("EmuBird", xml["CFBundleExecutable"])
    }

    @Test
    fun pngRoundTrip() {
        val px = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt())
        val back = Png.decode(Png.encode(2, 2, px))
        assertNotNull(back)
        assertEquals(px[0], back!!.argb[0])
        assertEquals(px[3], back.argb[3])
    }

    @Test
    fun sampleIpaBootsAndFlaps() {
        val ipa = IpaZip.read(SampleIpa.build())
        assertEquals("Emu Bird", ipa.displayName)
        assertEquals("app.emu.bird", ipa.bundleId)
        val machine = Machine(ipa)
        machine.boot()
        assertNull(machine.log.toString(), machine.cpu.halt)
        assertTrue(machine.running)
        val before = yellowTop(machine)
        assertTrue("bird should be on screen, top=$before", before in 150..220)
        machine.tick()
        val fallen = yellowTop(machine)
        assertTrue("gravity should drop the bird ($before -> $fallen)", fallen > before)
        machine.touchDown(80, 200)
        machine.tick()
        val flapped = yellowTop(machine)
        assertTrue("a tap should lift the bird ($fallen -> $flapped)", flapped < fallen)
    }

    @Test
    fun fairPlayIpaExplainsTheBlackScreen() {
        val macho = ByteArray(64)
        le(macho, 0, 0xFEEDFACE.toInt())
        le(macho, 4, 12)
        le(macho, 16, 1)
        le(macho, 20, 20)
        le(macho, 28, 0x21)
        le(macho, 32, 20)
        le(macho, 44, 1)
        val plist = """
            <plist version="1.0"><dict>
            <key>CFBundleExecutable</key><string>Bird</string>
            <key>CFBundleDisplayName</key><string>Flappy Bird</string>
            <key>CFBundleIdentifier</key><string>com.gears.flappy</string>
            </dict></plist>
        """.trimIndent().toByteArray()
        val machine = Machine(IpaZip.read(IpaZip.write(mapOf(
            "Payload/Bird.app/Info.plist" to plist,
            "Payload/Bird.app/Bird" to macho
        ))))
        machine.boot()
        assertTrue(machine.status.contains("FairPlay"))
        assertTrue(machine.pixels.all { (it and 0xFFFFFF) == 0 })
        assertTrue(MachO.encrypted(macho))
    }

    @Test
    fun libgccIsAddedSoTouchHleCanUnwind() {
        val macho = ByteArray(4096)
        le(macho, 0, 0xFEEDFACE.toInt())
        le(macho, 4, 12)
        le(macho, 16, 1)
        le(macho, 20, 56)
        le(macho, 28, 0x1)
        le(macho, 32, 56)
        le(macho, 60, 2048)
        le(macho, 64, 16)
        val patched = MachO.ensureLibgcc(macho)
        assertEquals(2, u32le(patched, 16))
        assertTrue(String(patched, Charsets.ISO_8859_1).contains("/usr/lib/libgcc_s.1.dylib"))
        val again = MachO.ensureLibgcc(patched)
        assertEquals(2, u32le(again, 16))
        val tight = macho.copyOf()
        le(tight, 60, 84)
        assertEquals(1, u32le(MachO.ensureLibgcc(tight), 16))
        assertTrue(!MachO.encrypted(SampleIpa.build().let { ipa ->
            val contents = IpaZip.read(ipa)
            contents.files.getValue(contents.appDir + contents.executableName)
        }))
    }

    @Test
    fun glesTriangleReplacesTheClear() {
        val gles = Gles(32, 32)
        gles.clearColor(0f, 0.2f, 1f, 1f)
        gles.clear(Gles.GL_COLOR_BUFFER_BIT)
        val mem = Memory()
        val xy = floatArrayOf(-1f, -1f, 1f, -1f, 0f, 1f)
        val bytes = ByteArray(xy.size * 4)
        for (i in xy.indices) {
            val bits = java.lang.Float.floatToRawIntBits(xy[i])
            bytes[i * 4] = bits.toByte()
            bytes[i * 4 + 1] = (bits ushr 8).toByte()
            bytes[i * 4 + 2] = (bits ushr 16).toByte()
            bytes[i * 4 + 3] = (bits ushr 24).toByte()
        }
        mem.writeBytes(0x1000, bytes)
        gles.attribPointer(0, 2, Gles.GL_FLOAT, false, 0, 0x1000)
        gles.drawArrays(Gles.GL_TRIANGLES, 0, 3, mem)
        val center = gles.pixels[16 * 32 + 16]
        assertTrue("center should be the triangle, was ${center.toUInt().toString(16)}", (center and 0xFFFFFF) > 0xF0F0F0)
    }

    @Test
    fun glesFixedFunctionQuadIsRed() {
        val gles = Gles(32, 32)
        gles.matrixMode(Gles.GL_PROJECTION)
        gles.loadIdentity()
        gles.orthof(0f, 32f, 0f, 32f, -1f, 1f)
        gles.matrixMode(Gles.GL_MODELVIEW)
        gles.loadIdentity()
        gles.color4f(1f, 0f, 0f, 1f)
        val mem = Memory()
        val xy = floatArrayOf(8f, 8f, 24f, 8f, 8f, 24f, 24f, 24f)
        val bytes = ByteArray(xy.size * 4)
        for (i in xy.indices) {
            val bits = java.lang.Float.floatToRawIntBits(xy[i])
            bytes[i * 4] = bits.toByte()
            bytes[i * 4 + 1] = (bits ushr 8).toByte()
            bytes[i * 4 + 2] = (bits ushr 16).toByte()
            bytes[i * 4 + 3] = (bits ushr 24).toByte()
        }
        mem.writeBytes(0x1000, bytes)
        gles.vertexPointer(2, Gles.GL_FLOAT, 0, 0x1000)
        gles.drawArrays(Gles.GL_TRIANGLE_STRIP, 0, 4, mem)
        val center = gles.pixels[16 * 32 + 16]
        assertEquals(0xFF0000, center and 0xFFFFFF)
    }

    @Test
    fun glesCocosAttribOrderSamplesTheTexture() {
        val gles = Gles(32, 32)
        val mem = Memory()
        gles.bindAttribName(0, "a_position")
        gles.bindAttribName(1, "a_color")
        gles.bindAttribName(2, "a_texCoord")
        val xy = floatArrayOf(-1f, -1f, 1f, -1f, 0f, 1f)
        val pos = ByteArray(xy.size * 4)
        for (i in xy.indices) {
            val bits = java.lang.Float.floatToRawIntBits(xy[i])
            pos[i * 4] = bits.toByte()
            pos[i * 4 + 1] = (bits ushr 8).toByte()
            pos[i * 4 + 2] = (bits ushr 16).toByte()
            pos[i * 4 + 3] = (bits ushr 24).toByte()
        }
        mem.writeBytes(0x1000, pos)
        mem.writeBytes(0x2000, ByteArray(12) { 0xFF.toByte() })
        mem.writeBytes(0x3000, ByteArray(24))
        mem.write8(0x4000, 255)
        mem.write8(0x4001, 0)
        mem.write8(0x4002, 0)
        mem.write8(0x4003, 255)
        mem.write8(0x4004, 0)
        mem.write8(0x4005, 0)
        mem.write8(0x4006, 255)
        mem.write8(0x4007, 255)
        gles.bindTexture(1)
        gles.texImage(2, 1, Gles.GL_RGBA, Gles.GL_UNSIGNED_BYTE, mem, 0x4000)
        gles.attribPointer(0, 2, Gles.GL_FLOAT, false, 0, 0x1000)
        gles.attribPointer(1, 4, Gles.GL_UNSIGNED_BYTE, true, 0, 0x2000)
        gles.attribPointer(2, 2, Gles.GL_FLOAT, false, 0, 0x3000)
        gles.drawArrays(Gles.GL_TRIANGLES, 0, 3, mem)
        val center = gles.pixels[16 * 32 + 16]
        assertEquals(0xFF0000, center and 0xFFFFFF)
    }

    @Test
    fun unmappedHighCallReturns() {
        val cpu = thumb(hw(0x4780, 0x4708)) {
            it.r[0] = 0xFFB215E0.toInt()
            it.r[1] = ArmCpu.SENTINEL
        }
        assertNull(cpu.halt)
        assertEquals(ArmCpu.SENTINEL, cpu.pc)
    }

    @Test
    fun addressZeroWithNoReturnEndsTheSlice() {
        val mem = Memory()
        val cpu = ArmCpu(mem)
        mem.write32(0, 0)
        cpu.pc = 0
        cpu.thumb = false
        cpu.lr = 0
        cpu.run(20)
        assertNull(cpu.halt)
        assertEquals(ArmCpu.SENTINEL, cpu.pc)
    }

    @Test
    fun nullCallReturnsInsteadOfExecutingAddressZero() {
        val cpu = thumb(hw(0x4780, 0x4708)) {
            it.r[0] = 0
            it.r[1] = ArmCpu.SENTINEL
            it.mem.write32(0, 0xFFF80000.toInt())
        }
        assertNull(cpu.halt)
        assertEquals(ArmCpu.SENTINEL, cpu.pc)
    }

    @Test
    fun vmovReachesHighDoubles() {
        val into = thumb(hw(0xec41, 0x1b30, 0x4770)) { it.r[1] = 0x11223344 }
        assertNull(into.halt)
        assertEquals(lanes(0x11223344, 0x11223344), into.getD(16).toRawBits())
        val back = thumb(hw(0xec53, 0x2b30, 0x4770)) {
            it.setD(16, Double.fromBits(lanes(0x11111111, 0x22222222)))
        }
        assertNull(back.halt)
        assertEquals(0x11111111, back.r[2])
        assertEquals(0x22222222, back.r[3])
        val odd = thumb(hw(0xee00, 0x0a90, 0xee10, 0x0a90, 0x4770)) { it.r[0] = 0x3F800000 }
        assertNull(odd.halt)
        assertEquals(1f, odd.getS(1))
        assertEquals(0x3F800000, odd.r[0])
        val block = thumb(hw(0xec91, 0x0b04, 0x4770)) {
            it.r[1] = 0x3000
            le(it.mem, 0x3000, 0x11111111)
            le(it.mem, 0x3004, 0x22222222)
            le(it.mem, 0x3008, 0x33333333)
            le(it.mem, 0x300C, 0x44444444)
        }
        assertNull(block.halt)
        assertEquals(lanes(0x11111111, 0x22222222), block.getD(0).toRawBits())
        assertEquals(lanes(0x33333333, 0x44444444), block.getD(1).toRawBits())
        assertEquals(0x3000, block.r[1])
    }

    private fun le(mem: Memory, addr: Int, value: Int) {
        mem.write32(addr, value)
    }

    @Test
    fun neonVmovClearsQ8() {
        val cpu = thumb(hw(0xefc0, 0x0050, 0x4770))
        assertNull(cpu.halt)
        assertEquals(0L, cpu.getD(16).toRawBits())
        assertEquals(0L, cpu.getD(17).toRawBits())
        val arm = runArm(word(0xf2c00050.toInt(), 0xe12fff1e.toInt()))
        assertNull(arm.halt)
        assertEquals(0L, arm.getD(16).toRawBits())
        assertEquals(0L, arm.getD(17).toRawBits())
    }

    @Test
    fun neonImmediatePatterns() {
        val one = thumb(hw(0xef80, 0x2051, 0x4770))
        assertNull(one.halt)
        assertEquals(lanes(1, 1), one.getD(2).toRawBits())
        assertEquals(lanes(1, 1), one.getD(3).toRawBits())

        val f1 = thumb(hw(0xef87, 0x0f50, 0x4770))
        assertNull(f1.halt)
        assertEquals(lanes(1f.toRawBits(), 1f.toRawBits()), f1.getD(0).toRawBits())
        val half = thumb(hw(0xef86, 0x0f50, 0x4770))
        assertEquals(lanes(0.5f.toRawBits(), 0.5f.toRawBits()), half.getD(0).toRawBits())
        val two = thumb(hw(0xef80, 0x0f50, 0x4770))
        assertEquals(lanes(2f.toRawBits(), 2f.toRawBits()), two.getD(0).toRawBits())

        val shifted = thumb(hw(0xef80, 0x0251, 0x4770))
        assertEquals(lanes(256, 256), shifted.getD(0).toRawBits())
        val wide = thumb(hw(0xff87, 0x0c5f, 0x4770))
        assertEquals(lanes(0xFFFF, 0xFFFF), wide.getD(0).toRawBits())
        val bytes = thumb(hw(0xff82, 0x0e5b, 0x4770))
        assertEquals(lanes(0xABABABAB.toInt(), 0xABABABAB.toInt()), bytes.getD(0).toRawBits())
        val halfwords = thumb(hw(0xff87, 0x0a5f, 0x4770))
        assertEquals(lanes(0xFF00FF00.toInt(), 0xFF00FF00.toInt()), halfwords.getD(0).toRawBits())

        val mvn = thumb(hw(0xef80, 0x0070, 0x4770))
        assertNull(mvn.halt)
        assertEquals(-1L, mvn.getD(0).toRawBits())
        assertEquals(-1L, mvn.getD(1).toRawBits())
    }

    @Test
    fun neonArithmeticAndLogical() {
        val add = thumb(hw(0xef02, 0x0d44, 0x4770)) {
            it.setD(2, f32(1.5f, 2f))
            it.setD(3, f32(3f, 4f))
            it.setD(4, f32(10f, 20f))
            it.setD(5, f32(30f, 40f))
        }
        assertNull(add.halt)
        assertEquals(f32(11.5f, 22f).toRawBits(), add.getD(0).toRawBits())
        assertEquals(f32(33f, 44f).toRawBits(), add.getD(1).toRawBits())

        val mul = thumb(hw(0xff41, 0x0db2, 0x4770)) {
            it.setD(17, f32(3f, -4f))
            it.setD(18, f32(5f, 0.5f))
        }
        assertNull(mul.halt)
        assertEquals(f32(15f, -2f).toRawBits(), mul.getD(16).toRawBits())

        val iadd = thumb(hw(0xef22, 0x0844, 0x4770)) {
            it.setD(2, Double.fromBits(lanes(0x7FFFFFFF, -1)))
            it.setD(3, Double.fromBits(lanes(1, 2)))
            it.setD(4, Double.fromBits(lanes(1, 1)))
            it.setD(5, Double.fromBits(lanes(3, 4)))
        }
        assertNull(iadd.halt)
        assertEquals(lanes(0x80000000.toInt(), 0), iadd.getD(0).toRawBits())
        assertEquals(lanes(4, 6), iadd.getD(1).toRawBits())

        val moved = thumb(hw(0xef22, 0x0152, 0x4770)) {
            it.setD(2, Double.fromBits(0x1122334455667788L))
            it.setD(3, Double.fromBits(lanes(0xDDEEFF00.toInt(), 0x99AABBCC.toInt())))
        }
        assertNull(moved.halt)
        assertEquals(0x1122334455667788L, moved.getD(0).toRawBits())
        assertEquals(lanes(0xDDEEFF00.toInt(), 0x99AABBCC.toInt()), moved.getD(1).toRawBits())

        val neg = thumb(hw(0xffb9, 0x07c0, 0x4770)) {
            it.setD(0, f32(-1.5f, 2f))
            it.setD(1, f32(0f, -0f))
        }
        assertNull(neg.halt)
        assertEquals(f32(1.5f, -2f).toRawBits(), neg.getD(0).toRawBits())
        assertEquals(f32(-0f, 0f).toRawBits(), neg.getD(1).toRawBits())

        val abs = thumb(hw(0xffb1, 0x0340, 0x4770)) {
            it.setD(0, Double.fromBits(lanes(0x020180FE.toInt(), 0)))
        }
        assertNull(abs.halt)
        assertEquals(lanes(0x02018002, 0), abs.getD(0).toRawBits())

        val cvt = thumb(hw(0xffbb, 0x0742, 0x4770)) {
            it.setD(2, f32(1.9f, -2.2f))
            it.setD(3, f32(3f, -4.7f))
        }
        assertNull(cvt.halt)
        assertEquals(lanes(1, -2), cvt.getD(0).toRawBits())
        assertEquals(lanes(3, -4), cvt.getD(1).toRawBits())
    }

    @Test
    fun neonLoadDupAndShift() {
        val load = thumb(hw(0xf922, 0x2a8f, 0x4770)) {
            it.r[2] = 0x3000
            it.mem.write32(0x3000, 0x11111111)
            it.mem.write32(0x3004, 0x22222222)
            it.mem.write32(0x3008, 0x33333333)
            it.mem.write32(0x300C, 0x44444444)
        }
        assertNull(load.halt)
        assertEquals(lanes(0x11111111, 0x22222222), load.getD(2).toRawBits())
        assertEquals(lanes(0x33333333, 0x44444444), load.getD(3).toRawBits())
        assertEquals(0x3000, load.r[2])

        val writeback = thumb(hw(0xf961, 0x0a8d, 0x4770)) {
            it.r[1] = 0x3000
            it.mem.write32(0x3000, 7)
            it.mem.write32(0x3004, 8)
            it.mem.write32(0x3008, 9)
            it.mem.write32(0x300C, 10)
        }
        assertNull(writeback.halt)
        assertEquals(0x3010, writeback.r[1])
        assertEquals(lanes(7, 8), writeback.getD(16).toRawBits())
        assertEquals(lanes(9, 10), writeback.getD(17).toRawBits())

        val store = thumb(hw(0xf903, 0x4a8f, 0x4770)) {
            it.r[3] = 0x4000
            it.setD(4, Double.fromBits(lanes(7, 8)))
            it.setD(5, Double.fromBits(lanes(9, 10)))
        }
        assertNull(store.halt)
        assertEquals(7, store.mem.read32(0x4000))
        assertEquals(8, store.mem.read32(0x4004))
        assertEquals(9, store.mem.read32(0x4008))
        assertEquals(10, store.mem.read32(0x400C))

        val dup = thumb(hw(0xeea0, 0x1b90, 0x4770)) { it.r[1] = 0xAABBCCDD.toInt() }
        assertNull(dup.halt)
        val piece = 0xAABBCCDD.toLong() and 0xFFFFFFFFL
        assertEquals((piece shl 32) or piece, dup.getD(16).toRawBits())
        assertEquals((piece shl 32) or piece, dup.getD(17).toRawBits())

        val dup8 = thumb(hw(0xeee0, 0x0b10, 0x4770)) { it.r[0] = 0xAB }
        assertEquals(lanes(0xABABABAB.toInt(), 0xABABABAB.toInt()), dup8.getD(0).toRawBits())
        val dup16 = thumb(hw(0xeea0, 0x0b30, 0x4770)) { it.r[0] = 0x1234 }
        assertEquals(lanes(0x12341234, 0x12341234), dup16.getD(0).toRawBits())

        val shr = thumb(hw(0xffbf, 0x0052, 0x4770)) {
            it.setD(2, Double.fromBits(lanes(6, 0x80000000.toInt())))
            it.setD(3, Double.fromBits(lanes(1, 4)))
        }
        assertNull(shr.halt)
        assertEquals(lanes(3, 0x40000000), shr.getD(0).toRawBits())
        assertEquals(lanes(0, 2), shr.getD(1).toRawBits())

        val shl = thumb(hw(0xefa1, 0x0552, 0x4770)) {
            it.setD(2, Double.fromBits(lanes(1, 0x40000000)))
            it.setD(3, Double.fromBits(lanes(-1, 2)))
        }
        assertNull(shl.halt)
        assertEquals(lanes(2, 0x80000000.toInt()), shl.getD(0).toRawBits())
        assertEquals(lanes(-2, 4), shl.getD(1).toRawBits())
    }

    private fun thumb(code: ByteArray, prep: (ArmCpu) -> Unit = {}): ArmCpu {
        val mem = Memory()
        val cpu = ArmCpu(mem)
        mem.writeBytes(0x1000, code)
        cpu.pc = 0x1000
        cpu.thumb = true
        cpu.lr = ArmCpu.SENTINEL
        cpu.r[13] = 0x70000000
        prep(cpu)
        cpu.run(20)
        return cpu
    }

    private fun lanes(lo: Int, hi: Int): Long =
        ((hi.toLong() and 0xFFFFFFFFL) shl 32) or (lo.toLong() and 0xFFFFFFFFL)

    private fun f32(lo: Float, hi: Float): Double = Double.fromBits(lanes(lo.toRawBits(), hi.toRawBits()))

    private fun u32le(file: ByteArray, offset: Int) =
        (file[offset].toInt() and 0xFF) or
            ((file[offset + 1].toInt() and 0xFF) shl 8) or
            ((file[offset + 2].toInt() and 0xFF) shl 16) or
            ((file[offset + 3].toInt() and 0xFF) shl 24)

    private fun le(file: ByteArray, offset: Int, value: Int) {
        file[offset] = value.toByte()
        file[offset + 1] = (value ushr 8).toByte()
        file[offset + 2] = (value ushr 16).toByte()
        file[offset + 3] = (value ushr 24).toByte()
    }

    private fun yellowTop(machine: Machine): Int {
        for (y in 0 until machine.height) {
            for (x in 0 until machine.width) {
                val c = machine.pixels[y * machine.width + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (r > 200 && g > 200 && b < 80) return y
            }
        }
        return -1
    }

    private fun runArm(code: ByteArray, r0: Int = 0, s0: Float = 0f, s1: Float = 0f): ArmCpu =
        run(code, r0, s0, s1, thumb = false)

    private fun armWith(
        code: ByteArray,
        r0: Int = 0,
        r1: Int = 0,
        r2: Int = 0,
        r3: Int = 0
    ): ArmCpu {
        val mem = Memory()
        val cpu = ArmCpu(mem)
        mem.writeBytes(0x1000, code)
        cpu.pc = 0x1000
        cpu.thumb = false
        cpu.lr = ArmCpu.SENTINEL
        cpu.r[0] = r0
        cpu.r[1] = r1
        cpu.r[2] = r2
        cpu.r[3] = r3
        cpu.r[13] = 0x70000000
        cpu.run(100)
        return cpu
    }

    private fun lazyMacho(opcodes: ByteArray): ByteArray {
        val header = 28
        val segment = 56
        val info = 48
        val dataAt = header + segment + info + opcodes.size
        val file = ByteArray(dataAt + 8)
        fun put(at: Int, value: Int) {
            file[at] = value.toByte()
            file[at + 1] = (value ushr 8).toByte()
            file[at + 2] = (value ushr 16).toByte()
            file[at + 3] = (value ushr 24).toByte()
        }
        put(0, 0xFEEDFACE.toInt())
        put(4, 12)
        put(16, 2)
        put(20, segment + info)
        put(header, 1)
        put(header + 4, segment)
        file[header + 8] = '_'.code.toByte()
        file[header + 9] = '_'.code.toByte()
        file[header + 10] = 'D'.code.toByte()
        file[header + 11] = 'A'.code.toByte()
        file[header + 12] = 'T'.code.toByte()
        file[header + 13] = 'A'.code.toByte()
        put(header + 24, 0x8000)
        put(header + 28, 8)
        put(header + 32, dataAt)
        put(header + 36, 8)
        val infoAt = header + segment
        put(infoAt, 0x80000022.toInt())
        put(infoAt + 4, info)
        put(infoAt + 32, infoAt + info)
        put(infoAt + 36, opcodes.size)
        opcodes.copyInto(file, infoAt + info)
        return file
    }

    private fun threadState(pc: Int, cpsr: Int): ByteArray {
        val file = ByteArray(28 + 56 + 84)
        fun put(at: Int, value: Int) {
            file[at] = value.toByte()
            file[at + 1] = (value ushr 8).toByte()
            file[at + 2] = (value ushr 16).toByte()
            file[at + 3] = (value ushr 24).toByte()
        }
        put(0, 0xFEEDFACE.toInt())
        put(4, 12)
        put(16, 2)
        put(20, 56 + 84)
        put(28, 1)
        put(32, 56)
        file[28 + 8] = '_'.code.toByte()
        file[29 + 8] = '_'.code.toByte()
        file[30 + 8] = 'T'.code.toByte()
        file[31 + 8] = 'E'.code.toByte()
        file[32 + 8] = 'X'.code.toByte()
        file[33 + 8] = 'T'.code.toByte()
        put(28 + 24, 0x1000)
        put(28 + 28, file.size)
        put(28 + 36, file.size)
        val thread = 28 + 56
        put(thread, 5)
        put(thread + 4, 84)
        put(thread + 8, 1)
        put(thread + 12, 17)
        put(thread + 16 + 15 * 4, pc)
        put(thread + 16 + 16 * 4, cpsr)
        return file
    }

    private fun run(code: ByteArray, r0: Int = 0, s0: Float = 0f, s1: Float = 0f, thumb: Boolean = true): ArmCpu {
        val mem = Memory()
        val cpu = ArmCpu(mem)
        mem.writeBytes(0x1000, code)
        cpu.pc = 0x1000
        cpu.thumb = thumb
        cpu.lr = ArmCpu.SENTINEL
        cpu.r[0] = r0
        cpu.r[13] = 0x70000000
        cpu.setS(0, s0)
        cpu.setS(1, s1)
        cpu.run(10_000)
        return cpu
    }

    private fun word(vararg words: Int): ByteArray {
        val out = ByteArray(words.size * 4)
        for (i in words.indices) {
            out[i * 4] = (words[i] and 0xFF).toByte()
            out[i * 4 + 1] = ((words[i] ushr 8) and 0xFF).toByte()
            out[i * 4 + 2] = ((words[i] ushr 16) and 0xFF).toByte()
            out[i * 4 + 3] = ((words[i] ushr 24) and 0xFF).toByte()
        }
        return out
    }

    private fun hw(vararg words: Int): ByteArray {
        val out = ByteArray(words.size * 2)
        for (i in words.indices) {
            out[i * 2] = (words[i] and 0xFF).toByte()
            out[i * 2 + 1] = ((words[i] ushr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun hex(text: String): ByteArray {
        val out = ByteArray(text.length / 2)
        for (i in out.indices) out[i] = text.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }
}
