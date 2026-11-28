package app.emu.ipa

/** XML and binary property lists used by Info.plist inside an IPA. */
object Plist {
    fun parse(bytes: ByteArray): Any? {
        if (bytes.size >= 8 && bytes.copyOfRange(0, 8).decodeToString() == "bplist00") {
            return parseBinary(bytes)
        }
        return parseXml(bytes.decodeToString())
    }

    fun parseXml(text: String): Any? {
        val body = text.substringAfter("<plist", "").substringAfter(">", "")
            .substringBeforeLast("</plist>")
        if (body.isEmpty() && !text.contains("<plist")) return null
        val source = if (text.contains("<plist")) body else text
        return readXml(source.trim(), intArrayOf(0))
    }

    private fun readXml(s: String, i: IntArray): Any? {
        skipWs(s, i)
        if (i[0] >= s.length || s[i[0]] != '<') return null
        val tag = tagName(s, i)
        if (tag.startsWith("/")) return null
        if (tag.endsWith("/")) return emptyValue(tag.removeSuffix("/").trim())
        val inner = takeUntil(s, i, "</$tag>")
        return when (tag) {
            "dict" -> readDict(inner)
            "array" -> readArray(inner)
            "string" -> decodeXml(inner)
            "integer" -> inner.trim().toLongOrNull() ?: 0L
            "real" -> inner.trim().toDoubleOrNull() ?: 0.0
            "true" -> true
            "false" -> false
            "data" -> androidBase64(inner.trim())
            "date" -> inner.trim()
            else -> inner
        }
    }

    private fun emptyValue(tag: String): Any? = when (tag) {
        "true" -> true
        "false" -> false
        "dict" -> emptyMap<String, Any?>()
        "array" -> emptyList<Any?>()
        "string" -> ""
        else -> null
    }

    private fun readDict(inner: String): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        val i = intArrayOf(0)
        while (true) {
            skipWs(inner, i)
            if (i[0] >= inner.length) break
            if (!inner.startsWith("<key>", i[0])) break
            i[0] += 5
            val key = decodeXml(takeUntil(inner, i, "</key>"))
            val value = readXml(inner, i)
            out[key] = value
        }
        return out
    }

    private fun readArray(inner: String): List<Any?> {
        val out = mutableListOf<Any?>()
        val i = intArrayOf(0)
        while (true) {
            skipWs(inner, i)
            if (i[0] >= inner.length) break
            out.add(readXml(inner, i))
        }
        return out
    }

    private fun tagName(s: String, i: IntArray): String {
        i[0]++ // <
        val start = i[0]
        while (i[0] < s.length && s[i[0]] != '>') i[0]++
        val raw = s.substring(start, i[0])
        if (i[0] < s.length) i[0]++
        return raw.substringBefore(" ").trim()
    }

    private fun takeUntil(s: String, i: IntArray, end: String): String {
        val at = s.indexOf(end, i[0])
        if (at < 0) {
            val rest = s.substring(i[0])
            i[0] = s.length
            return rest
        }
        val part = s.substring(i[0], at)
        i[0] = at + end.length
        return part
    }

    private fun skipWs(s: String, i: IntArray) {
        while (i[0] < s.length && s[i[0]].isWhitespace()) i[0]++
    }

    private fun decodeXml(s: String): String = s
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")

    private fun androidBase64(text: String): ByteArray {
        val clean = text.filter { !it.isWhitespace() }
        return java.util.Base64.getDecoder().decode(clean)
    }

    private fun parseBinary(bytes: ByteArray): Any? {
        val trailer = bytes.size - 32
        val offsetSize = bytes[trailer + 6].toInt() and 0xFF
        val refSize = bytes[trailer + 7].toInt() and 0xFF
        val count = readBE(bytes, trailer + 8, 8).toInt()
        val top = readBE(bytes, trailer + 16, 8).toInt()
        val table = readBE(bytes, trailer + 24, 8).toInt()
        fun offsetOf(index: Int): Int = readBE(bytes, table + index * offsetSize, offsetSize).toInt()
        fun readObject(index: Int): Any? = readBin(bytes, offsetOf(index), refSize, ::offsetOf)
        return readObject(top)
    }

    private fun readBin(
        bytes: ByteArray,
        offset: Int,
        refSize: Int,
        offsetOf: (Int) -> Int
    ): Any? {
        val marker = bytes[offset].toInt() and 0xFF
        val type = marker ushr 4
        var length = marker and 0xF
        var cursor = offset + 1
        if (length == 0xF && type != 0) {
            val sizeMarker = bytes[cursor].toInt() and 0xFF
            val sizeLen = 1 shl (sizeMarker and 0xF)
            cursor++
            length = readBE(bytes, cursor, sizeLen).toInt()
            cursor += sizeLen
        }
        return when (type) {
            0x0 -> when (marker) {
                0x08 -> false
                0x09 -> true
                else -> null
            }
            0x1 -> readBE(bytes, cursor, length.coerceAtLeast(1)).let { signedBits(it, length.coerceAtLeast(1)) }
            0x2 -> readBE(bytes, cursor, length.coerceAtLeast(1)).toDouble()
            0x3 -> readBE(bytes, cursor, length.coerceAtLeast(1))
            0x4 -> bytes.copyOfRange(cursor, cursor + length)
            0x5 -> bytes.copyOfRange(cursor, cursor + length).toString(Charsets.US_ASCII)
            0x6 -> bytes.copyOfRange(cursor, cursor + length * 2).toString(Charsets.UTF_16BE)
            0xA, 0xC -> {
                val refs = IntArray(length) {
                    readBE(bytes, cursor + it * refSize, refSize).toInt()
                }
                refs.map { readBin(bytes, offsetOf(it), refSize, offsetOf) }
            }
            0xD -> {
                val keys = IntArray(length) { readBE(bytes, cursor + it * refSize, refSize).toInt() }
                val vals = IntArray(length) {
                    readBE(bytes, cursor + (length + it) * refSize, refSize).toInt()
                }
                val map = linkedMapOf<String, Any?>()
                for (n in 0 until length) {
                    val k = readBin(bytes, offsetOf(keys[n]), refSize, offsetOf).toString()
                    map[k] = readBin(bytes, offsetOf(vals[n]), refSize, offsetOf)
                }
                map
            }
            else -> null
        }
    }

    private fun signedBits(value: Long, size: Int): Long {
        val bits = size * 8
        if (bits in 1..63 && (value shr (bits - 1)) and 1L == 1L) {
            return value or (-1L shl bits)
        }
        return value
    }

    private fun readBE(bytes: ByteArray, offset: Int, size: Int): Long {
        var v = 0L
        for (i in 0 until size) v = (v shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return v
    }
}

@Suppress("UNCHECKED_CAST")
fun Any?.asPlistDict(): Map<String, Any?> = this as? Map<String, Any?> ?: emptyMap()

fun Map<String, Any?>.plistString(key: String): String? = this[key] as? String
