package com.example.engine.vm

/**
 * Pure-Kotlin AOT/Lazy Bytecode-to-Wordcode IR compiler with basic-block-safe superinstruction
 * fusion (zero dynamic code loading; 100% Google Play Policy compliant).
 *
 * Transforms each JVM method's variable-length `ByteArray` bytecode ONCE on first execution into
 * fixed-stride parallel primitive arrays with:
 * - Pre-resolved branch target instruction pointers (no runtime big-endian byte decoding)
 * - Pre-resolved constant pool `ResolvedMember` / `String` / `SwitchTable` references at `objs[ip]`
 * - Normalized local-variable opcodes for a compact ART jump table
 * - 18 fused superinstructions targeting hot Gameloft / J2ME inner-loop patterns
 */
internal object IrOp {
    // Normalized / pre-decoded standard opcodes (0xD0..0xE4 are fused superinstructions)
    const val PUSH_INT = 0xD0
    const val PUSH_FLOAT = 0xD1
    const val PUSH_REF = 0xD2
    const val PUSH_LONG = 0xD3
    const val PUSH_DOUBLE = 0xD4
    const val ALOAD0_GETFIELD = 0xD5
    const val ALOAD_ILOAD_IALOAD = 0xD6
    const val ALOAD_ILOAD_BALOAD = 0xD7
    const val ALOAD_ILOAD_SALOAD = 0xD8
    const val GETSTATIC_ILOAD_IALOAD = 0xD9
    const val GETSTATIC_ILOAD_BALOAD = 0xDA
    const val ILOAD_ILOAD_IF_ICMP = 0xDB
    const val ILOAD_CONST_IF_ICMP = 0xDC
    const val IINC_GOTO = 0xDD
    const val CONST_ISTORE = 0xDE
    const val ILOAD_CONST_IADD = 0xDF
    const val ILOAD_ILOAD_IADD = 0xE0
    const val ALOAD0_ILOAD_PUTFIELD = 0xE1
    const val ILOAD_IF_ZERO = 0xE2
    const val ILOAD_ISTORE = 0xE3
    const val ALOAD_ILOAD_AALOAD = 0xE4
    const val GETSTATIC_ILOAD_SALOAD = 0xE5
    const val GETSTATIC_ILOAD_AALOAD = 0xE6
    const val ILOAD_CONST_ISUB = 0xE7
    const val ILOAD_CONST_IMUL = 0xE8
    const val IINC_ILOAD_ILOAD_IF_ICMP = 0xE9
    const val ALOAD0_GETFIELD_ILOAD_IALOAD = 0xEA
    const val ALOAD0_GETFIELD_ILOAD_BALOAD = 0xEB
    const val ALOAD0_GETFIELD_ILOAD_SALOAD = 0xEC

    // Comparison sub-kinds packed into upper 16 bits for fused branches
    const val CMP_EQ = 0
    const val CMP_NE = 1
    const val CMP_LT = 2
    const val CMP_GE = 3
    const val CMP_GT = 4
    const val CMP_LE = 5
}

internal class IrTableSwitch(
    val defaultIp: Int,
    val low: Int,
    val high: Int,
    val targets: IntArray
)

internal class IrLookupSwitch(
    val defaultIp: Int,
    val keys: IntArray,
    val targets: IntArray
)

internal class CompiledMethodIr(
    val ops: ByteArray,
    val argA: IntArray,
    val argB: IntArray,
    val argC: IntArray,
    val objs: Array<Any?>,
    val longConsts: LongArray,
    val exStartIp: IntArray,
    val exEndIp: IntArray,
    val exHandlerIp: IntArray,
    val exCatchType: Array<String?>,
    val hasCat2StackOps: Boolean
) {
    val length: Int get() = ops.size
}

internal object BytecodeIrCompiler {

    private class RawInst(
        val pc: Int,
        var op: Int,
        var argA: Int = 0,
        var argB: Int = 0,
        var argC: Int = 0,
        var obj: Any? = null,
        var branchTargetPc: Int = -1,
        var switchRaw: RawSwitch? = null,
        var longVal: Long = 0L,
        var hasLong: Boolean = false
    )

    private class RawSwitch(
        val isTable: Boolean,
        val defaultPc: Int,
        val low: Int,
        val high: Int,
        val keys: IntArray,
        val targetPcs: IntArray
    )

    fun compile(cls: ParsedClassFile, method: ParsedMethod): CompiledMethodIr? {
        val code = method.code ?: return null
        val codeLen = code.size
        if (codeLen == 0) return null

        val resolvedMembers = cls.resolvedMembers
        val resolvedClassNames = cls.resolvedClassNames
        val resolvedLdcs = cls.resolvedLdcs
        val resolvedLdcKinds = cls.resolvedLdcKinds

        val rawList = ArrayList<RawInst>((codeLen / 2).coerceAtLeast(8))
        val pcToRawIdx = IntArray(codeLen + 1) { -1 }
        val isTarget = BooleanArray(codeLen + 1)
        var hasJsr = false
        var hasCat2StackOps = false

        // Mark exception handler boundaries as basic-block targets so fusion never crosses them
        for (h in method.exceptionHandlers) {
            if (h.startPc in 0..codeLen) isTarget[h.startPc] = true
            if (h.endPc in 0..codeLen) isTarget[h.endPc] = true
            if (h.handlerPc in 0..codeLen) isTarget[h.handlerPc] = true
        }

        // Pass 1: Decode variable-length JVM bytecode into normalized RawInst list
        var pc = 0
        while (pc < codeLen) {
            pcToRawIdx[pc] = rawList.size
            val op = code[pc].toInt() and 0xFF
            var nextPc = pc + 1
            val inst = when (op) {
                0x00 -> RawInst(pc, 0x00) // nop
                0x01 -> RawInst(pc, 0x01) // aconst_null
                0x02 -> RawInst(pc, IrOp.PUSH_INT, argA = -1)
                0x03 -> RawInst(pc, IrOp.PUSH_INT, argA = 0)
                0x04 -> RawInst(pc, IrOp.PUSH_INT, argA = 1)
                0x05 -> RawInst(pc, IrOp.PUSH_INT, argA = 2)
                0x06 -> RawInst(pc, IrOp.PUSH_INT, argA = 3)
                0x07 -> RawInst(pc, IrOp.PUSH_INT, argA = 4)
                0x08 -> RawInst(pc, IrOp.PUSH_INT, argA = 5)
                0x09 -> RawInst(pc, IrOp.PUSH_LONG, longVal = 0L, hasLong = true)
                0x0A -> RawInst(pc, IrOp.PUSH_LONG, longVal = 1L, hasLong = true)
                0x0B -> RawInst(pc, IrOp.PUSH_FLOAT, argA = java.lang.Float.floatToRawIntBits(0f))
                0x0C -> RawInst(pc, IrOp.PUSH_FLOAT, argA = java.lang.Float.floatToRawIntBits(1f))
                0x0D -> RawInst(pc, IrOp.PUSH_FLOAT, argA = java.lang.Float.floatToRawIntBits(2f))
                0x0E -> RawInst(pc, IrOp.PUSH_DOUBLE, longVal = java.lang.Double.doubleToRawLongBits(0.0), hasLong = true)
                0x0F -> RawInst(pc, IrOp.PUSH_DOUBLE, longVal = java.lang.Double.doubleToRawLongBits(1.0), hasLong = true)
                0x10 -> { // bipush
                    nextPc = pc + 2
                    RawInst(pc, IrOp.PUSH_INT, argA = code[pc + 1].toInt())
                }
                0x11 -> { // sipush
                    nextPc = pc + 3
                    RawInst(pc, IrOp.PUSH_INT, argA = readS2(code, pc + 1))
                }
                0x12, 0x13, 0x14 -> { // ldc / ldc_w / ldc2_w
                    val idx = if (op == 0x12) {
                        nextPc = pc + 2
                        code[pc + 1].toInt() and 0xFF
                    } else {
                        nextPc = pc + 3
                        readU2(code, pc + 1)
                    }
                    if (idx < resolvedLdcs.size) {
                        val k = resolvedLdcKinds[idx]
                        val v = resolvedLdcs[idx]
                        when (k) {
                            VmTypeKind.INT -> RawInst(pc, IrOp.PUSH_INT, argA = (v as? Int) ?: 0)
                            VmTypeKind.FLOAT -> RawInst(pc, IrOp.PUSH_FLOAT, argA = java.lang.Float.floatToRawIntBits((v as? Float) ?: 0f))
                            VmTypeKind.LONG -> RawInst(pc, IrOp.PUSH_LONG, longVal = (v as? Long) ?: 0L, hasLong = true)
                            VmTypeKind.DOUBLE -> RawInst(pc, IrOp.PUSH_DOUBLE, longVal = java.lang.Double.doubleToRawLongBits((v as? Double) ?: 0.0), hasLong = true)
                            else -> RawInst(pc, IrOp.PUSH_REF, obj = v)
                        }
                    } else {
                        RawInst(pc, IrOp.PUSH_INT, argA = 0)
                    }
                }
                // Local loads -> normalized to 0x15..0x19 with argA = slot
                0x15, 0x16, 0x17, 0x18, 0x19 -> {
                    nextPc = pc + 2
                    RawInst(pc, op, argA = code[pc + 1].toInt() and 0xFF)
                }
                0x1A, 0x1B, 0x1C, 0x1D -> RawInst(pc, 0x15, argA = op - 0x1A)
                0x1E, 0x1F, 0x20, 0x21 -> RawInst(pc, 0x16, argA = op - 0x1E)
                0x22, 0x23, 0x24, 0x25 -> RawInst(pc, 0x17, argA = op - 0x22)
                0x26, 0x27, 0x28, 0x29 -> RawInst(pc, 0x18, argA = op - 0x26)
                0x2A, 0x2B, 0x2C, 0x2D -> RawInst(pc, 0x19, argA = op - 0x2A)

                // Local stores -> normalized to 0x36..0x3A with argA = slot
                0x36, 0x37, 0x38, 0x39, 0x3A -> {
                    nextPc = pc + 2
                    RawInst(pc, op, argA = code[pc + 1].toInt() and 0xFF)
                }
                0x3B, 0x3C, 0x3D, 0x3E -> RawInst(pc, 0x36, argA = op - 0x3B)
                0x3F, 0x40, 0x41, 0x42 -> RawInst(pc, 0x37, argA = op - 0x3F)
                0x43, 0x44, 0x45, 0x46 -> RawInst(pc, 0x38, argA = op - 0x43)
                0x47, 0x48, 0x49, 0x4A -> RawInst(pc, 0x39, argA = op - 0x47)
                0x4B, 0x4C, 0x4D, 0x4E -> RawInst(pc, 0x3A, argA = op - 0x4B)

                // Stack ops that inspect Cat2 type tags
                0x58, 0x5B, 0x5C, 0x5D, 0x5E -> {
                    hasCat2StackOps = true
                    RawInst(pc, op)
                }

                // iinc
                0x84 -> {
                    nextPc = pc + 3
                    RawInst(pc, 0x84, argA = code[pc + 1].toInt() and 0xFF, argB = code[pc + 2].toInt())
                }

                // 2-byte offset branches
                in 0x99..0xA7, 0xC6, 0xC7 -> {
                    nextPc = pc + 3
                    val target = pc + readS2(code, pc + 1)
                    if (target in 0..codeLen) isTarget[target] = true
                    RawInst(pc, op, branchTargetPc = target)
                }
                // goto_w
                0xC8 -> {
                    nextPc = pc + 5
                    val target = pc + readS4(code, pc + 1)
                    if (target in 0..codeLen) isTarget[target] = true
                    RawInst(pc, 0xA7, branchTargetPc = target)
                }
                // jsr / jsr_w
                0xA8, 0xC9 -> {
                    hasJsr = true
                    nextPc = if (op == 0xA8) pc + 3 else pc + 5
                    val target = pc + if (op == 0xA8) readS2(code, pc + 1) else readS4(code, pc + 1)
                    if (target in 0..codeLen) isTarget[target] = true
                    if (nextPc in 0..codeLen) isTarget[nextPc] = true
                    RawInst(pc, 0xA8, argB = nextPc, branchTargetPc = target)
                }
                // ret
                0xA9 -> {
                    hasJsr = true
                    nextPc = pc + 2
                    RawInst(pc, 0xA9, argA = code[pc + 1].toInt() and 0xFF)
                }
                // tableswitch
                0xAA -> {
                    val pad = (4 - ((pc + 1) and 3)) and 3
                    val base = pc + 1 + pad
                    val defPc = pc + readS4(code, base)
                    val low = readS4(code, base + 4)
                    val high = readS4(code, base + 8)
                    val count = (high - low + 1).coerceAtLeast(0)
                    val targets = IntArray(count)
                    if (defPc in 0..codeLen) isTarget[defPc] = true
                    for (i in 0 until count) {
                        val t = pc + readS4(code, base + 12 + i * 4)
                        targets[i] = t
                        if (t in 0..codeLen) isTarget[t] = true
                    }
                    nextPc = base + 12 + count * 4
                    RawInst(pc, 0xAA, switchRaw = RawSwitch(true, defPc, low, high, EMPTY_INT_ARRAY, targets))
                }
                // lookupswitch
                0xAB -> {
                    val pad = (4 - ((pc + 1) and 3)) and 3
                    val base = pc + 1 + pad
                    val defPc = pc + readS4(code, base)
                    val npairs = readS4(code, base + 4).coerceAtLeast(0)
                    val keys = IntArray(npairs)
                    val targets = IntArray(npairs)
                    if (defPc in 0..codeLen) isTarget[defPc] = true
                    for (i in 0 until npairs) {
                        keys[i] = readS4(code, base + 8 + i * 8)
                        val t = pc + readS4(code, base + 12 + i * 8)
                        targets[i] = t
                        if (t in 0..codeLen) isTarget[t] = true
                    }
                    nextPc = base + 8 + npairs * 8
                    RawInst(pc, 0xAB, switchRaw = RawSwitch(false, defPc, 0, 0, keys, targets))
                }
                // Field & Method refs
                0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8 -> {
                    nextPc = pc + 3
                    val idx = readU2(code, pc + 1)
                    val m = if (idx < resolvedMembers.size) resolvedMembers[idx] else null
                    RawInst(pc, op, obj = m)
                }
                0xB9 -> { // invokeinterface
                    nextPc = pc + 5
                    val idx = readU2(code, pc + 1)
                    val m = if (idx < resolvedMembers.size) resolvedMembers[idx] else null
                    RawInst(pc, 0xB9, obj = m)
                }
                // new / anewarray / checkcast / instanceof
                0xBB, 0xBD, 0xC0, 0xC1 -> {
                    nextPc = pc + 3
                    val idx = readU2(code, pc + 1)
                    val clsName = if (idx < resolvedClassNames.size) resolvedClassNames[idx] else null
                    RawInst(pc, op, obj = clsName)
                }
                0xBC -> { // newarray
                    nextPc = pc + 2
                    RawInst(pc, 0xBC, argA = code[pc + 1].toInt() and 0xFF)
                }
                0xC4 -> { // wide
                    val subOp = code[pc + 1].toInt() and 0xFF
                    val slot = readU2(code, pc + 2)
                    if (subOp == 0x84) {
                        nextPc = pc + 6
                        RawInst(pc, 0x84, argA = slot, argB = readS2(code, pc + 4))
                    } else {
                        nextPc = pc + 4
                        if (subOp == 0xA9) hasJsr = true
                        RawInst(pc, subOp, argA = slot)
                    }
                }
                0xC5 -> { // multianewarray
                    nextPc = pc + 4
                    val idx = readU2(code, pc + 1)
                    val clsName = if (idx < resolvedClassNames.size) resolvedClassNames[idx] else null
                    RawInst(pc, 0xC5, argA = code[pc + 3].toInt() and 0xFF, obj = clsName)
                }
                else -> RawInst(pc, op)
            }
            rawList.add(inst)
            pc = nextPc
        }
        pcToRawIdx[codeLen] = rawList.size

        // Pass 2: Basic-block-safe peephole superinstruction fusion (skipped only if method uses jsr/ret)
        val rawCount = rawList.size
        val fused = ArrayList<RawInst>(rawCount)
        val rawToFused = IntArray(rawCount + 1)
        var i = 0
        while (i < rawCount) {
            rawToFused[i] = fused.size
            val a = rawList[i]
            if (!hasJsr) {
                val has1 = i + 1 < rawCount && !isTarget[rawList[i + 1].pc]
                val has2 = has1 && i + 2 < rawCount && !isTarget[rawList[i + 2].pc]

                val has3 = has2 && i + 3 < rawCount && !isTarget[rawList[i + 3].pc]

                // 4-instruction fusions first (hot for-loop footers & this.arr[i] indexing)
                if (has3) {
                    val b = rawList[i + 1]
                    val c = rawList[i + 2]
                    val d = rawList[i + 3]

                    // iinc v, delta + iload v + iload limit + if_icmp*
                    if (a.op == 0x84 && b.op == 0x15 && c.op == 0x15 && d.op in 0x9F..0xA4 &&
                        a.argA == b.argA && a.argA <= 0xFFFF && c.argA <= 0xFFFF && a.argB in -128..127
                    ) {
                        val cmpKind = d.op - 0x9F
                        fused.add(
                            RawInst(
                                pc = a.pc,
                                op = IrOp.IINC_ILOAD_ILOAD_IF_ICMP,
                                argA = (cmpKind shl 16) or a.argA,
                                argB = ((a.argB and 0xFF) shl 16) or c.argA,
                                branchTargetPc = d.branchTargetPc
                            )
                        )
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        rawToFused[i + 3] = fused.size - 1
                        i += 4
                        continue
                    }

                    // aload_0 + getfield + iload y + iaload/baload/saload
                    if (a.op == 0x19 && a.argA == 0 && b.op == 0xB4 && c.op == 0x15 &&
                        (d.op == 0x2E || d.op == 0x33 || d.op == 0x35)
                    ) {
                        val fOp = when (d.op) {
                            0x2E -> IrOp.ALOAD0_GETFIELD_ILOAD_IALOAD
                            0x33 -> IrOp.ALOAD0_GETFIELD_ILOAD_BALOAD
                            else -> IrOp.ALOAD0_GETFIELD_ILOAD_SALOAD
                        }
                        fused.add(RawInst(a.pc, fOp, argB = c.argA, obj = b.obj))
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        rawToFused[i + 3] = fused.size - 1
                        i += 4
                        continue
                    }
                }

                // 3-instruction fusions
                if (has2) {
                    val b = rawList[i + 1]
                    val c = rawList[i + 2]

                    // aload x + iload y + iaload/baload/saload/aaload
                    if (a.op == 0x19 && b.op == 0x15 &&
                        (c.op == 0x2E || c.op == 0x33 || c.op == 0x35 || c.op == 0x32)
                    ) {
                        val fOp = when (c.op) {
                            0x2E -> IrOp.ALOAD_ILOAD_IALOAD
                            0x33 -> IrOp.ALOAD_ILOAD_BALOAD
                            0x35 -> IrOp.ALOAD_ILOAD_SALOAD
                            else -> IrOp.ALOAD_ILOAD_AALOAD
                        }
                        fused.add(RawInst(a.pc, fOp, argA = a.argA, argB = b.argA))
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }

                    // getstatic + iload y + iaload/baload/saload/aaload
                    if (a.op == 0xB2 && b.op == 0x15 &&
                        (c.op == 0x2E || c.op == 0x33 || c.op == 0x35 || c.op == 0x32)
                    ) {
                        val fOp = when (c.op) {
                            0x2E -> IrOp.GETSTATIC_ILOAD_IALOAD
                            0x33 -> IrOp.GETSTATIC_ILOAD_BALOAD
                            0x35 -> IrOp.GETSTATIC_ILOAD_SALOAD
                            else -> IrOp.GETSTATIC_ILOAD_AALOAD
                        }
                        fused.add(RawInst(a.pc, fOp, argB = b.argA, obj = a.obj))
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }

                    // iload x + iload y + if_icmp*
                    if (a.op == 0x15 && b.op == 0x15 && c.op in 0x9F..0xA4 && b.argA <= 0xFFFF) {
                        val cmpKind = c.op - 0x9F
                        fused.add(
                            RawInst(
                                pc = a.pc,
                                op = IrOp.ILOAD_ILOAD_IF_ICMP,
                                argA = a.argA,
                                argB = (cmpKind shl 16) or b.argA,
                                branchTargetPc = c.branchTargetPc
                            )
                        )
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }

                    // iload x + push_int c + if_icmp*
                    if (a.op == 0x15 && b.op == IrOp.PUSH_INT && c.op in 0x9F..0xA4 && a.argA <= 0xFFFF) {
                        val cmpKind = c.op - 0x9F
                        fused.add(
                            RawInst(
                                pc = a.pc,
                                op = IrOp.ILOAD_CONST_IF_ICMP,
                                argA = (cmpKind shl 16) or a.argA,
                                argB = b.argA,
                                branchTargetPc = c.branchTargetPc
                            )
                        )
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }

                    // iload x + push_int c + iadd / isub / imul
                    if (a.op == 0x15 && b.op == IrOp.PUSH_INT && (c.op == 0x60 || c.op == 0x64 || c.op == 0x68)) {
                        val fOp = when (c.op) {
                            0x60 -> IrOp.ILOAD_CONST_IADD
                            0x64 -> IrOp.ILOAD_CONST_ISUB
                            else -> IrOp.ILOAD_CONST_IMUL
                        }
                        fused.add(RawInst(a.pc, fOp, argA = a.argA, argB = b.argA))
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }

                    // iload x + iload y + iadd
                    if (a.op == 0x15 && b.op == 0x15 && c.op == 0x60) {
                        fused.add(RawInst(a.pc, IrOp.ILOAD_ILOAD_IADD, argA = a.argA, argB = b.argA))
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }

                    // aload_0 + iload x + putfield
                    if (a.op == 0x19 && a.argA == 0 && b.op == 0x15 && c.op == 0xB5) {
                        fused.add(RawInst(a.pc, IrOp.ALOAD0_ILOAD_PUTFIELD, argA = b.argA, obj = c.obj))
                        rawToFused[i + 1] = fused.size - 1
                        rawToFused[i + 2] = fused.size - 1
                        i += 3
                        continue
                    }
                }

                // 2-instruction fusions
                if (has1) {
                    val b = rawList[i + 1]

                    // aload_0 + getfield
                    if (a.op == 0x19 && a.argA == 0 && b.op == 0xB4) {
                        fused.add(RawInst(a.pc, IrOp.ALOAD0_GETFIELD, obj = b.obj))
                        rawToFused[i + 1] = fused.size - 1
                        i += 2
                        continue
                    }

                    // iinc + goto
                    if (a.op == 0x84 && b.op == 0xA7) {
                        fused.add(
                            RawInst(
                                pc = a.pc,
                                op = IrOp.IINC_GOTO,
                                argA = a.argA,
                                argB = a.argB,
                                branchTargetPc = b.branchTargetPc
                            )
                        )
                        rawToFused[i + 1] = fused.size - 1
                        i += 2
                        continue
                    }

                    // push_int + istore
                    if (a.op == IrOp.PUSH_INT && b.op == 0x36) {
                        fused.add(RawInst(a.pc, IrOp.CONST_ISTORE, argA = b.argA, argB = a.argA))
                        rawToFused[i + 1] = fused.size - 1
                        i += 2
                        continue
                    }

                    // iload + ifeq/ifne/iflt/ifge/ifgt/ifle
                    if (a.op == 0x15 && b.op in 0x99..0x9E && a.argA <= 0xFFFF) {
                        val cmpKind = b.op - 0x99
                        fused.add(
                            RawInst(
                                pc = a.pc,
                                op = IrOp.ILOAD_IF_ZERO,
                                argA = (cmpKind shl 16) or a.argA,
                                branchTargetPc = b.branchTargetPc
                            )
                        )
                        rawToFused[i + 1] = fused.size - 1
                        i += 2
                        continue
                    }

                    // iload + istore
                    if (a.op == 0x15 && b.op == 0x36) {
                        fused.add(RawInst(a.pc, IrOp.ILOAD_ISTORE, argA = a.argA, argB = b.argA))
                        rawToFused[i + 1] = fused.size - 1
                        i += 2
                        continue
                    }
                }
            }

            fused.add(a)
            i++
        }
        rawToFused[rawCount] = fused.size

        fun pcToIp(targetPc: Int): Int {
            if (targetPc < 0) return fused.size
            if (targetPc >= codeLen) return fused.size
            val rIdx = pcToRawIdx[targetPc]
            if (rIdx >= 0) return rawToFused[rIdx]
            // Fallback for rare unaligned exception endPc: find first valid PC >= targetPc
            for (p in targetPc until codeLen) {
                val ri = pcToRawIdx[p]
                if (ri >= 0) return rawToFused[ri]
            }
            return fused.size
        }

        // Pass 3: Pack flat primitive arrays with resolved IP targets & trailing RETURN sentinel
        val n = fused.size
        val ops = ByteArray(n + 1)
        val argA = IntArray(n + 1)
        val argB = IntArray(n + 1)
        val argC = IntArray(n + 1)
        val objs = arrayOfNulls<Any>(n + 1)
        ops[n] = 0xB1.toByte() // Synthetic RETURN sentinel eliminates per-instruction pc bounds check!
        val longList = ArrayList<Long>()

        for (ip in 0 until n) {
            val inst = fused[ip]
            ops[ip] = inst.op.toByte()
            argA[ip] = inst.argA
            argB[ip] = inst.argB
            argC[ip] = inst.argC
            objs[ip] = inst.obj

            if (inst.hasLong) {
                val lIdx = longList.size
                longList.add(inst.longVal)
                argA[ip] = lIdx
            }

            if (inst.branchTargetPc >= 0) {
                val targetIp = pcToIp(inst.branchTargetPc)
                when (inst.op) {
                    IrOp.ILOAD_ILOAD_IF_ICMP,
                    IrOp.ILOAD_CONST_IF_ICMP,
                    IrOp.IINC_GOTO,
                    IrOp.ILOAD_IF_ZERO,
                    IrOp.IINC_ILOAD_ILOAD_IF_ICMP -> argC[ip] = targetIp
                    0xA8 -> { // jsr: argA = targetIp, argB = returnIp
                        argA[ip] = targetIp
                        argB[ip] = pcToIp(inst.argB)
                    }
                    else -> argA[ip] = targetIp
                }
            }

            val sw = inst.switchRaw
            if (sw != null) {
                val defIp = pcToIp(sw.defaultPc)
                val targetIps = IntArray(sw.targetPcs.size) { k -> pcToIp(sw.targetPcs[k]) }
                objs[ip] = if (sw.isTable) {
                    IrTableSwitch(defIp, sw.low, sw.high, targetIps)
                } else {
                    IrLookupSwitch(defIp, sw.keys, targetIps)
                }
            }
        }

        // Resolve exception handler ranges into IP space
        val handlers = method.exceptionHandlers
        val exCount = handlers.size
        val exStartIp = IntArray(exCount)
        val exEndIp = IntArray(exCount)
        val exHandlerIp = IntArray(exCount)
        val exCatchType = arrayOfNulls<String>(exCount)
        for (hIdx in 0 until exCount) {
            val h = handlers[hIdx]
            exStartIp[hIdx] = pcToIp(h.startPc)
            exEndIp[hIdx] = pcToIp(h.endPc)
            exHandlerIp[hIdx] = pcToIp(h.handlerPc)
            exCatchType[hIdx] = h.catchType
        }

        return CompiledMethodIr(
            ops = ops,
            argA = argA,
            argB = argB,
            argC = argC,
            objs = objs,
            longConsts = if (longList.isEmpty()) EMPTY_LONG_ARRAY else longList.toLongArray(),
            exStartIp = exStartIp,
            exEndIp = exEndIp,
            exHandlerIp = exHandlerIp,
            exCatchType = exCatchType,
            hasCat2StackOps = hasCat2StackOps
        )
    }

    private fun readU2(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun readS2(code: ByteArray, offset: Int): Int =
        (code[offset].toInt() shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun readS4(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 24) or
            ((code[offset + 1].toInt() and 0xFF) shl 16) or
            ((code[offset + 2].toInt() and 0xFF) shl 8) or
            (code[offset + 3].toInt() and 0xFF)

    private val EMPTY_INT_ARRAY = IntArray(0)
    private val EMPTY_LONG_ARRAY = LongArray(0)
}
