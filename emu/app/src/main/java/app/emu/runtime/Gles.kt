package app.emu.runtime

import app.emu.cpu.Memory

/**
 * Software OpenGL ES 2 subset used by cocos2d-iphone: clear, RGBA textures,
 * vertex arrays, and textured triangles. Enough for a sprite batch to show up.
 */
class Gles(val width: Int, val height: Int) {
    val pixels = IntArray(width * height) { 0xFF000000.toInt() }
    var drew = false
    var batches = 0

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
    private val projection = FloatArray(16).also { loadIdentity(it) }
    private val modelview = FloatArray(16).also { loadIdentity(it) }
    private val matrixStack = ArrayList<FloatArray>()
    private var matrixMode = GL_MODELVIEW
    private var clientArrays = false
    private var posIndex = 0
    private var uvIndex = 1
    private var colorIndex = 2
    private val attribName = HashMap<Int, Int>()
    private var currentColor = floatArrayOf(1f, 1f, 1f, 1f)
    private var texture2d = true
    private var blendOn = true
    private var srcFactor = GL_ONE
    private var dstFactor = GL_ONE_MINUS_SRC_ALPHA
    private var scissorOn = false
    private var scissor = intArrayOf(0, 0, width, height)
    private var viewX = 0
    private var viewY = 0
    private var viewW = width
    private var viewH = height
    private var unpackAlign = 4
    private var activeMvp = mvp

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

    fun texImage(w: Int, h: Int, format: Int, type: Int, mem: Memory, ptr: Int) {
        if (w <= 0 || h <= 0 || w > 2048 || h > 2048) return
        val px = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        if (ptr != 0) upload(px, 0, 0, w, h, w, format, type, mem, ptr)
        textures[boundTex] = Tex(w, h, px)
    }

    fun texSubImage(x: Int, y: Int, w: Int, h: Int, format: Int, type: Int, mem: Memory, ptr: Int) {
        val tex = textures[boundTex] ?: return
        if (ptr == 0 || w <= 0 || h <= 0) return
        upload(tex.px, x, y, w, h, tex.w, format, type, mem, ptr)
    }

    fun pixelStore(align: Int) {
        if (align == 1 || align == 2 || align == 4 || align == 8) unpackAlign = align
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

    fun disableAttrib(index: Int) {
        if (index in attrib.indices) attrib[index].enabled = false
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
        clientArrays = false
        for (i in 0 until 16) mvp[i] = Float.fromBits(mem.read32(ptr + i * 4))
    }

    fun matrixMode(mode: Int) { matrixMode = mode }

    fun loadIdentity() {
        clientArrays = true
        loadIdentity(currentMatrix())
    }

    fun orthof(left: Float, right: Float, bottom: Float, top: Float, near: Float, far: Float) {
        clientArrays = true
        val m = FloatArray(16)
        loadIdentity(m)
        val rl = right - left
        val tb = top - bottom
        val fn = far - near
        if (rl != 0f && tb != 0f && fn != 0f) {
            m[0] = 2f / rl
            m[5] = 2f / tb
            m[10] = -2f / fn
            m[12] = -(right + left) / rl
            m[13] = -(top + bottom) / tb
            m[14] = -(far + near) / fn
        }
        multiply(currentMatrix(), m)
    }

    fun loadMatrix(mem: Memory, ptr: Int) {
        clientArrays = true
        val m = currentMatrix()
        for (i in 0 until 16) m[i] = Float.fromBits(mem.read32(ptr + i * 4))
    }

    fun multMatrix(mem: Memory, ptr: Int) {
        clientArrays = true
        val incoming = FloatArray(16) { i -> Float.fromBits(mem.read32(ptr + i * 4)) }
        multiply(currentMatrix(), incoming)
    }

    fun translate(x: Float, y: Float, z: Float) {
        clientArrays = true
        val m = FloatArray(16)
        loadIdentity(m)
        m[12] = x; m[13] = y; m[14] = z
        multiply(currentMatrix(), m)
    }

    fun scale(x: Float, y: Float, z: Float) {
        clientArrays = true
        val m = FloatArray(16)
        loadIdentity(m)
        m[0] = x; m[5] = y; m[10] = z
        multiply(currentMatrix(), m)
    }

    fun rotate(degrees: Float, x: Float, y: Float, z: Float) {
        clientArrays = true
        var len = kotlin.math.sqrt(x * x + y * y + z * z)
        if (len == 0f) return
        len = 1f / len
        val nx = x * len
        val ny = y * len
        val nz = z * len
        val rad = degrees * (Math.PI.toFloat() / 180f)
        val c = kotlin.math.cos(rad)
        val s = kotlin.math.sin(rad)
        val ic = 1f - c
        val m = FloatArray(16)
        loadIdentity(m)
        m[0] = nx * nx * ic + c
        m[1] = ny * nx * ic + nz * s
        m[2] = nz * nx * ic - ny * s
        m[4] = nx * ny * ic - nz * s
        m[5] = ny * ny * ic + c
        m[6] = nz * ny * ic + nx * s
        m[8] = nx * nz * ic + ny * s
        m[9] = ny * nz * ic - nx * s
        m[10] = nz * nz * ic + c
        multiply(currentMatrix(), m)
    }

    fun pushMatrix() {
        matrixStack.add(currentMatrix().copyOf())
    }

    fun popMatrix() {
        if (matrixStack.isEmpty()) return
        matrixStack.removeAt(matrixStack.lastIndex).copyInto(currentMatrix())
    }

    fun viewport(x: Int, y: Int, w: Int, h: Int) {
        viewX = x; viewY = y; viewW = w.coerceAtLeast(1); viewH = h.coerceAtLeast(1)
    }

    fun scissor(x: Int, y: Int, w: Int, h: Int) {
        scissor[0] = x; scissor[1] = y; scissor[2] = w; scissor[3] = h
    }

    fun enable(cap: Int) {
        when (cap) {
            GL_TEXTURE_2D -> texture2d = true
            GL_BLEND -> blendOn = true
            GL_SCISSOR_TEST -> scissorOn = true
        }
    }

    fun disable(cap: Int) {
        when (cap) {
            GL_TEXTURE_2D -> texture2d = false
            GL_BLEND -> blendOn = false
            GL_SCISSOR_TEST -> scissorOn = false
        }
    }

    fun blendFunc(src: Int, dst: Int) {
        srcFactor = src
        dstFactor = dst
    }

    fun color4f(r: Float, g: Float, b: Float, a: Float) {
        currentColor = floatArrayOf(r, g, b, a)
    }

    fun enableClient(array: Int) {
        clientArrays = true
        when (array) {
            GL_VERTEX_ARRAY -> attrib[posIndex].enabled = true
            GL_TEXTURE_COORD_ARRAY -> attrib[uvIndex].enabled = true
            GL_COLOR_ARRAY -> attrib[colorIndex].enabled = true
        }
    }

    fun disableClient(array: Int) {
        when (array) {
            GL_VERTEX_ARRAY -> attrib[posIndex].enabled = false
            GL_TEXTURE_COORD_ARRAY -> attrib[uvIndex].enabled = false
            GL_COLOR_ARRAY -> attrib[colorIndex].enabled = false
        }
    }

    fun vertexPointer(size: Int, type: Int, stride: Int, pointer: Int) {
        clientArrays = true
        attribPointer(posIndex, size, type, false, stride, pointer)
    }

    fun texCoordPointer(size: Int, type: Int, stride: Int, pointer: Int) {
        clientArrays = true
        attribPointer(uvIndex, size, type, false, stride, pointer)
    }

    fun colorPointer(size: Int, type: Int, stride: Int, pointer: Int) {
        clientArrays = true
        attribPointer(colorIndex, size, type, type == GL_UNSIGNED_BYTE, stride, pointer)
    }

    fun bindAttribName(index: Int, raw: String) {
        val kind = semantic(raw)
        if (kind == 0 || index !in attrib.indices) return
        attribName[index] = kind
        when (kind) {
            SEM_POS -> posIndex = index
            SEM_UV -> uvIndex = index
            SEM_COLOR -> colorIndex = index
        }
    }

    fun attribLocation(raw: String): Int {
        val kind = semantic(raw)
        if (kind == 0) return 0
        attribName.entries.firstOrNull { it.value == kind }?.let { return it.key }
        val index = when (kind) {
            SEM_POS -> 0
            SEM_COLOR -> 1
            else -> 2
        }
        bindAttribName(index, raw)
        return index
    }

    fun modelMatrix(): FloatArray = modelview
    fun projectionMatrix(): FloatArray = projection

    fun drawArrays(mode: Int, first: Int, count: Int, mem: Memory) {
        if (count < 3) return
        batches++
        prepareMvp()
        val verts = (0 until count).map { fetch(it + first, mem) }
        emit(mode, verts)
    }

    fun drawElements(mode: Int, count: Int, type: Int, mem: Memory, indices: Int) {
        if (count < 3) return
        batches++
        prepareMvp()
        val verts = (0 until count).map { i ->
            val index = readIndex(mem, indices, i, type)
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
                val sample = if (!texture2d && clientArrays) 0xFFFFFFFF.toInt() else tex?.sample(u, v) ?: 0xFFFFFFFF.toInt()
                if (scissorOn && !inScissor(x, y)) continue
                val sr = ((sample ushr 16) and 0xFF) / 255f * cr
                val sg = ((sample ushr 8) and 0xFF) / 255f * cg
                val sb = (sample and 0xFF) / 255f * cb
                val sa = ((sample ushr 24) and 0xFF) / 255f * ca
                val dst = pixels[y * width + x]
                val dr = ((dst ushr 16) and 0xFF) / 255f
                val dg = ((dst ushr 8) and 0xFF) / 255f
                val db = (dst and 0xFF) / 255f
                pixels[y * width + x] = blendPixel(sr, sg, sb, sa, dr, dg, db)
            }
        }
    }

    private fun fetch(vertex: Int, mem: Memory): Vert {
        val pos = components(posIndex, vertex, mem, floatArrayOf(0f, 0f, 0f, 1f))
        val uv = components(uvIndex, vertex, mem, floatArrayOf(0f, 0f, 0f, 1f))
        val color = components(colorIndex, vertex, mem, currentColor)
        val clip = transform(pos[0], pos.getOrElse(1) { 0f }, pos.getOrElse(2) { 0f }, pos.getOrElse(3) { 1f })
        val wdiv = if (clip[3] == 0f) 1f else clip[3]
        val ndcX = clip[0] / wdiv
        val ndcY = clip[1] / wdiv
        val top = height - viewY - viewH
        return Vert(
            viewX + (ndcX * 0.5f + 0.5f) * viewW,
            top + (1f - (ndcY * 0.5f + 0.5f)) * viewH,
            uv[0], uv.getOrElse(1) { 0f },
            color[0], color.getOrElse(1) { currentColor[1] }, color.getOrElse(2) { currentColor[2] }, color.getOrElse(3) { currentColor[3] }
        )
    }

    private fun components(index: Int, vertex: Int, mem: Memory, fallback: FloatArray): FloatArray {
        val a = attrib.getOrNull(index) ?: return fallback
        if (!a.enabled) return fallback
        val comp = when (a.type) {
            GL_UNSIGNED_BYTE -> 1
            GL_SHORT, GL_UNSIGNED_SHORT -> 2
            else -> 4
        }
        val stride = if (a.stride == 0) a.size * comp else a.stride
        val base = a.pointer + vertex * stride
        val buf = if (a.buffer != 0) buffers[a.buffer] else null
        val out = FloatArray(4) { if (it < a.size) 0f else fallback.getOrElse(it) { 0f } }
        for (i in 0 until a.size) {
            val at = base + i * comp
            out[i] = when (a.type) {
                GL_UNSIGNED_BYTE -> {
                    val b = if (buf != null) buf.getOrElse(at) { 0 }.toInt() and 0xFF else mem.read8(at)
                    if (a.normalized) b / 255f else b.toFloat()
                }
                GL_SHORT, GL_UNSIGNED_SHORT -> {
                    val raw = read16(buf, mem, at)
                    val signed = if (a.type == GL_SHORT && raw >= 0x8000) raw - 65536 else raw
                    if (a.normalized) signed / 32767f else signed.toFloat()
                }
                else -> Float.fromBits(if (buf != null) readBuf32(buf, at) else mem.read32(at))
            }
        }
        return out
    }

    private fun readIndex(mem: Memory, indices: Int, i: Int, type: Int): Int {
        val size = if (type == GL_UNSIGNED_BYTE) 1 else if (type == GL_UNSIGNED_INT) 4 else 2
        val buf = buffers[elementBuf]
        val at = indices + i * size
        return when (size) {
            1 -> if (buf != null) buf.getOrElse(at) { 0 }.toInt() and 0xFF else mem.read8(at)
            4 -> if (buf != null) readBuf32(buf, at) else mem.read32(at)
            else -> read16(buf, mem, at)
        }
    }

    private fun read16(buf: ByteArray?, mem: Memory, at: Int): Int {
        return if (buf != null) {
            if (at + 1 >= buf.size) 0 else (buf[at].toInt() and 0xFF) or ((buf[at + 1].toInt() and 0xFF) shl 8)
        } else mem.read16(at)
    }

    private fun transform(x: Float, y: Float, z: Float, w: Float): FloatArray {
        val o = FloatArray(4)
        val v = floatArrayOf(x, y, z, w)
        for (row in 0 until 4) {
            var s = 0f
            for (col in 0 until 4) s += activeMvp[col * 4 + row] * v[col]
            o[row] = s
        }
        return o
    }

    private fun prepareMvp() {
        if (!clientArrays) {
            activeMvp = mvp
            return
        }
        val out = FloatArray(16)
        val a = projection
        val b = modelview
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += a[k * 4 + row] * b[col * 4 + k]
                out[col * 4 + row] = s
            }
        }
        activeMvp = out
    }

    private fun currentMatrix(): FloatArray = if (matrixMode == GL_PROJECTION) projection else modelview

    private fun multiply(dst: FloatArray, right: FloatArray) {
        val a = dst.copyOf()
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += a[k * 4 + row] * right[col * 4 + k]
                dst[col * 4 + row] = s
            }
        }
    }

    private fun inScissor(x: Int, y: Int): Boolean {
        val top = height - scissor[1] - scissor[3]
        return x >= scissor[0] && x < scissor[0] + scissor[2] && y >= top && y < top + scissor[3]
    }

    private fun blendPixel(sr: Float, sg: Float, sb: Float, sa: Float, dr: Float, dg: Float, db: Float): Int {
        if (!blendOn) return pack(sr, sg, sb, 1f)
        val s = coeff(srcFactor, sr, sg, sb, sa, dr, dg, db)
        val d = coeff(dstFactor, sr, sg, sb, sa, dr, dg, db)
        return pack(sr * s[0] + dr * d[0], sg * s[1] + dg * d[1], sb * s[2] + db * d[2], 1f)
    }

    private fun coeff(factor: Int, sr: Float, sg: Float, sb: Float, sa: Float, dr: Float, dg: Float, db: Float): FloatArray {
        val inv = 1f - sa
        return when (factor) {
            GL_ZERO -> floatArrayOf(0f, 0f, 0f, 0f)
            GL_ONE -> floatArrayOf(1f, 1f, 1f, 1f)
            GL_SRC_COLOR -> floatArrayOf(sr, sg, sb, sa)
            GL_ONE_MINUS_SRC_COLOR -> floatArrayOf(1f - sr, 1f - sg, 1f - sb, inv)
            GL_DST_COLOR -> floatArrayOf(dr, dg, db, 1f)
            GL_ONE_MINUS_DST_COLOR -> floatArrayOf(1f - dr, 1f - dg, 1f - db, 0f)
            GL_ONE_MINUS_SRC_ALPHA -> floatArrayOf(inv, inv, inv, inv)
            else -> floatArrayOf(sa, sa, sa, sa)
        }
    }

    private fun upload(
        px: IntArray, x: Int, y: Int, w: Int, h: Int, destW: Int,
        format: Int, type: Int, mem: Memory, ptr: Int
    ) {
        val bpp = when {
            type == GL_UNSIGNED_SHORT_5_6_5 || type == GL_UNSIGNED_SHORT_4_4_4_4 || type == GL_UNSIGNED_SHORT_5_5_5_1 -> 2
            format == GL_ALPHA || format == GL_LUMINANCE -> 1
            format == GL_LUMINANCE_ALPHA -> 2
            format == GL_RGB -> 3
            else -> 4
        }
        val stride = (w * bpp + unpackAlign - 1) and (unpackAlign - 1).inv()
        var row = ptr
        for (j in 0 until h) {
            var p = row
            val dy = y + j
            if (dy !in 0 until px.size / destW.coerceAtLeast(1)) {
                row += stride
                continue
            }
            for (i in 0 until w) {
                val dx = x + i
                if (dx in 0 until destW) px[dy * destW + dx] = decodeTexel(format, type, mem, p)
                p += bpp
            }
            row += stride
        }
    }

    private fun decodeTexel(format: Int, type: Int, mem: Memory, p: Int): Int {
        if (type == GL_UNSIGNED_SHORT_5_6_5) {
            val v = mem.read16(p)
            val r = ((v ushr 11) and 31) * 255 / 31
            val g = ((v ushr 5) and 63) * 255 / 63
            val b = (v and 31) * 255 / 31
            return (255 shl 24) or (r shl 16) or (g shl 8) or b
        }
        if (type == GL_UNSIGNED_SHORT_4_4_4_4) {
            val v = mem.read16(p)
            fun n(c: Int) = (c shl 4) or c
            val r = n((v ushr 12) and 15)
            val g = n((v ushr 8) and 15)
            val b = n((v ushr 4) and 15)
            val a = n(v and 15)
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        if (type == GL_UNSIGNED_SHORT_5_5_5_1) {
            val v = mem.read16(p)
            val r = ((v ushr 11) and 31) * 255 / 31
            val g = ((v ushr 6) and 31) * 255 / 31
            val b = ((v ushr 1) and 31) * 255 / 31
            val a = if ((v and 1) != 0) 255 else 0
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        if (format == GL_ALPHA) return (mem.read8(p) shl 24) or 0x00FFFFFF
        val r = mem.read8(p)
        val g = if (format == GL_LUMINANCE) r else mem.read8(p + 1)
        val b = when (format) {
            GL_ALPHA -> 255
            GL_LUMINANCE, GL_LUMINANCE_ALPHA -> r
            GL_RGB, GL_RGBA, GL_BGRA -> if (format == GL_BGRA) mem.read8(p) else mem.read8(p + 2)
            else -> mem.read8(p + 2)
        }
        val a = when (format) {
            GL_RGB, GL_LUMINANCE -> 255
            GL_ALPHA -> r
            GL_LUMINANCE_ALPHA -> mem.read8(p + 1)
            GL_BGRA -> mem.read8(p + 3)
            else -> mem.read8(p + 3)
        }
        val rr = if (format == GL_BGRA) mem.read8(p + 2) else r
        val bb = if (format == GL_ALPHA) 255 else b
        return (a shl 24) or (rr shl 16) or (g shl 8) or bb
    }

    private fun semantic(raw: String): Int {
        val name = raw.lowercase().removePrefix("a_").removePrefix("cc_")
        return when {
            name.contains("position") || name == "pos" || name.contains("vertex") -> SEM_POS
            name.contains("color") || name.contains("colour") -> SEM_COLOR
            name.contains("tex") || name.contains("uv") -> SEM_UV
            else -> 0
        }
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
        const val GL_MODELVIEW = 0x1700
        const val GL_PROJECTION = 0x1701
        const val GL_TEXTURE_2D = 0x0DE1
        const val GL_BLEND = 0x0BE2
        const val GL_SCISSOR_TEST = 0x0C11
        const val GL_VERTEX_ARRAY = 0x8074
        const val GL_COLOR_ARRAY = 0x8076
        const val GL_TEXTURE_COORD_ARRAY = 0x8078
        const val GL_ZERO = 0
        const val GL_ONE = 1
        const val GL_SRC_COLOR = 0x0300
        const val GL_ONE_MINUS_SRC_COLOR = 0x0301
        const val GL_SRC_ALPHA = 0x0302
        const val GL_ONE_MINUS_SRC_ALPHA = 0x0303
        const val GL_DST_COLOR = 0x0306
        const val GL_ONE_MINUS_DST_COLOR = 0x0307
        const val GL_SHORT = 0x1402
        const val GL_UNSIGNED_SHORT = 0x1403
        const val GL_UNSIGNED_INT = 0x1405
        const val GL_RGBA = 0x1908
        const val GL_RGB = 0x1907
        const val GL_ALPHA = 0x1906
        const val GL_LUMINANCE = 0x1909
        const val GL_LUMINANCE_ALPHA = 0x190A
        const val GL_BGRA = 0x80E1
        const val GL_UNSIGNED_SHORT_4_4_4_4 = 0x8033
        const val GL_UNSIGNED_SHORT_5_5_5_1 = 0x8034
        const val GL_UNSIGNED_SHORT_5_6_5 = 0x8363
        private const val SEM_POS = 1
        private const val SEM_UV = 2
        private const val SEM_COLOR = 3
    }
}
