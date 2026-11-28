package app.emu.ipa

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

data class Raster(val w: Int, val h: Int, val argb: IntArray)

/** Just enough PNG for IPA icons and UIImage. Handles non-interlaced 8-bit images. */
object Png {
    fun decode(bytes: ByteArray): Raster? {
        if (bytes.size < 8 || bytes[0] != 0x89.toByte()) return null
        var i = 8
        var w = 0
        var h = 0
        var bitDepth = 8
        var colorType = 6
        var interlace = 0
        var cgbi = false
        val idat = ByteArrayOutputStream()
        var palette: IntArray? = null
        while (i + 8 <= bytes.size) {
            val len = readBE(bytes, i)
            val type = bytes.copyOfRange(i + 4, i + 8).decodeToString()
            val start = i + 8
            if (start + len > bytes.size) return null
            when (type) {
                "IHDR" -> {
                    w = readBE(bytes, start)
                    h = readBE(bytes, start + 4)
                    bitDepth = bytes[start + 8].toInt() and 0xFF
                    colorType = bytes[start + 9].toInt() and 0xFF
                    interlace = bytes[start + 12].toInt() and 0xFF
                }
                "CgBI" -> cgbi = true
                "PLTE" -> {
                    palette = IntArray(len / 3)
                    for (p in palette.indices) {
                        val o = start + p * 3
                        palette[p] = (0xFF shl 24) or
                            ((bytes[o].toInt() and 0xFF) shl 16) or
                            ((bytes[o + 1].toInt() and 0xFF) shl 8) or
                            (bytes[o + 2].toInt() and 0xFF)
                    }
                }
                "IDAT" -> idat.write(bytes, start, len)
                "IEND" -> i = bytes.size
            }
            i = start + len + 4
        }
        if (w <= 0 || h <= 0 || bitDepth != 8 || interlace != 0) return null
        val bpp = when (colorType) {
            0 -> 1
            2 -> 3
            3 -> 1
            6 -> 4
            else -> return null
        }
        val inflated = try {
            val inf = Inflater()
            inf.setInput(idat.toByteArray())
            val out = ByteArray(h * (1 + w * bpp) + 64)
            val n = inf.inflate(out)
            inf.end()
            out.copyOf(n)
        } catch (_: Exception) {
            return null
        }
        if (inflated.size < h) return null
        val raw = unfilter(inflated, h, w * bpp, bpp)
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w * bpp
            for (x in 0 until w) {
                val o = row + x * bpp
                pixels[y * w + x] = when (colorType) {
                    6 -> {
                        val r = raw[o].toInt() and 0xFF
                        val g = raw[o + 1].toInt() and 0xFF
                        val b = raw[o + 2].toInt() and 0xFF
                        val a = raw[o + 3].toInt() and 0xFF
                        if (cgbi) (a shl 24) or (b shl 16) or (g shl 8) or r
                        else (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    2 -> {
                        val r = raw[o].toInt() and 0xFF
                        val g = raw[o + 1].toInt() and 0xFF
                        val b = raw[o + 2].toInt() and 0xFF
                        if (cgbi) (0xFF shl 24) or (b shl 16) or (g shl 8) or r
                        else (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                    0 -> {
                        val g = raw[o].toInt() and 0xFF
                        (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                    }
                    else -> palette?.getOrNull(raw[o].toInt() and 0xFF) ?: 0
                }
            }
        }
        return Raster(w, h, pixels)
    }

    fun encode(w: Int, h: Int, argb: IntArray): ByteArray {
        val raw = ByteArray(h * (1 + w * 4))
        var o = 0
        for (y in 0 until h) {
            raw[o++] = 0
            for (x in 0 until w) {
                val c = argb[y * w + x]
                raw[o++] = ((c ushr 16) and 0xFF).toByte()
                raw[o++] = ((c ushr 8) and 0xFF).toByte()
                raw[o++] = (c and 0xFF).toByte()
                raw[o++] = ((c ushr 24) and 0xFF).toByte()
            }
        }
        val def = Deflater()
        def.setInput(raw)
        def.finish()
        val comp = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!def.finished()) {
            val n = def.deflate(buf)
            comp.write(buf, 0, n)
        }
        def.end()
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteArray(13)
        writeBE(ihdr, 0, w)
        writeBE(ihdr, 4, h)
        ihdr[8] = 8
        ihdr[9] = 6
        out.write(chunk("IHDR", ihdr))
        out.write(chunk("IDAT", comp.toByteArray()))
        out.write(chunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    private fun unfilter(data: ByteArray, h: Int, stride: Int, bpp: Int): ByteArray {
        val out = ByteArray(h * stride)
        var src = 0
        for (y in 0 until h) {
            if (src >= data.size) break
            val filter = data[src].toInt() and 0xFF
            src++
            val row = y * stride
            val prev = if (y == 0) -1 else (y - 1) * stride
            for (x in 0 until stride) {
                if (src >= data.size) break
                val raw = data[src].toInt() and 0xFF
                src++
                val left = if (x >= bpp) out[row + x - bpp].toInt() and 0xFF else 0
                val up = if (prev >= 0) out[prev + x].toInt() and 0xFF else 0
                val ul = if (prev >= 0 && x >= bpp) out[prev + x - bpp].toInt() and 0xFF else 0
                val value = when (filter) {
                    1 -> raw + left
                    2 -> raw + up
                    3 -> raw + ((left + up) / 2)
                    4 -> raw + paeth(left, up, ul)
                    else -> raw
                }
                out[row + x] = value.toByte()
            }
        }
        return out
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArray(12 + data.size)
        writeBE(out, 0, data.size)
        type.encodeToByteArray().copyInto(out, 4)
        data.copyInto(out, 8)
        val crc = CRC32()
        crc.update(out, 4, 4 + data.size)
        writeBE(out, 8 + data.size, crc.value.toInt())
        return out
    }

    private fun readBE(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun writeBE(b: ByteArray, o: Int, v: Int) {
        b[o] = (v ushr 24).toByte()
        b[o + 1] = (v ushr 16).toByte()
        b[o + 2] = (v ushr 8).toByte()
        b[o + 3] = v.toByte()
    }
}
