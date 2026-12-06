package com.example.engine.vm

import java.io.ByteArrayInputStream
import java.io.DataInputStream

/**
 * Primitive / reference type tags used by the zero-boxing JVM interpreter.
 */
object VmTypeKind {
    const val VOID: Byte = 0
    const val INT: Byte = 1
    const val FLOAT: Byte = 2
    const val LONG: Byte = 3
    const val DOUBLE: Byte = 4
    const val REF: Byte = 5

    fun fromDescriptorChar(ch: Char): Byte = when (ch) {
        'V' -> VOID
        'I', 'B', 'S', 'C', 'Z' -> INT
        'F' -> FLOAT
        'J' -> LONG
        'D' -> DOUBLE
        else -> REF
    }

    fun isPrimitive(kind: Byte): Boolean = kind in INT..DOUBLE
    fun isCategory2(kind: Byte): Boolean = kind == LONG || kind == DOUBLE
}

/**
 * Narrow integer field storage widths for exact JVM truncation on putfield/putstatic.
 */
object VmFieldStorage {
    const val OTHER: Byte = 0
    const val BYTE: Byte = 1
    const val SHORT: Byte = 2
    const val CHAR: Byte = 3
    const val BOOLEAN: Byte = 4

    fun fromDescriptorChar(ch: Char): Byte = when (ch) {
        'B' -> BYTE
        'S' -> SHORT
        'C' -> CHAR
        'Z' -> BOOLEAN
        else -> OTHER
    }
}

/**
 * Pre-computed IDs for hot native methods invoked directly from [ThreadEvalSlab]
 * with zero argument boxing and zero array/Pair allocations.
 */
object FastNativeId {
    const val NONE = 0
    const val G_SET_COLOR_1 = 1
    const val G_SET_COLOR_3 = 2
    const val G_SET_ARGB_COLOR = 3
    const val G_SET_CLIP = 4
    const val G_CLIP_RECT = 5
    const val G_TRANSLATE = 6
    const val G_FILL_RECT = 7
    const val G_DRAW_RECT = 8
    const val G_DRAW_LINE = 9
    const val G_DRAW_IMAGE = 10
    const val G_DRAW_REGION = 11
    const val G_DRAW_RGB = 12
    const val G_GET_CLIP_X = 13
    const val G_GET_CLIP_Y = 14
    const val G_GET_CLIP_W = 15
    const val G_GET_CLIP_H = 16
    const val G_GET_TRANSLATE_X = 17
    const val G_GET_TRANSLATE_Y = 18
    const val G_FILL_TRIANGLE = 19
    const val DG_DRAW_IMAGE = 20
    const val IMG_GET_WIDTH = 21
    const val IMG_GET_HEIGHT = 22
    const val SYS_CURRENT_TIME_MILLIS = 23
    const val SYS_ARRAYCOPY = 24
    const val MATH_ABS_I = 25
    const val MATH_MIN_I = 26
    const val MATH_MAX_I = 27
    const val MATH_ABS_L = 28
    const val MATH_MIN_L = 29
    const val MATH_MAX_L = 30
    const val STR_LENGTH = 31
    const val STR_CHAR_AT = 32
    const val RNG_NEXT_INT_0 = 33
    const val RNG_NEXT_INT_1 = 34
    const val THREAD_YIELD = 35
    const val G_GET_COLOR = 36
    const val G_DRAW_ARC = 37
    const val G_FILL_ARC = 38
    const val G_DRAW_ROUND_RECT = 39
    const val G_FILL_ROUND_RECT = 40
    const val G_DRAW_STRING = 41
    const val STR_EQUALS = 42
    const val STR_SUBSTRING_1 = 43
    const val STR_SUBSTRING_2 = 44
    const val DIS_READ_BYTE = 45
    const val DIS_READ_UBYTE = 46
    const val DIS_READ_SHORT = 47
    const val DIS_READ_USHORT = 48
    const val DIS_READ_INT = 49
    const val DIS_READ_BOOL = 50
    const val BAIS_READ_0 = 51
    const val DG_DRAW_PIXELS_SHORT = 52
    const val DG_DRAW_PIXELS_INT = 53
    const val VEC_SIZE = 54
    const val VEC_ELEMENT_AT = 55
    const val VEC_ADD_ELEMENT = 56
    const val SB_APPEND_STR = 57
    const val SB_APPEND_INT = 58
    const val SB_APPEND_CHAR = 59
    const val SB_TO_STRING = 60
    const val SB_SET_LENGTH = 61
    const val SB_LENGTH = 62
    const val CANVAS_REPAINT_0 = 63
    const val CANVAS_REPAINT_4 = 64
    const val CANVAS_SERVICE_REPAINTS = 65
    const val CANVAS_GET_WIDTH = 66
    const val CANVAS_GET_HEIGHT = 67
    const val GC_GET_KEY_STATES = 68
    const val GC_FLUSH_GRAPHICS_0 = 69
    const val THREAD_SLEEP = 70
    const val OBJ_INIT = 71
    const val SYS_GC = 72
    const val DU_GET_DIRECT_GRAPHICS = 73
    const val G_SET_FONT = 74
    const val G_GET_FONT = 75
    const val G_COPY_AREA = 76
    const val G_DRAW_SUBSTRING = 77
    const val G_DRAW_CHAR = 78
    const val DG_FILL_TRIANGLE = 79
    const val DG_FILL_POLYGON = 80
    const val IMG_CREATE_RGB = 81
    const val STR_INDEX_OF_CH_1 = 82
    const val STR_INDEX_OF_CH_2 = 83
    const val IS_READ_BYTES_3 = 84
    const val IS_SKIP = 85
    const val CANVAS_GET_GAME_ACTION = 86

    fun resolve(owner: String, name: String, desc: String): Int = when (owner) {
        "javax/microedition/lcdui/Graphics", "com/nokia/mid/ui/DirectGraphics" -> when (name) {
            "setColor" -> when (desc) {
                "(I)V" -> G_SET_COLOR_1
                "(III)V" -> G_SET_COLOR_3
                else -> NONE
            }
            "getColor" -> if (desc == "()I") G_GET_COLOR else NONE
            "setARGBColor" -> if (desc == "(I)V") G_SET_ARGB_COLOR else NONE
            "setClip" -> if (desc == "(IIII)V") G_SET_CLIP else NONE
            "clipRect" -> if (desc == "(IIII)V") G_CLIP_RECT else NONE
            "translate" -> if (desc == "(II)V") G_TRANSLATE else NONE
            "fillRect" -> if (desc == "(IIII)V") G_FILL_RECT else NONE
            "drawRect" -> if (desc == "(IIII)V") G_DRAW_RECT else NONE
            "drawRoundRect" -> if (desc == "(IIIIII)V") G_DRAW_ROUND_RECT else NONE
            "fillRoundRect" -> if (desc == "(IIIIII)V") G_FILL_ROUND_RECT else NONE
            "drawArc" -> if (desc == "(IIIIII)V") G_DRAW_ARC else NONE
            "fillArc" -> if (desc == "(IIIIII)V") G_FILL_ARC else NONE
            "drawLine" -> if (desc == "(IIII)V") G_DRAW_LINE else NONE
            "drawString" -> if (desc == "(Ljava/lang/String;III)V") G_DRAW_STRING else NONE
            "drawSubstring" -> if (desc == "(Ljava/lang/String;IIIII)V") G_DRAW_SUBSTRING else NONE
            "drawChar" -> if (desc == "(CIII)V") G_DRAW_CHAR else NONE
            "copyArea" -> if (desc == "(IIIIIII)V") G_COPY_AREA else NONE
            "setFont" -> if (desc == "(Ljavax/microedition/lcdui/Font;)V") G_SET_FONT else NONE
            "getFont" -> if (desc == "()Ljavax/microedition/lcdui/Font;") G_GET_FONT else NONE
            "drawImage" -> when (desc) {
                "(Ljavax/microedition/lcdui/Image;III)V" -> G_DRAW_IMAGE
                "(Ljavax/microedition/lcdui/Image;IIII)V" -> DG_DRAW_IMAGE
                else -> NONE
            }
            "drawRegion" -> if (desc == "(Ljavax/microedition/lcdui/Image;IIIIIIII)V") G_DRAW_REGION else NONE
            "drawRGB" -> if (desc == "([IIIIIIIZ)V") G_DRAW_RGB else NONE
            "drawPixels" -> when (desc) {
                "([SZIIIIIII)V" -> DG_DRAW_PIXELS_SHORT
                "([IZIIIIIII)V" -> DG_DRAW_PIXELS_INT
                else -> NONE
            }
            "getClipX" -> if (desc == "()I") G_GET_CLIP_X else NONE
            "getClipY" -> if (desc == "()I") G_GET_CLIP_Y else NONE
            "getClipWidth" -> if (desc == "()I") G_GET_CLIP_W else NONE
            "getClipHeight" -> if (desc == "()I") G_GET_CLIP_H else NONE
            "getTranslateX" -> if (desc == "()I") G_GET_TRANSLATE_X else NONE
            "getTranslateY" -> if (desc == "()I") G_GET_TRANSLATE_Y else NONE
            "fillTriangle" -> when (desc) {
                "(IIIIII)V" -> G_FILL_TRIANGLE
                "(IIIIIII)V" -> DG_FILL_TRIANGLE
                else -> NONE
            }
            "fillPolygon" -> if (desc == "([II[IIII)V") DG_FILL_POLYGON else NONE
            else -> NONE
        }
        "com/nokia/mid/ui/DirectUtils" -> when (name) {
            "getDirectGraphics" -> if (desc == "(Ljavax/microedition/lcdui/Graphics;)Lcom/nokia/mid/ui/DirectGraphics;") DU_GET_DIRECT_GRAPHICS else NONE
            else -> NONE
        }
        "javax/microedition/lcdui/Image" -> when (name) {
            "getWidth" -> if (desc == "()I") IMG_GET_WIDTH else NONE
            "getHeight" -> if (desc == "()I") IMG_GET_HEIGHT else NONE
            "createRGBImage" -> if (desc == "([IIIZ)Ljavax/microedition/lcdui/Image;") IMG_CREATE_RGB else NONE
            else -> NONE
        }
        "javax/microedition/lcdui/Canvas",
        "javax/microedition/lcdui/game/GameCanvas",
        "com/nokia/mid/ui/FullCanvas" -> when (name) {
            "repaint" -> when (desc) {
                "()V" -> CANVAS_REPAINT_0
                "(IIII)V" -> CANVAS_REPAINT_4
                else -> NONE
            }
            "serviceRepaints" -> if (desc == "()V") CANVAS_SERVICE_REPAINTS else NONE
            "getWidth" -> if (desc == "()I") CANVAS_GET_WIDTH else NONE
            "getHeight" -> if (desc == "()I") CANVAS_GET_HEIGHT else NONE
            "getKeyStates" -> if (desc == "()I") GC_GET_KEY_STATES else NONE
            "flushGraphics" -> if (desc == "()V") GC_FLUSH_GRAPHICS_0 else NONE
            "getGameAction" -> if (desc == "(I)I") CANVAS_GET_GAME_ACTION else NONE
            else -> NONE
        }
        "java/lang/Object" -> when (name) {
            "<init>" -> if (desc == "()V") OBJ_INIT else NONE
            else -> NONE
        }
        "java/lang/System" -> when (name) {
            "currentTimeMillis" -> if (desc == "()J") SYS_CURRENT_TIME_MILLIS else NONE
            "arraycopy" -> if (desc == "(Ljava/lang/Object;ILjava/lang/Object;II)V") SYS_ARRAYCOPY else NONE
            "gc" -> if (desc == "()V") SYS_GC else NONE
            else -> NONE
        }
        "java/lang/Runtime" -> when (name) {
            "gc" -> if (desc == "()V") SYS_GC else NONE
            else -> NONE
        }
        "java/lang/Math" -> when (name) {
            "abs" -> when (desc) {
                "(I)I" -> MATH_ABS_I
                "(J)J" -> MATH_ABS_L
                else -> NONE
            }
            "min" -> when (desc) {
                "(II)I" -> MATH_MIN_I
                "(JJ)J" -> MATH_MIN_L
                else -> NONE
            }
            "max" -> when (desc) {
                "(II)I" -> MATH_MAX_I
                "(JJ)J" -> MATH_MAX_L
                else -> NONE
            }
            else -> NONE
        }
        "java/lang/String" -> when (name) {
            "length" -> if (desc == "()I") STR_LENGTH else NONE
            "charAt" -> if (desc == "(I)C") STR_CHAR_AT else NONE
            "equals" -> if (desc == "(Ljava/lang/Object;)Z") STR_EQUALS else NONE
            "substring" -> when (desc) {
                "(I)Ljava/lang/String;" -> STR_SUBSTRING_1
                "(II)Ljava/lang/String;" -> STR_SUBSTRING_2
                else -> NONE
            }
            "indexOf" -> when (desc) {
                "(I)I" -> STR_INDEX_OF_CH_1
                "(II)I" -> STR_INDEX_OF_CH_2
                else -> NONE
            }
            else -> NONE
        }
        "java/lang/StringBuffer", "java/lang/StringBuilder" -> when (name) {
            "append" -> when (desc) {
                "(Ljava/lang/String;)Ljava/lang/StringBuffer;",
                "(Ljava/lang/String;)Ljava/lang/StringBuilder;" -> SB_APPEND_STR
                "(I)Ljava/lang/StringBuffer;",
                "(I)Ljava/lang/StringBuilder;" -> SB_APPEND_INT
                "(C)Ljava/lang/StringBuffer;",
                "(C)Ljava/lang/StringBuilder;" -> SB_APPEND_CHAR
                else -> NONE
            }
            "toString" -> if (desc == "()Ljava/lang/String;") SB_TO_STRING else NONE
            "setLength" -> if (desc == "(I)V") SB_SET_LENGTH else NONE
            "length" -> if (desc == "()I") SB_LENGTH else NONE
            else -> NONE
        }
        "java/util/Vector", "java/util/Stack" -> when (name) {
            "size" -> if (desc == "()I") VEC_SIZE else NONE
            "elementAt" -> if (desc == "(I)Ljava/lang/Object;") VEC_ELEMENT_AT else NONE
            "addElement" -> if (desc == "(Ljava/lang/Object;)V") VEC_ADD_ELEMENT else NONE
            else -> NONE
        }
        "java/io/DataInputStream" -> when (name) {
            "readByte" -> if (desc == "()B") DIS_READ_BYTE else NONE
            "readUnsignedByte" -> if (desc == "()I") DIS_READ_UBYTE else NONE
            "readShort" -> if (desc == "()S") DIS_READ_SHORT else NONE
            "readUnsignedShort" -> if (desc == "()I") DIS_READ_USHORT else NONE
            "readInt" -> if (desc == "()I") DIS_READ_INT else NONE
            "readBoolean" -> if (desc == "()Z") DIS_READ_BOOL else NONE
            else -> NONE
        }
        "java/io/ByteArrayInputStream", "java/io/InputStream" -> when (name) {
            "read" -> when (desc) {
                "()I" -> BAIS_READ_0
                "([BII)I" -> IS_READ_BYTES_3
                else -> NONE
            }
            "skip" -> if (desc == "(J)J") IS_SKIP else NONE
            else -> NONE
        }
        "java/util/Random" -> when (name) {
            "nextInt" -> when (desc) {
                "()I" -> RNG_NEXT_INT_0
                "(I)I" -> RNG_NEXT_INT_1
                else -> NONE
            }
            else -> NONE
        }
        "java/lang/Thread" -> when (name) {
            "yield" -> if (desc == "()V") THREAD_YIELD else NONE
            "sleep" -> if (desc == "(J)V") THREAD_SLEEP else NONE
            else -> NONE
        }
        else -> NONE
    }
}

/**
 * Direct flat-array slot for an instance field on [VmObject].
 */
class FieldSlot(
    val index: Int,
    val kind: Byte,
    val isPrimitive: Boolean
)

/**
 * Direct volatile cell for a static field (zero map lookup / zero boxing after first resolution).
 */
class StaticFieldCell(
    val kind: Byte
) {
    @Volatile
    var primVal: Long = 0L

    @Volatile
    var refVal: Any? = null
}

/**
 * Inherited flat instance-field layout for a loaded [ParsedClassFile].
 * Superclass fields occupy slots [0 .. superCount - 1] so a resolved [FieldSlot] index
 * is invariant across the entire subclass hierarchy.
 */
class ClassFieldLayout(
    val primCount: Int,
    val refCount: Int,
    val slotsByFullKey: HashMap<String, FieldSlot>,
    val slotsByShortKey: HashMap<String, FieldSlot>
)

/**
 * Pre-resolved constant-pool field or method reference with inline caches for
 * field slots, static cells, and virtual/static/special method dispatch.
 */
data class ResolvedMember(
    val owner: String,
    val name: String,
    val descriptor: String,
    val fieldKey: String,
    val paramTypes: List<Char>,
    val argCount: Int,
    val isVoidReturn: Boolean
) {
    val fieldKind: Byte = if (descriptor.startsWith('(')) {
        VmTypeKind.VOID
    } else {
        VmTypeKind.fromDescriptorChar(descriptor.firstOrNull() ?: 'L')
    }

    val fieldStorage: Byte = if (descriptor.startsWith('(')) {
        VmFieldStorage.OTHER
    } else {
        VmFieldStorage.fromDescriptorChar(descriptor.firstOrNull() ?: 'L')
    }

    val returnKind: Byte = if (descriptor.startsWith('(')) {
        val retStart = descriptor.indexOf(')') + 1
        val ch = if (retStart in descriptor.indices) descriptor[retStart] else 'V'
        VmTypeKind.fromDescriptorChar(ch)
    } else {
        VmTypeKind.VOID
    }

    val paramKinds: ByteArray = ByteArray(paramTypes.size) { i ->
        VmTypeKind.fromDescriptorChar(paramTypes[i])
    }

    val isNativePrefix: Boolean =
        owner.startsWith("java/") ||
            owner.startsWith("javax/microedition/") ||
            owner.startsWith("com/nokia/mid/") ||
            owner.startsWith("com/siemens/mp/") ||
            owner.startsWith("com/motorola/") ||
            owner.startsWith("com/sonyericsson/") ||
            owner.startsWith("com/mascotcapsule/") ||
            owner == "com/samsung/util/Vibration" ||
            owner.startsWith("[")

    val fastNativeId: Int = if (descriptor.startsWith('(')) {
        FastNativeId.resolve(owner, name, descriptor)
    } else {
        FastNativeId.NONE
    }

    @Volatile
    var ownerInitialized: Boolean = false

    // Cached field resolution (zero String/Map overhead on hot getfield/putfield/getstatic/putstatic)
    @Volatile
    var cachedFieldSlot: FieldSlot? = null

    @Volatile
    var cachedFieldKeyResolved: String? = null

    @Volatile
    var cachedStaticCell: StaticFieldCell? = null

    // Cached static/special method dispatch
    @Volatile
    var cachedDirectResolved: Boolean = false

    @Volatile
    var cachedDirectClass: ParsedClassFile? = null

    @Volatile
    var cachedDirectMethod: ParsedMethod? = null

    @Volatile
    var cachedDirectNativeOwner: String? = null

    // 2-entry polymorphic inline cache for invokevirtual / invokeinterface
    @Volatile
    var icReceiverClass: String? = null

    @Volatile
    var icTargetClass: ParsedClassFile? = null

    @Volatile
    var icTargetMethod: ParsedMethod? = null

    @Volatile
    var icNativeOwner: String? = null

    @Volatile
    var icReceiverClass2: String? = null

    @Volatile
    var icTargetClass2: ParsedClassFile? = null

    @Volatile
    var icTargetMethod2: ParsedMethod? = null

    @Volatile
    var icNativeOwner2: String? = null
}

data class ParsedClassFile(
    val thisClassName: String,
    val superClassName: String?,
    val interfaces: List<String>,
    val constantPool: Array<CpEntry?>,
    val fields: List<ParsedField>,
    val methods: List<ParsedMethod>
) {
    private val methodBySig: HashMap<String, ParsedMethod> = HashMap<String, ParsedMethod>(methods.size * 2).apply {
        for (m in methods) {
            put("${m.name}${m.descriptor}", m)
        }
    }

    private val fieldSigSet: HashSet<String> = HashSet<String>(fields.size * 2).apply {
        for (f in fields) {
            add("${f.name}:${f.descriptor}")
        }
    }

    val resolvedMembers: Array<ResolvedMember?> = arrayOfNulls(constantPool.size)
    val resolvedClassNames: Array<String?> = arrayOfNulls(constantPool.size)
    val resolvedLdcs: Array<Any?> = arrayOfNulls(constantPool.size)
    val resolvedLdcKinds: ByteArray = ByteArray(constantPool.size)

    @Volatile
    var fieldLayout: ClassFieldLayout? = null

    init {
        for (idx in 1 until constantPool.size) {
            when (val entry = constantPool[idx]) {
                is CpEntry.ClassRef -> {
                    val utf = (constantPool.getOrNull(entry.nameIndex) as? CpEntry.Utf8)?.value?.intern()
                    resolvedClassNames[idx] = utf
                    if (utf != null) {
                        resolvedLdcs[idx] = VmClassToken(utf)
                        resolvedLdcKinds[idx] = VmTypeKind.REF
                    }
                }
                is CpEntry.IntVal -> {
                    resolvedLdcs[idx] = entry.value
                    resolvedLdcKinds[idx] = VmTypeKind.INT
                }
                is CpEntry.FloatVal -> {
                    resolvedLdcs[idx] = entry.value
                    resolvedLdcKinds[idx] = VmTypeKind.FLOAT
                }
                is CpEntry.LongVal -> {
                    resolvedLdcs[idx] = entry.value
                    resolvedLdcKinds[idx] = VmTypeKind.LONG
                }
                is CpEntry.DoubleVal -> {
                    resolvedLdcs[idx] = entry.value
                    resolvedLdcKinds[idx] = VmTypeKind.DOUBLE
                }
                is CpEntry.StringRef -> {
                    val utf = (constantPool.getOrNull(entry.stringIndex) as? CpEntry.Utf8)?.value ?: ""
                    resolvedLdcs[idx] = utf.intern()
                    resolvedLdcKinds[idx] = VmTypeKind.REF
                }
                is CpEntry.MemberRef -> {
                    val cRef = constantPool.getOrNull(entry.classIndex) as? CpEntry.ClassRef
                    val owner = cRef?.let { (constantPool.getOrNull(it.nameIndex) as? CpEntry.Utf8)?.value }
                    val nt = constantPool.getOrNull(entry.nameAndTypeIndex) as? CpEntry.NameAndType
                    val mName = nt?.let { (constantPool.getOrNull(it.nameIndex) as? CpEntry.Utf8)?.value }
                    val mDesc = nt?.let { (constantPool.getOrNull(it.descriptorIndex) as? CpEntry.Utf8)?.value }
                    if (owner != null && mName != null && mDesc != null) {
                        val isMethod = mDesc.startsWith('(')
                        val pTypes = if (isMethod) parseMethodParamTypes(mDesc) else emptyList()
                        resolvedMembers[idx] = ResolvedMember(
                            owner = owner,
                            name = mName,
                            descriptor = mDesc,
                            fieldKey = "$mName:$mDesc",
                            paramTypes = pTypes,
                            argCount = pTypes.size,
                            isVoidReturn = isMethod && mDesc.endsWith(")V")
                        )
                    }
                }
                else -> Unit
            }
        }
    }

    fun findMethod(name: String, descriptor: String? = null): ParsedMethod? {
        if (descriptor != null) {
            return methodBySig["$name$descriptor"]
        }
        return methods.firstOrNull { it.name == name }
    }

    fun hasField(name: String, descriptor: String): Boolean =
        fieldSigSet.contains("$name:$descriptor")
}

sealed class CpEntry {
    data class Utf8(val value: String) : CpEntry()
    data class IntVal(val value: Int) : CpEntry()
    data class FloatVal(val value: Float) : CpEntry()
    data class LongVal(val value: Long) : CpEntry()
    data class DoubleVal(val value: Double) : CpEntry()
    data class ClassRef(val nameIndex: Int) : CpEntry()
    data class StringRef(val stringIndex: Int) : CpEntry()
    data class MemberRef(val tag: Int, val classIndex: Int, val nameAndTypeIndex: Int) : CpEntry()
    data class NameAndType(val nameIndex: Int, val descriptorIndex: Int) : CpEntry()
    data class Placeholder(val tag: Int) : CpEntry()
}

data class ParsedField(
    val accessFlags: Int,
    val name: String,
    val descriptor: String,
    val constantValue: Any? = null
) {
    val isStatic: Boolean get() = (accessFlags and 0x0008) != 0
    val kind: Byte = VmTypeKind.fromDescriptorChar(descriptor.firstOrNull() ?: 'L')
}

data class ExceptionHandler(
    val startPc: Int,
    val endPc: Int,
    val handlerPc: Int,
    val catchType: String? // null means catch-all (finally)
)

data class ParsedMethod(
    val accessFlags: Int,
    val name: String,
    val descriptor: String,
    val maxStack: Int,
    val maxLocals: Int,
    val code: ByteArray?,
    val exceptionHandlers: List<ExceptionHandler> = emptyList()
) {
    val isStatic: Boolean = (accessFlags and 0x0008) != 0
    val isSynchronized: Boolean = (accessFlags and 0x0020) != 0
    val paramTypes: List<Char> = parseMethodParamTypes(descriptor)
    val paramKinds: ByteArray = ByteArray(paramTypes.size) { i ->
        VmTypeKind.fromDescriptorChar(paramTypes[i])
    }
    val returnKind: Byte = run {
        val retStart = descriptor.indexOf(')') + 1
        val ch = if (retStart in descriptor.indices) descriptor[retStart] else 'V'
        VmTypeKind.fromDescriptorChar(ch)
    }
    val isVoidReturn: Boolean = returnKind == VmTypeKind.VOID
    val hasNoCat2Params: Boolean = paramKinds.none { VmTypeKind.isCategory2(it) }
    val localSlotsNeeded: Int = maxOf(
        maxLocals + 2,
        (if (isStatic) 0 else 1) + paramKinds.sumOf { if (VmTypeKind.isCategory2(it)) 2 else 1 } + 2
    )

    @Volatile
    internal var compiledIr: CompiledMethodIr? = null
}

internal fun parseMethodParamTypes(desc: String): List<Char> {
    if (!desc.startsWith('(')) return emptyList()
    val result = ArrayList<Char>(4)
    var i = 1
    val len = desc.length
    while (i < len && desc[i] != ')') {
        when (val c = desc[i]) {
            'B', 'C', 'D', 'F', 'I', 'J', 'S', 'Z' -> {
                result.add(c)
                i++
            }
            'L' -> {
                result.add('L')
                val semi = desc.indexOf(';', i)
                i = if (semi >= 0) semi + 1 else len
            }
            '[' -> {
                result.add('[')
                while (i < len && desc[i] == '[') i++
                if (i < len && desc[i] == 'L') {
                    val semi = desc.indexOf(';', i)
                    i = if (semi >= 0) semi + 1 else len
                } else {
                    i++
                }
            }
            else -> i++
        }
    }
    return result
}

object ClassFileParser {

    fun parse(bytes: ByteArray): ParsedClassFile? {
        return runCatching {
            val dis = DataInputStream(ByteArrayInputStream(bytes))
            val magic = dis.readInt()
            if (magic != 0xCAFEBABE.toInt()) return null
            dis.readUnsignedShort() // minor
            dis.readUnsignedShort() // major

            val cpCount = dis.readUnsignedShort()
            val cp = arrayOfNulls<CpEntry>(cpCount)
            var i = 1
            while (i < cpCount) {
                val tag = dis.readUnsignedByte()
                when (tag) {
                    1 -> cp[i] = CpEntry.Utf8(dis.readUTF())
                    3 -> cp[i] = CpEntry.IntVal(dis.readInt())
                    4 -> cp[i] = CpEntry.FloatVal(dis.readFloat())
                    5 -> {
                        cp[i] = CpEntry.LongVal(dis.readLong())
                        i++
                    }
                    6 -> {
                        cp[i] = CpEntry.DoubleVal(dis.readDouble())
                        i++
                    }
                    7 -> cp[i] = CpEntry.ClassRef(dis.readUnsignedShort())
                    8 -> cp[i] = CpEntry.StringRef(dis.readUnsignedShort())
                    9, 10, 11 -> cp[i] = CpEntry.MemberRef(tag, dis.readUnsignedShort(), dis.readUnsignedShort())
                    12 -> cp[i] = CpEntry.NameAndType(dis.readUnsignedShort(), dis.readUnsignedShort())
                    15 -> {
                        dis.readUnsignedByte(); dis.readUnsignedShort()
                        cp[i] = CpEntry.Placeholder(tag)
                    }
                    16 -> {
                        dis.readUnsignedShort()
                        cp[i] = CpEntry.Placeholder(tag)
                    }
                    18 -> {
                        dis.readUnsignedShort(); dis.readUnsignedShort()
                        cp[i] = CpEntry.Placeholder(tag)
                    }
                    else -> return null
                }
                i++
            }

            fun utf8(idx: Int): String = (cp.getOrNull(idx) as? CpEntry.Utf8)?.value ?: ""
            fun className(idx: Int): String? {
                val ref = cp.getOrNull(idx) as? CpEntry.ClassRef ?: return null
                return utf8(ref.nameIndex)
            }
            fun constantVal(idx: Int): Any? = when (val entry = cp.getOrNull(idx)) {
                is CpEntry.IntVal -> entry.value
                is CpEntry.FloatVal -> entry.value
                is CpEntry.LongVal -> entry.value
                is CpEntry.DoubleVal -> entry.value
                is CpEntry.StringRef -> utf8(entry.stringIndex).intern()
                else -> null
            }

            dis.readUnsignedShort() // access_flags
            val thisClass = className(dis.readUnsignedShort())?.intern() ?: "UnknownClass"
            val superClass = className(dis.readUnsignedShort())?.intern()

            val interfacesCount = dis.readUnsignedShort()
            val interfaces = ArrayList<String>(interfacesCount)
            repeat(interfacesCount) {
                className(dis.readUnsignedShort())?.let { interfaces.add(it) }
            }

            val fieldsCount = dis.readUnsignedShort()
            val fields = ArrayList<ParsedField>(fieldsCount)
            repeat(fieldsCount) {
                val flags = dis.readUnsignedShort()
                val name = utf8(dis.readUnsignedShort())
                val desc = utf8(dis.readUnsignedShort())
                val attrCount = dis.readUnsignedShort()
                var constVal: Any? = null
                repeat(attrCount) {
                    val attrName = utf8(dis.readUnsignedShort())
                    val len = dis.readInt()
                    if (attrName == "ConstantValue" && len == 2) {
                        constVal = constantVal(dis.readUnsignedShort())
                    } else {
                        dis.skipBytes(len)
                    }
                }
                fields.add(ParsedField(flags, name, desc, constVal))
            }

            val methodsCount = dis.readUnsignedShort()
            val methods = ArrayList<ParsedMethod>(methodsCount)
            repeat(methodsCount) {
                val flags = dis.readUnsignedShort()
                val name = utf8(dis.readUnsignedShort())
                val desc = utf8(dis.readUnsignedShort())
                val attrCount = dis.readUnsignedShort()
                var maxStack = 16
                var maxLocals = 16
                var bytecode: ByteArray? = null
                val handlers = ArrayList<ExceptionHandler>()

                repeat(attrCount) {
                    val attrName = utf8(dis.readUnsignedShort())
                    val attrLen = dis.readInt()
                    if (attrName == "Code" && attrLen >= 12) {
                        maxStack = dis.readUnsignedShort()
                        maxLocals = dis.readUnsignedShort()
                        val codeLen = dis.readInt()
                        val buf = ByteArray(codeLen)
                        dis.readFully(buf)
                        bytecode = buf

                        val exTableLen = dis.readUnsignedShort()
                        repeat(exTableLen) {
                            val startPc = dis.readUnsignedShort()
                            val endPc = dis.readUnsignedShort()
                            val handlerPc = dis.readUnsignedShort()
                            val catchTypeIdx = dis.readUnsignedShort()
                            val catchName = if (catchTypeIdx == 0) null else className(catchTypeIdx)
                            handlers.add(ExceptionHandler(startPc, endPc, handlerPc, catchName))
                        }

                        val subAttrCount = dis.readUnsignedShort()
                        repeat(subAttrCount) {
                            dis.readUnsignedShort()
                            val subLen = dis.readInt()
                            dis.skipBytes(subLen)
                        }
                    } else {
                        dis.skipBytes(attrLen)
                    }
                }
                methods.add(ParsedMethod(flags, name, desc, maxStack, maxLocals, bytecode, handlers))
            }

            ParsedClassFile(thisClass, superClass, interfaces, cp, fields, methods)
        }.getOrNull()
    }
}
