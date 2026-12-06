package com.example.engine.vm

import android.graphics.BitmapFactory
import com.example.engine.J2meFramebuffer
import com.example.engine.HandsetInputVendor
import com.example.engine.J2meKeyCode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.Calendar
import java.util.Date
import java.util.Hashtable
import java.util.Random
import java.util.Stack
import java.util.Vector
import java.util.zip.CRC32
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Comprehensive CLDC 1.1, MIDP 2.0, and Nokia UI API native bridge for KafeME's
 * pure-Kotlin JVM bytecode interpreter.
 */
class MidpNativeBridge(
    private val vm: JvmInterpreter,
    private val rmsRootDir: File
) {
    private val openStores = java.util.concurrent.ConcurrentHashMap<String, VmRecordStore>()
    private val extensions = MidpExtensionsBridge(vm, rmsRootDir)

    fun flushAllRecordStores() {
        openStores.values.forEach { store ->
            runCatching { store.flushToDisk() }
        }
    }

    private val directPixelsScratch = ThreadLocal<IntArray>()

    private fun borrowDirectPixelsBuf(needed: Int): IntArray {
        val existing = directPixelsScratch.get()
        if (existing != null && existing.size >= needed) return existing
        val grown = IntArray(max(needed, 4096))
        directPixelsScratch.set(grown)
        return grown
    }

    fun invokeNative(
        owner: String,
        name: String,
        desc: String,
        args: Array<Any?>,
        isStatic: Boolean
    ): Pair<Boolean, Any?> {
        // Final java/lang/Object methods work identically on every class, including Canvas/MIDlet/String/arrays
        if (!isStatic && (name == "getClass" || name == "wait" || name == "notify" || name == "notifyAll")) {
            return handleJavaLang("java/lang/Object", name, desc, args, false)
        }
        // 0. Array methods (.clone(), .getClass())
        if (owner.startsWith("[")) {
            return handleArrayMethod(name, args)
        }
        // 1. java/lang/*
        if (owner.startsWith("java/lang/")) {
            return handleJavaLang(owner, name, desc, args, isStatic)
        }
        // 2. java/io/*
        if (owner.startsWith("java/io/")) {
            return handleJavaIo(owner, name, desc, args, isStatic)
        }
        // 3. java/util/*
        if (owner.startsWith("java/util/")) {
            return handleJavaUtil(owner, name, desc, args, isStatic)
        }
        // 4. javax/microedition/*, com/nokia/mid/*, com/siemens/mp/*, com/motorola/*, com/sonyericsson/*, com/mascotcapsule/*, and vendor extensions
        if (owner.startsWith("javax/microedition/") ||
            owner.startsWith("com/nokia/mid/") ||
            owner.startsWith("com/siemens/mp/") ||
            owner.startsWith("com/motorola/") ||
            owner.startsWith("com/sonyericsson/") ||
            owner.startsWith("com/mascotcapsule/") ||
            owner == "com/samsung/util/Vibration"
        ) {
            return handleMicroedition(owner, name, desc, args, isStatic)
        }
        return false to null
    }

    private fun isJavaLangObjectMethod(name: String): Boolean =
        name == "getClass" || name == "equals" || name == "hashCode" ||
            name == "toString" || name == "wait" || name == "notify" || name == "notifyAll"

    private fun handleArrayMethod(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val arr = args.getOrNull(0)
        return when (name) {
            "clone" -> true to when (arr) {
                is IntArray -> arr.copyOf()
                is ByteArray -> arr.copyOf()
                is ShortArray -> arr.copyOf()
                is CharArray -> arr.copyOf()
                is BooleanArray -> arr.copyOf()
                is LongArray -> arr.copyOf()
                is FloatArray -> arr.copyOf()
                is DoubleArray -> arr.copyOf()
                is Array<*> -> arr.copyOf()
                else -> arr
            }
            "getClass" -> true to VmClassToken("[Ljava/lang/Object;")
            else -> true to null
        }
    }

    private fun intArg(args: Array<Any?>, i: Int): Int = when (val v = args.getOrNull(i)) {
        is Number -> v.toInt()
        is Boolean -> if (v) 1 else 0
        is Char -> v.code
        else -> 0
    }

    private fun longArg(args: Array<Any?>, i: Int): Long = when (val v = args.getOrNull(i)) {
        is Number -> v.toLong()
        else -> 0L
    }

    private fun doubleArg(args: Array<Any?>, i: Int): Double = when (val v = args.getOrNull(i)) {
        is Number -> v.toDouble()
        else -> 0.0
    }

    private fun boolArg(args: Array<Any?>, i: Int): Boolean = when (val v = args.getOrNull(i)) {
        is Boolean -> v
        is Number -> v.toInt() != 0
        else -> false
    }

    private fun strArg(args: Array<Any?>, i: Int): String = unwrapString(args.getOrNull(i))

    private fun handleJavaLang(
        owner: String,
        name: String,
        desc: String,
        args: Array<Any?>,
        isStatic: Boolean
    ): Pair<Boolean, Any?> {
        when (owner) {
            "java/lang/Object" -> return when (name) {
                "<init>" -> true to null
                "getClass" -> {
                    val target = args.getOrNull(0)
                    val clsName = when (target) {
                        is VmObject -> target.className
                        is String -> "java/lang/String"
                        else -> "java/lang/Object"
                    }
                    true to VmClassToken(clsName)
                }
                "equals" -> {
                    val a = args.getOrNull(0)
                    val b = args.getOrNull(1)
                    val eq = if ((a is String || (a as? VmObject)?.className == "java/lang/String") &&
                        (b is String || (b as? VmObject)?.className == "java/lang/String")
                    ) {
                        unwrapString(a) == unwrapString(b)
                    } else {
                        a == b
                    }
                    true to (if (eq) 1 else 0)
                }
                "hashCode" -> true to System.identityHashCode(args.getOrNull(0))
                "toString" -> true to vmToString(args.getOrNull(0), invokeJavaOverride = false, nullAsText = true)
                "wait" -> {
                    val target = args.getOrNull(0)
                    val rawMs = if (args.size >= 2) longArg(args, 1) else 0L
                    vm.monitorManager.waitOn(target, rawMs, vm.probeMode) { vm.isRunning() }
                    true to null
                }
                "notify" -> {
                    vm.monitorManager.notifyOne(args.getOrNull(0))
                    true to null
                }
                "notifyAll" -> {
                    vm.monitorManager.notifyAll(args.getOrNull(0))
                    true to null
                }
                else -> false to null
            }

            "java/lang/Class" -> return when (name) {
                "forName" -> {
                    val norm = strArg(args, 0).replace('.', '/')
                    val vendor = vm.inputProfile.vendor
                    val supported = vm.hasClass(norm) ||
                        norm.startsWith("java/lang/") ||
                        norm.startsWith("java/io/") ||
                        norm.startsWith("java/util/") ||
                        norm.startsWith("javax/microedition/midlet/") ||
                        norm.startsWith("javax/microedition/lcdui/") ||
                        norm.startsWith("javax/microedition/rms/") ||
                        norm.startsWith("javax/microedition/media/") ||
                        norm.startsWith("javax/microedition/io/") ||
                        norm.startsWith("javax/microedition/m3g/") ||
                        (vendor == HandsetInputVendor.NOKIA &&
                            (norm.startsWith("com/nokia/mid/ui/") || norm.startsWith("com/nokia/mid/sound/"))) ||
                        (vendor == HandsetInputVendor.MOTOROLA && norm.startsWith("com/motorola/")) ||
                        (vendor == HandsetInputVendor.SIEMENS && norm.startsWith("com/siemens/mp/")) ||
                        norm.startsWith("com/mascotcapsule/micro3d/") ||
                        (vm.inputProfile.variantLabel.contains("Sony", ignoreCase = true) &&
                            norm.startsWith("com/sonyericsson/"))
                    if (!supported) {
                        throw VmThrowable(VmObject("java/lang/ClassNotFoundException").apply {
                            setField("message", norm)
                        })
                    }
                    true to VmClassToken(norm)
                }
                "getResourceAsStream" -> {
                    val tok = if (!isStatic) args.getOrNull(0) as? VmClassToken else null
                    val path = strArg(args, if (isStatic) 0 else 1)
                    val bytes = vm.loadResourceBytes(path, tok?.targetClassName)
                    val streamObj = bytes?.let {
                        VmObject("java/io/ByteArrayInputStream").apply {
                            setField("__stream", ByteArrayInputStream(it))
                        }
                    }
                    true to streamObj
                }
                "getName" -> {
                    val tok = args.getOrNull(0) as? VmClassToken
                    true to (tok?.targetClassName?.replace('/', '.') ?: "java.lang.Object")
                }
                "newInstance" -> {
                    val tok = args.getOrNull(0) as? VmClassToken
                    val obj = tok?.let { vm.instantiateClass(it.targetClassName) }
                    true to obj
                }
                else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
            }

            "java/lang/System" -> return when (name) {
                "currentTimeMillis" -> true to System.currentTimeMillis()
                "nanoTime" -> true to System.nanoTime()
                "arraycopy" -> {
                    val src = args.getOrNull(0)
                    val srcPos = intArg(args, 1)
                    val dst = args.getOrNull(2)
                    val dstPos = intArg(args, 3)
                    val len = intArg(args, 4)
                    if (src != null && dst != null && len > 0) {
                        runCatching { System.arraycopy(src, srcPos, dst, dstPos, len) }
                    }
                    true to null
                }
                "gc" -> true to null
                "exit" -> {
                    vm.requestMidletExit()
                    true to null
                }
                "getProperty" -> {
                    val key = strArg(args, 0)
                    val value = when (key) {
                        "microedition.platform" -> vm.inputProfile.platformProperty
                        "microedition.profiles" -> "MIDP-2.0"
                        "microedition.configuration" -> "CLDC-1.1"
                        "microedition.locale" -> "en-US"
                        "microedition.encoding" -> "UTF-8"
                        "microedition.media.version" -> "1.1"
                        "supports.mixing" -> "true"
                        "supports.audio.capture" -> "false"
                        "supports.video.capture" -> "false"
                        "supports.recording" -> "false"
                        "video.encodings" -> "encoding=video/3gpp encoding=video/mp4 encoding=video/mpeg"
                        "video.snapshot.encodings" -> "encoding=png encoding=jpeg"
                        "audio.encodings" -> "encoding=audio/midi encoding=audio/x-wav encoding=audio/mpeg encoding=audio/amr"
                        "microedition.io.file.FileConnection.version" -> "1.0"
                        "microedition.jtwi.version" -> "1.0"
                        "microedition.m3g.version" -> "1.1"
                        "microedition.hostname" -> "localhost"
                        "fileconn.dir.photos", "fileconn.dir.graphics" -> "file:///photos/"
                        "fileconn.dir.tones", "fileconn.dir.music" -> "file:///music/"
                        "fileconn.dir.recordings" -> "file:///recordings/"
                        "fileconn.dir.memorycard" -> "file:///memorycard/"
                        else -> null
                    }
                    true to value
                }
                "identityHashCode" -> true to System.identityHashCode(args.getOrNull(0))
                else -> true to null
            }

            "java/lang/Runtime" -> return when (name) {
                "getRuntime" -> true to VmObject("java/lang/Runtime")
                "freeMemory" -> true to (16L * 1024L * 1024L)
                "totalMemory" -> true to (32L * 1024L * 1024L)
                "gc" -> true to null
                "exit", "halt" -> {
                    vm.requestMidletExit()
                    true to null
                }
                else -> true to null
            }

            "java/lang/Thread" -> return when (name) {
                "<init>" -> {
                    val threadObj = args.getOrNull(0) as? VmObject
                    if (threadObj != null) {
                        val runnable = args.getOrNull(1) as? VmObject
                        if (runnable != null) {
                            threadObj.setField("__runnable", runnable)
                        }
                    }
                    true to null
                }
                "start" -> {
                    val threadObj = args.getOrNull(0) as? VmObject
                    if (threadObj != null) {
                        val target = (threadObj.getField("__runnable") as? VmObject) ?: threadObj
                        vm.startVmThread(threadObj, target)
                    }
                    true to null
                }
                "sleep" -> {
                    val raw = longArg(args, 0)
                    if (raw <= 0L) {
                        Thread.yield()
                    } else {
                        val cap = if (vm.probeMode) 8L else 10_000L
                        runCatching { Thread.sleep(raw.coerceIn(1L, cap)) }
                    }
                    true to null
                }
                "yield" -> {
                    Thread.yield()
                    true to null
                }
                "currentThread" -> true to vm.getCurrentVmThread()
                "isAlive" -> {
                    val threadObj = args.getOrNull(0) as? VmObject
                    val host = threadObj?.getField("__hostThread") as? Thread
                    val alive = (host?.isAlive == true) || (threadObj?.getField("__alive") as? Boolean == true)
                    true to (if (alive) 1 else 0)
                }
                "join" -> {
                    val threadObj = args.getOrNull(0) as? VmObject
                    val host = threadObj?.getField("__hostThread") as? Thread
                    if (host != null && host !== Thread.currentThread() && host.isAlive) {
                        val timeout = if (args.size >= 2) longArg(args, 1) else 0L
                        val waitMs = when {
                            vm.probeMode -> if (timeout > 0L) timeout.coerceAtMost(120L) else 120L
                            timeout > 0L -> timeout.coerceAtMost(15_000L)
                            else -> 15_000L
                        }
                        runCatching { host.join(waitMs) }
                    }
                    true to null
                }
                "interrupt" -> {
                    val threadObj = args.getOrNull(0) as? VmObject
                    val host = threadObj?.getField("__hostThread") as? Thread
                    runCatching { host?.interrupt() }
                    true to null
                }
                "setPriority" -> true to null
                "activeCount" -> true to vm.activeThreadCount()
                else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
            }

            "java/lang/String" -> return handleJavaString(name, desc, args, isStatic)
            "java/lang/StringBuffer", "java/lang/StringBuilder" -> return handleStringBuffer(name, desc, args)

            "java/lang/Math" -> return when (name) {
                "abs" -> {
                    val v = args.getOrNull(0)
                    true to when (v) {
                        is Long -> abs(v)
                        is Float -> abs(v)
                        is Double -> abs(v)
                        else -> abs(intArg(args, 0))
                    }
                }
                "min" -> {
                    val a = args.getOrNull(0); val b = args.getOrNull(1)
                    true to when (a) {
                        is Long -> min(a, longArg(args, 1))
                        is Float -> min(a, (b as? Number)?.toFloat() ?: 0f)
                        is Double -> min(a, doubleArg(args, 1))
                        else -> min(intArg(args, 0), intArg(args, 1))
                    }
                }
                "max" -> {
                    val a = args.getOrNull(0); val b = args.getOrNull(1)
                    true to when (a) {
                        is Long -> max(a, longArg(args, 1))
                        is Float -> max(a, (b as? Number)?.toFloat() ?: 0f)
                        is Double -> max(a, doubleArg(args, 1))
                        else -> max(intArg(args, 0), intArg(args, 1))
                    }
                }
                "sin" -> true to sin(doubleArg(args, 0))
                "cos" -> true to cos(doubleArg(args, 0))
                "tan" -> true to tan(doubleArg(args, 0))
                "asin" -> true to Math.asin(doubleArg(args, 0))
                "acos" -> true to Math.acos(doubleArg(args, 0))
                "atan" -> true to Math.atan(doubleArg(args, 0))
                "atan2" -> true to Math.atan2(doubleArg(args, 0), doubleArg(args, 1))
                "pow" -> true to Math.pow(doubleArg(args, 0), doubleArg(args, 1))
                "exp" -> true to Math.exp(doubleArg(args, 0))
                "log" -> true to Math.log(doubleArg(args, 0))
                "sqrt" -> true to sqrt(doubleArg(args, 0).coerceAtLeast(0.0))
                "floor" -> true to floor(doubleArg(args, 0))
                "ceil" -> true to ceil(doubleArg(args, 0))
                "rint" -> true to Math.rint(doubleArg(args, 0))
                "round" -> {
                    val v = args.getOrNull(0)
                    true to if (v is Float) Math.round(v) else Math.round(doubleArg(args, 0))
                }
                "toRadians" -> true to Math.toRadians(doubleArg(args, 0))
                "toDegrees" -> true to Math.toDegrees(doubleArg(args, 0))
                else -> true to 0
            }

            "java/lang/Integer" -> return when (name) {
                "<init>" -> {
                    (args.getOrNull(0) as? VmObject)?.setField("value", intArg(args, 1))
                    true to null
                }
                "intValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toInt()
                "parseInt" -> {
                    val s = strArg(args, 0).trim().removePrefix("+")
                    val radix = if (args.size >= 2) intArg(args, 1) else 10
                    val parsed = if (radix in 2..36) s.toIntOrNull(radix) else null
                    if (parsed == null) {
                        throw VmThrowable(VmObject("java/lang/NumberFormatException").apply {
                            setField("message", s)
                        })
                    }
                    true to parsed
                }
                "valueOf" -> {
                    val v = if (args.getOrNull(0) is String || (args.getOrNull(0) as? VmObject)?.className == "java/lang/String") {
                        val s = strArg(args, 0).trim().removePrefix("+")
                        val radix = if (args.size >= 2) intArg(args, 1) else 10
                        val parsed = if (radix in 2..36) s.toIntOrNull(radix) else null
                        parsed ?: throw VmThrowable(VmObject("java/lang/NumberFormatException").apply {
                            setField("message", s)
                        })
                    } else {
                        intArg(args, 0)
                    }
                    true to VmObject("java/lang/Integer").apply { setField("value", v) }
                }
                "toString" -> {
                    val v = if (isStatic) intArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toInt()
                    val radix = if (isStatic && args.size >= 2) intArg(args, 1) else 10
                    true to v.toString(radix.coerceIn(2, 36))
                }
                "toHexString" -> true to Integer.toHexString(intArg(args, 0))
                else -> true to 0
            }

            "java/lang/Long" -> return when (name) {
                "<init>" -> {
                    (args.getOrNull(0) as? VmObject)?.setField("value", longArg(args, 1))
                    true to null
                }
                "longValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0L).toLong()
                "parseLong" -> {
                    val s = strArg(args, 0).trim().removePrefix("+")
                    val radix = if (args.size >= 2) intArg(args, 1) else 10
                    val parsed = if (radix in 2..36) s.toLongOrNull(radix) else null
                    if (parsed == null) {
                        throw VmThrowable(VmObject("java/lang/NumberFormatException").apply {
                            setField("message", s)
                        })
                    }
                    true to parsed
                }
                "toString" -> {
                    val v = if (isStatic) longArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0L).toLong()
                    val radix = if (isStatic && args.size >= 2) intArg(args, 1) else 10
                    true to v.toString(radix.coerceIn(2, 36))
                }
                else -> true to 0L
            }

            "java/lang/Boolean" -> return when (name) {
                "<init>" -> {
                    (args.getOrNull(0) as? VmObject)?.setField("value", boolArg(args, 1))
                    true to null
                }
                "booleanValue" -> true to (if ((args.getOrNull(0) as? VmObject)?.getField("value") == true) 1 else 0)
                "toString" -> {
                    val v = if (isStatic) boolArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") == true)
                    true to v.toString()
                }
                else -> true to 0
            }

            "java/lang/Character" -> return when (name) {
                "<init>" -> {
                    (args.getOrNull(0) as? VmObject)?.setField("value", intArg(args, 1))
                    true to null
                }
                "charValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toInt()
                "toString" -> {
                    val c = if (isStatic) intArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toInt()
                    true to c.toChar().toString()
                }
                "toLowerCase" -> true to intArg(args, 0).toChar().lowercaseChar().code
                "toUpperCase" -> true to intArg(args, 0).toChar().uppercaseChar().code
                "isDigit" -> true to (if (intArg(args, 0).toChar().isDigit()) 1 else 0)
                "isUpperCase" -> true to (if (intArg(args, 0).toChar().isUpperCase()) 1 else 0)
                "isLowerCase" -> true to (if (intArg(args, 0).toChar().isLowerCase()) 1 else 0)
                "isWhitespace" -> true to (if (intArg(args, 0).toChar().isWhitespace()) 1 else 0)
                "isLetter" -> true to (if (intArg(args, 0).toChar().isLetter()) 1 else 0)
                "isLetterOrDigit" -> true to (if (intArg(args, 0).toChar().isLetterOrDigit()) 1 else 0)
                "digit" -> true to Character.digit(intArg(args, 0), intArg(args, 1))
                "forDigit" -> true to Character.forDigit(intArg(args, 0), intArg(args, 1)).code
                else -> true to 0
            }

            "java/lang/Float", "java/lang/Double", "java/lang/Short", "java/lang/Byte" ->
                return extensions.handlePrimitiveWrappers(owner, name, args, isStatic) ?: (true to 0)

            "java/lang/Throwable", "java/lang/Exception", "java/lang/RuntimeException",
            "java/lang/Error", "java/lang/NullPointerException", "java/lang/IndexOutOfBoundsException",
            "java/lang/ArrayIndexOutOfBoundsException", "java/lang/IllegalArgumentException",
            "java/lang/ClassCastException", "java/lang/NumberFormatException" -> return when (name) {
                "<init>" -> {
                    if (args.size >= 2) (args.getOrNull(0) as? VmObject)?.setField("message", strArg(args, 1))
                    true to null
                }
                "getMessage", "toString" -> true to ((args.getOrNull(0) as? VmObject)?.getField("message")?.toString() ?: owner)
                "printStackTrace" -> true to null
                else -> true to null
            }

            else -> return true to null
        }
    }

    private fun handleJavaString(name: String, desc: String, args: Array<Any?>, isStatic: Boolean): Pair<Boolean, Any?> {
        if (name == "<init>") {
            val self = args.getOrNull(0) as? VmObject ?: return true to null
            val text = when {
                args.size == 1 -> ""
                args[1] is String -> args[1] as String
                args[1] is CharArray -> {
                    val ca = args[1] as CharArray
                    if (args.size >= 4) {
                        val off = intArg(args, 2).coerceIn(0, ca.size)
                        val len = intArg(args, 3).coerceIn(0, ca.size - off)
                        String(ca, off, len)
                    } else {
                        String(ca)
                    }
                }
                args[1] is ByteArray -> {
                    val ba = args[1] as ByteArray
                    when {
                        args.size >= 5 -> {
                            val off = intArg(args, 2).coerceIn(0, ba.size)
                            val len = intArg(args, 3).coerceIn(0, ba.size - off)
                            runCatching { String(ba, off, len, charset(strArg(args, 4))) }.getOrElse { String(ba, off, len) }
                        }
                        args.size >= 4 -> {
                            val off = intArg(args, 2).coerceIn(0, ba.size)
                            val len = intArg(args, 3).coerceIn(0, ba.size - off)
                            String(ba, off, len)
                        }
                        args.size == 3 -> runCatching { String(ba, charset(strArg(args, 2))) }.getOrElse { String(ba) }
                        else -> String(ba)
                    }
                }
                args[1] is StringBuilder -> (args[1] as StringBuilder).toString()
                args[1] is StringBuffer -> (args[1] as StringBuffer).toString()
                else -> vmToString(args[1], invokeJavaOverride = true, nullAsText = false)
            }
            self.setField("__str", text)
            return true to null
        }

        if (isStatic && name == "valueOf") {
            val v = args.getOrNull(0)
            val str = when {
                desc.startsWith("(C)") -> intArg(args, 0).toChar().toString()
                desc.startsWith("(Z)") -> (intArg(args, 0) != 0).toString()
                v is CharArray -> if (args.size >= 3) {
                    val off = intArg(args, 1).coerceIn(0, v.size)
                    val len = intArg(args, 2).coerceIn(0, v.size - off)
                    String(v, off, len)
                } else {
                    String(v)
                }
                else -> vmToString(v, invokeJavaOverride = true, nullAsText = true)
            }
            return true to str
        }

        val s = unwrapString(args.getOrNull(0))
        return when (name) {
            "length" -> true to s.length
            "charAt" -> {
                val i = intArg(args, 1)
                true to (if (i in s.indices) s[i].code else 0)
            }
            "substring" -> {
                val start = intArg(args, 1).coerceIn(0, s.length)
                val end = if (args.size >= 3) intArg(args, 2).coerceIn(start, s.length) else s.length
                true to s.substring(start, end)
            }
            "indexOf" -> {
                val from = if (args.size >= 3) intArg(args, 2) else 0
                val res = if (desc.startsWith("(I")) s.indexOf(intArg(args, 1).toChar(), from)
                else s.indexOf(unwrapString(args.getOrNull(1)), from)
                true to res
            }
            "lastIndexOf" -> {
                val from = if (args.size >= 3) intArg(args, 2) else s.lastIndex
                val res = if (desc.startsWith("(I")) s.lastIndexOf(intArg(args, 1).toChar(), from)
                else s.lastIndexOf(unwrapString(args.getOrNull(1)), from)
                true to res
            }
            "equals" -> true to (if (s == unwrapString(args.getOrNull(1))) 1 else 0)
            "equalsIgnoreCase" -> true to (if (s.equals(unwrapString(args.getOrNull(1)), ignoreCase = true)) 1 else 0)
            "startsWith" -> {
                val prefix = unwrapString(args.getOrNull(1))
                val ok = if (args.size >= 3) {
                    val toffset = intArg(args, 2)
                    toffset in 0..s.length && s.startsWith(prefix, toffset)
                } else {
                    s.startsWith(prefix)
                }
                true to (if (ok) 1 else 0)
            }
            "endsWith" -> true to (if (s.endsWith(unwrapString(args.getOrNull(1)))) 1 else 0)
            "regionMatches" -> {
                val ok = if (args.size >= 6) {
                    s.regionMatches(
                        thisOffset = intArg(args, 2),
                        other = unwrapString(args.getOrNull(3)),
                        otherOffset = intArg(args, 4),
                        length = intArg(args, 5),
                        ignoreCase = boolArg(args, 1)
                    )
                } else if (args.size >= 5) {
                    s.regionMatches(
                        thisOffset = intArg(args, 1),
                        other = unwrapString(args.getOrNull(2)),
                        otherOffset = intArg(args, 3),
                        length = intArg(args, 4),
                        ignoreCase = false
                    )
                } else false
                true to (if (ok) 1 else 0)
            }
            "isEmpty" -> true to (if (s.isEmpty()) 1 else 0)
            "intern" -> true to s.intern()
            "toLowerCase" -> true to s.lowercase()
            "toUpperCase" -> true to s.uppercase()
            "trim" -> true to s.trim()
            "concat" -> true to (s + unwrapString(args.getOrNull(1)))
            "replace" -> true to s.replace(intArg(args, 1).toChar(), intArg(args, 2).toChar())
            "compareTo" -> true to s.compareTo(unwrapString(args.getOrNull(1)))
            "toCharArray" -> true to s.toCharArray()
            "getChars" -> {
                val srcBegin = intArg(args, 1).coerceIn(0, s.length)
                val srcEnd = intArg(args, 2).coerceIn(srcBegin, s.length)
                val dst = args.getOrNull(3) as? CharArray
                val dstBegin = intArg(args, 4)
                if (dst != null) {
                    runCatching { s.toCharArray(dst, dstBegin, srcBegin, srcEnd) }
                }
                true to null
            }
            "getBytes" -> {
                val bytes = if (args.size >= 2) {
                    runCatching { s.toByteArray(charset(unwrapString(args[1]))) }.getOrElse { s.toByteArray(Charsets.UTF_8) }
                } else {
                    s.toByteArray(Charsets.UTF_8)
                }
                true to bytes
            }
            "hashCode" -> true to s.hashCode()
            "toString" -> true to s
            else -> if (isJavaLangObjectMethod(name)) false to null else (true to "")
        }
    }

    private fun vmToString(
        v: Any?,
        invokeJavaOverride: Boolean = true,
        nullAsText: Boolean = false
    ): String = when (v) {
        null -> if (nullAsText) "null" else ""
        is String -> v
        is VmObject -> {
            (v.getField("__str") as? String)
                ?: (v.getField("__sb") as? StringBuilder)?.toString()
                ?: when (v.className) {
                    "java/lang/Integer",
                    "java/lang/Long",
                    "java/lang/Short",
                    "java/lang/Byte",
                    "java/lang/Float",
                    "java/lang/Double",
                    "java/lang/Boolean" -> v.getField("value")?.toString() ?: v.toString()
                    "java/lang/Character" -> (v.getField("value") as? Number)?.toInt()?.toChar()?.toString() ?: ""
                    "java/util/Date" -> java.util.Date((v.getField("__time") as? Number)?.toLong() ?: 0L).toString()
                    "java/io/ByteArrayOutputStream" -> (v.getField("__baos") as? ByteArrayOutputStream)
                        ?.let { runCatching { it.toString("UTF-8") }.getOrNull() } ?: ""
                    "javax/microedition/lcdui/TextBox" -> (v.getField("__alertText") as? String) ?: ""
                    else -> {
                        if (invokeJavaOverride) {
                            vm.invokeObjectToString(v) ?: v.toString()
                        } else {
                            v.toString()
                        }
                    }
                }
        }
        else -> v.toString()
    }

    private fun unwrapString(v: Any?): String = vmToString(v, invokeJavaOverride = true, nullAsText = false)

    private fun handleStringBuffer(name: String, desc: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0) as? VmObject ?: return true to ""
        val sb = (self.getField("__sb") as? StringBuilder) ?: StringBuilder().also { self.setField("__sb", it) }
        return when (name) {
            "<init>" -> {
                if (desc == "(Ljava/lang/String;)V" && args.size >= 2 && args[1] != null) {
                    sb.append(unwrapString(args[1]))
                }
                true to null
            }
            "append" -> {
                val v = args.getOrNull(1)
                when {
                    desc.startsWith("(C)") -> sb.append(intArg(args, 1).toChar())
                    desc.startsWith("(Z)") -> sb.append(intArg(args, 1) != 0)
                    v is CharArray -> {
                        if (args.size >= 4) {
                            val off = intArg(args, 2).coerceIn(0, v.size)
                            val len = intArg(args, 3).coerceIn(0, v.size - off)
                            sb.append(v, off, len)
                        } else {
                            sb.append(v)
                        }
                    }
                    else -> sb.append(vmToString(v, invokeJavaOverride = true, nullAsText = true))
                }
                true to self
            }
            "insert" -> {
                val offset = intArg(args, 1).coerceIn(0, sb.length)
                val text = if (desc.contains(")Ljava/lang/String") && desc.startsWith("(IC)")) {
                    intArg(args, 2).toChar().toString()
                } else vmToString(args.getOrNull(2), invokeJavaOverride = true, nullAsText = true)
                sb.insert(offset, text)
                true to self
            }
            "delete" -> {
                val s = intArg(args, 1).coerceIn(0, sb.length)
                val e = intArg(args, 2).coerceIn(s, sb.length)
                sb.delete(s, e)
                true to self
            }
            "deleteCharAt" -> {
                val idx = intArg(args, 1)
                if (idx in sb.indices) sb.deleteCharAt(idx)
                true to self
            }
            "setLength" -> {
                sb.setLength(intArg(args, 1).coerceAtLeast(0))
                true to null
            }
            "length" -> true to sb.length
            "charAt" -> {
                val i = intArg(args, 1)
                true to (if (i in sb.indices) sb[i].code else 0)
            }
            "setCharAt" -> {
                val i = intArg(args, 1)
                if (i in sb.indices) sb.setCharAt(i, intArg(args, 2).toChar())
                true to null
            }
            "toString" -> true to sb.toString()
            else -> true to self
        }
    }

    private fun handleJavaIo(
        owner: String,
        name: String,
        desc: String,
        args: Array<Any?>,
        @Suppress("UNUSED_PARAMETER") isStatic: Boolean
    ): Pair<Boolean, Any?> {
        when (owner) {
            "java/io/ByteArrayInputStream" -> {
                val self = args.getOrNull(0)
                if (name == "<init>" && self is VmObject) {
                    val buf = args.getOrNull(1) as? ByteArray ?: ByteArray(0)
                    val stream = if (args.size >= 4) {
                        ByteArrayInputStream(buf, intArg(args, 2), intArg(args, 3))
                    } else {
                        ByteArrayInputStream(buf)
                    }
                    self.setField("__stream", stream)
                    return true to null
                }
                return handleInputStream(unwrapInputStream(self), name, args)
            }

            "java/io/DataInputStream" -> {
                val self = args.getOrNull(0)
                if (name == "<init>" && self is VmObject) {
                    val inner = unwrapInputStream(args.getOrNull(1)) ?: ByteArrayInputStream(ByteArray(0))
                    self.setField("__stream", DataInputStream(inner))
                    return true to null
                }
                val dis = unwrapInputStream(self) as? DataInputStream
                    ?: unwrapInputStream(self)?.let { DataInputStream(it) }
                    ?: return true to 0
                return when (name) {
                    "readBoolean" -> true to (if (readDataOrEof { dis.readBoolean() }) 1 else 0)
                    "readByte" -> true to readDataOrEof { dis.readByte().toInt() }
                    "readUnsignedByte" -> true to readDataOrEof { dis.readUnsignedByte() }
                    "readShort" -> true to readDataOrEof { dis.readShort().toInt() }
                    "readUnsignedShort" -> true to readDataOrEof { dis.readUnsignedShort() }
                    "readChar" -> true to readDataOrEof { dis.readChar().code }
                    "readInt" -> true to readDataOrEof { dis.readInt() }
                    "readLong" -> true to readDataOrEof { dis.readLong() }
                    "readFloat" -> true to readDataOrEof { dis.readFloat() }
                    "readDouble" -> true to readDataOrEof { dis.readDouble() }
                    "readUTF" -> true to readDataOrEof { dis.readUTF() }
                    "readFully" -> {
                        val b = args.getOrNull(1) as? ByteArray
                        if (b != null) {
                            readDataOrEof {
                                if (args.size >= 4) dis.readFully(b, intArg(args, 2), intArg(args, 3))
                                else dis.readFully(b)
                            }
                        }
                        true to null
                    }
                    "skipBytes" -> true to runCatching { dis.skipBytes(intArg(args, 1)) }.getOrDefault(0)
                    else -> handleInputStream(dis, name, args)
                }
            }

            "java/io/InputStream", "java/io/FilterInputStream", "java/io/BufferedInputStream" -> {
                val self = args.getOrNull(0)
                if (name == "<init>" && self is VmObject && args.size >= 2) {
                    val inner = unwrapInputStream(args.getOrNull(1))
                    if (inner != null) self.setField("__stream", inner)
                    return true to null
                }
                return handleInputStream(unwrapInputStream(self), name, args)
            }

            "java/io/ByteArrayOutputStream" -> {
                val self = args.getOrNull(0) as? VmObject ?: return true to null
                if (name == "<init>") {
                    self.setField("__out", ByteArrayOutputStream())
                    return true to null
                }
                val baos = self.getField("__out") as? ByteArrayOutputStream ?: return true to ByteArray(0)
                return when (name) {
                    "toByteArray" -> true to baos.toByteArray()
                    "size" -> true to baos.size()
                    "reset" -> { baos.reset(); true to null }
                    "toString" -> true to baos.toString("UTF-8")
                    else -> handleOutputStream(baos, name, args)
                }
            }

            "java/io/DataOutputStream" -> {
                val self = args.getOrNull(0) as? VmObject ?: return true to null
                if (name == "<init>") {
                    val inner = (args.getOrNull(1) as? VmObject)?.getField("__out") as? OutputStream
                        ?: (args.getOrNull(1) as? OutputStream)
                        ?: ByteArrayOutputStream()
                    self.setField("__out", DataOutputStream(inner))
                    return true to null
                }
                val dos = self.getField("__out") as? DataOutputStream ?: return true to null
                return when (name) {
                    "writeBoolean" -> { runCatching { dos.writeBoolean(boolArg(args, 1)) }; true to null }
                    "writeByte" -> { runCatching { dos.writeByte(intArg(args, 1)) }; true to null }
                    "writeShort" -> { runCatching { dos.writeShort(intArg(args, 1)) }; true to null }
                    "writeChar" -> { runCatching { dos.writeChar(intArg(args, 1)) }; true to null }
                    "writeInt" -> { runCatching { dos.writeInt(intArg(args, 1)) }; true to null }
                    "writeLong" -> { runCatching { dos.writeLong(longArg(args, 1)) }; true to null }
                    "writeFloat" -> { runCatching { dos.writeFloat((args.getOrNull(1) as? Number)?.toFloat() ?: 0f) }; true to null }
                    "writeDouble" -> { runCatching { dos.writeDouble(doubleArg(args, 1)) }; true to null }
                    "writeBytes" -> { runCatching { dos.writeBytes(unwrapString(args.getOrNull(1))) }; true to null }
                    "writeChars" -> { runCatching { dos.writeChars(unwrapString(args.getOrNull(1))) }; true to null }
                    "writeUTF" -> { runCatching { dos.writeUTF(unwrapString(args.getOrNull(1))) }; true to null }
                    "size" -> true to dos.size()
                    else -> handleOutputStream(dos, name, args)
                }
            }

            "java/io/OutputStream", "java/io/PrintStream", "java/io/OutputStreamWriter" -> {
                val out = (args.getOrNull(0) as? VmObject)?.getField("__out") as? OutputStream
                    ?: (args.getOrNull(0) as? OutputStream)
                return handleOutputStream(out, name, args)
            }

            "java/io/InputStreamReader" -> {
                val self = args.getOrNull(0) as? VmObject ?: return true to -1
                if (name == "<init>") {
                    val inner = unwrapInputStream(args.getOrNull(1)) ?: ByteArrayInputStream(ByteArray(0))
                    val cs = if (args.size >= 3) {
                        runCatching { charset(unwrapString(args.getOrNull(2))) }.getOrDefault(Charsets.UTF_8)
                    } else Charsets.UTF_8
                    self.setField("__reader", InputStreamReader(inner, cs))
                    return true to null
                }
                val reader = self.getField("__reader") as? InputStreamReader ?: return true to -1
                return when (name) {
                    "read" -> {
                        val res = runCatching {
                            when {
                                args.size >= 4 && args[1] is CharArray ->
                                    reader.read(args[1] as CharArray, intArg(args, 2), intArg(args, 3))
                                args.size >= 2 && args[1] is CharArray ->
                                    reader.read(args[1] as CharArray)
                                else -> reader.read()
                            }
                        }.getOrDefault(-1)
                        true to res
                    }
                    "skip" -> true to runCatching { reader.skip(longArg(args, 1)) }.getOrDefault(0L)
                    "ready" -> true to (if (runCatching { reader.ready() }.getOrDefault(false)) 1 else 0)
                    "close" -> { runCatching { reader.close() }; true to null }
                    else -> true to 0
                }
            }

            else -> return true to null
        }
    }

    private inline fun <T> readDataOrEof(block: () -> T): T {
        return try {
            block()
        } catch (_: EOFException) {
            throw VmThrowable(VmObject("java/io/EOFException"))
        } catch (_: Exception) {
            throw VmThrowable(VmObject("java/io/IOException"))
        }
    }

    private fun unwrapInputStream(obj: Any?): InputStream? = when (obj) {
        is InputStream -> obj
        is VmObject -> (obj.getField("__stream") as? InputStream) ?: object : InputStream() {
            override fun read(): Int {
                val res = vm.invokeVirtual(obj, "read", "()I", arrayOf(obj))
                return (res as? Number)?.toInt() ?: -1
            }
            override fun close() {
                vm.invokeVirtual(obj, "close", "()V", arrayOf(obj))
            }
        }
        else -> null
    }

    private fun handleInputStream(stream: InputStream?, name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        if (stream == null) return true to -1
        return when (name) {
            "read" -> {
                val res = runCatching {
                    when {
                        args.size >= 4 && args[1] is ByteArray ->
                            stream.read(args[1] as ByteArray, intArg(args, 2), intArg(args, 3))
                        args.size >= 2 && args[1] is ByteArray ->
                            stream.read(args[1] as ByteArray)
                        else -> stream.read()
                    }
                }.getOrDefault(-1)
                true to res
            }
            "skip" -> true to runCatching { stream.skip(longArg(args, 1)) }.getOrDefault(0L)
            "available" -> true to runCatching { stream.available() }.getOrDefault(0)
            "close" -> { runCatching { stream.close() }; true to null }
            "mark" -> { runCatching { stream.mark(intArg(args, 1)) }; true to null }
            "reset" -> { runCatching { stream.reset() }; true to null }
            "markSupported" -> true to (if (stream.markSupported()) 1 else 0)
            else -> true to 0
        }
    }

    private fun handleOutputStream(stream: OutputStream?, name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        if (stream == null) return true to null
        when (name) {
            "write" -> runCatching {
                when {
                    args.size >= 4 && args[1] is ByteArray ->
                        stream.write(args[1] as ByteArray, intArg(args, 2), intArg(args, 3))
                    args.size >= 2 && args[1] is ByteArray ->
                        stream.write(args[1] as ByteArray)
                    else -> stream.write(intArg(args, 1))
                }
            }
            "flush" -> runCatching { stream.flush() }
            "close" -> runCatching { stream.close() }
        }
        return true to null
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleJavaUtil(
        owner: String,
        name: String,
        @Suppress("UNUSED_PARAMETER") desc: String,
        args: Array<Any?>,
        @Suppress("UNUSED_PARAMETER") isStatic: Boolean
    ): Pair<Boolean, Any?> {
        val self = args.getOrNull(0) as? VmObject
        return when (owner) {
            "java/util/Random" -> {
                if (name == "<init>" && self != null) {
                    val rng = if (args.size >= 2) Random(longArg(args, 1)) else Random()
                    self.setField("__rng", rng)
                    return true to null
                }
                val rng = self?.getField("__rng") as? Random ?: Random()
                when (name) {
                    "nextInt" -> true to (if (args.size >= 2) rng.nextInt(max(1, intArg(args, 1))) else rng.nextInt())
                    "nextLong" -> true to rng.nextLong()
                    "nextFloat" -> true to rng.nextFloat()
                    "nextDouble" -> true to rng.nextDouble()
                    "setSeed" -> { rng.setSeed(longArg(args, 1)); true to null }
                    else -> true to 0
                }
            }

            "java/util/Vector", "java/util/Stack" -> {
                if (name == "<init>" && self != null) {
                    self.setField("__vec", if (owner == "java/util/Stack") Stack<Any?>() else Vector<Any?>())
                    return true to null
                }
                val vec = (self?.getField("__vec") as? Vector<Any?>)
                    ?: Vector<Any?>().also { self?.setField("__vec", it) }
                when (name) {
                    "addElement", "add" -> { vec.addElement(args.getOrNull(1)); true to 1 }
                    "insertElementAt" -> {
                        val idx = intArg(args, 2).coerceIn(0, vec.size)
                        vec.insertElementAt(args.getOrNull(1), idx)
                        true to null
                    }
                    "setElementAt" -> {
                        val idx = intArg(args, 2)
                        if (idx in 0 until vec.size) vec.setElementAt(args.getOrNull(1), idx)
                        true to null
                    }
                    "elementAt", "get" -> {
                        val idx = intArg(args, 1)
                        true to (if (idx in 0 until vec.size) vec.elementAt(idx) else null)
                    }
                    "firstElement" -> true to (if (vec.isNotEmpty()) vec.firstElement() else null)
                    "lastElement" -> true to (if (vec.isNotEmpty()) vec.lastElement() else null)
                    "removeElementAt" -> {
                        val idx = intArg(args, 1)
                        if (idx in 0 until vec.size) vec.removeElementAt(idx)
                        true to null
                    }
                    "removeElement" -> true to (if (vec.removeElement(args.getOrNull(1))) 1 else 0)
                    "removeAllElements", "clear" -> { vec.removeAllElements(); true to null }
                    "size" -> true to vec.size
                    "isEmpty" -> true to (if (vec.isEmpty()) 1 else 0)
                    "contains" -> true to (if (vec.contains(args.getOrNull(1))) 1 else 0)
                    "indexOf" -> true to vec.indexOf(args.getOrNull(1))
                    "copyInto" -> {
                        val arr = args.getOrNull(1) as? Array<Any?>
                        if (arr != null) {
                            for (i in 0 until min(arr.size, vec.size)) arr[i] = vec[i]
                        }
                        true to null
                    }
                    "elements" -> true to VmObject("java/util/Enumeration").apply { setField("__enum", vec.elements()) }
                    "push" -> { vec.addElement(args.getOrNull(1)); true to args.getOrNull(1) }
                    "pop" -> true to (if (vec.isNotEmpty()) vec.removeAt(vec.lastIndex) else null)
                    "peek" -> true to (if (vec.isNotEmpty()) vec.lastElement() else null)
                    else -> true to null
                }
            }

            "java/util/Hashtable" -> {
                if (name == "<init>" && self != null) {
                    self.setField("__map", Hashtable<Any, Any>())
                    return true to null
                }
                val map = (self?.getField("__map") as? Hashtable<Any, Any>)
                    ?: Hashtable<Any, Any>().also { self?.setField("__map", it) }
                fun normKey(raw: Any?): Any? =
                    if (raw is VmObject && raw.getField("__str") != null) unwrapString(raw) else raw
                when (name) {
                    "put" -> {
                        val k = normKey(args.getOrNull(1))
                        val v = args.getOrNull(2)
                        val prev = if (k != null && v != null) map.put(k, v) else null
                        true to prev
                    }
                    "get" -> true to normKey(args.getOrNull(1))?.let { map[it] }
                    "remove" -> true to normKey(args.getOrNull(1))?.let { map.remove(it) }
                    "containsKey" -> true to (if (normKey(args.getOrNull(1))?.let { map.containsKey(it) } == true) 1 else 0)
                    "contains" -> true to (if (args.getOrNull(1)?.let { map.contains(it) } == true) 1 else 0)
                    "size" -> true to map.size
                    "isEmpty" -> true to (if (map.isEmpty()) 1 else 0)
                    "clear" -> { map.clear(); true to null }
                    "keys" -> true to VmObject("java/util/Enumeration").apply { setField("__enum", map.keys()) }
                    "elements" -> true to VmObject("java/util/Enumeration").apply { setField("__enum", map.elements()) }
                    else -> true to null
                }
            }

            "java/util/Enumeration" -> {
                val en = self?.getField("__enum") as? java.util.Enumeration<*>
                when (name) {
                    "hasMoreElements" -> true to (if (en?.hasMoreElements() == true) 1 else 0)
                    "nextElement" -> true to en?.nextElement()
                    else -> true to null
                }
            }

            "java/util/Date" -> {
                if (name == "<init>" && self != null) {
                    val time = if (args.size >= 2) longArg(args, 1) else System.currentTimeMillis()
                    self.setField("__time", time)
                    return true to null
                }
                when (name) {
                    "getTime" -> true to ((self?.getField("__time") as? Number)?.toLong() ?: System.currentTimeMillis())
                    "setTime" -> { self?.setField("__time", longArg(args, 1)); true to null }
                    else -> true to Date().time
                }
            }

            "java/util/Calendar" -> {
                when (name) {
                    "getInstance" -> {
                        val cal = if (args.size >= 1 && args[0] is VmObject) {
                            val tz = (args[0] as VmObject).getField("__tz") as? java.util.TimeZone
                            if (tz != null) Calendar.getInstance(tz) else Calendar.getInstance()
                        } else {
                            Calendar.getInstance()
                        }
                        true to VmObject("java/util/Calendar").apply { setField("__cal", cal) }
                    }
                    "get" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance()
                        true to runCatching { cal.get(intArg(args, 1)) }.getOrDefault(0)
                    }
                    "set" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance().also { self?.setField("__cal", it) }
                        runCatching { cal.set(intArg(args, 1), intArg(args, 2)) }
                        true to null
                    }
                    "getTime" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance()
                        true to VmObject("java/util/Date").apply { setField("__time", cal.timeInMillis) }
                    }
                    "setTime" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance().also { self?.setField("__cal", it) }
                        val d = args.getOrNull(1) as? VmObject
                        val ms = (d?.getField("__time") as? Number)?.toLong() ?: System.currentTimeMillis()
                        cal.timeInMillis = ms
                        true to null
                    }
                    "getTimeZone" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance()
                        true to VmObject("java/util/TimeZone").apply { setField("__tz", cal.timeZone) }
                    }
                    "setTimeZone" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance().also { self?.setField("__cal", it) }
                        val tz = (args.getOrNull(1) as? VmObject)?.getField("__tz") as? java.util.TimeZone
                        if (tz != null) cal.timeZone = tz
                        true to null
                    }
                    "after" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance()
                        val other = (args.getOrNull(1) as? VmObject)?.getField("__cal") as? Calendar
                        true to (if (other != null && cal.after(other)) 1 else 0)
                    }
                    "before" -> {
                        val cal = self?.getField("__cal") as? Calendar ?: Calendar.getInstance()
                        val other = (args.getOrNull(1) as? VmObject)?.getField("__cal") as? Calendar
                        true to (if (other != null && cal.before(other)) 1 else 0)
                    }
                    else -> true to null
                }
            }

            "java/util/TimeZone" -> extensions.handleTimeZone(name, args)

            "java/util/Timer" -> {
                when (name) {
                    "<init>" -> true to null
                    "schedule", "scheduleAtFixedRate" -> {
                        val task = args.getOrNull(1) as? VmObject
                        if (self != null && task != null) {
                            val delayMs = when (val d = args.getOrNull(2)) {
                                is Number -> d.toLong().coerceAtLeast(0L)
                                is VmObject -> ((d.getField("__time") as? Number)?.toLong()?.minus(System.currentTimeMillis()) ?: 0L).coerceAtLeast(0L)
                                else -> 0L
                            }
                            val periodMs = if (args.size >= 4) longArg(args, 3).coerceAtLeast(1L) else 0L
                            vm.startVmTimerTask(self, task, delayMs, periodMs)
                        }
                        true to null
                    }
                    "cancel" -> {
                        self?.setField("__cancelled", true)
                        true to null
                    }
                    else -> true to null
                }
            }

            "java/util/TimerTask" -> {
                when (name) {
                    "<init>" -> true to null
                    "cancel" -> {
                        self?.setField("__cancelled", true)
                        true to 1
                    }
                    "scheduledExecutionTime" -> true to System.currentTimeMillis()
                    else -> true to null
                }
            }

            else -> true to null
        }
    }

    private fun handleMicroedition(
        owner: String,
        name: String,
        desc: String,
        args: Array<Any?>,
        isStatic: Boolean
    ): Pair<Boolean, Any?> {
        when (owner) {
            "javax/microedition/midlet/MIDlet" -> return when (name) {
                "<init>" -> true to null
                "getAppProperty" -> true to vm.getManifestProperty(unwrapString(args.getOrNull(1)))
                "notifyDestroyed" -> { vm.requestMidletExit(); true to null }
                "notifyPaused", "resumeRequest" -> true to null
                "platformRequest" -> true to 0
                else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
            }

            "javax/microedition/lcdui/Display" -> return when (name) {
                "getDisplay" -> true to VmObject("javax/microedition/lcdui/Display")
                "setCurrent" -> {
                    val disp = args.getOrNull(1) as? VmObject
                    val nextDisp = args.getOrNull(2) as? VmObject
                    if (disp != null) {
                        if (nextDisp != null) disp.setField("__nextDisplayable", nextDisp)
                        vm.setCurrentDisplayable(disp)
                    }
                    true to null
                }
                "callSerially" -> {
                    val runnable = args.getOrNull(1) as? VmObject
                    if (runnable != null) vm.enqueueSerially(runnable)
                    true to null
                }
                "getCurrent" -> true to vm.canvasObject
                "numColors" -> true to 65536
                "isColor" -> true to 1
                "numAlphaLevels" -> true to 256
                "vibrate" -> {
                    val durationMs = intArg(args, 1).toLong()
                    val ok = vm.vibrateDevice(durationMs)
                    true to (if (ok) 1 else 0)
                }
                "flashBacklight" -> true to 1
                "getColor" -> {
                    val col = when (intArg(args, 1)) {
                        0 -> 0x1A1D2E // COLOR_BACKGROUND
                        1 -> 0xFFFFFF // COLOR_FOREGROUND
                        2 -> 0x47508A // COLOR_HIGHLIGHTED_BACKGROUND
                        3 -> 0xFFFFFF // COLOR_HIGHLIGHTED_FOREGROUND
                        4 -> 0x7A82A8 // COLOR_BORDER
                        5 -> 0xB8C0FF // COLOR_HIGHLIGHTED_BORDER
                        else -> 0xFFFFFF
                    }
                    true to col
                }
                "getBorderStyle" -> true to 0
                "getBestImageWidth", "getBestImageHeight" -> true to 24
                else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
            }

            "javax/microedition/lcdui/Command" -> return when (name) {
                "<init>" -> {
                    val cmd = args.getOrNull(0) as? VmObject
                    if (cmd != null) {
                        cmd.setField("__cmdLabel", unwrapString(args.getOrNull(1)))
                        val typeIdx = if (args.size >= 5) 3 else 2
                        cmd.setField("__cmdType", intArg(args, typeIdx))
                    }
                    true to null
                }
                "getLabel", "getLongLabel" -> true to ((args.getOrNull(0) as? VmObject)?.getField("__cmdLabel") as? String ?: "")
                "getCommandType" -> true to ((args.getOrNull(0) as? VmObject)?.getField("__cmdType") as? Int ?: 1)
                "getPriority" -> true to 1
                else -> true to null
            }

            "javax/microedition/lcdui/Displayable",
            "javax/microedition/lcdui/Canvas",
            "javax/microedition/lcdui/game/GameCanvas",
            "com/nokia/mid/ui/FullCanvas" -> return handleDisplayableAndCanvas(name, args)

            "javax/microedition/lcdui/List",
            "javax/microedition/lcdui/Form",
            "javax/microedition/lcdui/Alert",
            "javax/microedition/lcdui/TextBox",
            "javax/microedition/lcdui/StringItem" -> return handleHighLevelUi(owner, name, args)

            "javax/microedition/lcdui/Graphics",
            "com/nokia/mid/ui/DirectGraphics" -> return handleGraphics(name, desc, args)

            "javax/microedition/lcdui/Image" -> return handleMidpImage(name, desc, args, isStatic)

            "javax/microedition/lcdui/Font" -> return handleMidpFont(name, args)

            "javax/microedition/lcdui/game/Sprite" -> return handleSprite(name, args)
            "javax/microedition/lcdui/game/TiledLayer" -> return handleTiledLayer(name, args)
            "javax/microedition/lcdui/game/LayerManager" -> return handleLayerManager(name, args)

            "javax/microedition/rms/RecordStore" -> return handleRecordStore(name, args)
            "javax/microedition/rms/RecordEnumeration" -> {
                val en = args.getOrNull(0) as? VmRecordEnumeration
                return when (name) {
                    "numRecords" -> true to (en?.numRecords() ?: 0)
                    "hasNextElement" -> true to (if (en?.hasNextElement() == true) 1 else 0)
                    "hasPreviousElement" -> true to (if (en?.hasPreviousElement() == true) 1 else 0)
                    "nextRecordId" -> true to (en?.nextRecordId() ?: 1)
                    "previousRecordId" -> true to (en?.previousRecordId() ?: 1)
                    "nextRecord" -> true to (en?.nextRecord() ?: ByteArray(0))
                    "previousRecord" -> true to (en?.previousRecord() ?: ByteArray(0))
                    "reset" -> { en?.reset(); true to null }
                    "rebuild" -> { en?.rebuild(); true to null }
                    "keepUpdated" -> { en?.keepUpdated(boolArg(args, 1)); true to null }
                    "isKeptUpdated" -> true to (if (en?.isKeptUpdated() == true) 1 else 0)
                    "destroy" -> { en?.destroy(); true to null }
                    else -> true to null
                }
            }

            "javax/microedition/media/Manager" -> return when (name) {
                "playTone" -> {
                    val note = intArg(args, 0)
                    val dur = intArg(args, 1).coerceIn(20, 4000)
                    val vol = if (args.size >= 3) intArg(args, 2).coerceIn(0, 100) else 85
                    val freq = (440.0 * Math.pow(2.0, (note - 69) / 12.0)).toFloat()
                    if (vol > 0) {
                        vm.playTone(freq, dur, (vol / 100f) * 0.65f)
                    }
                    true to null
                }
                "createPlayer" -> {
                    if (vm.probeMode) {
                        return true to VmObject("javax/microedition/media/Player")
                    }
                    val first = args.getOrNull(0)
                    val second = args.getOrNull(1)
                    if (desc.startsWith("(Ljava/lang/String;)") || (second == null && first is String) || (second == null && first is VmObject && first.className == "java/lang/String")) {
                        val locator = unwrapString(first)
                        val player = if (locator.contains("tone", ignoreCase = true)) {
                            vm.mediaManager.createToneDevicePlayer()
                        } else {
                            val cleanPath = locator
                                .removePrefix("resource://")
                                .removePrefix("file://")
                            val resBytes = vm.loadResourceBytes(cleanPath)
                            if (resBytes != null) {
                                vm.mediaManager.createStreamPlayer(resBytes, null)
                            } else {
                                vm.mediaManager.createToneDevicePlayer()
                            }
                        }
                        true to player
                    } else {
                        val stream = unwrapInputStream(first)
                        val bytes = runCatching { stream?.readBytes() }.getOrNull() ?: ByteArray(0)
                        val mimeType = if (second != null) unwrapString(second) else null
                        val player = if (mimeType?.contains("tone", ignoreCase = true) == true && bytes.isEmpty()) {
                            vm.mediaManager.createToneDevicePlayer()
                        } else {
                            vm.mediaManager.createStreamPlayer(bytes, mimeType)
                        }
                        true to player
                    }
                }
                "getSupportedContentTypes" -> true to arrayOf(
                    "audio/midi", "audio/x-midi", "audio/sp-midi",
                    "audio/x-tone-seq", "audio/x-wav", "audio/wav",
                    "audio/mpeg", "audio/amr",
                    "video/3gpp", "video/3gpp2", "video/mp4", "video/mpeg", "video/h263"
                )
                "getSupportedProtocols" -> true to arrayOf("device", "resource")
                else -> true to null
            }

            "javax/microedition/media/Player",
            "javax/microedition/media/Controllable" -> {
                val mp = args.getOrNull(0) as? VmMediaPlayer
                return when (name) {
                    "realize" -> { mp?.realize(); true to null }
                    "prefetch" -> { mp?.prefetch(); true to null }
                    "start" -> { mp?.start(); true to null }
                    "stop" -> { mp?.stop(); true to null }
                    "deallocate" -> { mp?.deallocate(); true to null }
                    "close" -> { mp?.close(); true to null }
                    "getState" -> true to (mp?.state ?: VmMediaPlayer.UNREALIZED)
                    "setLoopCount" -> { mp?.setLoopCount(intArg(args, 1)); true to null }
                    "getMediaTime" -> true to (mp?.getMediaTimeUs() ?: 0L)
                    "setMediaTime" -> true to (mp?.setMediaTimeUs(longArg(args, 1)) ?: 0L)
                    "getDuration" -> true to (mp?.getDurationUs() ?: -1L)
                    "getContentType" -> true to (mp?.contentType ?: "audio/midi")
                    "addPlayerListener" -> {
                        (args.getOrNull(1) as? VmObject)?.let { mp?.addPlayerListener(it) }
                        true to null
                    }
                    "removePlayerListener" -> {
                        (args.getOrNull(1) as? VmObject)?.let { mp?.removePlayerListener(it) }
                        true to null
                    }
                    "getControl" -> {
                        val ctrlName = unwrapString(args.getOrNull(1))
                        val ctrl: VmObject? = when {
                            mp == null -> VmObject("javax/microedition/media/control/VolumeControl")
                            ctrlName.contains("Video", ignoreCase = true) || ctrlName.contains("GUI", ignoreCase = true) -> mp.videoControl
                            ctrlName.contains("Tone", ignoreCase = true) -> mp.toneControl
                            ctrlName.contains("Volume", ignoreCase = true) -> mp.volumeControl
                            else -> mp.volumeControl
                        }
                        true to ctrl
                    }
                    "getControls" -> {
                        val arr: Array<Any?> = when {
                            mp == null -> emptyArray()
                            mp.isVideo -> arrayOf(mp.videoControl, mp.volumeControl)
                            else -> arrayOf(mp.volumeControl, mp.toneControl)
                        }
                        true to arr
                    }
                    else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
                }
            }

            "javax/microedition/media/control/VideoControl",
            "javax/microedition/media/control/GUIControl" -> {
                val vc = args.getOrNull(0) as? VmVideoControl
                return when (name) {
                    "initDisplayMode" -> true to vc?.initDisplayMode(intArg(args, 1), args.getOrNull(2))
                    "setDisplayLocation" -> { vc?.setDisplayLocation(intArg(args, 1), intArg(args, 2)); true to null }
                    "setDisplaySize" -> { vc?.setDisplaySize(intArg(args, 1), intArg(args, 2)); true to null }
                    "setDisplayFullScreen" -> { vc?.setDisplayFullScreen(boolArg(args, 1)); true to null }
                    "setVisible" -> { vc?.setVisible(boolArg(args, 1)); true to null }
                    "getDisplayX" -> true to (vc?.displayX ?: 0)
                    "getDisplayY" -> true to (vc?.displayY ?: 0)
                    "getDisplayWidth" -> true to (vc?.effectiveDisplayWidth() ?: vm.screenWidth)
                    "getDisplayHeight" -> true to (vc?.effectiveDisplayHeight() ?: vm.screenHeight)
                    "getSourceWidth" -> true to (vc?.sourceWidth ?: 176)
                    "getSourceHeight" -> true to (vc?.sourceHeight ?: 144)
                    "getSnapshot" -> true to ByteArray(0)
                    else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
                }
            }

            "javax/microedition/media/control/VolumeControl" -> {
                val vc = args.getOrNull(0) as? VmVolumeControl
                return when (name) {
                    "setLevel" -> true to (vc?.player?.setVolumeLevel(intArg(args, 1)) ?: intArg(args, 1))
                    "getLevel" -> true to (vc?.player?.volumeLevel ?: 100)
                    "setMute" -> { vc?.player?.setMuted(boolArg(args, 1)); true to null }
                    "isMuted" -> true to (if (vc?.player?.muted == true) 1 else 0)
                    else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
                }
            }

            "javax/microedition/media/control/ToneControl" -> {
                val tc = args.getOrNull(0) as? VmToneControl
                return when (name) {
                    "setSequence" -> {
                        tc?.player?.setToneSequence(args.getOrNull(1) as? ByteArray)
                        true to null
                    }
                    else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
                }
            }

            "com/nokia/mid/sound/Sound" -> {
                val self = args.getOrNull(0) as? VmObject
                return when (name) {
                    "<init>", "init" -> {
                        if (vm.probeMode) return true to null
                        if (self != null) {
                            val first = args.getOrNull(1)
                            val player = if (first is ByteArray) {
                                val type = intArg(args, 2)
                                val mime = when (type) {
                                    5 -> "audio/x-wav"
                                    1 -> "audio/x-tone-seq"
                                    else -> null
                                }
                                vm.mediaManager.createStreamPlayer(first, mime)
                            } else {
                                val freq = intArg(args, 1)
                                val dur = longArg(args, 2)
                                vm.mediaManager.createNokiaTonePlayer(freq, dur)
                            }
                            (self.getField("__nokiaPlayer") as? VmMediaPlayer)?.close()
                            self.setField("__nokiaPlayer", player)
                        }
                        true to null
                    }
                    "play" -> {
                        val p = self?.getField("__nokiaPlayer") as? VmMediaPlayer
                        val loop = intArg(args, 1)
                        // Nokia Sound.play(0) means infinite loop, play(n) means n times
                        p?.setLoopCount(if (loop == 0) -1 else loop)
                        p?.stop()
                        p?.setMediaTimeUs(0L)
                        p?.start()
                        true to null
                    }
                    "stop" -> {
                        (self?.getField("__nokiaPlayer") as? VmMediaPlayer)?.stop()
                        true to null
                    }
                    "resume" -> {
                        (self?.getField("__nokiaPlayer") as? VmMediaPlayer)?.start()
                        true to null
                    }
                    "release" -> {
                        (self?.getField("__nokiaPlayer") as? VmMediaPlayer)?.close()
                        self?.setField("__nokiaPlayer", null)
                        true to null
                    }
                    "setGain" -> {
                        val gain = intArg(args, 1).coerceIn(0, 255)
                        val pct = (gain * 100) / 255
                        (self?.getField("__nokiaPlayer") as? VmMediaPlayer)?.setVolumeLevel(pct)
                        self?.setField("__nokiaGain", gain)
                        true to null
                    }
                    "getGain" -> true to ((self?.getField("__nokiaGain") as? Int) ?: 255)
                    "getState" -> {
                        val p = self?.getField("__nokiaPlayer") as? VmMediaPlayer
                        // Nokia Sound states: SOUND_PLAYING=0, SOUND_STOPPED=1, SOUND_UNINITIALIZED=3
                        val s = when (p?.state) {
                            VmMediaPlayer.STARTED -> 0
                            null, VmMediaPlayer.CLOSED -> 3
                            else -> 1
                        }
                        true to s
                    }
                    "getConcurrentSoundCount" -> true to 8
                    "getSupportedFormats" -> true to intArrayOf(1, 5)
                    "setSoundListener" -> true to null
                    else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
                }
            }

            "com/nokia/mid/ui/DirectUtils" -> return when (name) {
                "getDirectGraphics" -> true to args.getOrNull(0)
                "createImage" -> {
                    if (args.getOrNull(0) is ByteArray) {
                        val ba = args[0] as ByteArray
                        val off = intArg(args, 1).coerceIn(0, ba.size)
                        val len = intArg(args, 2).coerceIn(0, ba.size - off)
                        true to decodeMidpImage(ba, off, len)
                    } else {
                        val w = intArg(args, 0).coerceAtLeast(1)
                        val h = intArg(args, 1).coerceAtLeast(1)
                        val argb = intArg(args, 2)
                        if (vm.probeMode) vm.probeRecorder?.recordOffscreenBuffer(w, h)
                        val hasAlpha = ((argb ushr 24) and 0xFF) < 0xFF
                        true to VmMidpImage.createMutable(w, h, argb, hasAlphaChannel = hasAlpha)
                    }
                }
                else -> true to null
            }

            "com/nokia/mid/ui/DeviceControl" -> return when (name) {
                "startVibra" -> {
                    val freq = intArg(args, 0).coerceIn(0, 100)
                    val durationMs = longArg(args, 1)
                    if (freq <= 0 || durationMs <= 0L) {
                        vm.cancelVibration()
                    } else {
                        vm.vibrateDevice(durationMs, intensityPercent = freq)
                    }
                    true to null
                }
                "stopVibra" -> {
                    vm.cancelVibration()
                    true to null
                }
                else -> true to null
            }

            "com/samsung/util/Vibration" -> return when (name) {
                "isSupported" -> true to (if (vm.isVibrationSupported()) 1 else 0)
                "start" -> {
                    val durationMs = intArg(args, 0).toLong()
                    val strength = intArg(args, 1).coerceIn(1, 5)
                    vm.vibrateDevice(durationMs, intensityPercent = strength * 20)
                    true to null
                }
                "stop" -> {
                    vm.cancelVibration()
                    true to null
                }
                else -> true to null
            }

            "com/siemens/mp/game/Vibrator" -> return when (name) {
                "triggerVibrator" -> {
                    val durationMs = intArg(args, 0).toLong()
                    vm.vibrateDevice(durationMs)
                    true to null
                }
                "startVibrator" -> {
                    vm.vibrateDevice(250L)
                    true to null
                }
                "stopVibrator" -> {
                    vm.cancelVibration()
                    true to null
                }
                else -> true to null
            }

            "com/siemens/mp/color_game/GameCanvas" -> return handleDisplayableAndCanvas(name, args)

            "com/motorola/multimedia/Vibrator", "com/motorola/lwt/Vibrator" -> return when (name) {
                "vibrateFor", "setVibrateTone" -> {
                    val durationMs = intArg(args, 0).toLong().coerceAtLeast(40L)
                    vm.vibrateDevice(durationMs)
                    true to null
                }
                "vibratorOn" -> {
                    vm.vibrateDevice(220L)
                    true to null
                }
                "vibratorOff" -> {
                    vm.cancelVibration()
                    true to null
                }
                else -> true to null
            }

            else -> {
                if (owner.startsWith("javax/microedition/io/")) {
                    return if (isJavaLangObjectMethod(name)) false to null else extensions.handleGcf(owner, name, args)
                }
                if (owner.startsWith("javax/microedition/m3g/") ||
                    owner.startsWith("com/mascotcapsule/") ||
                    owner.startsWith("com/siemens/mp/") ||
                    owner.startsWith("com/sonyericsson/")
                ) {
                    return if (isJavaLangObjectMethod(name)) false to null else extensions.handleVendorOr3dExtension(owner, name, args)
                }
                return if (isJavaLangObjectMethod(name)) false to null else (true to null)
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleDisplayableAndCanvas(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0) as? VmObject
        return when (name) {
            "<init>" -> true to null
            "getWidth" -> {
                if (vm.probeMode) vm.probeRecorder?.getWidthCalls?.incrementAndGet()
                true to vm.screenWidth
            }
            "getHeight" -> {
                if (vm.probeMode) vm.probeRecorder?.getHeightCalls?.incrementAndGet()
                true to vm.screenHeight
            }
            "repaint" -> {
                if (args.size >= 5) {
                    vm.requestRepaint(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4))
                } else {
                    vm.requestRepaint()
                }
                true to null
            }
            "serviceRepaints" -> { vm.servicePendingRepaint(); true to null }
            "paint" -> {
                val g = args.getOrNull(1) as? VmGraphics
                if (g != null) vm.copyGameCanvasTo(g.fb)
                true to null
            }
            "addCommand" -> {
                val cmd = args.getOrNull(1) as? VmObject
                if (self != null && cmd != null) {
                    val list = (self.getField("__commands") as? MutableList<VmObject>)
                        ?: mutableListOf<VmObject>().also { self.setField("__commands", it) }
                    if (cmd !in list) list.add(cmd)
                    if (vm.canvasObject === self) vm.updateSoftKeyLabelsFor(self)
                }
                true to null
            }
            "removeCommand" -> {
                val cmd = args.getOrNull(1) as? VmObject
                if (self != null && cmd != null) {
                    (self.getField("__commands") as? MutableList<VmObject>)?.remove(cmd)
                    if (vm.canvasObject === self) vm.updateSoftKeyLabelsFor(self)
                }
                true to null
            }
            "setCommandListener" -> {
                self?.setField("__cmdListener", args.getOrNull(1))
                true to null
            }
            "setTitle" -> {
                self?.setField("__title", unwrapString(args.getOrNull(1)))
                true to null
            }
            "getTitle" -> true to ((self?.getField("__title") as? String) ?: "")
            "setFullScreenMode", "setTicker" -> true to null
            "isDoubleBuffered", "hasRepeatEvents", "isShown" -> true to 1
            "hasPointerEvents", "hasPointerMotionEvents" -> true to 0
            "getGameAction" -> true to vm.inputProfile.toGameAction(intArg(args, 1))
            "getKeyCode" -> true to vm.inputProfile.keyCodeForGameAction(intArg(args, 1))
            "getKeyName" -> true to vm.inputProfile.keyNameFor(intArg(args, 1))
            "getGraphics" -> true to vm.getGameCanvasGraphics()
            "flushGraphics" -> {
                if (args.size >= 5) {
                    vm.flushGameCanvas(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4))
                } else {
                    vm.flushGameCanvas()
                }
                true to null
            }
            "getKeyStates" -> true to vm.getGameCanvasKeyStates()
            else -> if (isJavaLangObjectMethod(name)) false to null else (true to null)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleHighLevelUi(owner: String, name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0) as? VmObject ?: return true to null
        return when (name) {
            "<init>" -> {
                if (args.size >= 2) self.setField("__title", unwrapString(args.getOrNull(1)))
                if (owner == "javax/microedition/lcdui/List") {
                    val items = mutableListOf<String>()
                    val initStrings = args.getOrNull(3) as? Array<Any?>
                    if (initStrings != null) {
                        initStrings.forEach { items.add(unwrapString(it)) }
                    }
                    self.setField("__items", items)
                    self.setField("__selectedIndex", 0)
                } else if (owner == "javax/microedition/lcdui/Alert" && args.size >= 3) {
                    self.setField("__alertText", unwrapString(args.getOrNull(2)))
                } else if (owner == "javax/microedition/lcdui/TextBox") {
                    if (args.size >= 3) self.setField("__alertText", unwrapString(args.getOrNull(2)))
                    if (args.size >= 4) self.setField("__maxSize", intArg(args, 3).coerceAtLeast(1))
                } else if (owner == "javax/microedition/lcdui/StringItem" && args.size >= 3) {
                    self.setField("__itemText", unwrapString(args.getOrNull(2)))
                } else {
                    self.setField("__items", mutableListOf<String>())
                }
                true to null
            }
            "append" -> {
                val items = (self.getField("__items") as? MutableList<String>)
                    ?: mutableListOf<String>().also { self.setField("__items", it) }
                val arg1 = args.getOrNull(1)
                val label = when {
                    arg1 is VmObject && arg1.getField("__itemText") != null ->
                        (arg1.getField("__title") as? String ?: "") + " " + (arg1.getField("__itemText") as? String ?: "")
                    else -> unwrapString(arg1)
                }.trim()
                items.add(label)
                true to (items.size - 1)
            }
            "getSelectedIndex" -> true to ((self.getField("__selectedIndex") as? Int) ?: 0)
            "setSelectedIndex" -> {
                self.setField("__selectedIndex", intArg(args, 1))
                true to null
            }
            "getString" -> {
                if (owner == "javax/microedition/lcdui/TextBox" || owner == "javax/microedition/lcdui/Alert" || args.size <= 1) {
                    true to ((self.getField("__alertText") as? String) ?: "")
                } else {
                    val items = (self.getField("__items") as? List<String>) ?: emptyList()
                    val idx = intArg(args, 1)
                    true to (items.getOrNull(idx) ?: (self.getField("__alertText") as? String ?: ""))
                }
            }
            "setString" -> {
                self.setField("__alertText", unwrapString(args.getOrNull(1)))
                true to null
            }
            "getMaxSize" -> true to ((self.getField("__maxSize") as? Int) ?: 128)
            "setMaxSize" -> {
                val maxSz = intArg(args, 1).coerceAtLeast(1)
                self.setField("__maxSize", maxSz)
                true to maxSz
            }
            "insert" -> {
                if (owner == "javax/microedition/lcdui/TextBox") {
                    val cur = (self.getField("__alertText") as? String) ?: ""
                    val ins = unwrapString(args.getOrNull(1))
                    val pos = intArg(args, 2).coerceIn(0, cur.length)
                    self.setField("__alertText", cur.substring(0, pos) + ins + cur.substring(pos))
                }
                true to null
            }
            "size" -> {
                if (owner == "javax/microedition/lcdui/TextBox") {
                    true to ((self.getField("__alertText") as? String)?.length ?: 0)
                } else {
                    val items = (self.getField("__items") as? List<String>) ?: emptyList()
                    true to items.size
                }
            }
            "delete" -> {
                if (owner == "javax/microedition/lcdui/TextBox") {
                    val cur = (self.getField("__alertText") as? String) ?: ""
                    val off = intArg(args, 1).coerceIn(0, cur.length)
                    val len = intArg(args, 2).coerceIn(0, cur.length - off)
                    self.setField("__alertText", cur.removeRange(off, off + len))
                } else {
                    val items = (self.getField("__items") as? MutableList<String>)
                    val idx = intArg(args, 1)
                    if (items != null && idx in items.indices) items.removeAt(idx)
                }
                true to null
            }
            "deleteAll" -> {
                (self.getField("__items") as? MutableList<String>)?.clear()
                true to null
            }
            "setSelectCommand" -> {
                self.setField("__selectCmd", args.getOrNull(1))
                true to null
            }
            "setTimeout" -> true to null
            else -> handleDisplayableAndCanvas(name, args)
        }
    }

    private fun handleGraphics(name: String, desc: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val g = args.getOrNull(0) as? VmGraphics ?: return true to 0
        val fb = g.fb
        val isScreenFb = fb === vm.backBuffer || fb === vm.gameCanvasBuffer
        when (name) {
            "setColor" -> {
                if (args.size >= 4) fb.setColor(intArg(args, 1), intArg(args, 2), intArg(args, 3))
                else fb.setColor(intArg(args, 1))
            }
            "setARGBColor" -> fb.setARGBColor(intArg(args, 1))
            "getColor" -> return true to (fb.currentColor and 0x00FFFFFF)
            "getAlphaComponent" -> return true to ((fb.currentColor ushr 24) and 0xFF)
            "getNativePixelFormat" -> return true to 4444
            "setGrayScale" -> {
                val gray = intArg(args, 1).coerceIn(0, 255)
                fb.setColor(gray, gray, gray)
            }
            "getGrayScale" -> {
                val r = (fb.currentColor ushr 16) and 0xFF
                val gVal = (fb.currentColor ushr 8) and 0xFF
                val b = fb.currentColor and 0xFF
                return true to ((r + gVal + b) / 3)
            }
            "getRedComponent" -> return true to ((fb.currentColor ushr 16) and 0xFF)
            "getGreenComponent" -> return true to ((fb.currentColor ushr 8) and 0xFF)
            "getBlueComponent" -> return true to (fb.currentColor and 0xFF)
            "translate" -> fb.translate(intArg(args, 1), intArg(args, 2))
            "getTranslateX" -> return true to fb.translateX
            "getTranslateY" -> return true to fb.translateY
            "setClip" -> {
                val cx = intArg(args, 1); val cy = intArg(args, 2)
                val cw = intArg(args, 3); val ch = intArg(args, 4)
                if (vm.probeMode && isScreenFb) {
                    vm.probeRecorder?.recordClipOrFill(cx + fb.translateX, cy + fb.translateY, cw, ch)
                }
                fb.setClip(cx, cy, cw, ch)
            }
            "clipRect" -> fb.clipRect(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4))
            "getClipX" -> return true to (fb.clipX - fb.translateX)
            "getClipY" -> return true to (fb.clipY - fb.translateY)
            "getClipWidth" -> return true to fb.clipW
            "getClipHeight" -> return true to fb.clipH
            "fillRect" -> {
                val rx = intArg(args, 1); val ry = intArg(args, 2)
                val rw = intArg(args, 3); val rh = intArg(args, 4)
                if (vm.probeMode && isScreenFb) {
                    vm.probeRecorder?.recordClipOrFill(rx + fb.translateX, ry + fb.translateY, rw, rh)
                }
                fb.fillRect(rx, ry, rw, rh)
            }
            "fillRoundRect" -> {
                val rx = intArg(args, 1); val ry = intArg(args, 2)
                val rw = intArg(args, 3); val rh = intArg(args, 4)
                if (vm.probeMode && isScreenFb) {
                    vm.probeRecorder?.recordClipOrFill(rx + fb.translateX, ry + fb.translateY, rw, rh)
                }
                fb.fillRoundRect(rx, ry, rw, rh, intArg(args, 5), intArg(args, 6))
            }
            "drawRect" -> fb.drawRect(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4))
            "drawRoundRect" -> fb.drawRoundRect(
                intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4), intArg(args, 5), intArg(args, 6)
            )
            "drawLine" -> fb.drawLine(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4))
            "copyArea" -> {
                fb.copyArea(
                    xSrc = intArg(args, 1),
                    ySrc = intArg(args, 2),
                    w = intArg(args, 3),
                    h = intArg(args, 4),
                    xDest = intArg(args, 5),
                    yDest = intArg(args, 6),
                    anchor = if (args.size >= 8) intArg(args, 7) else 20
                )
            }
            "fillArc" -> {
                fb.fillArc(
                    intArg(args, 1), intArg(args, 2),
                    intArg(args, 3), intArg(args, 4),
                    intArg(args, 5), intArg(args, 6)
                )
            }
            "drawArc" -> {
                fb.drawArc(
                    intArg(args, 1), intArg(args, 2),
                    intArg(args, 3), intArg(args, 4),
                    intArg(args, 5), intArg(args, 6)
                )
            }
            "fillTriangle" -> {
                val col = if (args.size >= 8) intArg(args, 7) else fb.currentColor
                fb.fillTriangle(
                    intArg(args, 1), intArg(args, 2),
                    intArg(args, 3), intArg(args, 4),
                    intArg(args, 5), intArg(args, 6),
                    col
                )
            }
            "drawTriangle" -> {
                val x1 = intArg(args, 1); val y1 = intArg(args, 2)
                val x2 = intArg(args, 3); val y2 = intArg(args, 4)
                val x3 = intArg(args, 5); val y3 = intArg(args, 6)
                val col = if (args.size >= 8) intArg(args, 7) else fb.currentColor
                fb.drawLine(x1, y1, x2, y2, col)
                fb.drawLine(x2, y2, x3, y3, col)
                fb.drawLine(x3, y3, x1, y1, col)
            }
            "drawPolygon" -> {
                val xs = args.getOrNull(1) as? IntArray
                val xOff = intArg(args, 2)
                val ys = args.getOrNull(3) as? IntArray
                val yOff = intArg(args, 4)
                val n = intArg(args, 5)
                if (xs != null && ys != null && n >= 2) {
                    val col = if (args.size >= 7) intArg(args, 6) else fb.currentColor
                    fb.drawPolygon(xs, xOff, ys, yOff, n, col)
                }
            }
            "fillPolygon" -> {
                val xs = args.getOrNull(1) as? IntArray
                val xOff = intArg(args, 2)
                val ys = args.getOrNull(3) as? IntArray
                val yOff = intArg(args, 4)
                val n = intArg(args, 5)
                if (xs != null && ys != null && n >= 3) {
                    val col = if (args.size >= 7) intArg(args, 6) else fb.currentColor
                    fb.fillPolygon(xs, xOff, ys, yOff, n, col)
                }
            }
            "drawString" -> {
                val str = unwrapString(args.getOrNull(1))
                val x = intArg(args, 2)
                val y = intArg(args, 3)
                val anchor = if (args.size >= 5) intArg(args, 4) else 20
                fb.drawTextAnchored(str, x, y, anchor, g.font.scale)
            }
            "drawSubstring" -> {
                val str = unwrapString(args.getOrNull(1))
                val off = intArg(args, 2).coerceIn(0, str.length)
                val len = intArg(args, 3).coerceIn(0, str.length - off)
                fb.drawTextAnchored(str.substring(off, off + len), intArg(args, 4), intArg(args, 5), intArg(args, 6), g.font.scale)
            }
            "drawChar" -> {
                val ch = intArg(args, 1).toChar().toString()
                fb.drawTextAnchored(ch, intArg(args, 2), intArg(args, 3), intArg(args, 4), g.font.scale)
            }
            "drawChars" -> {
                val data = args.getOrNull(1) as? CharArray
                if (data != null) {
                    val off = intArg(args, 2).coerceIn(0, data.size)
                    val len = intArg(args, 3).coerceIn(0, data.size - off)
                    fb.drawTextAnchored(String(data, off, len), intArg(args, 4), intArg(args, 5), intArg(args, 6), g.font.scale)
                }
            }
            "drawImage" -> {
                val img = args.getOrNull(1) as? VmMidpImage
                if (img != null) {
                    val x = intArg(args, 2)
                    val y = intArg(args, 3)
                    val anchor = if (args.size >= 5) intArg(args, 4) else 20
                    val transform = if (args.size >= 6) nokiaManipulationToTransform(intArg(args, 5)) else 0
                    val swapped = (transform and 4) != 0
                    val dw = if (swapped) img.height else img.width
                    val dh = if (swapped) img.width else img.height
                    val dx = J2meFramebuffer.resolveAnchorX(x, dw, anchor)
                    val dy = J2meFramebuffer.resolveAnchorY(y, dh, anchor)
                    if (vm.probeMode && isScreenFb) {
                        vm.probeRecorder?.recordDrawExtent(dx + fb.translateX, dy + fb.translateY, dw, dh)
                    }
                    img.blitTo(fb, 0, 0, img.width, img.height, transform, dx, dy)
                }
            }
            "drawRegion" -> {
                val img = args.getOrNull(1) as? VmMidpImage
                if (img != null) {
                    val sx = intArg(args, 2)
                    val sy = intArg(args, 3)
                    val w = intArg(args, 4)
                    val h = intArg(args, 5)
                    val transform = intArg(args, 6)
                    val xDst = intArg(args, 7)
                    val yDst = intArg(args, 8)
                    val anchor = if (args.size >= 10) intArg(args, 9) else 20
                    val swapped = (transform and 4) != 0
                    val dw = if (swapped) h else w
                    val dh = if (swapped) w else h
                    val dx = J2meFramebuffer.resolveAnchorX(xDst, dw, anchor)
                    val dy = J2meFramebuffer.resolveAnchorY(yDst, dh, anchor)
                    if (vm.probeMode && isScreenFb) {
                        vm.probeRecorder?.recordDrawExtent(dx + fb.translateX, dy + fb.translateY, dw, dh)
                    }
                    img.blitTo(fb, sx, sy, w, h, transform, dx, dy)
                }
            }
            "drawRGB" -> {
                val rgb = args.getOrNull(1) as? IntArray
                if (rgb != null) {
                    val rx = intArg(args, 4); val ry = intArg(args, 5)
                    val rw = intArg(args, 6); val rh = intArg(args, 7)
                    if (vm.probeMode && isScreenFb) {
                        vm.probeRecorder?.recordDrawExtent(rx + fb.translateX, ry + fb.translateY, rw, rh)
                    }
                    fb.drawRGB(
                        rgbData = rgb,
                        offset = intArg(args, 2),
                        scanlength = intArg(args, 3),
                        x = rx,
                        y = ry,
                        w = rw,
                        h = rh,
                        processAlpha = boolArg(args, 8)
                    )
                }
            }
            "drawPixels" -> {
                val px = args.getOrNull(1)
                val offset = intArg(args, 3)
                val scan = intArg(args, 4)
                val x = intArg(args, 5)
                val y = intArg(args, 6)
                val w = intArg(args, 7)
                val h = intArg(args, 8)
                val manip = if (args.size >= 10) intArg(args, 9) else 0
                val format = if (args.size >= 11) intArg(args, 10) else 4444
                val transform = nokiaManipulationToTransform(manip)
                if (w > 0 && h > 0) {
                    if (vm.probeMode && isScreenFb) {
                        vm.probeRecorder?.recordDrawExtent(x + fb.translateX, y + fb.translateY, w, h)
                    }
                    when (px) {
                        is IntArray -> {
                            val transparency = boolArg(args, 2) && format != 888
                            fb.drawRGB(px, offset, scan, x, y, w, h, transparency, transform)
                        }
                        is ShortArray -> {
                            val transparency = boolArg(args, 2)
                            drawNokiaShortPixels(fb, px, transparency, offset, scan, x, y, w, h, transform, format)
                        }
                        is ByteArray -> {
                            val mask = args.getOrNull(2) as? ByteArray
                            val needed = w * h
                            val buf = borrowDirectPixelsBuf(needed)
                            var outIdx = 0
                            for (r in 0 until h) {
                                val rowBase = offset + r * scan
                                for (c in 0 until w) {
                                    val bitIndex = rowBase + c
                                    val byteIdx = bitIndex ushr 3
                                    val bitMask = 0x80 ushr (bitIndex and 7)
                                    val opaque = if (mask != null) {
                                        byteIdx in mask.indices && (mask[byteIdx].toInt() and bitMask) != 0
                                    } else true
                                    val rgb = when (format) {
                                        332 -> {
                                            val b = if (bitIndex in px.indices) (px[bitIndex].toInt() and 0xFF) else 0
                                            val red = ((b ushr 5) and 7) * 255 / 7
                                            val grn = ((b ushr 2) and 7) * 255 / 7
                                            val blu = (b and 3) * 255 / 3
                                            (red shl 16) or (grn shl 8) or blu
                                        }
                                        8 -> {
                                            val gVal = if (bitIndex in px.indices) (px[bitIndex].toInt() and 0xFF) else 0
                                            (gVal shl 16) or (gVal shl 8) or gVal
                                        }
                                        else -> {
                                            val on = byteIdx in px.indices && (px[byteIdx].toInt() and bitMask) != 0
                                            if (on) 0x000000 else 0xFFFFFF
                                        }
                                    }
                                    buf[outIdx++] = (if (opaque) (0xFF shl 24) else 0) or rgb
                                }
                            }
                            fb.drawRGB(buf, 0, w, x, y, w, h, mask != null, transform)
                        }
                    }
                }
            }
            "getPixels" -> {
                val out = args.getOrNull(1)
                val offset = intArg(args, 2)
                val scan = intArg(args, 3)
                val x = intArg(args, 4) + fb.translateX
                val y = intArg(args, 5) + fb.translateY
                val w = intArg(args, 6)
                val h = intArg(args, 7)
                val format = if (args.size >= 9) intArg(args, 8) else 4444
                if (w > 0 && h > 0) {
                    // Sync Android Skia backing bitmap into fb.pixels before readback!
                    fb.syncPixelsFromSkia()
                    when (out) {
                        is IntArray -> {
                            for (r in 0 until h) {
                                val sy = y + r
                                if (sy !in 0 until fb.height) continue
                                for (c in 0 until w) {
                                    val sx = x + c
                                    val di = offset + r * scan + c
                                    if (sx in 0 until fb.width && di in out.indices) {
                                        out[di] = fb.pixels[sy * fb.width + sx]
                                    }
                                }
                            }
                        }
                        is ShortArray -> {
                            for (r in 0 until h) {
                                val sy = y + r
                                if (sy !in 0 until fb.height) continue
                                for (c in 0 until w) {
                                    val sx = x + c
                                    val di = offset + r * scan + c
                                    if (sx in 0 until fb.width && di in out.indices) {
                                        val argb = fb.pixels[sy * fb.width + sx]
                                        out[di] = encodeNokiaShortPixel(argb, format)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "getDisplayColor" -> return true to (intArg(args, 1) and 0x00FFFFFF)
            "setFont" -> {
                (args.getOrNull(1) as? VmFont)?.let { g.font = it }
            }
            "getFont" -> return true to g.font
            "setStrokeStyle" -> g.strokeStyle = intArg(args, 1)
            "getStrokeStyle" -> return true to g.strokeStyle
        }
        return true to null
    }

    private fun encodeNokiaShortPixel(argb: Int, format: Int): Short {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return when (format) {
            444 -> (((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)).toShort()
            555 -> (((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)).toShort()
            565 -> (((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)).toShort()
            1555 -> (((if (a >= 128) 1 else 0) shl 15) or ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)).toShort()
            else -> (((a ushr 4) shl 12) or ((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)).toShort()
        }
    }

    internal fun drawNokiaShortPixels(
        fb: J2meFramebuffer,
        px: ShortArray,
        transparency: Boolean,
        offset: Int,
        scan: Int,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        transform: Int,
        format: Int
    ) {
        if (w <= 0 || h <= 0 || px.isEmpty()) return
        val swapped = (transform and 4) != 0
        val outW = if (swapped) h else w
        val outH = if (swapped) w else h
        val baseDstX = x + fb.translateX
        val baseDstY = y + fb.translateY
        if (baseDstX + outW <= fb.clipX || baseDstX >= fb.clipX + fb.clipW ||
            baseDstY + outH <= fb.clipY || baseDstY >= fb.clipY + fb.clipH
        ) {
            return
        }
        val needed = w * h
        val buf = borrowDirectPixelsBuf(needed)
        val pxSize = px.size
        val opaqueFormat = !transparency || format == 444 || format == 555 || format == 565
        val opaqueMask = 0xFF shl 24
        val inBounds = offset >= 0 && scan >= 0 &&
            (h == 1 || offset.toLong() + (h - 1).toLong() * scan.toLong() + w.toLong() <= pxSize.toLong()) &&
            (offset + w <= pxSize)
        var outIdx = 0

        val lut: IntArray? = when (format) {
            444 -> LUT_4444_OPAQUE
            565 -> LUT_565
            555, 1555 -> null
            else -> if (!transparency) LUT_4444_OPAQUE else LUT_4444_ALPHA
        }

        if (lut != null) {
            if (inBounds) {
                if (scan == w) {
                    var si = offset
                    var i = 0
                    while (i < needed) {
                        buf[i++] = lut[px[si++].toInt() and 0xFFFF]
                    }
                } else {
                    for (r in 0 until h) {
                        var si = offset + r * scan
                        val sEnd = si + w
                        while (si < sEnd) {
                            buf[outIdx++] = lut[px[si++].toInt() and 0xFFFF]
                        }
                    }
                }
            } else {
                val oobVal = lut[0]
                for (r in 0 until h) {
                    val rowBase = offset + r * scan
                    for (c in 0 until w) {
                        val si = rowBase + c
                        buf[outIdx++] = if (si >= 0 && si < pxSize) lut[px[si].toInt() and 0xFFFF] else oobVal
                    }
                }
            }
        } else {
            val l5 = LUT5
            val alpha1555 = format == 1555 && transparency
            if (inBounds) {
                if (!alpha1555) {
                    for (r in 0 until h) {
                        var si = offset + r * scan
                        val sEnd = si + w
                        while (si < sEnd) {
                            val s = px[si++].toInt() and 0xFFFF
                            buf[outIdx++] = opaqueMask or
                                (l5[(s ushr 10) and 0x1F] shl 16) or
                                (l5[(s ushr 5) and 0x1F] shl 8) or
                                l5[s and 0x1F]
                        }
                    }
                } else {
                    for (r in 0 until h) {
                        var si = offset + r * scan
                        val sEnd = si + w
                        while (si < sEnd) {
                            val s = px[si++].toInt() and 0xFFFF
                            val a = if ((s and 0x8000) != 0) opaqueMask else 0
                            buf[outIdx++] = a or
                                (l5[(s ushr 10) and 0x1F] shl 16) or
                                (l5[(s ushr 5) and 0x1F] shl 8) or
                                l5[s and 0x1F]
                        }
                    }
                }
            } else {
                for (r in 0 until h) {
                    val rowBase = offset + r * scan
                    for (c in 0 until w) {
                        val si = rowBase + c
                        val s = if (si >= 0 && si < pxSize) (px[si].toInt() and 0xFFFF) else 0
                        val a = if (!alpha1555 || (s and 0x8000) != 0) opaqueMask else 0
                        buf[outIdx++] = a or
                            (l5[(s ushr 10) and 0x1F] shl 16) or
                            (l5[(s ushr 5) and 0x1F] shl 8) or
                            l5[s and 0x1F]
                    }
                }
            }
        }
        fb.drawRGB(buf, 0, w, x, y, w, h, !opaqueFormat, transform)
    }

    private fun decodeNokiaShortPixel(s: Int, format: Int, transparency: Boolean): Int = when (format) {
        444 -> { // TYPE_USHORT_444_RGB (always opaque!)
            val r = ((s ushr 8) and 0xF) * 17
            val g = ((s ushr 4) and 0xF) * 17
            val b = (s and 0xF) * 17
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        555 -> { // TYPE_USHORT_555_RGB (always opaque!)
            val r = LUT5[(s ushr 10) and 0x1F]
            val g = LUT5[(s ushr 5) and 0x1F]
            val b = LUT5[s and 0x1F]
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        565 -> { // TYPE_USHORT_565_RGB
            val r = LUT5[(s ushr 11) and 0x1F]
            val g = LUT6[(s ushr 5) and 0x3F]
            val b = LUT5[s and 0x1F]
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        1555 -> { // TYPE_USHORT_1555_ARGB
            val a = if (!transparency || (s and 0x8000) != 0) 0xFF else 0x00
            val r = LUT5[(s ushr 10) and 0x1F]
            val g = LUT5[(s ushr 5) and 0x1F]
            val b = LUT5[s and 0x1F]
            (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        else -> { // TYPE_USHORT_4444_ARGB (4444)
            val a = if (!transparency) 0xFF else (((s ushr 12) and 0xF) * 17)
            val r = ((s ushr 8) and 0xF) * 17
            val g = ((s ushr 4) and 0xF) * 17
            val b = (s and 0xF) * 17
            (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun handleMidpImage(name: String, desc: String, args: Array<Any?>, isStatic: Boolean): Pair<Boolean, Any?> {
        if (isStatic) {
            when (name) {
                "createImage" -> {
                    return when {
                        desc.startsWith("(Ljava/lang/String;)") -> {
                            val resPath = unwrapString(args.getOrNull(0))
                            val bytes = vm.loadResourceBytes(resPath)
                                ?: throw VmThrowable(VmObject("java/io/IOException").apply {
                                    setField("message", "Resource not found: $resPath")
                                })
                            true to decodeMidpImage(bytes, 0, bytes.size)
                        }
                        desc.startsWith("(Ljavax/microedition/lcdui/Image;)") -> {
                            val src = args.getOrNull(0) as? VmMidpImage
                            true to (src?.let { VmMidpImage(it.width, it.height, it.currentPixels().copyOf(), null, isFullyOpaque = it.isFullyOpaque) }
                                ?: VmMidpImage.createMutable(16, 16, 0))
                        }
                        desc.startsWith("(Ljava/io/InputStream;)") -> {
                            val stream = unwrapInputStream(args.getOrNull(0))
                                ?: throw VmThrowable(VmObject("java/io/IOException"))
                            val bytes = runCatching { stream.readBytes() }.getOrNull()
                            if (bytes == null || bytes.isEmpty()) {
                                throw VmThrowable(VmObject("java/io/IOException"))
                            }
                            true to decodeMidpImage(bytes, 0, bytes.size)
                        }
                        desc.startsWith("(II)") -> {
                            val w = intArg(args, 0)
                            val h = intArg(args, 1)
                            if (vm.probeMode) vm.probeRecorder?.recordOffscreenBuffer(w, h)
                            true to VmMidpImage.createMutable(w, h, 0xFFFFFFFF.toInt())
                        }
                        desc.startsWith("([BII)") && args.getOrNull(0) is ByteArray -> {
                            val ba = args[0] as ByteArray
                            val off = intArg(args, 1).coerceIn(0, ba.size)
                            val len = intArg(args, 2).coerceIn(0, ba.size - off)
                            true to decodeMidpImage(ba, off, len)
                        }
                        args.size == 6 && args[0] is VmMidpImage -> {
                            val src = args[0] as VmMidpImage
                            val sx = intArg(args, 1); val sy = intArg(args, 2)
                            val w = intArg(args, 3).coerceAtLeast(1); val h = intArg(args, 4).coerceAtLeast(1)
                            val transform = intArg(args, 5)
                            val swapped = (transform and 4) != 0
                            val outW = if (swapped) h else w
                            val outH = if (swapped) w else h
                            val srcPx = src.currentPixels()
                            val srcW = src.width
                            val srcH = src.height
                            val outPx = IntArray(outW * outH)
                            var opaque = true
                            for (dy in 0 until outH) {
                                val rowBase = dy * outW
                                for (dx in 0 until outW) {
                                    val lx: Int
                                    val ly: Int
                                    when (transform) {
                                        1 -> { lx = dx; ly = h - 1 - dy }
                                        2 -> { lx = w - 1 - dx; ly = dy }
                                        3 -> { lx = w - 1 - dx; ly = h - 1 - dy }
                                        4 -> { lx = dy; ly = dx }
                                        5 -> { lx = dy; ly = h - 1 - dx }
                                        6 -> { lx = w - 1 - dy; ly = dx }
                                        7 -> { lx = w - 1 - dy; ly = h - 1 - dx }
                                        else -> { lx = dx; ly = dy }
                                    }
                                    val fx = sx + lx
                                    val fy = sy + ly
                                    val px = if (fx in 0 until srcW && fy in 0 until srcH) {
                                        srcPx[fy * srcW + fx]
                                    } else {
                                        0
                                    }
                                    if ((px ushr 24) != 0xFF) opaque = false
                                    outPx[rowBase + dx] = px
                                }
                            }
                            true to VmMidpImage(outW, outH, outPx, null, isFullyOpaque = opaque)
                        }
                        else -> true to VmMidpImage.createMutable(16, 16, 0)
                    }
                }
                "createRGBImage" -> {
                    val rgb = args.getOrNull(0) as? IntArray ?: IntArray(0)
                    val w = intArg(args, 1).coerceAtLeast(1)
                    val h = intArg(args, 2).coerceAtLeast(1)
                    val processAlpha = boolArg(args, 3)
                    val copy = IntArray(w * h)
                    val count = min(copy.size, rgb.size)
                    if (processAlpha) {
                        System.arraycopy(rgb, 0, copy, 0, count)
                    } else {
                        val opaqueMask = 0xFF shl 24
                        for (i in 0 until count) {
                            copy[i] = rgb[i] or opaqueMask
                        }
                    }
                    if (vm.probeMode) vm.probeRecorder?.recordDecodedImage(w, h)
                    return true to VmMidpImage(w, h, copy, null, isFullyOpaque = !processAlpha)
                }
            }
            return true to null
        }

        val img = args.getOrNull(0) as? VmMidpImage ?: return true to 0
        return when (name) {
            "getWidth" -> true to img.width
            "getHeight" -> true to img.height
            "isMutable" -> true to (if (img.isMutable) 1 else 0)
            "getGraphics" -> {
                val fb = img.mutableFb ?: J2meFramebuffer.createOffscreen(img.width, img.height)
                fb.resetState()
                true to VmGraphics(fb)
            }
            "getRGB" -> {
                val out = args.getOrNull(1) as? IntArray
                if (out != null) {
                    val off = intArg(args, 2)
                    val scan = intArg(args, 3)
                    val x = intArg(args, 4); val y = intArg(args, 5)
                    val w = intArg(args, 6); val h = intArg(args, 7)
                    val src = img.currentPixels()
                    for (row in 0 until h) {
                        val sy = y + row
                        if (sy !in 0 until img.height) continue
                        for (col in 0 until w) {
                            val sx = x + col
                            val dstIdx = off + row * scan + col
                            if (sx in 0 until img.width && dstIdx in out.indices) {
                                out[dstIdx] = src[sy * img.width + sx]
                            }
                        }
                    }
                }
                true to null
            }
            else -> true to 0
        }
    }

    private fun decodeMidpImage(bytes: ByteArray, offset: Int, length: Int): VmMidpImage {
        if (length <= 0 || offset < 0 || offset + length > bytes.size) {
            return VmMidpImage.createMutable(16, 16, 0)
        }
        val opts = BitmapFactory.Options().apply {
            inPremultiplied = true
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            inScaled = false
        }
        return try {
            val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, offset, length, opts) }.getOrNull()
                ?: repairPngCrcs(bytes, offset, length)?.let { fixed ->
                    runCatching { BitmapFactory.decodeByteArray(fixed, 0, fixed.size, opts) }.getOrNull()
                }
            if (bmp != null) {
                val decoded = VmMidpImage.fromBitmap(bmp)
                if (vm.probeMode) vm.probeRecorder?.recordDecodedImage(decoded.width, decoded.height)
                decoded
            } else {
                VmMidpImage.createMutable(16, 16, 0)
            }
        } catch (_: OutOfMemoryError) {
            throw VmThrowable(VmObject("java/lang/OutOfMemoryError"))
        }
    }

    /**
     * Repairs PNG chunk CRC32 checksums in memory (many J2ME games dynamically patch PNG
     * PLTE/tRNS chunks without recomputing CRCs, which Android's libpng rejects).
     */
    private fun repairPngCrcs(src: ByteArray, offset: Int, length: Int): ByteArray? {
        if (length < 24) return null
        if (src[offset] != 0x89.toByte() || src[offset + 1] != 0x50.toByte() ||
            src[offset + 2] != 0x4E.toByte() || src[offset + 3] != 0x47.toByte()
        ) return null
        val copy = src.copyOfRange(offset, offset + length)
        var pos = 8
        val crc = CRC32()
        while (pos + 12 <= copy.size) {
            val chunkLen = ((copy[pos].toInt() and 0xFF) shl 24) or
                ((copy[pos + 1].toInt() and 0xFF) shl 16) or
                ((copy[pos + 2].toInt() and 0xFF) shl 8) or
                (copy[pos + 3].toInt() and 0xFF)
            if (chunkLen < 0 || pos + 12 + chunkLen > copy.size) break
            crc.reset()
            crc.update(copy, pos + 4, 4 + chunkLen)
            val v = crc.value.toInt()
            val crcPos = pos + 8 + chunkLen
            copy[crcPos] = ((v ushr 24) and 0xFF).toByte()
            copy[crcPos + 1] = ((v ushr 16) and 0xFF).toByte()
            copy[crcPos + 2] = ((v ushr 8) and 0xFF).toByte()
            copy[crcPos + 3] = (v and 0xFF).toByte()
            val isIend = copy[pos + 4] == 'I'.code.toByte() &&
                copy[pos + 5] == 'E'.code.toByte() &&
                copy[pos + 6] == 'N'.code.toByte() &&
                copy[pos + 7] == 'D'.code.toByte()
            pos += 12 + chunkLen
            if (isIend) {
                return if (pos < copy.size) copy.copyOf(pos) else copy
            }
        }
        return copy
    }

    private fun handleMidpFont(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        return when (name) {
            "getDefaultFont" -> true to VmFont.DEFAULT
            "getFont" -> {
                if (args.size >= 3) true to VmFont(intArg(args, 0), intArg(args, 1), intArg(args, 2))
                else true to VmFont.DEFAULT
            }
            "getHeight" -> true to ((args.getOrNull(0) as? VmFont)?.heightPx ?: 11)
            "getBaselinePosition" -> true to (((args.getOrNull(0) as? VmFont)?.heightPx ?: 11) - 2)
            "stringWidth" -> {
                val f = args.getOrNull(0) as? VmFont ?: VmFont.DEFAULT
                true to (unwrapString(args.getOrNull(1)).length * f.charWidthPx)
            }
            "substringWidth" -> {
                val f = args.getOrNull(0) as? VmFont ?: VmFont.DEFAULT
                true to (intArg(args, 3).coerceAtLeast(0) * f.charWidthPx)
            }
            "charWidth" -> true to ((args.getOrNull(0) as? VmFont)?.charWidthPx ?: 6)
            "charsWidth" -> {
                val f = args.getOrNull(0) as? VmFont ?: VmFont.DEFAULT
                true to (intArg(args, 3).coerceAtLeast(0) * f.charWidthPx)
            }
            "getFace" -> true to ((args.getOrNull(0) as? VmFont)?.face ?: 0)
            "getStyle" -> true to ((args.getOrNull(0) as? VmFont)?.style ?: 0)
            "getSize" -> true to ((args.getOrNull(0) as? VmFont)?.size ?: 0)
            "isPlain" -> true to (if ((args.getOrNull(0) as? VmFont)?.isPlain != false) 1 else 0)
            "isBold" -> true to (if ((args.getOrNull(0) as? VmFont)?.isBold == true) 1 else 0)
            "isItalic" -> true to (if ((args.getOrNull(0) as? VmFont)?.isItalic == true) 1 else 0)
            "isUnderlined" -> true to (if ((args.getOrNull(0) as? VmFont)?.isUnderlined == true) 1 else 0)
            else -> true to 0
        }
    }

    private fun unwrapSprite(obj: Any?): VmSprite? = when (obj) {
        is VmSprite -> obj
        is VmObject -> obj.getField("__sprite") as? VmSprite
        else -> null
    }

    private fun unwrapTiledLayer(obj: Any?): VmTiledLayer? = when (obj) {
        is VmTiledLayer -> obj
        is VmObject -> obj.getField("__tiled") as? VmTiledLayer
        else -> null
    }

    private fun handleSprite(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0)
        if (name == "<init>" && self is VmObject) {
            val existingSprite = unwrapSprite(args.getOrNull(1))
            if (existingSprite != null) {
                val copy = VmSprite(existingSprite.image, existingSprite.frameWidth, existingSprite.frameHeight)
                copy.copyFrom(existingSprite)
                self.setField("__sprite", copy)
                return true to null
            }
            val img = args.getOrNull(1) as? VmMidpImage ?: VmMidpImage.createMutable(16, 16, 0)
            val fw = if (args.size >= 4) intArg(args, 2) else img.width
            val fh = if (args.size >= 4) intArg(args, 3) else img.height
            self.setField("__sprite", VmSprite(img, fw, fh))
            return true to null
        }
        val sp = unwrapSprite(self) ?: return true to 0
        return when (name) {
            "setPosition" -> { sp.x = intArg(args, 1); sp.y = intArg(args, 2); true to null }
            "move" -> { sp.x += intArg(args, 1); sp.y += intArg(args, 2); true to null }
            "getX" -> true to sp.x
            "getY" -> true to sp.y
            "getWidth" -> true to sp.transformedWidth()
            "getHeight" -> true to sp.transformedHeight()
            "setVisible" -> { sp.visible = boolArg(args, 1); true to null }
            "isVisible" -> true to (if (sp.visible) 1 else 0)
            "setImage" -> {
                val img = args.getOrNull(1) as? VmMidpImage
                if (img != null) sp.setImage(img, intArg(args, 2), intArg(args, 3))
                true to null
            }
            "defineCollisionRectangle" -> {
                sp.defineCollisionRectangle(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4))
                true to null
            }
            "setFrame" -> { sp.currentFrame = intArg(args, 1).coerceIn(0, max(0, sp.sequenceLength() - 1)); true to null }
            "getFrame" -> true to sp.currentFrame
            "nextFrame" -> { sp.currentFrame = (sp.currentFrame + 1) % max(1, sp.sequenceLength()); true to null }
            "prevFrame" -> {
                val len = max(1, sp.sequenceLength())
                sp.currentFrame = (sp.currentFrame - 1 + len) % len
                true to null
            }
            "getFrameSequenceLength" -> true to sp.sequenceLength()
            "getRawFrameCount" -> true to sp.totalRawFrames()
            "setFrameSequence" -> { sp.frameSequence = args.getOrNull(1) as? IntArray; sp.currentFrame = 0; true to null }
            "setTransform" -> { sp.setTransformKeepRef(intArg(args, 1)); true to null }
            "defineReferencePixel" -> { sp.refPixelX = intArg(args, 1); sp.refPixelY = intArg(args, 2); true to null }
            "setRefPixelPosition" -> { sp.setRefPixelPosition(intArg(args, 1), intArg(args, 2)); true to null }
            "getRefPixelX" -> true to sp.worldRefPixelX()
            "getRefPixelY" -> true to sp.worldRefPixelY()
            "paint" -> {
                (args.getOrNull(1) as? VmGraphics)?.let { sp.paintTo(it.fb) }
                true to null
            }
            "collidesWith" -> {
                val target = args.getOrNull(1)
                val hit = when {
                    unwrapSprite(target) != null ->
                        sp.collidesWith(unwrapSprite(target)!!, boolArg(args, 2))
                    unwrapTiledLayer(target) != null ->
                        sp.collidesWith(unwrapTiledLayer(target)!!, boolArg(args, 2))
                    target is VmMidpImage ->
                        sp.collidesWith(target, intArg(args, 2), intArg(args, 3), boolArg(args, 4))
                    else -> false
                }
                true to (if (hit) 1 else 0)
            }
            else -> true to 0
        }
    }

    private fun handleTiledLayer(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0)
        if (name == "<init>" && self is VmObject) {
            val cols = intArg(args, 1).coerceAtLeast(1)
            val rows = intArg(args, 2).coerceAtLeast(1)
            val img = args.getOrNull(3) as? VmMidpImage ?: VmMidpImage.createMutable(16, 16, 0)
            val tw = intArg(args, 4).coerceAtLeast(1)
            val th = intArg(args, 5).coerceAtLeast(1)
            self.setField("__tiled", VmTiledLayer(cols, rows, img, tw, th))
            return true to null
        }
        val tl = unwrapTiledLayer(self) ?: return true to 0
        return when (name) {
            "setPosition" -> { tl.x = intArg(args, 1); tl.y = intArg(args, 2); true to null }
            "move" -> { tl.x += intArg(args, 1); tl.y += intArg(args, 2); true to null }
            "getX" -> true to tl.x
            "getY" -> true to tl.y
            "setStaticTileSet" -> {
                val img = args.getOrNull(1) as? VmMidpImage
                if (img != null) tl.setStaticTileSet(img, intArg(args, 2), intArg(args, 3))
                true to null
            }
            "setCell" -> { tl.setCell(intArg(args, 1), intArg(args, 2), intArg(args, 3)); true to null }
            "getCell" -> true to tl.getCell(intArg(args, 1), intArg(args, 2))
            "fillCells" -> { tl.fillCells(intArg(args, 1), intArg(args, 2), intArg(args, 3), intArg(args, 4), intArg(args, 5)); true to null }
            "createAnimatedTile" -> true to tl.createAnimatedTile(intArg(args, 1))
            "setAnimatedTile" -> { tl.setAnimatedTile(intArg(args, 1), intArg(args, 2)); true to null }
            "getAnimatedTile" -> true to tl.getAnimatedTile(intArg(args, 1))
            "getCellWidth" -> true to tl.tileWidth
            "getCellHeight" -> true to tl.tileHeight
            "getColumns" -> true to tl.columns
            "getRows" -> true to tl.rows
            "getWidth" -> true to (tl.columns * tl.tileWidth)
            "getHeight" -> true to (tl.rows * tl.tileHeight)
            "setVisible" -> { tl.visible = boolArg(args, 1); true to null }
            "isVisible" -> true to (if (tl.visible) 1 else 0)
            "paint" -> {
                (args.getOrNull(1) as? VmGraphics)?.let { tl.paintTo(it.fb) }
                true to null
            }
            else -> true to 0
        }
    }

    private fun handleLayerManager(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0) as? VmObject ?: return true to null
        val lm = (self.getField("__lm") as? VmLayerManager) ?: VmLayerManager().also { self.setField("__lm", it) }
        return when (name) {
            "<init>" -> true to null
            "append" -> {
                val layer = unwrapLayer(args.getOrNull(1))
                if (layer != null) lm.layers.add(layer)
                true to null
            }
            "insert" -> {
                val layer = unwrapLayer(args.getOrNull(1))
                val idx = intArg(args, 2).coerceIn(0, lm.layers.size)
                if (layer != null) lm.layers.add(idx, layer)
                true to null
            }
            "remove" -> {
                val layer = unwrapLayer(args.getOrNull(1))
                if (layer != null) lm.layers.remove(layer)
                true to null
            }
            "getLayerAt" -> {
                val idx = intArg(args, 1)
                true to lm.layers.getOrNull(idx)
            }
            "setViewWindow" -> {
                lm.viewX = intArg(args, 1); lm.viewY = intArg(args, 2)
                lm.viewW = intArg(args, 3); lm.viewH = intArg(args, 4)
                true to null
            }
            "paint" -> {
                val g = args.getOrNull(1) as? VmGraphics
                if (g != null) lm.paintTo(g.fb, intArg(args, 2), intArg(args, 3))
                true to null
            }
            "getSize" -> true to lm.layers.size
            else -> true to null
        }
    }

    private fun unwrapLayer(obj: Any?): VmObject? = when (obj) {
        is VmSprite -> obj
        is VmTiledLayer -> obj
        is VmObject -> (obj.getField("__sprite") as? VmSprite) ?: (obj.getField("__tiled") as? VmTiledLayer)
        else -> null
    }

    private fun handleRecordStore(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        return when (name) {
            "openRecordStore" -> {
                val rawName = unwrapString(args.getOrNull(0))
                val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default_rms" }
                val createIfMissing = if (args.size >= 2) boolArg(args, 1) else true
                val storeDir = File(rmsRootDir, safeName)
                if (!createIfMissing && !openStores.containsKey(safeName) && (vm.probeMode || !storeDir.exists())) {
                    throw VmThrowable(VmObject("javax/microedition/rms/RecordStoreNotFoundException"))
                }
                val store = openStores.computeIfAbsent(safeName) {
                    VmRecordStore(rawName.ifBlank { safeName }, storeDir, inMemoryOnly = vm.probeMode)
                }
                true to store
            }
            "deleteRecordStore" -> {
                val safeName = unwrapString(args.getOrNull(0)).replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default_rms" }
                openStores.remove(safeName)
                if (!vm.probeMode) {
                    File(rmsRootDir, safeName).deleteRecursively()
                }
                vm.notifyAutoSaved()
                true to null
            }
            "listRecordStores" -> {
                val dirs = rmsRootDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
                if (dirs.isEmpty()) {
                    true to null
                } else {
                    val names = dirs.map { dir ->
                        val meta = File(dir, "store_meta.txt")
                        val storedName = if (meta.exists()) {
                            runCatching {
                                meta.readLines().firstOrNull { it.startsWith("name=") }?.removePrefix("name=")
                            }.getOrNull()
                        } else null
                        storedName?.takeIf { it.isNotBlank() } ?: dir.name
                    }.toTypedArray()
                    true to names
                }
            }
            "addRecord" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val id = rs?.addRecord(args.getOrNull(1) as? ByteArray, intArg(args, 2), intArg(args, 3)) ?: 1
                if (rs != null) notifyRecordListeners(rs, "recordAdded", id)
                vm.notifyAutoSaved()
                true to id
            }
            "setRecord" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val id = intArg(args, 1)
                rs?.setRecord(id, args.getOrNull(2) as? ByteArray, intArg(args, 3), intArg(args, 4))
                if (rs != null) notifyRecordListeners(rs, "recordChanged", id)
                vm.notifyAutoSaved()
                true to null
            }
            "getRecord" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val data = rs?.getRecord(intArg(args, 1)) ?: ByteArray(0)
                if (args.size >= 4 && args[2] is ByteArray) {
                    val dst = args[2] as ByteArray
                    val off = intArg(args, 3)
                    val len = min(data.size, dst.size - off)
                    if (len > 0) System.arraycopy(data, 0, dst, off, len)
                    true to len
                } else {
                    true to data
                }
            }
            "getRecordSize" -> true to ((args.getOrNull(0) as? VmRecordStore)?.getRecordSize(intArg(args, 1)) ?: 0)
            "getNumRecords" -> true to ((args.getOrNull(0) as? VmRecordStore)?.getNumRecords() ?: 0)
            "getNextRecordID" -> true to ((args.getOrNull(0) as? VmRecordStore)?.getNextRecordID() ?: 1)
            "getName" -> true to ((args.getOrNull(0) as? VmRecordStore)?.storeName ?: "")
            "getVersion" -> true to ((args.getOrNull(0) as? VmRecordStore)?.getVersion() ?: 1)
            "getLastModified" -> true to ((args.getOrNull(0) as? VmRecordStore)?.getLastModified() ?: System.currentTimeMillis())
            "getSize" -> true to ((args.getOrNull(0) as? VmRecordStore)?.getTotalSize() ?: 0)
            "deleteRecord" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val id = intArg(args, 1)
                rs?.deleteRecord(id)
                if (rs != null) notifyRecordListeners(rs, "recordDeleted", id)
                vm.notifyAutoSaved()
                true to null
            }
            "enumerateRecords" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val filterObj = args.getOrNull(1) as? VmObject
                val compObj = args.getOrNull(2) as? VmObject
                val keepUpdated = if (args.size >= 4) boolArg(args, 3) else false
                val filterFn: ((ByteArray) -> Boolean)? = filterObj?.let { f ->
                    { data ->
                        val res = vm.invokeVirtual(f, "matches", "([B)Z", arrayOf(f, data))
                        ((res as? Number)?.toInt() ?: 0) != 0
                    }
                }
                val compFn: ((ByteArray, ByteArray) -> Int)? = compObj?.let { c ->
                    { a, b ->
                        val res = vm.invokeVirtual(c, "compare", "([B[B)I", arrayOf(c, a, b))
                        (res as? Number)?.toInt() ?: 0
                    }
                }
                val en = rs?.let {
                    VmRecordEnumeration(it, emptyList(), filterFn, compFn).apply {
                        keepUpdated(keepUpdated)
                        rebuild()
                    }
                }
                true to en
            }
            "closeRecordStore" -> {
                (args.getOrNull(0) as? VmRecordStore)?.flushToDisk()
                vm.notifyAutoSaved()
                true to null
            }
            "addRecordListener" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val listener = args.getOrNull(1) as? VmObject
                if (rs != null && listener != null) rs.addRecordListener(listener)
                true to null
            }
            "removeRecordListener" -> {
                val rs = args.getOrNull(0) as? VmRecordStore
                val listener = args.getOrNull(1) as? VmObject
                if (rs != null && listener != null) rs.removeRecordListener(listener)
                true to null
            }
            "setMode" -> true to null
            "getSizeAvailable" -> true to (1024 * 1024)
            else -> if (isJavaLangObjectMethod(name)) false to null else (true to 0)
        }
    }

    private fun notifyRecordListeners(rs: VmRecordStore, methodName: String, recordId: Int) {
        val listeners = rs.listenersSnapshot()
        if (listeners.isEmpty()) return
        for (l in listeners) {
            runCatching {
                vm.invokeVirtual(
                    l,
                    methodName,
                    "(Ljavax/microedition/rms/RecordStore;I)V",
                    arrayOf(l, rs, recordId)
                )
            }
        }
    }

    private fun gameActionToKeyCode(action: Int): Int = when (action) {
        J2meKeyCode.ACTION_UP -> J2meKeyCode.KEY_NUM2
        J2meKeyCode.ACTION_DOWN -> J2meKeyCode.KEY_NUM8
        J2meKeyCode.ACTION_LEFT -> J2meKeyCode.KEY_NUM4
        J2meKeyCode.ACTION_RIGHT -> J2meKeyCode.KEY_NUM6
        J2meKeyCode.ACTION_FIRE -> J2meKeyCode.KEY_NUM5
        J2meKeyCode.ACTION_GAME_A -> J2meKeyCode.KEY_NUM1
        J2meKeyCode.ACTION_GAME_B -> J2meKeyCode.KEY_NUM3
        J2meKeyCode.ACTION_GAME_C -> J2meKeyCode.KEY_NUM7
        J2meKeyCode.ACTION_GAME_D -> J2meKeyCode.KEY_NUM9
        else -> 0
    }

    companion object {
        /**
         * Converts any Nokia DirectGraphics manipulation bitmask (combining FLIP_HORIZONTAL,
         * FLIP_VERTICAL, and ROTATE_90/180/270 CCW) into the equivalent MIDP Sprite.TRANS_* constant.
         */
        fun nokiaManipulationToTransform(manip: Int): Int {
            if (manip == 0) return 0
            var flipH = (manip and 0x2000) != 0
            val flipV = (manip and 0x4000) != 0
            var rot = (manip and 0x0FFF) % 360
            if (flipV) {
                flipH = !flipH
                rot = (rot + 180) % 360
            }
            return if (!flipH) {
                when (rot) {
                    90 -> 6   // TRANS_ROT270 (90 CCW)
                    180 -> 3  // TRANS_ROT180
                    270 -> 5  // TRANS_ROT90 (270 CCW = 90 CW)
                    else -> 0 // TRANS_NONE
                }
            } else {
                when (rot) {
                    90 -> 4   // TRANS_MIRROR_ROT270
                    180 -> 1  // TRANS_MIRROR_ROT180
                    270 -> 7  // TRANS_MIRROR_ROT90
                    else -> 2 // TRANS_MIRROR
                }
            }
        }

        private val LUT5 = IntArray(32) { i -> (i * 255) / 31 }
        private val LUT6 = IntArray(64) { i -> (i * 255) / 63 }

        private val LUT_4444_ALPHA: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
            IntArray(65536) { s ->
                val a = ((s ushr 12) and 0xF) * 17
                if (a == 0) 0 else {
                    val r = ((s ushr 8) and 0xF) * 17
                    val g = ((s ushr 4) and 0xF) * 17
                    val b = (s and 0xF) * 17
                    (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        private val LUT_4444_OPAQUE: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
            val mask = 0xFF shl 24
            IntArray(65536) { s ->
                val r = ((s ushr 8) and 0xF) * 17
                val g = ((s ushr 4) and 0xF) * 17
                val b = (s and 0xF) * 17
                mask or (r shl 16) or (g shl 8) or b
            }
        }

        private val LUT_565: IntArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
            val mask = 0xFF shl 24
            val l5 = LUT5
            val l6 = LUT6
            IntArray(65536) { s ->
                mask or
                    (l5[(s ushr 11) and 0x1F] shl 16) or
                    (l6[(s ushr 5) and 0x3F] shl 8) or
                    l5[s and 0x1F]
            }
        }
    }
}
