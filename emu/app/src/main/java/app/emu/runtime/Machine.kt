package app.emu.runtime

import app.emu.cpu.ArmCpu
import app.emu.cpu.Memory
import app.emu.ipa.IpaContents
import app.emu.ipa.MachO
import app.emu.ipa.Png

/**
 * 32-bit early-iOS runtime: Thumb interpreter, Objective-C dispatch, UIKit,
 * and a software OpenGL ES 1.1 / 2.0 rasterizer for cocos2d sprite batches.
 * It does not decrypt FairPlay.
 */
class Machine(val ipa: IpaContents) {
    val mem = Memory()
    val cpu = ArmCpu(mem)
    val width = 320
    val height = 480
    val pixels = IntArray(width * height) { 0xFF000000.toInt() }
    val gles = Gles(width, height)
    val log = StringBuilder()

    var status = ""
    var running = false
    var usedOpenGL = false
    var encrypted = false
    var frameworks: List<String> = emptyList()

    private val guest = HashMap<Int, GuestClass>()
    private val objs = HashMap<Int, Int>()
    private val views = HashMap<Int, ViewState>()
    private val colors = HashMap<Int, Int>()
    private val strings = HashMap<Int, String>()
    private val images = HashMap<Int, RasterRef>()
    private val lists = HashMap<Int, MutableList<Int>>()
    private val dicts = HashMap<Int, MutableMap<String, Int>>()
    private val numbers = HashMap<Int, Int>()
    private val links = mutableListOf<Link>()
    private val timers = mutableListOf<Timer>()
    private val prefs = HashMap<String, String>()
    private val selCache = HashMap<String, Int>()
    private val missed = HashSet<String>()
    private val initialized = HashSet<Int>()
    private val parsing = HashSet<Int>()
    private val files = HashMap<Int, GuestFile>()
    private val blobs = HashMap<Int, ByteArray>()
    private var nextFile = 1
    private val dynNames = HashMap<String, Int>()
    private val dynId = HashMap<Int, String>()
    private var nextObj = 1
    private var nextDyn = 64
    private var heap = 0x81000000.toInt()
    private var selHeap = 0x82000000.toInt()
    private var keyWindow = 0
    private var appDelegate = 0
    private var uiApp = 0
    private val guestOrder = mutableListOf<Int>()
    private val singletons = HashMap<Int, Int>()
    private var touchX = 0f
    private var touchY = 0f
    private var touchPhase = 0
    private var touchSet = 0
    private var touchObj = 0
    private var touchView = 0
    private var nextGlName = 1
    private var noteCenter = 0
    private val observers = mutableListOf<Observer>()
    private val roots = HashMap<Int, Int>()
    private val appeared = HashSet<Int>()
    private val contexts = HashMap<Int, BitmapContext>()
    private var nextCtx = 1
    private val props = HashMap<Int, MutableMap<String, Int>>()
    private var nsNull = 0
    private val shaderOk = HashSet<Int>()
    private val programOk = HashSet<Int>()

    private val superOf = hashMapOf(
        Ids.UIWindow to Ids.UIView,
        Ids.UIImageView to Ids.UIView,
        Ids.UILabel to Ids.UIView,
        Ids.UIView to Ids.UIResponder,
        Ids.UIApplication to Ids.UIResponder,
        Ids.UIResponder to Ids.NSObject,
        Ids.UIColor to Ids.NSObject,
        Ids.UIImage to Ids.NSObject,
        Ids.UIScreen to Ids.NSObject,
        Ids.NSString to Ids.NSObject,
        Ids.NSTimer to Ids.NSObject,
        Ids.CADisplayLink to Ids.NSObject,
        Ids.NSRunLoop to Ids.NSObject,
        Ids.NSBundle to Ids.NSObject,
        Ids.NSMutableArray to Ids.NSArray,
        Ids.NSArray to Ids.NSObject,
        Ids.NSMutableDictionary to Ids.NSDictionary,
        Ids.NSDictionary to Ids.NSObject,
        Ids.NSNumber to Ids.NSObject,
        Ids.NSFileManager to Ids.NSObject,
        Ids.UIFont to Ids.NSObject,
        Ids.CALayer to Ids.NSObject,
        Ids.NSUserDefaults to Ids.NSObject,
        Ids.NSSet to Ids.NSObject,
        Ids.NSData to Ids.NSObject,
        Ids.EAGLContext to Ids.NSObject,
        Ids.CAEAGLLayer to Ids.CALayer,
        Ids.UITouch to Ids.NSObject,
        Ids.UIViewController to Ids.UIResponder,
        Ids.UINavigationController to Ids.UIViewController,
        Ids.NSNotificationCenter to Ids.NSObject,
        Ids.NSNull to Ids.NSObject,
        Ids.NSMutableString to Ids.NSString,
        Ids.NSObject to 0
    )

    private val classByName = hashMapOf(
        "NSObject" to Ids.NSObject,
        "UIResponder" to Ids.UIResponder,
        "UIView" to Ids.UIView,
        "UIWindow" to Ids.UIWindow,
        "UIImageView" to Ids.UIImageView,
        "UILabel" to Ids.UILabel,
        "UIColor" to Ids.UIColor,
        "UIImage" to Ids.UIImage,
        "UIScreen" to Ids.UIScreen,
        "UIApplication" to Ids.UIApplication,
        "NSString" to Ids.NSString,
        "NSTimer" to Ids.NSTimer,
        "CADisplayLink" to Ids.CADisplayLink,
        "NSRunLoop" to Ids.NSRunLoop,
        "NSBundle" to Ids.NSBundle,
        "NSArray" to Ids.NSArray,
        "NSMutableArray" to Ids.NSMutableArray,
        "NSDictionary" to Ids.NSDictionary,
        "NSMutableDictionary" to Ids.NSMutableDictionary,
        "NSNumber" to Ids.NSNumber,
        "NSFileManager" to Ids.NSFileManager,
        "UIFont" to Ids.UIFont,
        "CALayer" to Ids.CALayer,
        "NSUserDefaults" to Ids.NSUserDefaults,
        "NSSet" to Ids.NSSet,
        "NSData" to Ids.NSData,
        "EAGLContext" to Ids.EAGLContext,
        "CAEAGLLayer" to Ids.CAEAGLLayer,
        "UITouch" to Ids.UITouch,
        "UIViewController" to Ids.UIViewController,
        "UINavigationController" to Ids.UINavigationController,
        "NSNotificationCenter" to Ids.NSNotificationCenter,
        "NSNull" to Ids.NSNull,
        "NSMutableString" to Ids.NSMutableString
    )

    private var nextHostClass = 0xE1001000.toInt()

    private val instanceMethods = HashMap<Int, MutableMap<String, () -> Unit>>()
    private val classMethods = HashMap<Int, MutableMap<String, () -> Unit>>()

    init {
        mem.write32(0xE4000000.toInt(), 0x8BADF00D.toInt())
        cpu.onHook = { onHook(it) }
        uiApp = allocHost(Ids.UIApplication)
        registerMethods()
    }

    fun boot() {
        val exe = ipa.files[ipa.appDir + ipa.executableName]
        if (exe == null) {
            status = "IPA is missing ${ipa.executableName}"
            return
        }
        val image = try {
            MachO.load(exe, mem, ::resolve)
        } catch (e: Exception) {
            status = "Could not read the Mach-O: ${e.message}"
            return
        }
        frameworks = image.dylibs.map { it.substringAfterLast("/") }
        encrypted = image.encrypted
        if (image.encrypted) {
            status = "FairPlay encrypted. emu does not decrypt App Store IPAs, so this screen stays black. Emu Bird in the library does play."
            return
        }
        if (image.arch == "arm64" || image.entry == 0) {
            status = "This IPA is not a 32-bit ARM app. emu runs early iPhone and iPod touch binaries."
            return
        }
        if (frameworks.any { it.contains("OpenGLES") || it.contains("GLKit") || it.contains("OpenGL") }) {
            usedOpenGL = true
        }
        imageSections = image.sections
        parseObjC(image)
        parseCategories(image)
        lazyBind = image.lazyBind
        segVm = image.segmentVmaddrs
        cpu.r[13] = 0x70000000
        cpu.lr = ArmCpu.SENTINEL
        callLoads()
        cpu.branchTo(image.entry)
        cpu.run(8_000_000, haltOnCap = false)
        running = cpu.halt == null
        presentFrame()
        refreshStatus()
    }

    /** One slice of the run loop. Returns true when the slice finished a frame. */
    fun tick(): Boolean {
        synchronized(this) {
            if (!running) return true
            if (cpu.halt != null) {
                running = false
                presentFrame()
                refreshStatus()
                return true
            }
            if (cpu.pc != ArmCpu.SENTINEL) cpu.run(slice, haltOnCap = false)
            if (cpu.halt == null && cpu.pc == ArmCpu.SENTINEL) {
                if (stage < 2) advanceLaunch()
                if (cpu.pc == ArmCpu.SENTINEL) {
                    if (!loopArmed) {
                        loopArmed = true
                        if (links.none { it.active }) phoneRunLoop()
                    }
                    activateDrawLink()
                    serviceTimers()
                    val link = links.firstOrNull { it.active }
                    if (link != null) beginFrame(link)
                }
            }
            if (cpu.halt != null) running = false
            presentFrame()
            refreshStatus()
            return !running || cpu.pc == ArmCpu.SENTINEL
        }
    }

    fun copyPixels(dest: IntArray) {
        synchronized(this) { pixels.copyInto(dest, 0, 0, minOf(dest.size, pixels.size)) }
    }

    fun touchDown(x: Int, y: Int) = synchronized(this) { deliverTouch(x, y, "touchesBegan:withEvent:", 0) }

    fun touchMove(x: Int, y: Int) = synchronized(this) { deliverTouch(x, y, "touchesMoved:withEvent:", 1) }

    fun touchUp(x: Int, y: Int) = synchronized(this) { deliverTouch(x, y, "touchesEnded:withEvent:", 3) }

    private fun deliverTouch(x: Int, y: Int, name: String, phase: Int) {
        if (!running) return
        touchX = x.coerceIn(0, width).toFloat()
        touchY = y.coerceIn(0, height).toFloat()
        touchPhase = phase
        val target = guestOrder.lastOrNull { obj ->
            val isa = mem.read32(obj)
            guest[isa]?.methods?.containsKey(name) == true
        } ?: appDelegate.takeIf { del ->
            val isa = if (isHostObj(del)) objs[del] ?: 0 else mem.read32(del)
            guest[isa]?.methods?.containsKey(name) == true
        } ?: return
        touchView = target
        ensureTouch()
        val imp = lookup(target, name) ?: return
        if (imp is GuestImp) callGuest(imp.addr, target, sel(name), touchSet, 0)
    }

    private fun invoke(target: Int, name: String, arg: Int = 0) {
        val found = lookup(target, name) ?: if (name == "drawView:" || name == "start" || name == "setup") {
            recoverImp(name).takeIf { it != 0 }?.let { GuestImp(it) }
        } else null
        when (val imp = found) {
            is GuestImp -> callGuest(imp.addr, target, sel(name), arg, 0)
            is HostImp -> {
                cpu.r[0] = target
                cpu.r[1] = sel(name)
                cpu.r[2] = arg
                imp.fn()
            }
            null -> Unit
        }
    }

    private fun onHook(id: Int) {
        when (id) {
            Hook.MSG_SEND -> deliver(false, 0)
            Hook.MSG_SEND_STRET -> deliver(true, 0)
            Hook.MSG_SEND_SUPER -> deliver(false, 1)
            Hook.MSG_SEND_SUPER2 -> deliver(false, 2)
            Hook.MSG_SEND_SUPER_STRET -> deliver(true, 1)
            Hook.MSG_SEND_SUPER2_STRET -> deliver(true, 2)
            Hook.STORE_STRONG -> {
                mem.write32(cpu.r[0], cpu.r[1]); cpu.returnToCaller()
            }
            Hook.RETAIN, Hook.AUTORELEASE, Hook.RETAIN_AUTO, Hook.AUTO_RETURN -> cpu.returnToCaller()
            Hook.RELEASE -> cpu.returnToCaller()
            Hook.UI_APP_MAIN -> uiApplicationMain()
            Hook.MALLOC -> heapAlloc(cpu.r[0], false)
            Hook.CALLOC -> heapAlloc(cpu.r[0] * cpu.r[1].coerceAtLeast(1), true)
            Hook.FREE -> cpu.returnToCaller()
            Hook.MEMCPY, Hook.MEMMOVE -> {
                val d = cpu.r[0]; val s = cpu.r[1]; val n = cpu.r[2].coerceAtLeast(0)
                for (i in 0 until n) mem.write8(d + i, mem.read8(s + i))
                cpu.returnToCaller()
            }
            Hook.MEMSET, Hook.BZERO -> {
                val d = cpu.r[0]
                val n = if (id == Hook.BZERO) cpu.r[1] else cpu.r[2]
                val v = if (id == Hook.BZERO) 0 else cpu.r[1]
                for (i in 0 until n.coerceAtLeast(0)) mem.write8(d + i, v)
                cpu.returnToCaller()
            }
            Hook.STRLEN -> {
                val p = cpu.r[0]
                var n = 0
                while (p != 0 && mem.read8(p + n) != 0 && n < 1_000_000) n++
                cpu.r[0] = n
                cpu.returnToCaller()
            }
            Hook.STRCMP, Hook.MEMCMP -> {
                cpu.r[0] = mem.readCString(cpu.r[0]).compareTo(mem.readCString(cpu.r[1]))
                cpu.returnToCaller()
            }
            Hook.STRNCPY -> {
                val d = cpu.r[0]; val s = mem.readCString(cpu.r[1]); val n = cpu.r[2]
                val take = s.take(n)
                mem.writeCString(d, take)
                cpu.returnToCaller()
            }
            Hook.PRINTF, Hook.NSLOG -> {
                log.append(readString(cpu.r[0])).append('\n')
                cpu.r[0] = 0
                cpu.returnToCaller()
            }
            Hook.EXIT, Hook.STACK_FAIL -> {
                cpu.halt = if (id == Hook.EXIT) "The app called exit(${cpu.r[0]})" else "Stack guard failed"
                cpu.pc = ArmCpu.SENTINEL
            }
            Hook.GET_CLASS -> {
                val raw = mem.readCString(cpu.r[0])
                val name = if (isClassName(raw)) raw else readString(cpu.r[0])
                cpu.r[0] = findClass(name) ?: 0
                cpu.returnToCaller()
            }
            Hook.SEL_REG, Hook.SEL_NAME -> cpu.returnToCaller()
            Hook.DYLD_BINDER -> bindLazyFromStack()
            else -> {
                if (!dispatchDyn(id)) cpu.r[0] = 0
                if (cpu.halt == null && (cpu.pc ushr 24) == 0xF0) cpu.returnToCaller()
            }
        }
    }

    private var lazyBind = ByteArray(0)
    private var segVm = IntArray(0)
    private var imageSections: List<app.emu.ipa.MachSection> = emptyList()

    private fun bindLazyFromStack() {
        val sp = cpu.r[13]
        val offset = mem.read32(sp + 4)
        val target = app.emu.ipa.MachO.bindLazyAt(lazyBind, offset, segVm, mem, ::resolve)
        cpu.r[13] = sp + 8
        if (target != 0) cpu.branchTo(target) else cpu.returnToCaller()
    }

    private fun heapAlloc(size: Int, zero: Boolean) {
        val n = size.coerceAtLeast(0)
        if (n == 0) {
            cpu.r[0] = 0
        } else {
            val p = heap
            heap += (n + 15) and 15.inv()
            if (zero) for (i in 0 until n) mem.write8(p + i, 0)
            cpu.r[0] = p
        }
        cpu.returnToCaller()
    }

    private fun dispatchDyn(id: Int): Boolean {
        val name = (dynId[id] ?: return false).removePrefix("_")
        val sp = cpu.r[13]
        when (name) {
            "fopen" -> cpu.r[0] = fopen(mem.readCString(cpu.r[0]))
            "fread" -> cpu.r[0] = fread(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "fclose" -> { files.remove(cpu.r[0]); cpu.r[0] = 0 }
            "ftell" -> cpu.r[0] = files[cpu.r[0]]?.pos ?: -1
            "fseek" -> cpu.r[0] = fseek(cpu.r[0], cpu.r[1], cpu.r[2])
            "NSClassFromString" -> cpu.r[0] = findClass(readString(cpu.r[0])) ?: 0
            "NSSelectorFromString" -> cpu.r[0] = sel(readString(cpu.r[0]))
            "uncompress" -> cpu.r[0] = uncompress(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "class_createInstance" -> {
                val cls = realizeClass(cpu.r[0])
                val extra = cpu.r[1].coerceAtLeast(0)
                val size = (guest[cls]?.instanceSize ?: 16) + extra
                cpu.r[0] = if (guest.containsKey(cls)) allocGuest(cls, size) else allocHost(cls)
            }
            "object_getClass" -> cpu.r[0] = classOf(cpu.r[0])
            "object_getClassName", "class_getName" -> cpu.r[0] = cString(className(cpu.r[0]))
            else -> {
                if (name.startsWith("CG")) dispatchCg(name, sp)
                else if (name.startsWith("gl") || name.contains("EAGL") || name.contains("GLES")) {
                    glCalls++
                    dispatchGl(name, sp)
                    usedOpenGL = true
                } else return false
            }
        }
        return true
    }

    private fun dispatchGl(name: String, sp: Int) {
        fun f(i: Int) = cpu.getS(i)
        when (name) {
            "glClearColor" -> gles.clearColor(f(0), f(1), f(2), f(3))
            "glClearColorf", "glClear" -> if (name == "glClear") gles.clear(cpu.r[0]) else gles.clearColor(f(0), f(1), f(2), f(3))
            "glGenTextures" -> gles.genTextures(cpu.r[0], mem, cpu.r[1])
            "glBindTexture" -> gles.bindTexture(cpu.r[1])
            "glTexImage2D" -> gles.texImage(
                cpu.r[3], mem.read32(sp), mem.read32(sp + 8), mem.read32(sp + 12), mem, mem.read32(sp + 16)
            )
            "glTexSubImage2D" -> gles.texSubImage(
                cpu.r[2], cpu.r[3], mem.read32(sp), mem.read32(sp + 4),
                mem.read32(sp + 8), mem.read32(sp + 12), mem, mem.read32(sp + 16)
            )
            "glTexParameteri", "glTexParameterf" -> Unit
            "glPixelStorei" -> gles.pixelStore(cpu.r[1])
            "glGenBuffers" -> gles.genBuffers(cpu.r[0], mem, cpu.r[1])
            "glBindBuffer" -> gles.bindBuffer(cpu.r[0], cpu.r[1])
            "glBufferData" -> gles.bufferData(cpu.r[0], mem, cpu.r[2], cpu.r[1])
            "glBufferSubData" -> gles.bufferData(cpu.r[0], mem, cpu.r[2], cpu.r[1])
            "glEnableVertexAttribArray" -> gles.enableAttrib(cpu.r[0])
            "glDisableVertexAttribArray" -> gles.disableAttrib(cpu.r[0])
            "glVertexAttribPointer" -> gles.attribPointer(
                cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3] != 0, mem.read32(sp), mem.read32(sp + 4)
            )
            "glUniformMatrix4fv", "glUniformMatrix3fv" -> if (name.endsWith("4fv")) gles.uniformMatrix(mem, cpu.r[3])
            "glDrawArrays" -> gles.drawArrays(cpu.r[0], cpu.r[1], cpu.r[2], mem)
            "glDrawElements" -> gles.drawElements(cpu.r[0], cpu.r[1], cpu.r[2], mem, cpu.r[3])
            "glViewport" -> gles.viewport(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "glScissor" -> gles.scissor(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "glEnable", "glEnableClientState" -> {
                if (name.endsWith("ClientState")) gles.enableClient(cpu.r[0]) else gles.enable(cpu.r[0])
            }
            "glDisable", "glDisableClientState" -> {
                if (name.endsWith("ClientState")) gles.disableClient(cpu.r[0]) else gles.disable(cpu.r[0])
            }
            "glBlendFunc" -> gles.blendFunc(cpu.r[0], cpu.r[1])
            "glColor4f" -> gles.color4f(f(0), f(1), f(2), f(3))
            "glColor4ub" -> gles.color4f(
                (cpu.r[0] and 0xFF) / 255f, (cpu.r[1] and 0xFF) / 255f,
                (cpu.r[2] and 0xFF) / 255f, (cpu.r[3] and 0xFF) / 255f
            )
            "glVertexPointer" -> gles.vertexPointer(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "glTexCoordPointer" -> gles.texCoordPointer(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "glColorPointer" -> gles.colorPointer(cpu.r[0], cpu.r[1], cpu.r[2], cpu.r[3])
            "glMatrixMode" -> gles.matrixMode(cpu.r[0])
            "glLoadIdentity" -> gles.loadIdentity()
            "glOrthof", "glOrtho" -> gles.orthof(f(0), f(1), f(2), f(3), f(4), f(5))
            "glLoadMatrixf" -> gles.loadMatrix(mem, cpu.r[0])
            "glMultMatrixf" -> gles.multMatrix(mem, cpu.r[0])
            "glTranslatef" -> gles.translate(f(0), f(1), f(2))
            "glScalef" -> gles.scale(f(0), f(1), f(2))
            "glRotatef" -> gles.rotate(f(0), f(1), f(2), f(3))
            "glPushMatrix" -> gles.pushMatrix()
            "glPopMatrix" -> gles.popMatrix()
            "glGetError" -> cpu.r[0] = 0
            "glCheckFramebufferStatus", "glCheckFramebufferStatusOES" -> cpu.r[0] = Gles.GL_FRAMEBUFFER_COMPLETE
            "glGetString" -> cpu.r[0] = glString(cpu.r[0])
            "glGetIntegerv", "glGetFloatv" -> glGet(name, cpu.r[0], cpu.r[1])
            "glGetRenderbufferParameterivOES", "glGetRenderbufferParameteriv" -> {
                val value = when (cpu.r[1]) {
                    0x8D42 -> width
                    0x8D43 -> height
                    else -> Gles.GL_RGBA
                }
                mem.write32(cpu.r[2], value)
            }
            "glGenFramebuffers", "glGenFramebuffersOES", "glGenRenderbuffers", "glGenRenderbuffersOES" -> {
                repeat(cpu.r[0].coerceIn(0, 16)) { mem.write32(cpu.r[1] + it * 4, nextGlName++) }
            }
            "glCreateShader", "glCreateProgram" -> {
                val id = nextGlName++
                if (name == "glCreateShader") shaderOk.add(id) else programOk.add(id)
                cpu.r[0] = id
            }
            "glShaderSource", "glCompileShader", "glAttachShader", "glDeleteShader",
            "glBindAttribLocation", "glLinkProgram", "glUseProgram", "glDeleteProgram",
            "glValidateProgram", "glDetachShader" -> {
                if (name == "glBindAttribLocation") gles.bindAttribName(cpu.r[1], mem.readCString(cpu.r[2]))
            }
            "glGetShaderiv", "glGetProgramiv" -> {
                val ok = if (name == "glGetShaderiv") 0x8B81 else 0x8B82
                mem.write32(cpu.r[2], if (cpu.r[1] == ok || cpu.r[1] == 0x8B81 || cpu.r[1] == 0x8B82) 1 else 0)
            }
            "glGetAttribLocation" -> cpu.r[0] = gles.attribLocation(mem.readCString(cpu.r[1]))
            "glGetUniformLocation" -> cpu.r[0] = 1
            "glGetShaderInfoLog", "glGetProgramInfoLog" -> if (cpu.r[3] != 0) mem.write8(cpu.r[3], 0)
            "glActiveTexture", "glClientActiveTexture" -> Unit
            "glBindFramebuffer", "glBindFramebufferOES", "glBindRenderbuffer", "glBindRenderbufferOES",
            "glFramebufferRenderbuffer", "glFramebufferRenderbufferOES", "glFramebufferTexture2D",
            "glRenderbufferStorage", "glRenderbufferStorageOES", "glDeleteFramebuffers",
            "glDeleteRenderbuffers", "glDeleteTextures", "glDeleteBuffers" -> Unit
            else -> Unit
        }
    }

    private fun glGet(name: String, pname: Int, ptr: Int) {
        if (ptr == 0) return
        when (pname) {
            0x0BA2 -> {
                if (name == "glGetFloatv") {
                    mem.write32(ptr, 0); mem.write32(ptr + 4, 0)
                    mem.write32(ptr + 8, width.toFloat().toRawBits())
                    mem.write32(ptr + 12, height.toFloat().toRawBits())
                } else {
                    mem.write32(ptr, 0); mem.write32(ptr + 4, 0)
                    mem.write32(ptr + 8, width); mem.write32(ptr + 12, height)
                }
            }
            0x0BA6 -> writeMatrix(ptr, gles.modelMatrix())
            0x0BA7 -> writeMatrix(ptr, gles.projectionMatrix())
            0x0D33 -> mem.write32(ptr, 2048)
            0x8869 -> mem.write32(ptr, 8)
            else -> mem.write32(ptr, if (name == "glGetFloatv") 0 else 1)
        }
    }

    private fun writeMatrix(ptr: Int, m: FloatArray) {
        for (i in 0 until 16) mem.write32(ptr + i * 4, m[i].toRawBits())
    }

    private fun glString(pname: Int): Int {
        val text = when (pname) {
            0x1F00 -> "emu"
            0x1F01 -> "emu GLES"
            0x1F02 -> "OpenGL ES 2.0"
            0x8B8C -> "OpenGL ES GLSL ES 1.0"
            else -> "GL_OES_framebuffer_object GL_OES_rgb8_rgba8 GL_OES_packed_depth_stencil"
        }
        return cachedCString(text)
    }

    private fun cachedCString(text: String): Int {
        val existing = strings.entries.firstOrNull { it.value == text && it.key < 0xE2000000.toInt() }?.key
        if (existing != null) return existing
        val p = selHeap
        selHeap += text.length + 8
        mem.writeCString(p, text)
        strings[p] = text
        return p
    }

    private fun ensureTouch() {
        if (touchObj != 0) return
        touchObj = allocHost(Ids.UITouch)
        touchSet = allocHost(Ids.NSSet)
        lists[touchSet] = mutableListOf(touchObj)
    }

    private fun dispatchCg(name: String, sp: Int) {
        when (name) {
            "CGImageGetWidth" -> cpu.r[0] = images[cpu.r[0]]?.w ?: 0
            "CGImageGetHeight" -> cpu.r[0] = images[cpu.r[0]]?.h ?: 0
            "CGImageGetBitsPerComponent" -> cpu.r[0] = 8
            "CGImageGetBitsPerPixel" -> cpu.r[0] = 32
            "CGImageGetBytesPerRow" -> cpu.r[0] = (images[cpu.r[0]]?.w ?: 0) * 4
            "CGImageGetColorSpace" -> cpu.r[0] = 1
            "CGImageGetBitmapInfo", "CGImageGetAlphaInfo" -> cpu.r[0] = 1
            "CGColorSpaceCreateDeviceRGB" -> cpu.r[0] = 1
            "CGColorSpaceRelease", "CGImageRelease", "CGDataProviderRelease" -> cpu.r[0] = 0
            "CGBitmapContextCreate" -> {
                val ctx = nextCtx++
                contexts[ctx] = BitmapContext(cpu.r[0], cpu.r[1], cpu.r[2], mem.read32(sp).coerceAtLeast(cpu.r[1] * 4))
                cpu.r[0] = ctx
            }
            "CGBitmapContextGetData" -> cpu.r[0] = contexts[cpu.r[0]]?.data ?: 0
            "CGContextRelease" -> contexts.remove(cpu.r[0])
            "CGContextClearRect" -> clearContext(contexts[cpu.r[0]])
            "CGContextTranslateCTM" -> contexts[cpu.r[0]]?.let { it.transY = cpu.getS(1) }
            "CGContextScaleCTM" -> contexts[cpu.r[0]]?.let { it.scaleY = cpu.getS(1) }
            "CGContextDrawImage" -> {
                val image = images[mem.read32(sp + 16)]
                    ?: images[mem.read32(sp + 4)]
                    ?: images[mem.read32(sp)]
                drawContextImage(contexts[cpu.r[0]], image)
            }
            else -> if (name.startsWith("CGContextSet") || name.startsWith("CGContextSave") || name.startsWith("CGContextRestore")) {
                cpu.r[0] = 0
            }
        }
    }

    private fun clearContext(ctx: BitmapContext?) {
        if (ctx == null || ctx.data == 0) return
        val n = ctx.stride * ctx.h.coerceAtLeast(0)
        for (i in 0 until n.coerceAtMost(8_000_000)) mem.write8(ctx.data + i, 0)
    }

    private fun drawContextImage(ctx: BitmapContext?, image: RasterRef?) {
        if (ctx == null || image == null || ctx.data == 0 || ctx.w <= 0 || ctx.h <= 0) return
        val flip = ctx.scaleY < 0f
        for (y in 0 until image.h.coerceAtMost(ctx.h)) {
            val dy = if (flip) ctx.h - 1 - y else y
            if (dy !in 0 until ctx.h) continue
            for (x in 0 until image.w.coerceAtMost(ctx.w)) {
                val c = image.pixels[y * image.w + x]
                val a = (c ushr 24) and 0xFF
                val scale = a / 255f
                val r = (((c ushr 16) and 0xFF) * scale).toInt()
                val g = (((c ushr 8) and 0xFF) * scale).toInt()
                val b = ((c and 0xFF) * scale).toInt()
                val p = ctx.data + dy * ctx.stride + x * 4
                mem.write8(p, r)
                mem.write8(p + 1, g)
                mem.write8(p + 2, b)
                mem.write8(p + 3, a)
            }
        }
    }

    private fun uncompress(dest: Int, destLenPtr: Int, source: Int, sourceLen: Int): Int {
        if (dest == 0 || source == 0 || sourceLen <= 0 || destLenPtr == 0) return -3
        val cap = mem.read32(destLenPtr).coerceIn(0, 8_000_000)
        if (cap == 0) return -3
        val input = mem.readBytes(source, sourceLen.coerceAtMost(8_000_000))
        return try {
            val inflater = java.util.zip.Inflater()
            inflater.setInput(input)
            val out = ByteArray(cap)
            val n = inflater.inflate(out)
            inflater.end()
            if (n <= 0) -3 else {
                mem.writeBytes(dest, out.copyOf(n))
                mem.write32(destLenPtr, n)
                0
            }
        } catch (_: Exception) {
            -3
        }
    }

    private fun fopen(path: String): Int {
        val bytes = ipaFile(path) ?: return 0
        val id = 0xE3000000.toInt() or (nextFile++ shl 4)
        files[id] = GuestFile(bytes, 0)
        return id
    }

    private fun fread(dst: Int, size: Int, count: Int, file: Int): Int {
        val f = files[file] ?: return 0
        val want = size.coerceAtLeast(0) * count.coerceAtLeast(0)
        val n = want.coerceAtMost((f.data.size - f.pos).coerceAtLeast(0))
        for (i in 0 until n) mem.write8(dst + i, f.data[f.pos + i].toInt() and 0xFF)
        f.pos += n
        return if (size <= 0) 0 else n / size
    }

    private fun fseek(file: Int, offset: Int, whence: Int): Int {
        val f = files[file] ?: return -1
        val base = when (whence) {
            1 -> f.pos
            2 -> f.data.size
            else -> 0
        }
        f.pos = (base + offset).coerceIn(0, f.data.size)
        return 0
    }

    private fun ipaFile(path: String): ByteArray? {
        val trimmed = path.removePrefix("file://")
        ipa.files[trimmed]?.let { return it }
        val name = trimmed.substringAfterLast("/")
        return ipa.files.entries.firstOrNull {
            it.key == trimmed || it.key.endsWith("/$trimmed") || it.key.endsWith("/$name")
        }?.value
    }

    private fun uiApplicationMain() {
        val cls = findDelegate()
        if (cls != null) {
            rescan(cls)
            val obj = allocGuest(cls.addr, cls.instanceSize)
            appDelegate = obj
            launchClass = cls
            val launch = launchOf(cls) ?: recoveredLaunch(cls)
            if (launch != null) {
                stage = 1
                enterGuest(launch.second, obj, sel(launch.first), uiApp, 0)
                return
            }
            stage = 2
            phoneRunLoop()
        } else {
            val known = guest.values.map { it.name }.filter { it.length > 1 && it != "Object" }.distinct().take(6)
            val suffix = if (known.isEmpty()) "" else " (" + known.joinToString() + ")"
            note("No UIApplication delegate$suffix")
            stage = 2
        }
        cpu.r[0] = 0
        cpu.pc = ArmCpu.SENTINEL
    }

    private fun enterGuest(imp: Int, a0: Int, a1: Int, a2: Int, a3: Int) {
        cpu.r[0] = a0
        cpu.r[1] = a1
        cpu.r[2] = a2
        cpu.r[3] = a3
        cpu.lr = ArmCpu.SENTINEL
        cpu.halt = null
        cpu.branchTo(imp)
    }

    /** The launch method keeps running until it returns, then the display link starts. */
    private fun advanceLaunch() {
        if (stage == 1) postActive()
        val cls = launchClass
        val active = if (stage == 1 && cls != null) {
            cls.methods["applicationDidBecomeActive:"]
                ?: bindSel(cls, "applicationDidBecomeActive:", false).takeIf { it != 0 }
        } else 0
        stage = 2
        if (active != null && active != 0) {
            enterGuest(active, appDelegate, sel("applicationDidBecomeActive:"), uiApp, 0)
            cpu.run(slice, haltOnCap = false)
            return
        }
        if (links.none { it.active }) phoneRunLoop()
        loopArmed = true
    }

    private fun findDelegate(): GuestClass? {
        val named = objcString(cpu.r[3]).ifEmpty { objcString(cpu.r[2]) }
        if (named.isNotEmpty()) findClass(named)?.let { guest[it] }?.let { return it }
        val plist = ipa.info["NSPrincipalClass"] as? String ?: ""
        if (plist.isNotEmpty()) guestByName(plist)?.let { return it }
        for (candidate in listOf("AppController", "AppDelegate", "ApplicationDelegate", "MyAppDelegate")) {
            guestByName(candidate)?.let { return it }
        }
        guest.values.firstOrNull { hasLaunch(it) }?.let { return it }
        guest.values.firstOrNull {
            it.name.endsWith("AppController") || it.name.endsWith("AppDelegate") ||
                (it.name.endsWith("Delegate") && it.methods.keys.any { key -> key.startsWith("application") })
        }?.let { return it }
        for (candidate in listOf(named, plist, "AppController", "AppDelegate")) {
            if (candidate.isEmpty()) continue
            val addr = findClassInImage(candidate)
            if (addr != 0) guest[addr]?.let { return it }
        }
        return null
    }

    private fun guestByName(name: String): GuestClass? =
        guest.values.firstOrNull { it.name == name }

    private fun hasLaunch(cls: GuestClass): Boolean = launchOf(cls) != null

    private fun launchOf(cls: GuestClass): Pair<String, Int>? {
        for (key in listOf(
            "application:didFinishLaunchingWithOptions:",
            "applicationDidFinishLaunching:",
            "application:didFinishLaunching:"
        )) {
            cls.methods[key]?.let { return key to it }
        }
        val fuzzy = cls.methods.entries.firstOrNull { it.key.contains("didFinishLaunching") }
        return fuzzy?.let { it.key to it.value }
    }

    private fun findClassInImage(name: String): Int {
        guestByName(name)?.let { return it.addr }
        val bytes = name.encodeToByteArray()
        val hits = ArrayList<Int>()
        for (sec in imageSections) {
            if (sec.size < bytes.size + 1 || sec.size > 12_000_000) continue
            var i = sec.addr
            val end = sec.addr + sec.size - bytes.size
            while (i <= end) {
                var ok = mem.read8(i + bytes.size) == 0
                var b = 0
                while (ok && b < bytes.size) {
                    if (mem.read8(i + b) != (bytes[b].toInt() and 0xFF)) ok = false
                    b++
                }
                if (ok) hits.add(i)
                i++
            }
        }
        for (nameAddr in hits) {
            for (slot in pointerSlots(nameAddr)) {
                for (nameOff in intArrayOf(16, 20, 12, 24)) {
                    val ro = slot - nameOff
                    for (classSlot in pointerSlots(ro)) {
                        for (dataOff in intArrayOf(16, 12, 20, 24)) {
                            val cls = classSlot - dataOff
                            if (cls == 0 || guest.containsKey(cls)) continue
                            val methodsPtr = mem.read32(ro + nameOff + 4)
                            val methods = if (plausibleMethodList(methodsPtr)) readMethods(methodsPtr) else scrapeMethods(cls)
                            val size = mem.read32(ro + 8).let { if (it in 4..65536) it else 256 }
                            guest[cls] = GuestClass(name, cls, Ids.NSObject, size, methods, mutableMapOf())
                            classByName.putIfAbsent(name, cls)
                            return cls
                        }
                    }
                }
            }
        }
        return 0
    }

    private fun pointerSlots(target: Int): List<Int> {
        if (target == 0) return emptyList()
        val hits = ArrayList<Int>()
        for (sec in imageSections) {
            val words = sec.size / 4
            if (words <= 0 || words > 3_000_000) continue
            for (i in 0 until words) {
                val addr = sec.addr + i * 4
                if (mem.read32(addr) == target) hits.add(addr)
            }
        }
        return hits
    }

    private fun postActive() {
        val pending = observers.filter {
            it.sel.contains("BecomeActive") || it.sel == "startAnimation" || it.sel == "resume"
        }
        for (o in pending) invoke(o.target, o.sel)
    }

    private var kicked = false
    private var loopArmed = false
    private var stage = 0
    private var launchClass: GuestClass? = null
    private var setupDone = false
    private var glCalls = 0
    private val slice = 200_000
    private var director = 0
    private var directorLooked = false
    private val recovered = HashMap<String, Int>()

    private fun pumpDirector() {
        if (cpu.halt != null) return
        val dirCls = directorClass() ?: return
        rescan(dirCls)
        if (director == 0) {
            val imp = bindSel(dirCls, "sharedDirector", true)
            if (imp != 0) {
                val obj = callGuest(imp, dirCls.addr, sel("sharedDirector"), 0, 0, 4_000_000, noteCap = false)
                if (obj != 0) director = obj
            }
        }
        if (director == 0 || cpu.halt != null) return
        if (!guestOrder.contains(director)) guestOrder.add(director)
        val inst = guest[classOf(director)] ?: dirCls
        if (inst !== dirCls) rescan(inst)
        if (!kicked && links.none { it.active }) {
            val start = bindSel(inst, "startAnimation", false)
            if (start != 0) callGuest(start, director, sel("startAnimation"), 0, 0, 3_000_000, noteCap = false)
            kicked = true
        }
        if (cpu.halt != null || links.any { it.active }) return
        val loop = bindSel(inst, "mainLoop:", false).takeIf { it != 0 }
            ?: bindSel(inst, "drawScene", false).takeIf { it != 0 }
            ?: bindSel(inst, "mainLoop", false)
        if (loop == 0) return
        val name = when (loop) {
            inst.methods["mainLoop:"] -> "mainLoop:"
            inst.methods["drawScene"] -> "drawScene"
            else -> "mainLoop"
        }
        links.add(Link(director, name, true, allocHost(Ids.CADisplayLink)))
    }

    private fun directorClass(): GuestClass? {
        guest.values.firstOrNull { it.classMethods.containsKey("sharedDirector") }?.let { return it }
        guest.values.firstOrNull {
            it.methods.containsKey("drawScene") || it.methods.containsKey("mainLoop:") || it.methods.containsKey("startAnimation")
        }?.let { return it }
        val named = guest.values.firstOrNull {
            it.name == "CCDirectorIOS" || it.name == "CCDirectorDisplayLink" || it.name == "CCDirector"
        }
        if (named != null) return named
        if (directorLooked) return null
        directorLooked = true
        for (n in listOf("CCDirectorIOS", "CCDirectorDisplayLink", "CCDirector")) {
            val addr = findClassInImage(n)
            if (addr != 0) return guest[addr]
        }
        return null
    }

    private fun rescan(g: GuestClass) {
        findRo(g.addr)?.let { ro ->
            val found = readMethods(ro.methods)
            if (found.isEmpty()) found.putAll(scrapeMethods(g.addr))
            g.methods.putAll(found)
        }
        val isa = mem.read32(g.addr)
        if (isa != 0 && isa != g.addr) {
            findRo(isa)?.let { meta -> g.classMethods.putAll(readMethods(meta.methods)) }
            if (g.classMethods.isEmpty()) g.classMethods.putAll(scrapeMethods(isa))
        }
    }

    private fun recoveredLaunch(cls: GuestClass): Pair<String, Int>? {
        val modern = bindSel(cls, "application:didFinishLaunchingWithOptions:", false)
        if (modern != 0) return "application:didFinishLaunchingWithOptions:" to modern
        val older = bindSel(cls, "applicationDidFinishLaunching:", false)
        return if (older != 0) "applicationDidFinishLaunching:" to older else null
    }

    private fun bindSel(g: GuestClass, name: String, classSide: Boolean): Int {
        val map = if (classSide) g.classMethods else g.methods
        map[name]?.let { return it }
        val imp = recoverImp(name)
        if (imp != 0) map[name] = imp
        return imp
    }

    private fun recoverImp(name: String): Int {
        recovered[name]?.let { return it }
        var found = 0
        val bytes = name.encodeToByteArray()
        for (sec in imageSections) {
            if (sec.size < bytes.size + 1 || sec.size > 12_000_000) continue
            var i = sec.addr
            val end = sec.addr + sec.size - bytes.size
            while (i <= end && (found and 1) == 0) {
                var ok = mem.read8(i + bytes.size) == 0
                var b = 0
                while (ok && b < bytes.size) {
                    if (mem.read8(i + b) != (bytes[b].toInt() and 0xFF)) ok = false
                    b++
                }
                if (ok) {
                    for (slot in pointerSlots(i)) {
                        val imp = mem.read32(slot + 8)
                        if (!executable(imp)) continue
                        if ((imp and 1) == 1) {
                            found = imp
                            break
                        }
                        if (found == 0) found = imp
                    }
                }
                i++
            }
            if ((found and 1) == 1) break
        }
        recovered[name] = found
        return found
    }

    private fun executable(imp: Int): Boolean {
        val pc = imp and 1.inv()
        if (pc == 0 || segVm.any { it == pc }) return false
        val word = mem.read32(pc)
        if (word == 0xFEEDFACE.toInt() || word == 0xCEFAEDFE.toInt() || word == 0xFEEDFACF.toInt()) return false
        return imageSections.any { it.sect == "__text" && pc >= it.addr && pc < it.addr + it.size }
    }

    private fun appear(vc: Int) {
        if (vc == 0 || !appeared.add(vc) || cpu.halt != null) return
        invoke(vc, "viewDidLoad")
        invoke(vc, "viewWillAppear:", 1)
        invoke(vc, "viewDidAppear:", 1)
    }

    private fun refreshStatus() {
        status = when {
            cpu.halt != null -> cpu.halt!!
            gles.drew || gles.batches > 0 -> "28 · Running ${ipa.displayName}"
            cpu.pc != ArmCpu.SENTINEL -> "28 · Running ${ipa.displayName} — launching"
            else -> {
                val link = links.firstOrNull { it.active }
                val detail = if (link == null) "no display link" else "${link.sel}, $glCalls gl"
                "28 · Running ${ipa.displayName} — $detail"
            }
        }
    }

    private fun presentFrame() {
        render()
        gles.copyTo(pixels)
    }

    private fun deliver(stret: Boolean, superKind: Int) {
        var self = if (stret) cpu.r[1] else cpu.r[0]
        val selPtr = if (stret) cpu.r[2] else cpu.r[1]
        var superStart: Int? = null
        if (superKind != 0) {
            val declared = mem.read32(self + 4)
            self = mem.read32(self)
            if (stret) cpu.r[1] = self else cpu.r[0] = self
            superStart = if (superKind == 2) superclassOf(declared) else declared
        }
        val name = selName(selPtr)
        if (self == 0 || name.isEmpty()) {
            cpu.r[0] = 0
            cpu.returnToCaller()
            return
        }
        if (superKind == 0 && (name == "alloc" || name == "new" || name == "allocWithZone:")) {
            val cls = realizeClass(self)
            if (stret) cpu.r[1] = cls else cpu.r[0] = cls
            ensureInit(cls)
            finish(lookupClass(cls, name) ?: lookupClass(Ids.NSObject, name), cls, name, stret)
            return
        }
        if (superKind == 0 && (name == "instance" || name == "sharedInstance")) {
            val cls = realizeClass(self)
            if (stret) cpu.r[1] = cls else cpu.r[0] = cls
            val imp = lookupClass(cls, name)
            if (imp != null) {
                finish(imp, cls, name, stret)
                return
            }
            cpu.r[0] = singleton(cls)
            cpu.returnToCaller()
            return
        }
        val direct = if (superStart != null) {
            if (isClassObject(self)) lookupClass(superStart, name) else lookupInstance(superStart, name)
        } else {
            lookup(self, name)
        }
        val imp = direct ?: if (isClassObject(self)) lookupClass(Ids.NSObject, name) else lookupInstance(Ids.NSObject, name)
        finish(imp, self, name, stret)
    }

    private fun finish(imp: Imp?, self: Int, name: String, stret: Boolean) {
        when (imp) {
            is GuestImp -> cpu.branchTo(imp.addr)
            is HostImp -> {
                imp.fn()
                if (cpu.halt != null) cpu.pc = ArmCpu.SENTINEL
                else if ((cpu.pc ushr 24) == 0xF0) cpu.returnToCaller()
            }
            null -> {
                val cls = className(self)
                val sel = name.takeWhile { it.code in 32..126 }.trim()
                val windowSel = sel.equals("setWindow:", true) || sel.equals("setWindow", true)
                when {
                    windowSel -> {
                        installWindow(self, cpu.r[2])
                        cpu.r[0] = self
                    }
                    sel == "window" -> cpu.r[0] = props[self]?.get("window") ?: keyWindow
                    sel == "setRootViewController:" -> {
                        roots[self] = cpu.r[2]
                        appear(cpu.r[2])
                        cpu.r[0] = self
                    }
                    sel == "instance" || sel == "sharedInstance" -> cpu.r[0] = singleton(realizeClass(self))
                    isAdClass(cls) -> {
                        cpu.r[0] = if (sel.startsWith("is") || sel.startsWith("can") || sel.startsWith("has")) 0 else self
                    }
                    else -> {
                        val recovered = if (isViewLoop(sel)) recoverImp(sel) else 0
                        if (sel == "start") armView(self)
                        if (recovered != 0) {
                            keepMethod(self, sel, recovered)
                            cpu.branchTo(recovered)
                            return
                        }
                        if (sel == "start") {
                            cpu.r[0] = self
                        } else {
                            if (missed.add("$cls $sel")) note("missing $cls $sel")
                            cpu.r[0] = if (sel.startsWith("set") || sel.startsWith("init")) self else if (stret) cpu.r[0] else 0
                        }
                    }
                }
                cpu.returnToCaller()
            }
        }
    }

    private fun isClassObject(p: Int): Boolean {
        if (isHostClass(p) || guest.containsKey(p)) return true
        if (isHostObj(p)) return false
        return looksLikeClass(p)
    }

    private fun superclassOf(cls: Int): Int {
        if (cls == 0) return 0
        if (!guest.containsKey(cls) && !isHostClass(cls) && looksLikeClass(cls)) parseClass(cls)
        val sup = guest[cls]?.superPtr ?: superOf[cls] ?: 0
        return if (sup == cls) 0 else sup
    }

    private fun callLoads() {
        for (g in guest.values.toList()) {
            val imp = g.classMethods["load"] ?: continue
            callGuest(imp, g.addr, sel("load"), 0, 0, 1_000_000)
            if (cpu.halt != null) {
                note("load ${g.name}")
                cpu.halt = null
            }
        }
    }

    private fun ensureInit(cls: Int) {
        if (cls == 0 || isHostClass(cls) || !guest.containsKey(cls) || !initialized.add(cls)) return
        val sup = guest[cls]!!.superPtr
        if (guest.containsKey(sup)) ensureInit(sup)
        val imp = guest[cls]!!.classMethods["initialize"] ?: return
        callGuest(imp, cls, sel("initialize"), 0, 0, 1_000_000)
        if (cpu.halt != null) {
            note("initialize ${guest[cls]!!.name}")
            cpu.halt = null
        }
    }

    private fun callGuest(imp: Int, a0: Int, a1: Int, a2: Int, a3: Int, budget: Int = 4_000_000, noteCap: Boolean = true): Int {
        val snap = cpu.snap()
        cpu.r[0] = a0
        cpu.r[1] = a1
        cpu.r[2] = a2
        cpu.r[3] = a3
        cpu.lr = ArmCpu.SENTINEL
        cpu.halt = null
        cpu.branchTo(imp)
        cpu.run(budget, haltOnCap = noteCap)
        val ret = cpu.r[0]
        val why = cpu.halt
        val capped = why?.startsWith("Stopped after") == true
        cpu.restore(snap)
        if (why != null && !capped) cpu.halt = why
        else if (capped && noteCap) note(why)
        return ret
    }

    private fun lookup(self: Int, name: String): Imp? {
        if (isHostClass(self) || guest.containsKey(self)) {
            ensureInit(self)
            return lookupClass(self, name)
        }
        if (!isHostObj(self) && looksLikeClass(self)) {
            parseClass(self)
            if (guest.containsKey(self)) {
                ensureInit(self)
                return lookupClass(self, name)
            }
        }
        val isa = if (isHostObj(self)) objs[self] ?: 0 else mem.read32(self)
        if (!isHostClass(isa) && !guest.containsKey(isa) && looksLikeClass(isa)) parseClass(isa)
        ensureInit(isa)
        return lookupInstance(isa, name)
    }

    private fun lookupInstance(cls: Int, name: String): Imp? {
        if (cls == 0) return null
        guest[cls]?.let { g ->
            g.methods[name]?.let { return GuestImp(it) }
            return lookupInstance(g.superPtr, name)
        }
        instanceMethods[cls]?.get(name)?.let { return HostImp(it) }
        val sup = superOf[cls] ?: return null
        return lookupInstance(sup, name)
    }

    private fun lookupClass(cls: Int, name: String): Imp? {
        if (cls == 0) return null
        guest[cls]?.let { g ->
            g.classMethods[name]?.let { return GuestImp(it) }
            return lookupClass(g.superPtr, name)
        }
        classMethods[cls]?.get(name)?.let { return HostImp(it) }
        val sup = superOf[cls] ?: return null
        return lookupClass(sup, name)
    }

    private fun resolve(symbol: String): Int {
        val stripped = symbol.removePrefix("_")
        hookByName[stripped]?.let { return hookAddr(it) }
        hookByName[symbol]?.let { return hookAddr(it) }
        val cls = when {
            stripped.startsWith("OBJC_CLASS_\$_") -> stripped.removePrefix("OBJC_CLASS_\$_")
            stripped.startsWith("OBJC_METACLASS_\$_") -> stripped.removePrefix("OBJC_METACLASS_\$_")
            else -> null
        }
        if (cls != null) return classByName[cls] ?: hostClass(cls)
        if (stripped.contains("CFConstantStringClassReference")) return Ids.NSString
        if (symbol.contains("stack_chk_guard")) return 0xE4000000.toInt()
        if (symbol.contains("stack_chk_fail")) return hookAddr(Hook.STACK_FAIL)
        if (stripped == "dyld_stub_binder") return hookAddr(Hook.DYLD_BINDER)
        return stub(symbol)
    }

    private fun stub(symbol: String): Int {
        val existing = dynNames[symbol]
        if (existing != null) return hookAddr(existing)
        val id = nextDyn++
        dynNames[symbol] = id
        dynId[id] = symbol
        if (symbol.contains("gl", ignoreCase = true) || symbol.contains("EAGL") || symbol.contains("GLES")) {
            usedOpenGL = true
        }
        return hookAddr(id)
    }

    private fun parseObjC(image: app.emu.ipa.MachImage) {
        for (sec in image.sections) {
            if (!sec.sect.contains("classlist")) continue
            val count = sec.size / 4
            for (i in 0 until count) {
                val cls = mem.read32(sec.addr + i * 4)
                if (cls != 0) parseClass(cls)
            }
        }
        for (i in image.objcClasses.indices) {
            val addr = image.objcClasses[i]
            parseClass(addr)
            if (!guest.containsKey(addr)) {
                val name = image.objcClassNames.getOrNull(i) ?: continue
                if (!isClassName(name)) continue
                val classMethods = classMethodsOf(mem.read32(addr))
                guest[addr] = GuestClass(name, addr, Ids.NSObject, 256, scrapeMethods(addr), classMethods)
                classByName.putIfAbsent(name, addr)
            }
        }
    }

    private fun parseCategories(image: app.emu.ipa.MachImage) {
        val list = image.sections.find { it.sect == "__objc_catlist" } ?: return
        val count = list.size / 4
        for (i in 0 until count) {
            val cat = mem.read32(list.addr + i * 4)
            if (cat == 0) continue
            val cls = mem.read32(cat + 4)
            if (looksLikeClass(cls)) parseClass(cls)
            val g = guest[cls] ?: continue
            g.methods.putAll(readMethods(mem.read32(cat + 8)))
            g.classMethods.putAll(readMethods(mem.read32(cat + 12)))
        }
    }

    private class Ro(val name: String, val size: Int, val methods: Int)

    private fun parseClass(cls: Int) {
        if (cls == 0 || guest.containsKey(cls) || isHostClass(cls) || (cls ushr 24) == 0xF0) return
        if (!parsing.add(cls)) return
        try {
            val ro = findRo(cls)
            if (ro != null) adoptModern(cls, ro) else adoptFragile(cls)
        } finally {
            parsing.remove(cls)
        }
    }

    private fun adoptModern(cls: Int, ro: Ro) {
        val isa = mem.read32(cls)
        val superPtr = linkedSuper(mem.read32(cls + 4), cls)
        val methods = readMethods(ro.methods)
        if (methods.isEmpty()) methods.putAll(scrapeMethods(cls))
        val g = GuestClass(ro.name, cls, superPtr, ro.size, methods, mutableMapOf())
        guest[cls] = g
        if (ro.name != "Object") classByName.putIfAbsent(ro.name, cls)
        g.classMethods.putAll(classMethodsOf(isa))
    }

    private fun adoptFragile(cls: Int) {
        val name = mem.readCString(mem.read32(cls + 8))
        if (!isClassName(name)) return
        val sizeRaw = mem.read32(cls + 20)
        val size = if (sizeRaw in 4..65536) sizeRaw else 256
        val methods = readMethodLists(mem.read32(cls + 28))
        if (methods.isEmpty()) methods.putAll(scrapeMethods(cls))
        val superPtr = linkedSuper(mem.read32(cls + 4), cls)
        val g = GuestClass(name, cls, superPtr, size, methods, classMethodsOf(mem.read32(cls)))
        guest[cls] = g
        classByName.putIfAbsent(name, cls)
    }

    private fun findRo(cls: Int): Ro? {
        if (cls == 0 || isHostClass(cls) || isHostObj(cls)) return null
        for (slot in intArrayOf(16, 12, 20, 24)) {
            val p = mem.read32(cls + slot) and 3.inv()
            readRo(p)?.let { return it }
            if (p != 0) readRo(mem.read32(p + 8) and 3.inv())?.let { return it }
        }
        return null
    }

    private fun readRo(ro: Int): Ro? {
        if (ro == 0 || isHostClass(ro) || isHostObj(ro) || (ro ushr 24) == 0xF0) return null
        val size = mem.read32(ro + 8)
        if (size !in 4..65536) return null
        for (nameOff in intArrayOf(16, 20, 12, 24)) {
            val name = mem.readCString(mem.read32(ro + nameOff))
            if (!isClassName(name)) continue
            val methods = mem.read32(ro + nameOff + 4)
            val methodsOk = methods == 0 || plausibleMethodList(methods)
            if (!methodsOk && nameOff != 16) continue
            return Ro(name, size, if (methodsOk) methods else 0)
        }
        return null
    }

    private fun plausibleMethodList(list: Int): Boolean {
        if (list == 0 || isHostClass(list) || (list ushr 24) == 0xF0) return false
        val raw = mem.read32(list)
        val count = mem.read32(list + 4)
        if (count !in 0..8000) return false
        if (count == 0) return true
        val entsize = raw and 0xFFFF
        if (raw >= 0 && entsize != 0 && entsize !in 8..32) return false
        val name = if (raw < 0) {
            val p = list + 8
            mem.readCString(p + mem.read32(p))
        } else {
            mem.readCString(mem.read32(list + 8))
        }
        return isSelector(name)
    }

    private fun isClassName(s: String): Boolean {
        if (s.length !in 2..80) return false
        val c0 = s[0]
        if (!(c0.isUpperCase() || c0 == '_')) return false
        return s.all { it.isLetterOrDigit() || it == '_' }
    }

    private fun isSelector(s: String): Boolean {
        if (s.length !in 1..180) return false
        if (!s[0].isLetter() && s[0] != '_') return false
        return s.all { it.isLetterOrDigit() || it == '_' || it == ':' }
    }

    private fun scrapeMethods(cls: Int): MutableMap<String, Int> {
        val out = mutableMapOf<String, Int>()
        for (off in 8..48 step 4) {
            val p = mem.read32(cls + off) and 3.inv()
            if (plausibleMethodList(p)) out.putAll(readMethods(p))
            if (p != 0) {
                for (inner in 0..24 step 4) {
                    val q = mem.read32(p + inner) and 3.inv()
                    if (plausibleMethodList(q)) out.putAll(readMethods(q))
                }
            }
        }
        return out
    }

    private fun realizeClass(ptr: Int): Int {
        if (ptr == 0) return 0
        if (isHostClass(ptr) || guest.containsKey(ptr)) return ptr
        classFromStub(ptr)?.let { return it }
        parseClass(ptr)
        if (guest.containsKey(ptr)) return ptr
        val inner = mem.read32(ptr)
        if (inner != 0 && inner != ptr) {
            if (isHostClass(inner)) return inner
            parseClass(inner)
            if (guest.containsKey(inner)) return inner
        }
        val guessed = mem.readCString(mem.read32(ptr + 8)).takeIf { isClassName(it) } ?: "Object"
        val methods = scrapeMethods(ptr)
        val classMethods = classMethodsOf(mem.read32(ptr))
        guest[ptr] = GuestClass(guessed, ptr, Ids.NSObject, 4096, methods, classMethods)
        if (guessed != "Object") classByName.putIfAbsent(guessed, ptr)
        return ptr
    }

    private fun linkedSuper(ptr: Int, self: Int): Int {
        if (ptr == 0 || ptr == self || ptr == 0xFFFFFFFF.toInt()) return Ids.NSObject
        classFromStub(ptr)?.let { return it }
        if (isHostClass(ptr) || guest.containsKey(ptr)) return ptr
        if (looksLikeClass(ptr)) {
            parseClass(ptr)
            if (guest.containsKey(ptr)) return ptr
        }
        return Ids.NSObject
    }

    private fun classFromStub(ptr: Int): Int? {
        if ((ptr ushr 24) != 0xF0) return null
        val id = (ptr - 0xF0000000.toInt()) ushr 1
        val symbol = dynId[id] ?: return null
        val marker = "OBJC_CLASS_\$_"
        val at = symbol.indexOf(marker)
        if (at < 0) return null
        val name = symbol.substring(at + marker.length).substringBefore('\u0000')
        if (!isClassName(name)) return null
        return classByName[name] ?: hostClass(name)
    }

    private fun looksLikeClass(ptr: Int): Boolean {
        if (ptr == 0 || isHostClass(ptr) || isHostObj(ptr) || (ptr ushr 24) == 0xF0) return false
        return findRo(ptr) != null
    }

    private fun hostClass(name: String): Int {
        classByName[name]?.let { return it }
        val id = nextHostClass
        nextHostClass += 0x10
        classByName[name] = id
        superOf[id] = Ids.NSObject
        return id
    }

    private fun readMethodLists(lists: Int): MutableMap<String, Int> {
        val methods = mutableMapOf<String, Int>()
        if (plausibleMethodList(lists)) methods.putAll(readMethods(lists))
        else if (lists != 0) {
            for (i in 0 until 32) {
                val ml = mem.read32(lists + i * 4)
                if (ml == 0) break
                if (plausibleMethodList(ml)) methods.putAll(readMethods(ml))
            }
        }
        return methods
    }

    private fun classMethodsOf(meta: Int): MutableMap<String, Int> {
        val out = mutableMapOf<String, Int>()
        if (meta == 0 || meta == 0xFFFFFFFF.toInt()) return out
        findRo(meta)?.let { out.putAll(readMethods(it.methods)) }
        out.putAll(readMethodLists(mem.read32(meta + 28)))
        if (out.isEmpty()) out.putAll(scrapeMethods(meta))
        return out
    }

    private fun rememberInstance(isa: Int, obj: Int) {
        if (isa != 0 && obj != 0) singletons[isa] = obj
    }

    private fun singleton(cls: Int): Int {
        singletons[cls]?.let { return it }
        val realized = if (guest.containsKey(cls) || isHostClass(cls)) cls else realizeClass(cls)
        singletons[realized]?.let { return it }
        return guestOrder.lastOrNull { obj ->
            val isa = if (isHostObj(obj)) objs[obj] ?: 0 else mem.read32(obj)
            isa == cls || isa == realized
        } ?: 0
    }

    private fun readMethods(list: Int): MutableMap<String, Int> {
        val out = mutableMapOf<String, Int>()
        if (list == 0) return out
        val raw = mem.read32(list)
        val relative = raw < 0
        val entsize = ((raw and 0xFFFF).takeIf { it >= 8 } ?: 12)
        val count = mem.read32(list + 4).coerceIn(0, 8000)
        var p = list + 8
        repeat(count) {
            if (relative) {
                val name = mem.readCString(p + mem.read32(p))
                val imp = p + 8 + mem.read32(p + 8)
                if (name.isNotEmpty()) out[name] = imp
            } else {
                val name = mem.readCString(mem.read32(p))
                val imp = mem.read32(p + 8)
                if (name.isNotEmpty() && imp != 0) out[name] = imp
            }
            p += entsize
        }
        return out
    }

    private fun sel(name: String): Int = selCache.getOrPut(name) {
        val p = selHeap
        selHeap += name.length + 8
        mem.writeCString(p, name)
        p
    }

    private fun selName(p: Int): String {
        if (p == 0) return ""
        selCache.entries.firstOrNull { it.value == p }?.let { return it.key }
        return mem.readCString(p)
    }

    private fun allocate(cls: Int): Int {
        val g = guest[cls]
        return if (g != null) allocGuest(cls, g.instanceSize) else allocHost(cls)
    }

    private fun classOf(obj: Int): Int {
        if (obj == 0) return 0
        if (isHostClass(obj) || guest.containsKey(obj)) return obj
        if (isHostObj(obj)) return objs[obj] ?: 0
        if (looksLikeClass(obj)) {
            parseClass(obj)
            if (guest.containsKey(obj)) return obj
        }
        return mem.read32(obj)
    }

    private fun methodImp(cls: Int, name: String): Int {
        val imp = lookupInstance(cls, name)
        return if (imp is GuestImp) imp.addr else 0
    }

    private fun perform(target: Int, name: String, a2: Int, a3: Int) {
        when (val imp = lookup(target, name)) {
            is GuestImp -> cpu.r[0] = callGuest(imp.addr, target, sel(name), a2, a3)
            is HostImp -> {
                cpu.r[0] = target
                cpu.r[2] = a2
                cpu.r[3] = a3
                imp.fn()
            }
            null -> cpu.r[0] = 0
        }
    }

    private fun writeKey(self: Int, key: String, value: Int) {
        if (key.isEmpty()) return
        val setter = "set" + key.replaceFirstChar { it.uppercaseChar() } + ":"
        val imp = lookup(self, setter)
        if (imp is GuestImp) callGuest(imp.addr, self, sel(setter), value, 0)
        else props.getOrPut(self) { HashMap() }[key] = value
    }

    private fun readKey(self: Int, key: String): Int {
        if (key.isEmpty()) return 0
        val imp = lookup(self, key)
        if (imp is GuestImp) return callGuest(imp.addr, self, sel(key), 0, 0)
        return props[self]?.get(key) ?: 0
    }

    private fun sameText(a: Int, b: Int): Boolean {
        val left = strings[a] ?: cfText(a) ?: return false
        val right = strings[b] ?: cfText(b) ?: return false
        return left == right
    }

    private fun cfText(p: Int): String? {
        val len = mem.read32(p + 12)
        val chars = mem.read32(p + 8)
        if (chars == 0 || len !in 0..100_000) return null
        if (mem.read32(p) != Ids.NSString && mem.read32(p + 4) != 0x7C8) return null
        return mem.readCString(chars).take(len)
    }

    private fun cString(text: String): Int {
        val p = heap
        heap += text.length + 1
        mem.writeCString(p, text)
        return p
    }

    private fun enumerate(collection: Int, state: Int, buffer: Int) {
        if (state == 0 || buffer == 0 || mem.read32(state) != 0) {
            cpu.r[0] = 0
            return
        }
        val items = lists[collection].orEmpty()
        mem.write32(state, 1)
        mem.write32(state + 4, buffer)
        mem.write32(state + 8, state + 16)
        items.forEachIndexed { i, obj -> mem.write32(buffer + i * 4, obj) }
        cpu.r[0] = items.size
    }

    private fun readString(p: Int): String {
        if (p == 0) return ""
        strings[p]?.let { return it }
        val flags = mem.read32(p + 4)
        val chars = mem.read32(p + 8)
        val len = mem.read32(p + 12)
        val isa = mem.read32(p)
        val flag = flags and 0x7FF
        if (chars != 0 && len in 0..100_000 && (isa == Ids.NSString || flag == 0x7C8 || flag == 0x7D0)) {
            val text = mem.readCString(chars)
            return if (len == 0) text else text.take(len)
        }
        return mem.readCString(p)
    }

    private fun objcString(p: Int): String {
        val text = readString(p)
        return if (isClassName(text)) text else ""
    }

    private fun makeString(text: String): Int {
        val o = allocHost(Ids.NSString)
        strings[o] = text
        return o
    }

    private fun allocHost(cls: Int): Int {
        val p = 0xE2000000.toInt() or (nextObj shl 4)
        nextObj++
        objs[p] = cls
        rememberInstance(cls, p)
        if (cls == Ids.UIWindow) {
            val v = view(p)
            v.w = width.toFloat()
            v.h = height.toFloat()
        }
        return p
    }

    private fun allocGuest(isa: Int, size: Int): Int {
        val p = heap
        val n = size.coerceAtLeast(4)
        heap += (n + 15) and 15.inv()
        for (i in 0 until n step 4) mem.write32(p + i, 0)
        mem.write32(p, isa)
        guestOrder.add(p)
        rememberInstance(isa, p)
        return p
    }

    private fun findClass(name: String): Int? {
        if (name.isEmpty()) return null
        classByName[name]?.let { return it }
        guest.values.firstOrNull { it.name == name }?.let { return it.addr }
        if (!isClassName(name)) return null
        val addr = findClassInImage(name)
        return if (addr != 0) addr else null
    }

    /** Arm the display link the delegate created. The frame thread draws it in slices. */
    private fun phoneRunLoop() {
        pumpDirector()
        if (links.none { it.active }) {
            val view = launchedView()
            if (view != 0) armView(view) else pumpEagl()
        }
    }

    private fun serviceTimers() {
        val due = timers.toList()
        for (t in due) {
            t.left--
            if (t.left <= 0) {
                invoke(t.target, t.sel)
                if (t.repeats) t.left = t.every else timers.remove(t)
            }
        }
    }

    private fun activateDrawLink() {
        if (links.any { it.active }) return
        val link = links.firstOrNull {
            it.sel == "drawView:" || it.sel == "mainLoop:" || it.sel == "drawScene" || it.sel == "mainLoop" || it.sel == "step"
        } ?: return
        link.active = true
    }

    private fun beginFrame(link: Link) {
        if (!setupDone && link.sel == "drawView:") {
            setupDone = true
            val setup = lookup(link.target, "setup")
            if (setup is GuestImp) {
                enterGuest(setup.addr, link.target, sel("setup"), 0, 0)
                cpu.run(slice, haltOnCap = false)
                return
            }
            val start = lookup(link.target, "start")
            if (start is GuestImp) {
                enterGuest(start.addr, link.target, sel("start"), 0, 0)
                cpu.run(slice, haltOnCap = false)
                return
            }
        }
        val imp = lookup(link.target, link.sel) ?: recoverImp(link.sel).takeIf { it != 0 }?.let { GuestImp(it) }
        when (imp) {
            is GuestImp -> {
                cpu.r[0] = link.target
                cpu.r[1] = sel(link.sel)
                cpu.r[2] = link.obj
                cpu.lr = ArmCpu.SENTINEL
                cpu.branchTo(imp.addr)
                cpu.run(slice, haltOnCap = false)
            }
            is HostImp -> {
                cpu.r[0] = link.target
                cpu.r[1] = sel(link.sel)
                cpu.r[2] = link.obj
                imp.fn()
            }
            null -> Unit
        }
    }

    private fun launchedView(): Int {
        val root = roots[keyWindow] ?: 0
        val installed = if (root != 0) props[root]?.get("view") ?: 0 else 0
        if (installed != 0) return installed
        for (obj in guestOrder.asReversed()) {
            val g = guest[classOf(obj)] ?: continue
            rescan(g)
            if (g.methods.containsKey("drawView:") || g.methods.containsKey("start") || g.name.contains("EAGL")) {
                return obj
            }
        }
        return 0
    }

    private fun className(self: Int): String {
        if (isHostClass(self)) return classByName.entries.firstOrNull { it.value == self }?.key ?: "Class"
        if (guest.containsKey(self)) return guest[self]!!.name
        if (!isHostObj(self) && looksLikeClass(self)) parseClass(self)
        if (guest.containsKey(self)) return guest[self]!!.name
        val isa = if (isHostObj(self)) objs[self] ?: 0 else mem.read32(self)
        if (!isHostClass(isa) && looksLikeClass(isa)) parseClass(isa)
        guest[isa]?.let { return it.name }
        return classByName.entries.firstOrNull { it.value == isa }?.key ?: "Object"
    }

    private fun isHostObj(p: Int) = (p and 0xFF000000.toInt()) == 0xE2000000.toInt() && objs.containsKey(p)
    private fun isHostClass(p: Int) = (p ushr 16) == 0xE100

    private fun view(p: Int) = views.getOrPut(p) { ViewState() }

    private fun installWindow(owner: Int, win: Int) {
        if (win == 0) return
        props.getOrPut(owner) { HashMap() }["window"] = win
        keyWindow = win
        appear(roots[win] ?: 0)
    }

    private fun isViewLoop(sel: String): Boolean {
        return sel == "start" || sel == "stop" || sel == "setup" || sel == "drawView:" || sel == "layoutSubviews"
    }

    private fun keepMethod(self: Int, sel: String, imp: Int) {
        val isa = when {
            guest.containsKey(self) -> self
            isHostObj(self) -> objs[self] ?: return
            else -> mem.read32(self)
        }
        guest[isa]?.methods?.putIfAbsent(sel, imp)
    }

    private fun armView(view: Int) {
        if (view == 0 || links.any { it.target == view }) return
        links.add(Link(view, "drawView:", true, allocHost(Ids.CADisplayLink)))
    }

    private fun isAdClass(name: String): Boolean {
        return name.startsWith("GAD") || name.startsWith("AdMob") || name.startsWith("DFP") ||
            name.contains("Interstitial") || name.contains("AdView") || name.contains("BannerView")
    }

    private fun pumpEagl() {
        if (cpu.halt != null) return
        if (gles.batches > 0 && links.any { it.active }) return
        val cls = guest.values.firstOrNull { it.methods.containsKey("drawView:") }
            ?: guest.values.firstOrNull { it.name.contains("EAGL") }
            ?: guest.values.firstOrNull { it.name == "Object" && singletons.containsKey(it.addr) }
            ?: return
        rescan(cls)
        var view = 0
        val inst = bindSel(cls, "instance", true)
        if (inst != 0) view = callGuest(inst, cls.addr, sel("instance"), 0, 0, 1_000_000, noteCap = false)
        if (view == 0) view = singleton(cls.addr)
        if (view == 0 || cpu.halt != null) return
        if (links.none { it.active }) {
            val start = bindSel(cls, "start", false)
            if (start != 0) callGuest(start, view, sel("start"), 0, 0, 2_000_000, noteCap = false)
        }
        if (cpu.halt != null || links.any { it.active }) return
        armView(view)
    }

    private fun note(line: String) {
        if (log.length < 4000) log.append(line).append('\n')
    }

    private fun on(cls: Int, sel: String, body: () -> Unit) {
        instanceMethods.getOrPut(cls) { HashMap() }[sel] = body
    }

    private fun onClass(cls: Int, sel: String, body: () -> Unit) {
        classMethods.getOrPut(cls) { HashMap() }[sel] = body
    }

    private fun registerMethods() {
        onClass(Ids.NSObject, "alloc") { cpu.r[0] = allocate(cpu.r[0]) }
        onClass(Ids.NSObject, "allocWithZone:") { cpu.r[0] = allocate(cpu.r[0]) }
        onClass(Ids.NSObject, "new") {
            val cls = cpu.r[0]
            val obj = if (guest.containsKey(cls)) allocGuest(cls, guest[cls]!!.instanceSize) else allocHost(cls)
            cpu.r[0] = obj
        }
        onClass(Ids.NSObject, "class") { }
        on(Ids.NSObject, "init") { }
        on(Ids.NSObject, "retain") { }
        on(Ids.NSObject, "release") { }
        on(Ids.NSObject, "autorelease") { }
        on(Ids.NSObject, "class") { cpu.r[0] = if (isHostObj(cpu.r[0])) objs[cpu.r[0]] ?: 0 else mem.read32(cpu.r[0]) }
        on(Ids.NSObject, "description") { cpu.r[0] = makeString("<${className(cpu.r[0])}>") }
        on(Ids.NSObject, "respondsToSelector:") {
            val name = selName(cpu.r[2])
            cpu.r[0] = if (lookup(cpu.r[0], name) != null) 1 else 0
        }
        on(Ids.NSObject, "isKindOfClass:") { cpu.r[0] = 1 }
        on(Ids.NSObject, "performSelector:") { invoke(cpu.r[0], selName(cpu.r[2])) }
        on(Ids.NSObject, "performSelector:withObject:") { perform(cpu.r[0], selName(cpu.r[2]), cpu.r[3], 0) }
        on(Ids.NSObject, "performSelector:withObject:withObject:") {
            perform(cpu.r[0], selName(cpu.r[2]), cpu.r[3], mem.read32(cpu.r[13]))
        }
        on(Ids.NSObject, "methodForSelector:") { cpu.r[0] = methodImp(classOf(cpu.r[0]), selName(cpu.r[2])) }
        onClass(Ids.NSObject, "instanceMethodForSelector:") { cpu.r[0] = methodImp(cpu.r[0], selName(cpu.r[2])) }
        onClass(Ids.NSObject, "instancesRespondToSelector:") {
            cpu.r[0] = if (lookupInstance(cpu.r[0], selName(cpu.r[2])) != null) 1 else 0
        }
        onClass(Ids.NSObject, "superclass") {
            val c = cpu.r[0]
            cpu.r[0] = guest[c]?.superPtr ?: superOf[c] ?: 0
        }
        on(Ids.NSObject, "copy") { }
        on(Ids.NSObject, "mutableCopy") { }
        on(Ids.NSObject, "hash") { }
        on(Ids.NSObject, "isEqual:") { cpu.r[0] = if (cpu.r[0] == cpu.r[2] || sameText(cpu.r[0], cpu.r[2])) 1 else 0 }
        on(Ids.NSObject, "isMemberOfClass:") { cpu.r[0] = if (classOf(cpu.r[0]) == cpu.r[2]) 1 else 0 }
        on(Ids.NSObject, "forwardingTargetForSelector:") { cpu.r[0] = 0 }
        on(Ids.NSObject, "methodSignatureForSelector:") { cpu.r[0] = 0 }
        on(Ids.NSObject, "doesNotRecognizeSelector:") { }
        on(Ids.NSObject, "setValue:forKey:") { writeKey(cpu.r[0], readString(cpu.r[3]), cpu.r[2]) }
        on(Ids.NSObject, "valueForKey:") { cpu.r[0] = readKey(cpu.r[0], readString(cpu.r[2])) }
        on(Ids.NSObject, "setValue:forUndefinedKey:") { }
        on(Ids.NSObject, "valueForUndefinedKey:") { cpu.r[0] = 0 }
        on(Ids.NSObject, "setWindow:") { installWindow(cpu.r[0], cpu.r[2]) }
        on(Ids.NSObject, "window") { cpu.r[0] = props[cpu.r[0]]?.get("window") ?: keyWindow }
        on(Ids.NSObject, "setView:") { props.getOrPut(cpu.r[0]) { HashMap() }["view"] = cpu.r[2] }
        on(Ids.NSObject, "view") { cpu.r[0] = props[cpu.r[0]]?.get("view") ?: 0 }
        on(Ids.NSObject, "setRootViewController:") {
            roots[cpu.r[0]] = cpu.r[2]
            appear(cpu.r[2])
        }
        onClass(Ids.NSNull, "null") {
            if (nsNull == 0) nsNull = allocHost(Ids.NSNull)
            cpu.r[0] = nsNull
        }

        on(Ids.UIView, "initWithFrame:") { applyFrame(cpu.r[0], cpu.r[13]); cpu.r[0] = cpu.r[0] }
        on(Ids.UIView, "setFrame:") { applyFrame(cpu.r[0], cpu.r[13]) }
        on(Ids.UIView, "setBounds:") {
            val v = view(cpu.r[0])
            val sp = cpu.r[13]
            v.w = Float.fromBits(mem.read32(sp + 8))
            v.h = Float.fromBits(mem.read32(sp + 12))
        }
        on(Ids.UIView, "setCenter:") {
            val v = view(cpu.r[0])
            val cx = cpu.getS(0)
            val cy = cpu.getS(1)
            v.x = cx - v.w / 2f
            v.y = cy - v.h / 2f
        }
        on(Ids.UIView, "setBackgroundColor:") { view(cpu.r[0]).bg = colors[cpu.r[2]] ?: 0 }
        on(Ids.UIView, "addSubview:") {
            val child = cpu.r[2]
            if (child != 0) view(cpu.r[0]).subviews.add(child)
        }
        on(Ids.UIView, "removeFromSuperview") { }
        on(Ids.UIView, "setHidden:") { view(cpu.r[0]).hidden = cpu.r[2] != 0 }
        on(Ids.UIView, "setAlpha:") { view(cpu.r[0]).alpha = cpu.getS(0) }
        on(Ids.UIView, "bounds") {
            val v = views[cpu.r[1]]
            writeRect(
                cpu.r[0], 0f, 0f,
                v?.w?.takeIf { it > 0f } ?: width.toFloat(),
                v?.h?.takeIf { it > 0f } ?: height.toFloat()
            )
        }
        on(Ids.UIView, "frame") {
            val v = views[cpu.r[1]]
            writeRect(
                cpu.r[0], v?.x ?: 0f, v?.y ?: 0f,
                v?.w?.takeIf { it > 0f } ?: width.toFloat(),
                v?.h?.takeIf { it > 0f } ?: height.toFloat()
            )
        }
        on(Ids.UIView, "contentScaleFactor") { cpu.r[0] = 0x3F800000 }
        on(Ids.UIView, "setContentScaleFactor:") { }
        on(Ids.CAEAGLLayer, "setDrawableProperties:") { }
        on(Ids.CAEAGLLayer, "setContentsScale:") { }
        on(Ids.UIView, "setOpaque:") { }
        on(Ids.UIView, "setClipsToBounds:") { }
        on(Ids.UIView, "setUserInteractionEnabled:") { }
        on(Ids.UIView, "setNeedsDisplay") { }
        on(Ids.UIView, "setNeedsLayout") { }
        on(Ids.UIView, "setAutoresizingMask:") { }
        on(Ids.UIView, "setContentMode:") { }
        on(Ids.UIView, "setTag:") { }
        on(Ids.UIView, "layoutSubviews") { }
        on(Ids.UIView, "layer") { cpu.r[0] = allocHost(Ids.CALayer) }
        on(Ids.UIWindow, "setRootViewController:") {
            roots[cpu.r[0]] = cpu.r[2]
            appear(cpu.r[2])
        }
        on(Ids.UIWindow, "rootViewController") { cpu.r[0] = roots[cpu.r[0]] ?: 0 }
        on(Ids.UIWindow, "makeKeyAndVisible") {
            keyWindow = cpu.r[0]
            appear(roots[cpu.r[0]] ?: 0)
        }
        on(Ids.UINavigationController, "visibleViewController") { cpu.r[0] = roots[cpu.r[0]] ?: cpu.r[0] }
        on(Ids.UINavigationController, "topViewController") { cpu.r[0] = roots[cpu.r[0]] ?: cpu.r[0] }
        on(Ids.UINavigationController, "initWithRootViewController:") { roots[cpu.r[0]] = cpu.r[2] }
        onClass(Ids.UIApplication, "sharedApplication") { cpu.r[0] = uiApp }
        on(Ids.UIApplication, "setStatusBarHidden:") { }
        on(Ids.UIApplication, "setStatusBarHidden:withAnimation:") { }
        onClass(Ids.NSNotificationCenter, "defaultCenter") {
            if (noteCenter == 0) noteCenter = allocHost(Ids.NSNotificationCenter)
            cpu.r[0] = noteCenter
        }
        on(Ids.NSNotificationCenter, "addObserver:selector:name:object:") {
            val name = selName(cpu.r[3])
            if (name.isNotEmpty()) observers.add(Observer(cpu.r[2], name))
        }
        on(Ids.NSNotificationCenter, "removeObserver:") {
            observers.removeAll { it.target == cpu.r[2] }
        }

        onClass(Ids.UIColor, "yellowColor") { cpu.r[0] = solid(0xFFFFFF00.toInt()) }
        onClass(Ids.UIColor, "cyanColor") { cpu.r[0] = solid(0xFF00FFFF.toInt()) }
        onClass(Ids.UIColor, "greenColor") { cpu.r[0] = solid(0xFF34C759.toInt()) }
        onClass(Ids.UIColor, "redColor") { cpu.r[0] = solid(0xFFFF3B30.toInt()) }
        onClass(Ids.UIColor, "blueColor") { cpu.r[0] = solid(0xFF007AFF.toInt()) }
        onClass(Ids.UIColor, "whiteColor") { cpu.r[0] = solid(0xFFFFFFFF.toInt()) }
        onClass(Ids.UIColor, "blackColor") { cpu.r[0] = solid(0xFF000000.toInt()) }
        onClass(Ids.UIColor, "grayColor") { cpu.r[0] = solid(0xFF8E8E93.toInt()) }
        onClass(Ids.UIColor, "clearColor") { cpu.r[0] = solid(0) }
        onClass(Ids.UIColor, "colorWithRed:green:blue:alpha:") {
            cpu.r[0] = solid(pack(cpu.getS(0), cpu.getS(1), cpu.getS(2), cpu.getS(3)))
        }
        onClass(Ids.UIColor, "colorWithWhite:alpha:") {
            val w = cpu.getS(0)
            cpu.r[0] = solid(pack(w, w, w, cpu.getS(1)))
        }

        onClass(Ids.UIScreen, "mainScreen") { cpu.r[0] = allocHost(Ids.UIScreen) }
        on(Ids.UIScreen, "bounds") { writeRect(cpu.r[0], 0f, 0f, width.toFloat(), height.toFloat()) }
        on(Ids.UIScreen, "scale") { cpu.setS(0, 1f); cpu.r[0] = 0x3F800000 }

        onClass(Ids.UIImage, "imageNamed:") { cpu.r[0] = loadImage(readString(cpu.r[2])) }
        onClass(Ids.UIImage, "imageWithContentsOfFile:") { cpu.r[0] = loadImage(readString(cpu.r[2])) }
        onClass(Ids.UIImage, "imageWithData:") {
            val bytes = blobs[cpu.r[2]]
            cpu.r[0] = if (bytes == null) 0 else imageFrom(bytes)
        }
        on(Ids.UIImage, "CGImage") { cpu.r[0] = if (images.containsKey(cpu.r[0])) cpu.r[0] else 0 }
        on(Ids.UIImage, "size") {
            val img = images[cpu.r[1]]
            mem.write32(cpu.r[0], (img?.w ?: 0).toFloat().toRawBits())
            mem.write32(cpu.r[0] + 4, (img?.h ?: 0).toFloat().toRawBits())
        }
        on(Ids.UIImage, "scale") { cpu.r[0] = 0x3F800000 }
        on(Ids.UIImageView, "initWithImage:") {
            val img = images[cpu.r[2]]
            val v = view(cpu.r[0])
            if (img != null) {
                v.image = img.pixels; v.imageW = img.w; v.imageH = img.h
                v.w = img.w.toFloat(); v.h = img.h.toFloat()
            }
        }
        on(Ids.UIImageView, "setImage:") {
            val img = images[cpu.r[2]]
            val v = view(cpu.r[0])
            if (img != null) {
                v.image = img.pixels; v.imageW = img.w; v.imageH = img.h
            }
        }
        on(Ids.UILabel, "setText:") { view(cpu.r[0]).text = readString(cpu.r[2]) }
        on(Ids.UILabel, "setTextColor:") { view(cpu.r[0]).textColor = colors[cpu.r[2]] ?: 0xFFFFFFFF.toInt() }
        on(Ids.UILabel, "setFont:") { }
        on(Ids.UILabel, "setTextAlignment:") { }
        on(Ids.UILabel, "setNumberOfLines:") { }
        onClass(Ids.UIFont, "systemFontOfSize:") { cpu.r[0] = allocHost(Ids.UIFont) }
        onClass(Ids.UIFont, "boldSystemFontOfSize:") { cpu.r[0] = allocHost(Ids.UIFont) }

        onClass(Ids.CADisplayLink, "displayLinkWithTarget:selector:") {
            val obj = allocHost(Ids.CADisplayLink)
            links.add(Link(cpu.r[2], selName(cpu.r[3]), false, obj))
            cpu.r[0] = obj
        }
        on(Ids.CADisplayLink, "setFrameInterval:") { }
        on(Ids.CADisplayLink, "addToRunLoop:forMode:") {
            links.firstOrNull { it.obj == cpu.r[0] }?.active = true
        }
        on(Ids.CADisplayLink, "invalidate") {
            links.removeAll { it.obj == cpu.r[0] }
        }
        onClass(Ids.NSTimer, "scheduledTimerWithTimeInterval:target:selector:userInfo:repeats:") {
            val lo = cpu.r[2].toLong() and 0xFFFFFFFFL
            val hi = cpu.r[3].toLong() and 0xFFFFFFFFL
            val seconds = Double.fromBits((hi shl 32) or lo)
            val sp = cpu.r[13]
            val every = (seconds * 60.0).toInt().coerceAtLeast(1)
            val repeats = mem.read32(sp + 12) != 0
            timers.add(Timer(mem.read32(sp), selName(mem.read32(sp + 4)), every, every, repeats))
            cpu.r[0] = allocHost(Ids.NSTimer)
        }
        onClass(Ids.NSRunLoop, "mainRunLoop") { cpu.r[0] = allocHost(Ids.NSRunLoop) }
        onClass(Ids.NSRunLoop, "currentRunLoop") { cpu.r[0] = allocHost(Ids.NSRunLoop) }

        onClass(Ids.NSBundle, "mainBundle") { cpu.r[0] = allocHost(Ids.NSBundle) }
        on(Ids.NSBundle, "bundlePath") { cpu.r[0] = makeString("/var/mobile/Applications/emu/" + ipa.displayName + ".app") }
        on(Ids.NSBundle, "resourcePath") { cpu.r[0] = makeString("/var/mobile/Applications/emu/" + ipa.displayName + ".app") }
        on(Ids.NSBundle, "bundleIdentifier") { cpu.r[0] = makeString(ipa.bundleId) }
        on(Ids.NSBundle, "infoDictionary") { cpu.r[0] = allocHost(Ids.NSDictionary) }
        on(Ids.NSBundle, "objectForInfoDictionaryKey:") {
            val key = readString(cpu.r[2])
            val value = ipa.info[key] as? String
            cpu.r[0] = if (value == null) 0 else makeString(value)
        }
        on(Ids.NSBundle, "pathForResource:ofType:") { cpu.r[0] = resourcePath(readString(cpu.r[2]), readString(cpu.r[3])) }
        on(Ids.NSBundle, "pathForResource:ofType:inDirectory:") {
            cpu.r[0] = resourcePath(readString(cpu.r[2]), readString(cpu.r[3]))
        }

        onClass(Ids.NSString, "stringWithUTF8String:") { cpu.r[0] = makeString(mem.readCString(cpu.r[2])) }
        onClass(Ids.NSString, "stringWithString:") { cpu.r[0] = makeString(readString(cpu.r[2])) }
        onClass(Ids.NSString, "stringWithFormat:") { cpu.r[0] = makeString(readString(cpu.r[2])) }
        on(Ids.NSString, "UTF8String") { cpu.r[0] = cString(readString(cpu.r[0])) }
        on(Ids.NSString, "cString") { cpu.r[0] = cString(readString(cpu.r[0])) }
        on(Ids.NSString, "cStringUsingEncoding:") { cpu.r[0] = cString(readString(cpu.r[0])) }
        on(Ids.NSString, "length") { cpu.r[0] = readString(cpu.r[0]).length }
        on(Ids.NSString, "isEqualToString:") {
            cpu.r[0] = if (readString(cpu.r[0]) == readString(cpu.r[2])) 1 else 0
        }
        on(Ids.NSString, "hasPrefix:") { cpu.r[0] = if (readString(cpu.r[0]).startsWith(readString(cpu.r[2]))) 1 else 0 }
        on(Ids.NSString, "hasSuffix:") { cpu.r[0] = if (readString(cpu.r[0]).endsWith(readString(cpu.r[2]))) 1 else 0 }
        on(Ids.NSString, "characterAtIndex:") {
            val s = readString(cpu.r[0])
            val i = cpu.r[2]
            cpu.r[0] = if (i in s.indices) s[i].code else 0
        }
        on(Ids.NSString, "intValue") { cpu.r[0] = readString(cpu.r[0]).toIntOrNull() ?: 0 }
        on(Ids.NSString, "floatValue") { cpu.r[0] = (readString(cpu.r[0]).toFloatOrNull() ?: 0f).toRawBits() }
        on(Ids.NSString, "doubleValue") {
            val bits = (readString(cpu.r[0]).toDoubleOrNull() ?: 0.0).toRawBits()
            cpu.r[0] = bits.toInt()
            cpu.r[1] = (bits ushr 32).toInt()
        }
        on(Ids.NSString, "boolValue") {
            val s = readString(cpu.r[0]).lowercase()
            cpu.r[0] = if (s == "1" || s == "yes" || s == "true" || (s.toIntOrNull() ?: 0) != 0) 1 else 0
        }
        on(Ids.NSString, "lowercaseString") { cpu.r[0] = makeString(readString(cpu.r[0]).lowercase()) }
        on(Ids.NSString, "uppercaseString") { cpu.r[0] = makeString(readString(cpu.r[0]).uppercase()) }
        on(Ids.NSString, "stringByAppendingString:") {
            cpu.r[0] = makeString(readString(cpu.r[0]) + readString(cpu.r[2]))
        }
        on(Ids.NSString, "stringByAppendingPathComponent:") {
            val a = readString(cpu.r[0]).trimEnd('/')
            val b = readString(cpu.r[2]).trimStart('/')
            cpu.r[0] = makeString(if (a.isEmpty()) b else "$a/$b")
        }
        on(Ids.NSString, "stringByAppendingPathExtension:") {
            val ext = readString(cpu.r[2])
            val base = readString(cpu.r[0])
            cpu.r[0] = makeString(if (ext.isEmpty()) base else "$base.$ext")
        }
        on(Ids.NSString, "stringByDeletingPathExtension") {
            val s = readString(cpu.r[0])
            val slash = s.lastIndexOf('/')
            val dot = s.lastIndexOf('.')
            cpu.r[0] = makeString(if (dot > slash) s.substring(0, dot) else s)
        }
        on(Ids.NSString, "stringByDeletingLastPathComponent") {
            val s = readString(cpu.r[0]).trimEnd('/')
            val slash = s.lastIndexOf('/')
            cpu.r[0] = makeString(if (slash <= 0) "" else s.substring(0, slash))
        }
        on(Ids.NSString, "lastPathComponent") {
            cpu.r[0] = makeString(readString(cpu.r[0]).trimEnd('/').substringAfterLast('/'))
        }
        on(Ids.NSString, "pathExtension") {
            val file = readString(cpu.r[0]).substringAfterLast('/')
            cpu.r[0] = makeString(if (file.contains('.')) file.substringAfterLast('.') else "")
        }
        on(Ids.NSString, "substringFromIndex:") {
            val s = readString(cpu.r[0])
            val i = cpu.r[2].coerceIn(0, s.length)
            cpu.r[0] = makeString(s.substring(i))
        }
        on(Ids.NSString, "substringToIndex:") {
            val s = readString(cpu.r[0])
            val i = cpu.r[2].coerceIn(0, s.length)
            cpu.r[0] = makeString(s.substring(0, i))
        }
        on(Ids.NSString, "substringWithRange:") {
            val s = readString(cpu.r[0])
            val loc = mem.read32(cpu.r[13]).coerceIn(0, s.length)
            val end = (loc + mem.read32(cpu.r[13] + 4)).coerceIn(loc, s.length)
            cpu.r[0] = makeString(s.substring(loc, end))
        }
        on(Ids.NSString, "rangeOfString:") {
            val hay = readString(cpu.r[1])
            val needle = readString(cpu.r[3])
            val at = if (needle.isEmpty()) -1 else hay.indexOf(needle)
            mem.write32(cpu.r[0], if (at < 0) 0x7FFFFFFF else at)
            mem.write32(cpu.r[0] + 4, if (at < 0) 0 else needle.length)
        }
        on(Ids.NSString, "componentsSeparatedByString:") {
            val parts = readString(cpu.r[0]).split(readString(cpu.r[2]))
            val arr = allocHost(Ids.NSArray)
            lists[arr] = parts.map { makeString(it) }.toMutableList()
            cpu.r[0] = arr
        }

        onClass(Ids.NSMutableArray, "array") { cpu.r[0] = allocHost(Ids.NSMutableArray).also { lists[it] = mutableListOf() } }
        onClass(Ids.NSArray, "array") { cpu.r[0] = allocHost(Ids.NSArray).also { lists[it] = mutableListOf() } }
        on(Ids.NSArray, "count") { cpu.r[0] = lists[cpu.r[0]]?.size ?: 0 }
        on(Ids.NSArray, "objectAtIndex:") {
            val list = lists[cpu.r[0]]
            val i = cpu.r[2]
            cpu.r[0] = if (list != null && i in list.indices) list[i] else 0
        }
        on(Ids.NSMutableArray, "addObject:") { lists.getOrPut(cpu.r[0]) { mutableListOf() }.add(cpu.r[2]) }
        on(Ids.NSArray, "countByEnumeratingWithState:objects:count:") { enumerate(cpu.r[0], cpu.r[2], cpu.r[3]) }
        on(Ids.NSArray, "firstObject") { cpu.r[0] = lists[cpu.r[0]]?.firstOrNull() ?: 0 }
        on(Ids.NSArray, "lastObject") { cpu.r[0] = lists[cpu.r[0]]?.lastOrNull() ?: 0 }
        on(Ids.NSArray, "containsObject:") {
            cpu.r[0] = if (lists[cpu.r[0]]?.contains(cpu.r[2]) == true) 1 else 0
        }
        onClass(Ids.NSMutableDictionary, "dictionary") {
            cpu.r[0] = allocHost(Ids.NSMutableDictionary).also { dicts[it] = mutableMapOf() }
        }
        onClass(Ids.NSDictionary, "dictionary") {
            cpu.r[0] = allocHost(Ids.NSDictionary).also { dicts[it] = mutableMapOf() }
        }
        on(Ids.NSDictionary, "objectForKey:") { cpu.r[0] = dicts[cpu.r[0]]?.get(readString(cpu.r[2])) ?: 0 }
        on(Ids.NSMutableDictionary, "setObject:forKey:") {
            dicts.getOrPut(cpu.r[0]) { mutableMapOf() }[readString(cpu.r[3])] = cpu.r[2]
        }
        onClass(Ids.NSNumber, "numberWithInt:") { cpu.r[0] = allocHost(Ids.NSNumber).also { numbers[it] = cpu.r[2] } }
        onClass(Ids.NSNumber, "numberWithBool:") { cpu.r[0] = allocHost(Ids.NSNumber).also { numbers[it] = cpu.r[2] } }
        on(Ids.NSNumber, "intValue") { cpu.r[0] = numbers[cpu.r[0]] ?: 0 }
        on(Ids.NSNumber, "boolValue") { cpu.r[0] = if ((numbers[cpu.r[0]] ?: 0) != 0) 1 else 0 }
        onClass(Ids.NSFileManager, "defaultManager") { cpu.r[0] = allocHost(Ids.NSFileManager) }
        on(Ids.NSFileManager, "fileExistsAtPath:") {
            val path = readString(cpu.r[2]).substringAfterLast("/")
            cpu.r[0] = if (ipa.files.keys.any { it.substringAfterLast("/") == path }) 1 else 0
        }
        onClass(Ids.NSUserDefaults, "standardUserDefaults") { cpu.r[0] = allocHost(Ids.NSUserDefaults) }
        on(Ids.NSUserDefaults, "setObject:forKey:") { prefs[readString(cpu.r[3])] = readString(cpu.r[2]) }
        on(Ids.NSUserDefaults, "objectForKey:") { cpu.r[0] = prefs[readString(cpu.r[2])]?.let { makeString(it) } ?: 0 }
        on(Ids.NSUserDefaults, "stringForKey:") { cpu.r[0] = prefs[readString(cpu.r[2])]?.let { makeString(it) } ?: 0 }
        on(Ids.NSUserDefaults, "boolForKey:") { cpu.r[0] = if (prefs[readString(cpu.r[2])] == "1") 1 else 0 }
        on(Ids.NSUserDefaults, "integerForKey:") { cpu.r[0] = prefs[readString(cpu.r[2])]?.toIntOrNull() ?: 0 }
        on(Ids.NSUserDefaults, "synchronize") { cpu.r[0] = 1 }

        onClass(Ids.NSData, "dataWithContentsOfFile:") {
            val bytes = ipaFile(readString(cpu.r[2]))
            if (bytes == null) cpu.r[0] = 0
            else cpu.r[0] = allocHost(Ids.NSData).also { blobs[it] = bytes }
        }
        on(Ids.NSData, "length") { cpu.r[0] = blobs[cpu.r[0]]?.size ?: 0 }
        on(Ids.NSData, "bytes") {
            val bytes = blobs[cpu.r[0]]
            if (bytes == null) cpu.r[0] = 0
            else {
                val p = heap
                heap += bytes.size + 4
                mem.writeBytes(p, bytes)
                cpu.r[0] = p
            }
        }
        onClass(Ids.CALayer, "layer") { cpu.r[0] = allocHost(Ids.CALayer) }
        onClass(Ids.CAEAGLLayer, "layer") { cpu.r[0] = allocHost(Ids.CAEAGLLayer) }
        onClass(Ids.EAGLContext, "setCurrentContext:") { cpu.r[0] = 1 }
        on(Ids.EAGLContext, "initWithAPI:") { }
        on(Ids.EAGLContext, "renderbufferStorage:fromDrawable:") { cpu.r[0] = 1 }
        on(Ids.EAGLContext, "presentRenderbuffer:") {
            gles.copyTo(pixels)
            cpu.r[0] = 1
        }
        on(Ids.NSSet, "count") { cpu.r[0] = lists[cpu.r[0]]?.size ?: 0 }
        on(Ids.NSSet, "anyObject") { cpu.r[0] = lists[cpu.r[0]]?.firstOrNull() ?: 0 }
        on(Ids.NSSet, "countByEnumeratingWithState:objects:count:") {
            val state = cpu.r[2]
            val buffer = cpu.r[3]
            if (mem.read32(state) != 0 || buffer == 0) {
                cpu.r[0] = 0
            } else {
                val items = lists[cpu.r[0]].orEmpty()
                mem.write32(state, 1)
                mem.write32(state + 4, buffer)
                mem.write32(state + 8, state + 16)
                items.forEachIndexed { i, obj -> mem.write32(buffer + i * 4, obj) }
                cpu.r[0] = items.size
            }
        }
        on(Ids.UITouch, "locationInView:") {
            cpu.r[0] = touchX.toRawBits()
            cpu.r[1] = touchY.toRawBits()
        }
        on(Ids.UITouch, "previousLocationInView:") {
            cpu.r[0] = touchX.toRawBits()
            cpu.r[1] = touchY.toRawBits()
        }
        on(Ids.UITouch, "view") { cpu.r[0] = touchView }
        on(Ids.UITouch, "phase") { cpu.r[0] = touchPhase }
        on(Ids.UITouch, "tapCount") { cpu.r[0] = 1 }
    }

    private fun applyFrame(self: Int, sp: Int) {
        val v = view(self)
        v.x = Float.fromBits(mem.read32(sp))
        v.y = Float.fromBits(mem.read32(sp + 4))
        v.w = Float.fromBits(mem.read32(sp + 8))
        v.h = Float.fromBits(mem.read32(sp + 12))
    }

    private fun writeRect(dest: Int, x: Float, y: Float, w: Float, h: Float) {
        if (dest == 0) return
        mem.write32(dest, x.toRawBits())
        mem.write32(dest + 4, y.toRawBits())
        mem.write32(dest + 8, w.toRawBits())
        mem.write32(dest + 12, h.toRawBits())
    }

    private fun solid(argb: Int): Int {
        colors.entries.firstOrNull { it.value == argb }?.let { return it.key }
        val o = allocHost(Ids.UIColor)
        colors[o] = argb
        return o
    }

    private fun pack(r: Float, g: Float, b: Float, a: Float): Int {
        fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f).toInt()
        return (c(a) shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    private fun resourcePath(name: String, type: String): Int {
        val file = if (type.isEmpty() || name.endsWith(".$type")) name else "$name.$type"
        val hit = ipa.files.keys.firstOrNull { it.substringAfterLast("/") == file || it.endsWith("/$file") }
        return if (hit == null) 0 else makeString(hit)
    }

    private fun loadImage(name: String): Int {
        val bytes = ipaFile(name)
            ?: ipaFile("$name.png")
            ?: ipaFile(name.removeSuffix(".png") + "@2x.png")
            ?: return 0
        return imageFrom(bytes)
    }

    private fun imageFrom(bytes: ByteArray): Int {
        val raster = Png.decode(bytes) ?: return 0
        val obj = allocHost(Ids.UIImage)
        images[obj] = RasterRef(raster.w, raster.h, raster.argb)
        return obj
    }

    private fun render() {
        pixels.fill(0xFF000000.toInt())
        if (keyWindow != 0) draw(keyWindow, 0f, 0f)
    }

    private fun draw(id: Int, ox: Float, oy: Float) {
        val v = views[id] ?: return
        if (v.hidden || v.alpha <= 0f) return
        val x = ox + v.x
        val y = oy + v.y
        fill(x, y, v.w, v.h, v.bg)
        val img = v.image
        if (img != null && v.imageW > 0 && v.imageH > 0) {
            blit(img, v.imageW, v.imageH, x, y, v.w, v.h)
        }
        val text = v.text
        if (!text.isNullOrEmpty()) drawText(text, x + 2f, y + 2f, v.textColor)
        for (child in v.subviews) draw(child, x, y)
    }

    private fun fill(x: Float, y: Float, w: Float, h: Float, color: Int) {
        if (w <= 0f || h <= 0f || color == 0) return
        val x0 = x.toInt().coerceIn(0, width)
        val y0 = y.toInt().coerceIn(0, height)
        val x1 = (x + w).toInt().coerceIn(0, width)
        val y1 = (y + h).toInt().coerceIn(0, height)
        for (yy in y0 until y1) {
            val row = yy * width
            for (xx in x0 until x1) pixels[row + xx] = color
        }
    }

    private fun blit(src: IntArray, sw: Int, sh: Int, x: Float, y: Float, w: Float, h: Float) {
        val x0 = x.toInt().coerceIn(0, width)
        val y0 = y.toInt().coerceIn(0, height)
        val x1 = (x + w).toInt().coerceIn(0, width)
        val y1 = (y + h).toInt().coerceIn(0, height)
        for (yy in y0 until y1) {
            val sy = (((yy - y) / h) * sh).toInt().coerceIn(0, sh - 1)
            for (xx in x0 until x1) {
                val sx = (((xx - x) / w) * sw).toInt().coerceIn(0, sw - 1)
                val c = src[sy * sw + sx]
                if ((c ushr 24) != 0) pixels[yy * width + xx] = c
            }
        }
    }

    private fun drawText(text: String, x: Float, y: Float, color: Int) {
        var cx = x.toInt()
        val cy = y.toInt()
        for (ch in text) {
            val glyph = FONT[ch] ?: FONT[ch.uppercaseChar()]
            if (glyph != null) {
                for (row in glyph.indices) {
                    val bits = glyph[row]
                    for (col in 0 until 5) {
                        if ((bits shr (4 - col)) and 1 == 1) {
                            val px = cx + col
                            val py = cy + row
                            if (px in 0 until width && py in 0 until height) pixels[py * width + px] = color
                        }
                    }
                }
            }
            cx += 6
        }
    }

    private val hookByName = mapOf(
        "objc_msgSend" to Hook.MSG_SEND,
        "objc_msgSendSuper" to Hook.MSG_SEND_SUPER,
        "objc_msgSendSuper2" to Hook.MSG_SEND_SUPER2,
        "objc_msgSend_stret" to Hook.MSG_SEND_STRET,
        "objc_msgSendSuper_stret" to Hook.MSG_SEND_SUPER_STRET,
        "objc_msgSendSuper2_stret" to Hook.MSG_SEND_SUPER2_STRET,
        "objc_storeStrong" to Hook.STORE_STRONG,
        "objc_storeWeak" to Hook.STORE_STRONG,
        "objc_retain" to Hook.RETAIN,
        "objc_release" to Hook.RELEASE,
        "objc_autorelease" to Hook.AUTORELEASE,
        "objc_retainAutoreleasedReturnValue" to Hook.RETAIN_AUTO,
        "objc_autoreleaseReturnValue" to Hook.AUTO_RETURN,
        "objc_retainAutoreleaseReturnValue" to Hook.RETAIN,
        "objc_unsafeClaimAutoreleasedReturnValue" to Hook.RETAIN_AUTO,
        "UIApplicationMain" to Hook.UI_APP_MAIN,
        "malloc" to Hook.MALLOC,
        "free" to Hook.FREE,
        "calloc" to Hook.CALLOC,
        "memcpy" to Hook.MEMCPY,
        "memset" to Hook.MEMSET,
        "memmove" to Hook.MEMMOVE,
        "memcmp" to Hook.MEMCMP,
        "strlen" to Hook.STRLEN,
        "strcmp" to Hook.STRCMP,
        "strncmp" to Hook.STRCMP,
        "strncpy" to Hook.STRNCPY,
        "strcpy" to Hook.STRNCPY,
        "printf" to Hook.PRINTF,
        "NSLog" to Hook.NSLOG,
        "exit" to Hook.EXIT,
        "abort" to Hook.EXIT,
        "bzero" to Hook.BZERO,
        "objc_getClass" to Hook.GET_CLASS,
        "objc_lookUpClass" to Hook.GET_CLASS,
        "sel_registerName" to Hook.SEL_REG,
        "sel_getName" to Hook.SEL_NAME,
        "__stack_chk_fail" to Hook.STACK_FAIL
    )

    private class GuestClass(
        val name: String,
        val addr: Int,
        val superPtr: Int,
        val instanceSize: Int,
        val methods: MutableMap<String, Int>,
        val classMethods: MutableMap<String, Int>
    )

    private class ViewState {
        var x = 0f
        var y = 0f
        var w = 0f
        var h = 0f
        var bg = 0
        var hidden = false
        var alpha = 1f
        var text: String? = null
        var textColor = 0xFFFFFFFF.toInt()
        var image: IntArray? = null
        var imageW = 0
        var imageH = 0
        val subviews = mutableListOf<Int>()
    }

    private class RasterRef(val w: Int, val h: Int, val pixels: IntArray)
    private class Link(val target: Int, val sel: String, var active: Boolean, val obj: Int)
    private class Timer(val target: Int, val sel: String, var left: Int, val every: Int, val repeats: Boolean)
    private val glCString: Int
        get() {
            if (glStringAddr == 0) {
                glStringAddr = selHeap
                selHeap += 32
                mem.writeCString(glStringAddr, "emu GLES")
            }
            return glStringAddr
        }
    private var glStringAddr = 0

    private class GuestFile(val data: ByteArray, var pos: Int)
    private class Observer(val target: Int, val sel: String)
    private class BitmapContext(val data: Int, val w: Int, val h: Int, val stride: Int, var scaleY: Float = 1f, var transY: Float = 0f)
    private class GuestImp(val addr: Int) : Imp
    private class HostImp(val fn: () -> Unit) : Imp
    private interface Imp

    companion object {
        private val FONT: Map<Char, IntArray> = mapOf(
            '0' to intArrayOf(14, 17, 17, 17, 14),
            '1' to intArrayOf(4, 12, 4, 4, 14),
            '2' to intArrayOf(14, 1, 14, 16, 14),
            '3' to intArrayOf(14, 1, 6, 1, 14),
            '4' to intArrayOf(18, 18, 31, 2, 2),
            '5' to intArrayOf(31, 16, 14, 1, 14),
            '6' to intArrayOf(14, 16, 30, 17, 14),
            '7' to intArrayOf(31, 1, 2, 4, 4),
            '8' to intArrayOf(14, 17, 14, 17, 14),
            '9' to intArrayOf(14, 17, 15, 1, 14),
            'A' to intArrayOf(14, 17, 31, 17, 17),
            'B' to intArrayOf(30, 17, 30, 17, 30),
            'C' to intArrayOf(14, 17, 16, 17, 14),
            'D' to intArrayOf(30, 17, 17, 17, 30),
            'E' to intArrayOf(31, 16, 28, 16, 31),
            'F' to intArrayOf(31, 16, 28, 16, 16),
            'G' to intArrayOf(14, 16, 23, 17, 14),
            'H' to intArrayOf(17, 17, 31, 17, 17),
            'I' to intArrayOf(14, 4, 4, 4, 14),
            'M' to intArrayOf(17, 27, 21, 17, 17),
            'U' to intArrayOf(17, 17, 17, 17, 14),
            ' ' to intArrayOf(0, 0, 0, 0, 0)
        )
    }
}
