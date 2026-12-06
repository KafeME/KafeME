package com.example.engine.vm

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.TimeZone

/**
 * Extended CLDC 1.1 / GCF / JSR-75 / M3G / MascotCapsule / Vendor API bridge
 * giving KafeME full API compatibility with J2ME-Loader while keeping [MidpNativeBridge]
 * clean and modular.
 */
class MidpExtensionsBridge(
    private val vm: JvmInterpreter,
    private val sandboxRootDir: File
) {
    private val fileConnRoot: File by lazy {
        File(sandboxRootDir.parentFile ?: sandboxRootDir, "j2me_fs").apply { mkdirs() }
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

    private fun floatArg(args: Array<Any?>, i: Int): Float = when (val v = args.getOrNull(i)) {
        is Number -> v.toFloat()
        else -> 0f
    }

    private fun doubleArg(args: Array<Any?>, i: Int): Double = when (val v = args.getOrNull(i)) {
        is Number -> v.toDouble()
        else -> 0.0
    }

    private fun strArg(args: Array<Any?>, i: Int): String = when (val v = args.getOrNull(i)) {
        is String -> v
        is VmObject -> (v.getField("__str") as? String)
            ?: (v.getField("__sb") as? StringBuilder)?.toString()
            ?: v.toString()
        null -> ""
        else -> v.toString()
    }

    fun handlePrimitiveWrappers(
        owner: String,
        name: String,
        args: Array<Any?>,
        isStatic: Boolean
    ): Pair<Boolean, Any?>? {
        return when (owner) {
            "java/lang/Float" -> when (name) {
                "<init>" -> {
                    val v = if (args.getOrNull(1) is String || (args.getOrNull(1) as? VmObject)?.className == "java/lang/String") {
                        strArg(args, 1).trim().toFloatOrNull()
                            ?: throw VmThrowable(VmObject("java/lang/NumberFormatException"))
                    } else {
                        floatArg(args, 1)
                    }
                    (args.getOrNull(0) as? VmObject)?.setField("value", v)
                    true to null
                }
                "floatValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toFloat()
                "doubleValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toDouble()
                "intValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toInt()
                "longValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toLong()
                "parseFloat" -> {
                    val s = strArg(args, 0).trim()
                    val v = s.toFloatOrNull()
                        ?: throw VmThrowable(VmObject("java/lang/NumberFormatException").apply { setField("message", s) })
                    true to v
                }
                "valueOf" -> {
                    val v = if (args.getOrNull(0) is String || (args.getOrNull(0) as? VmObject)?.className == "java/lang/String") {
                        strArg(args, 0).trim().toFloatOrNull()
                            ?: throw VmThrowable(VmObject("java/lang/NumberFormatException"))
                    } else {
                        floatArg(args, 0)
                    }
                    true to VmObject("java/lang/Float").apply { setField("value", v) }
                }
                "floatToIntBits" -> true to java.lang.Float.floatToIntBits(floatArg(args, 0))
                "intBitsToFloat" -> true to java.lang.Float.intBitsToFloat(intArg(args, 0))
                "isNaN" -> {
                    val v = if (isStatic) floatArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toFloat()
                    true to (if (v.isNaN()) 1 else 0)
                }
                "isInfinite" -> {
                    val v = if (isStatic) floatArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toFloat()
                    true to (if (v.isInfinite()) 1 else 0)
                }
                "toString" -> {
                    val v = if (isStatic) floatArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0f).toFloat()
                    true to v.toString()
                }
                else -> true to 0f
            }

            "java/lang/Double" -> when (name) {
                "<init>" -> {
                    val v = if (args.getOrNull(1) is String || (args.getOrNull(1) as? VmObject)?.className == "java/lang/String") {
                        strArg(args, 1).trim().toDoubleOrNull()
                            ?: throw VmThrowable(VmObject("java/lang/NumberFormatException"))
                    } else {
                        doubleArg(args, 1)
                    }
                    (args.getOrNull(0) as? VmObject)?.setField("value", v)
                    true to null
                }
                "doubleValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toDouble()
                "floatValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toFloat()
                "intValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toInt()
                "longValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toLong()
                "parseDouble" -> {
                    val s = strArg(args, 0).trim()
                    val v = s.toDoubleOrNull()
                        ?: throw VmThrowable(VmObject("java/lang/NumberFormatException").apply { setField("message", s) })
                    true to v
                }
                "valueOf" -> {
                    val v = if (args.getOrNull(0) is String || (args.getOrNull(0) as? VmObject)?.className == "java/lang/String") {
                        strArg(args, 0).trim().toDoubleOrNull()
                            ?: throw VmThrowable(VmObject("java/lang/NumberFormatException"))
                    } else {
                        doubleArg(args, 0)
                    }
                    true to VmObject("java/lang/Double").apply { setField("value", v) }
                }
                "doubleToLongBits" -> true to java.lang.Double.doubleToLongBits(doubleArg(args, 0))
                "longBitsToDouble" -> true to java.lang.Double.longBitsToDouble(longArg(args, 0))
                "isNaN" -> {
                    val v = if (isStatic) doubleArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toDouble()
                    true to (if (v.isNaN()) 1 else 0)
                }
                "isInfinite" -> {
                    val v = if (isStatic) doubleArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toDouble()
                    true to (if (v.isInfinite()) 1 else 0)
                }
                "toString" -> {
                    val v = if (isStatic) doubleArg(args, 0) else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0.0).toDouble()
                    true to v.toString()
                }
                else -> true to 0.0
            }

            "java/lang/Short" -> when (name) {
                "<init>" -> {
                    (args.getOrNull(0) as? VmObject)?.setField("value", intArg(args, 1).toShort().toInt())
                    true to null
                }
                "shortValue", "intValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toShort().toInt()
                "parseShort" -> {
                    val s = strArg(args, 0).trim().removePrefix("+")
                    val radix = if (args.size >= 2) intArg(args, 1) else 10
                    val parsed = if (radix in 2..36) s.toShortOrNull(radix) else null
                    parsed?.toInt()?.let { true to it }
                        ?: throw VmThrowable(VmObject("java/lang/NumberFormatException").apply { setField("message", s) })
                }
                "toString" -> {
                    val v = if (isStatic) intArg(args, 0).toShort() else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toShort()
                    true to v.toString()
                }
                else -> true to 0
            }

            "java/lang/Byte" -> when (name) {
                "<init>" -> {
                    (args.getOrNull(0) as? VmObject)?.setField("value", intArg(args, 1).toByte().toInt())
                    true to null
                }
                "byteValue", "intValue" -> true to ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toByte().toInt()
                "parseByte" -> {
                    val s = strArg(args, 0).trim().removePrefix("+")
                    val radix = if (args.size >= 2) intArg(args, 1) else 10
                    val parsed = if (radix in 2..36) s.toByteOrNull(radix) else null
                    parsed?.toInt()?.let { true to it }
                        ?: throw VmThrowable(VmObject("java/lang/NumberFormatException").apply { setField("message", s) })
                }
                "toString" -> {
                    val v = if (isStatic) intArg(args, 0).toByte() else ((args.getOrNull(0) as? VmObject)?.getField("value") as? Number ?: 0).toByte()
                    true to v.toString()
                }
                else -> true to 0
            }

            else -> null
        }
    }

    fun handleTimeZone(name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        val self = args.getOrNull(0) as? VmObject
        val tz = (self?.getField("__tz") as? TimeZone) ?: TimeZone.getDefault()
        return when (name) {
            "getDefault" -> true to VmObject("java/util/TimeZone").apply { setField("__tz", TimeZone.getDefault()) }
            "getTimeZone" -> true to VmObject("java/util/TimeZone").apply {
                setField("__tz", TimeZone.getTimeZone(strArg(args, 0)))
            }
            "getID" -> true to tz.id
            "getRawOffset" -> true to tz.rawOffset
            "getOffset" -> true to tz.rawOffset
            "useDaylightTime" -> true to (if (tz.useDaylightTime()) 1 else 0)
            "getAvailableIDs" -> true to TimeZone.getAvailableIDs()
            else -> true to null
        }
    }

    /**
     * Safe GCF (`javax.microedition.io.*`) and JSR-75 (`FileConnection`) handler.
     * Supports `resource://` JAR streams and sandboxed app-private `file://` connections;
     * throws clean `java.io.IOException` on offline network streams (`http://`/`socket://`)
     * so games fall back gracefully to offline play instead of NPE-crashing.
     */
    fun handleGcf(owner: String, name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        if (owner == "javax/microedition/io/Connector") {
            val url = strArg(args, 0)
            return when (name) {
                "open" -> {
                    when {
                        url.startsWith("file://", ignoreCase = true) -> {
                            val rel = url.removePrefix("file://").trimStart('/').replace("..", "_")
                            val target = File(fileConnRoot, rel.ifBlank { "root" })
                            true to VmObject("javax/microedition/io/file/FileConnection").apply {
                                setField("__file", target)
                                setField("__url", url)
                            }
                        }
                        url.startsWith("resource://", ignoreCase = true) -> {
                            val res = vm.loadResourceBytes(url.removePrefix("resource://"))
                                ?: throw VmThrowable(VmObject("java/io/IOException").apply { setField("message", "Resource not found: $url") })
                            true to VmObject("javax/microedition/io/StreamConnection").apply {
                                setField("__bytes", res)
                                setField("__url", url)
                            }
                        }
                        else -> throw VmThrowable(VmObject("java/io/IOException").apply {
                            setField("message", "Offline connection refused: $url")
                        })
                    }
                }
                "openInputStream" -> {
                    val res = if (url.startsWith("resource://", ignoreCase = true)) {
                        vm.loadResourceBytes(url.removePrefix("resource://"))
                    } else null
                    if (res != null) {
                        true to VmObject("java/io/ByteArrayInputStream").apply {
                            setField("__stream", ByteArrayInputStream(res))
                        }
                    } else {
                        throw VmThrowable(VmObject("java/io/IOException").apply { setField("message", "Cannot open $url") })
                    }
                }
                "openDataInputStream" -> {
                    val res = if (url.startsWith("resource://", ignoreCase = true)) {
                        vm.loadResourceBytes(url.removePrefix("resource://"))
                    } else null
                    if (res != null) {
                        true to VmObject("java/io/DataInputStream").apply {
                            setField("__stream", DataInputStream(ByteArrayInputStream(res)))
                        }
                    } else {
                        throw VmThrowable(VmObject("java/io/IOException").apply { setField("message", "Cannot open $url") })
                    }
                }
                else -> throw VmThrowable(VmObject("java/io/IOException").apply { setField("message", "Unsupported GCF $name") })
            }
        }

        val self = args.getOrNull(0) as? VmObject
        val file = self?.getField("__file") as? File
        val bytes = self?.getField("__bytes") as? ByteArray

        return when (name) {
            "exists" -> true to (if (file?.exists() == true) 1 else 0)
            "isDirectory" -> true to (if (file?.isDirectory == true) 1 else 0)
            "canRead" -> true to (if (file?.canRead() == true) 1 else 0)
            "canWrite" -> true to 1
            "isOpen" -> true to 1
            "mkdir" -> { file?.mkdirs(); true to null }
            "create" -> {
                file?.parentFile?.mkdirs()
                runCatching { file?.createNewFile() }
                true to null
            }
            "delete" -> { file?.deleteRecursively(); true to null }
            "fileSize" -> true to (file?.length() ?: bytes?.size?.toLong() ?: 0L)
            "availableSize" -> true to (32L * 1024L * 1024L)
            "totalSize" -> true to (64L * 1024L * 1024L)
            "getName" -> true to (file?.name ?: "")
            "getPath" -> true to ("/" + (file?.relativeToOrNull(fileConnRoot)?.path ?: ""))
            "getURL" -> true to ((self?.getField("__url") as? String) ?: "file:///")
            "openInputStream" -> {
                val stream = when {
                    bytes != null -> ByteArrayInputStream(bytes)
                    file != null && file.exists() -> FileInputStream(file)
                    else -> throw VmThrowable(VmObject("java/io/IOException"))
                }
                true to VmObject("java/io/ByteArrayInputStream").apply { setField("__stream", stream) }
            }
            "openDataInputStream" -> {
                val stream = when {
                    bytes != null -> DataInputStream(ByteArrayInputStream(bytes))
                    file != null && file.exists() -> DataInputStream(FileInputStream(file))
                    else -> throw VmThrowable(VmObject("java/io/IOException"))
                }
                true to VmObject("java/io/DataInputStream").apply { setField("__stream", stream) }
            }
            "openOutputStream" -> {
                val out = if (file != null) {
                    file.parentFile?.mkdirs()
                    FileOutputStream(file)
                } else ByteArrayOutputStream()
                true to VmObject("java/io/OutputStream").apply { setField("__out", out) }
            }
            "openDataOutputStream" -> {
                val out = if (file != null) {
                    file.parentFile?.mkdirs()
                    DataOutputStream(FileOutputStream(file))
                } else DataOutputStream(ByteArrayOutputStream())
                true to VmObject("java/io/DataOutputStream").apply { setField("__out", out) }
            }
            "list" -> {
                val entries = file?.list()?.toList() ?: emptyList()
                val vec = java.util.Vector<Any?>(entries)
                true to VmObject("java/util/Enumeration").apply { setField("__enum", vec.elements()) }
            }
            "getResponseCode" -> true to 404
            "getLength" -> true to (bytes?.size?.toLong() ?: -1L)
            "close" -> true to null
            else -> true to null
        }
    }

    /**
     * Handles Siemens (`com.siemens.mp.*`), M3G (`javax.microedition.m3g.*`),
     * MascotCapsule (`com.mascotcapsule.micro3d.v3.*`), and SonyEricsson vendor APIs
     * so games probing or using them run cleanly without unhandled exceptions.
     */
    fun handleVendorOr3dExtension(owner: String, name: String, args: Array<Any?>): Pair<Boolean, Any?> {
        if (owner == "com/siemens/mp/game/ExtendedImage") {
            val self = args.getOrNull(0) as? VmObject
            return when (name) {
                "<init>" -> {
                    val img = args.getOrNull(1) as? VmMidpImage ?: VmMidpImage.createMutable(16, 16, 0)
                    self?.setField("__img", img)
                    true to null
                }
                "getImage" -> true to (self?.getField("__img") as? VmMidpImage)
                "clear" -> {
                    val img = self?.getField("__img") as? VmMidpImage
                    val col = if (intArg(args, 1) != 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                    img?.mutableFb?.clear(col)
                    true to null
                }
                "blitToScreen" -> {
                    val img = self?.getField("__img") as? VmMidpImage
                    if (img != null) {
                        img.blitTo(vm.backBuffer, 0, 0, img.width, img.height, 0, intArg(args, 1), intArg(args, 2))
                        vm.requestRepaint()
                    }
                    true to null
                }
                else -> true to null
            }
        }

        if (owner == "javax/microedition/m3g/Graphics3D") {
            return when (name) {
                "getInstance" -> true to VmObject("javax/microedition/m3g/Graphics3D")
                "getProperties" -> {
                    val ht = java.util.Hashtable<Any, Any>().apply {
                        put("supportAntialiasing", true)
                        put("supportTrueColor", true)
                        put("supportDithering", true)
                        put("supportMipmapping", true)
                        put("supportPerspectiveCorrection", true)
                        put("supportLocalCameraLighting", true)
                        put("maxLights", 8)
                        put("maxViewportWidth", 1024)
                        put("maxViewportHeight", 1024)
                        put("maxViewportDimension", 1024)
                        put("maxTextureDimension", 512)
                        put("maxSpriteCropDimension", 512)
                        put("numTextureUnits", 2)
                        put("maxTransformsPerVertex", 4)
                    }
                    true to VmObject("java/util/Hashtable").apply { setField("__map", ht) }
                }
                "getViewportWidth" -> true to vm.screenWidth
                "getViewportHeight" -> true to vm.screenHeight
                "getDepthRangeNear" -> true to 0.0f
                "getDepthRangeFar" -> true to 1.0f
                else -> true to null
            }
        }

        if (owner.startsWith("javax/microedition/m3g/")) {
            return when (name) {
                "load" -> true to arrayOf<Any?>(VmObject("javax/microedition/m3g/World"))
                "getWidth" -> true to vm.screenWidth
                "getHeight" -> true to vm.screenHeight
                "find" -> true to VmObject("javax/microedition/m3g/Group")
                "getActiveCamera" -> true to VmObject("javax/microedition/m3g/Camera")
                "getBackground" -> true to VmObject("javax/microedition/m3g/Background")
                "getChildCount", "getReferences", "animate" -> true to 0
                "getChild" -> true to VmObject("javax/microedition/m3g/Group")
                else -> true to null
            }
        }

        if (owner.startsWith("com/mascotcapsule/micro3d/v3/")) {
            return when (name) {
                "getNumPatterns", "getNumFrames", "getNumActions", "getWidth", "getHeight" -> true to 1
                else -> true to null
            }
        }

        return true to null
    }
}
