package app.emu.runtime

import app.emu.cpu.Memory

/**
 * Software OpenGL ES 2 subset used by cocos2d-iphone: clear, RGBA textures,
 * vertex arrays, and textured triangles. Enough for a sprite batch to show up.
 */
class Gles(val width: Int, val height: Int) {
    val pixels = IntArray(width * height) { 0xFF000000.toInt() }
    var drew = false

    private var clearR = 0f
    private var clearG = 0f
    private var clearB = 0f
    private var clearA = 1f
    private val textures = HashMap<Int, Tex>()
    private var nextTex = 1
    private var boundTex = 0
    private val buffers = HashMap<Int, ByteArray>()
    private var nextBuf = 1
    private var arrayBuf = 0
    private var elementBuf = 0
    private val attrib = Array(8) { Attrib() }
    private val mvp = FloatArray(16).also { loadIdentity(it) }

    fun clearColor(r: Float, g: Float, b: Float, a: Float) {
        clearR = r; clearG = g; clearB = b; clearA = a
    }

    fun clear(mask: Int) {
        if ((mask and GL_COLOR_BUFFER_BIT) == 0) return
        pixels.fill(pack(clearR, clearG, clearB, clearA))
        drew = true
    }

    fun genTextures(n: Int, mem: Memory, ptr: Int) {
        repeat(n.coerceIn(0, 64)) {
            val id = nextTex++
            textures[id] = Tex(1, 1, intArrayOf(0xFFFFFFFF.toInt()))
            mem.write32(ptr + it * 4, id)
        }
    }

    fun bindTexture(id: Int) { boundTex = id }

    fun texImage(w: Int, h: Int, mem: Memory, ptr: Int) {
        if (w <= 0 || h <= 0 || w > 2048 || h > 2048) return
        val tex = textures.getOrPut(boundTex) { Tex(w, h, IntArray(w * h)) }
        val px = IntArray(w * h)
        var p = ptr
        for (i in px.indices) {
            val r = mem.read8(p); val g = mem.read8(p + 1); val b = mem.read8(p + 2); val a = mem.read8(p + 3)
            px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            p += 4
        }
        textures[boundTex] = Tex(w, h, px)
        tex.w = w
    }

    fun genBuffers(n: Int, mem: Memory, ptr: Int) {
        repeat(n.coerceIn(0, 64)) {
            val id = nextBuf++
            buffers[id] = ByteArray(0)
            mem.write32(ptr + it * 4, id)
        }
    }

    fun bindBuffer(target: Int, id: Int) {
        if (target == GL_ELEMENT_ARRAY_BUFFER) elementBuf = id else arrayBuf = id
    }

    fun bufferData(target: Int, mem: Memory, ptr: Int, size: Int) {
        val id = if (target == GL_ELEMENT_ARRAY_BUFFER) elementBuf else arrayBuf
        if (id == 0 || size <= 0 || size > 8_000_000) return
        buffers[id] = mem.readBytes(ptr, size)
    }

    fun enableAttrib(index: Int) {
        if (index in attrib.indices) attrib[index].enabled = true
    }

    fun attribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, pointer: Int) {
        if (index !in attrib.indices) return
        val a = attrib[index]
        a.enabled = true
        a.size = size.coerceIn(1, 4)
        a.type = type
        a.normalized = normalized
        a.stride = stride
        a.pointer = pointer
        a.buffer = arrayBuf
    }

    fun uniformMatrix(mem: Memory, ptr: Int) {
        for (i in 0 until 16) mvp[i] = Float.fromBits(mem.read32(ptr + i * 4))
    }

    fun drawArrays(mode: Int, first: Int, count: Int, mem: Memory) {
        if (count < 3) return
        val verts = (0 until count).map { fetch(it + first, mem) }
        emit(mode, verts)
    }

    fun drawElements(mode: Int, count: Int, mem: Memory, indices: Int) {
        if (count < 3) return
        val verts = (0 until count).map { i ->
            val index = readIndex(mem, indices, i)
            fetch(index, mem)
        }
        emit(mode, verts)
    }

    fun copyTo(dest: IntArray) {
        if (!drew || dest.size < pixels.size) return
        pixels.copyInto(dest)
    }

    private fun emit(mode: Int, verts: List<Vert>) {
        when (mode) {
            GL_TRIANGLES -> {
                var i = 0
                while (i + 2 < verts.size) {
                    triangle(verts[i], verts[i + 1], verts[i + 2]); i += 3
                }
            }
            GL_TRIANGLE_STRIP -> {
                for (i in 0 until verts.size - 2) triangle(verts[i], verts[i + 1], verts[i + 2])
            }
            GL_TRIANGLE_FAN -> {
                for (i in 1 until verts.size - 1) triangle(verts[0], verts[i], verts[i + 1])
            }
        }
        drew = true
    }

    private fun triangle(a: Vert, b: Vert, c: Vert) {
        val minX = kotlin.math.floor(minOf(a.x, b.x, c.x).toDouble()).toInt().coerceIn(0, width - 1)
        val maxX = kotlin.math.ceil(maxOf(a.x, b.x, c.x).toDouble()).toInt().coerceIn(0, width - 1)
        val minY = kotlin.math.floor(minOf(a.y, b.y, c.y).toDouble()).toInt().coerceIn(0, height - 1)
        val maxY = kotlin.math.ceil(maxOf(a.y, b.y, c.y).toDouble()).toInt().coerceIn(0, height - 1)
        val area = edge(a, b, c)
        if (area == 0f) return
        val tex = textures[boundTex]
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                val p = Vert(x + 0.5f, y + 0.5f, 0f, 0f, 1f, 1f, 1f, 1f)
                val w0 = edge(b, c, p) / area
                val w1 = edge(c, a, p) / area
                val w2 = edge(a, b, p) / area
                if (w0 < 0f || w1 < 0f || w2 < 0f) continue
                val u = a.u * w0 + b.u * w1 + c.u * w2
                val v = a.v * w0 + b.v * w1 + c.v * w2
                val cr = a.r * w0 + b.r * w1 + c.r * w2
                val cg = a.g * w0 + b.g * w1 + c.g * w2
                val cb = a.b * w0 + b.b * w1 + c.b * w2
                val ca = a.a * w0 + b.a * w1 + c.a * w2
                val sample = tex?.sample(u, v) ?: 0xFFFFFFFF.toInt()
                val sr = ((sample ushr 16) and 0xFF) / 255f * cr
                val sg = ((sample ushr 8) and 0xFF) / 255f * cg
                val sb = (sample and 0xFF) / 255f * cb
                val sa = ((sample ushr 24) and 0xFF) / 255f * ca
                val dst = pixels[y * width + x]
                val dr = ((dst ushr 16) and 0xFF) / 255f
                val dg = ((dst ushr 8) and 0xFF) / 255f
                val db = (dst and 0xFF) / 255f
                val inv = 1f - sa
                pixels[y * width + x] = pack(sr + dr * inv, sg + dg * inv, sb + db * inv, 1f)
            }
        }
    }

    private fun fetch(vertex: Int, mem: Memory): Vert {
        val pos = components(0, vertex, mem, floatArrayOf(0f, 0f, 0f, 1f))
        val uv = components(1, vertex, mem, floatArrayOf(0f, 0f, 0f, 1f))
        val color = components(2, vertex, mem, floatArrayOf(1f, 1f, 1f, 1f))
        val clip = transform(pos[0], pos.getOrElse(1) { 0f }, pos.getOrElse(2) { 0f }, pos.getOrElse(3) { 1f })
        val w = if (clip[3] == 0f) 1f else clip[3]
        val ndcX = clip[0] / w
        val ndcY = clip[1] / w
        return Vert(
            (ndcX * 0.5f + 0.5f) * width,
            (1f - (ndcY * 0.5f + 0.5f)) * height,
            uv[0], uv.getOrElse(1) { 0f },
            color[0], color.getOrElse(1) { 1f }, color.getOrElse(2) { 1f }, color.getOrElse(3) { 1f }
        )
    }

    private fun components(index: Int, vertex: Int, mem: Memory, fallback: FloatArray): FloatArray {
        val a = attrib.getOrNull(index) ?: return fallback
        if (!a.enabled) return fallback
        val comp = if (a.type == GL_UNSIGNED_BYTE) 1 else 4
        val stride = if (a.stride == 0) a.size * comp else a.stride
        val base = a.pointer + vertex * stride
        val buf = if (a.buffer != 0) buffers[a.buffer] else null
        val out = FloatArray(4) { if (it < a.size) 0f else fallback.getOrElse(it) { 0f } }
        for (i in 0 until a.size) {
            val at = base + i * comp
            out[i] = if (a.type == GL_UNSIGNED_BYTE) {
                val b = if (buf != null) buf.getOrElse(at) { 0 }.toInt() and 0xFF else mem.read8(at)
                if (a.normalized) b / 255f else b.toFloat()
            } else {
                val bits = if (buf != null) readBuf32(buf, at) else mem.read32(at)
                Float.fromBits(bits)
            }
        }
        return out
    }

    private fun readIndex(mem: Memory, indices: Int, i: Int): Int {
        val buf = buffers[elementBuf]
        val at = if (elementBuf != 0) indices + i * 2 else indices + i * 2
        return if (buf != null) {
            val o = at
            if (o + 1 >= buf.size) 0 else (buf[o].toInt() and 0xFF) or ((buf[o + 1].toInt() and 0xFF) shl 8)
        } else mem.read16(at)
    }

    private fun transform(x: Float, y: Float, z: Float, w: Float): FloatArray {
        val o = FloatArray(4)
        val v = floatArrayOf(x, y, z, w)
        for (row in 0 until 4) {
            var s = 0f
            for (col in 0 until 4) s += mvp[col * 4 + row] * v[col]
            o[row] = s
        }
        return o
    }

    private fun edge(p: Vert, q: Vert, r: Vert) = (r.x - p.x) * (q.y - p.y) - (r.y - p.y) * (q.x - p.x)

    private fun pack(r: Float, g: Float, b: Float, a: Float): Int {
        fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f).toInt()
        return (c(a) shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    private fun loadIdentity(m: FloatArray) {
        m.fill(0f); m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f
    }

    private fun readBuf32(buf: ByteArray, at: Int): Int {
        if (at + 3 >= buf.size) return 0
        return (buf[at].toInt() and 0xFF) or
            ((buf[at + 1].toInt() and 0xFF) shl 8) or
            ((buf[at + 2].toInt() and 0xFF) shl 16) or
            ((buf[at + 3].toInt() and 0xFF) shl 24)
    }

    private class Tex(var w: Int, var h: Int, val px: IntArray) {
        fun sample(u: Float, v: Float): Int {
            val x = (u.coerceIn(0f, 1f) * (w - 1)).toInt().coerceIn(0, w - 1)
            val y = (v.coerceIn(0f, 1f) * (h - 1)).toInt().coerceIn(0, h - 1)
            return px[y * w + x]
        }
    }

    private class Attrib {
        var enabled = false
        var size = 4
        var type = GL_FLOAT
        var normalized = false
        var stride = 0
        var pointer = 0
        var buffer = 0
    }

    private class Vert(
        val x: Float, val y: Float, val u: Float, val v: Float,
        val r: Float, val g: Float, val b: Float, val a: Float
    )

    companion object {
        const val GL_TRIANGLES = 4
        const val GL_TRIANGLE_STRIP = 5
        const val GL_TRIANGLE_FAN = 6
        const val GL_UNSIGNED_BYTE = 0x1401
        const val GL_FLOAT = 0x1406
        const val GL_ELEMENT_ARRAY_BUFFER = 0x8893
        const val GL_COLOR_BUFFER_BIT = 0x4000
        const val GL_FRAMEBUFFER_COMPLETE = 0x8CD5
    }
}
