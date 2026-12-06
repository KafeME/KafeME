package com.example.engine.vm

import com.example.engine.J2meFramebuffer
import com.example.engine.J2meKeyCode
import com.example.engine.RetroToneSynth
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests verifying the zero-boxing slab interpreter, flat inherited fields,
 * static field cells, mixed int/long/float/double calls, and flicker-free aborted-paint rollback.
 */
class JvmInterpreterCoreTest {

    @Test
    fun zeroBoxingArithmeticInheritedFieldsAndAbortedPaintRollback() {
        val jarFile = File.createTempFile("kafeme_vm_test_", ".jar")
        val rmsDir = File.createTempFile("kafeme_rms_", "").apply {
            delete()
            mkdirs()
        }
        try {
            writeSyntheticTestJar(jarFile)

            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir,
                probeMode = false
            )

            assertTrue("MIDlet should load and start cleanly", vm.loadAndStart("TestMidlet"))
            val canvas = vm.canvasObject
            assertTrue("Canvas should be instantiated", canvas != null)

            // 1. Verify initial paint committed a solid red frame (0xFFFF0000)
            assertTrue("First paint should have succeeded", vm.hasRenderedFrame())
            val genAfterFirstPaint = vm.currentFrameGeneration()
            assertTrue("Frame generation should advance after valid paint", genAfterFirstPaint >= 1L)

            val snap1 = J2meFramebuffer.createOffscreen(240, 320)
            vm.copyFrontBufferTo(snap1)
            assertEquals(0xFFFF0000.toInt(), snap1.pixels[0])

            // 2. Verify zero-boxing arithmetic, long/double param passing, static & inherited instance fields
            val computeRes = vm.invokeVirtual(canvas!!, "compute", "(IJF)I", arrayOf(canvas, 7, 100L, 2.5f))
            // Expected: baseField(10) + subField(5) + staticConst(20) + 7 + (100L / 4L = 25) + (int)(2.5f * 2f = 5) = 72
            assertEquals(72, computeRes)

            // 3. Dispatch keyPressed on Canvas: must NOT auto-request a spurious repaint
            vm.tickHost() // clear any boot serial work
            assertFalse("No pending repaint before key press", vm.hasPendingWork())
            vm.dispatchKeyPressed(J2meKeyCode.KEY_NUM5)
            assertFalse("Canvas keyPressed must NOT force out-of-cycle repaint", vm.hasPendingWork())

            // 4. Trigger paint #2 which clears the screen BLACK and then throws an exception mid-paint:
            //    frontBuffer MUST stay RED (zero black flicker) and frameGeneration MUST NOT increment!
            vm.serviceRepaintNow()
            assertEquals("Aborted paint must not advance frame generation", genAfterFirstPaint, vm.currentFrameGeneration())
            val snap2 = J2meFramebuffer.createOffscreen(240, 320)
            vm.copyFrontBufferTo(snap2)
            assertEquals("Front buffer must remain red on aborted paint (no black flash)", 0xFFFF0000.toInt(), snap2.pixels[0])
            assertEquals("Back buffer must roll back to red after aborted paint", 0xFFFF0000.toInt(), vm.backBuffer.pixels[0])

            vm.stopAll()
        } finally {
            jarFile.delete()
            rmsDir.deleteRecursively()
        }
    }

    /**
     * Builds a minimal valid J2ME JAR containing:
     * - BaseCanvas extends javax/microedition/lcdui/Canvas { int baseField; }
     * - TestCanvas extends BaseCanvas { int subField; int paintCount; static int BONUS = 20;
     *     void paint(Graphics g):
     *       if (paintCount == 0) { paintCount = 1; g.setColor(0xFF0000); g.fillRect(0, 0, 16, 16); }
     *       else { g.setColor(0x000000); g.fillRect(0, 0, 16, 16); throw new RuntimeException(); }
     *     int compute(int a, long b, float c): returns baseField + subField + BONUS + a + (int)(b/4L) + (int)(c*2f)
     *   }
     * - TestMidlet extends javax/microedition/midlet/MIDlet { startApp() sets Display current = new TestCanvas() }
     */
    private fun writeSyntheticTestJar(target: File) {
        ZipOutputStream(FileOutputStream(target)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zip.write("Manifest-Version: 1.0\nMIDlet-Name: VmTest\nMIDlet-1: VmTest, , TestMidlet\n".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("BaseCanvas.class"))
            zip.write(buildBaseCanvasClass())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("TestCanvas.class"))
            zip.write(buildTestCanvasClass())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("TestMidlet.class"))
            zip.write(buildTestMidletClass())
            zip.closeEntry()
        }
    }

    private class MiniClassBuilder(private val thisName: String, private val superName: String) {
        private val cpEntries = ArrayList<ByteArray>()
        private val fields = ArrayList<ByteArray>()
        private val methods = ArrayList<ByteArray>()

        private fun addCp(bytes: ByteArray, wide: Boolean = false): Int {
            cpEntries.add(bytes)
            val idx = cpEntries.size
            if (wide) cpEntries.add(ByteArray(0))
            return idx
        }

        fun utf8(s: String): Int = addCp(ByteArrayOutputStream().apply {
            DataOutputStream(this).apply { writeByte(1); writeUTF(s) }
        }.toByteArray())

        fun intConst(v: Int): Int = addCp(ByteArrayOutputStream().apply {
            DataOutputStream(this).apply { writeByte(3); writeInt(v) }
        }.toByteArray())

        fun longConst(v: Long): Int = addCp(ByteArrayOutputStream().apply {
            DataOutputStream(this).apply { writeByte(5); writeLong(v) }
        }.toByteArray(), wide = true)

        fun classRef(name: String): Int {
            val u = utf8(name)
            return addCp(ByteArrayOutputStream().apply {
                DataOutputStream(this).apply { writeByte(7); writeShort(u) }
            }.toByteArray())
        }

        fun nameAndType(name: String, desc: String): Int {
            val n = utf8(name)
            val d = utf8(desc)
            return addCp(ByteArrayOutputStream().apply {
                DataOutputStream(this).apply { writeByte(12); writeShort(n); writeShort(d) }
            }.toByteArray())
        }

        fun fieldRef(owner: String, name: String, desc: String): Int {
            val c = classRef(owner)
            val nt = nameAndType(name, desc)
            return addCp(ByteArrayOutputStream().apply {
                DataOutputStream(this).apply { writeByte(9); writeShort(c); writeShort(nt) }
            }.toByteArray())
        }

        fun methodRef(owner: String, name: String, desc: String): Int {
            val c = classRef(owner)
            val nt = nameAndType(name, desc)
            return addCp(ByteArrayOutputStream().apply {
                DataOutputStream(this).apply { writeByte(10); writeShort(c); writeShort(nt) }
            }.toByteArray())
        }

        fun addField(flags: Int, name: String, desc: String, constValIdx: Int? = null) {
            val n = utf8(name)
            val d = utf8(desc)
            val cvName = if (constValIdx != null) utf8("ConstantValue") else -1
            fields.add(ByteArrayOutputStream().apply {
                DataOutputStream(this).apply {
                    writeShort(flags)
                    writeShort(n)
                    writeShort(d)
                    if (constValIdx != null) {
                        writeShort(1)
                        writeShort(cvName)
                        writeInt(2)
                        writeShort(constValIdx)
                    } else {
                        writeShort(0)
                    }
                }
            }.toByteArray())
        }

        fun addMethod(
            flags: Int,
            name: String,
            desc: String,
            maxStack: Int,
            maxLocals: Int,
            code: ByteArray,
            exceptions: List<IntArray> = emptyList()
        ) {
            val n = utf8(name)
            val d = utf8(desc)
            val codeAttr = utf8("Code")
            methods.add(ByteArrayOutputStream().apply {
                DataOutputStream(this).apply {
                    writeShort(flags)
                    writeShort(n)
                    writeShort(d)
                    writeShort(1) // 1 attr: Code
                    writeShort(codeAttr)
                    writeInt(12 + code.size + exceptions.size * 8)
                    writeShort(maxStack)
                    writeShort(maxLocals)
                    writeInt(code.size)
                    write(code)
                    writeShort(exceptions.size) // exception table
                    for (ex in exceptions) {
                        writeShort(ex[0])
                        writeShort(ex[1])
                        writeShort(ex[2])
                        writeShort(ex[3])
                    }
                    writeShort(0) // sub-attrs
                }
            }.toByteArray())
        }

        fun build(): ByteArray {
            val thisIdx = classRef(thisName)
            val superIdx = classRef(superName)
            return ByteArrayOutputStream().apply {
                DataOutputStream(this).apply {
                    writeInt(0xCAFEBABE.toInt())
                    writeShort(0)
                    writeShort(49)
                    writeShort(cpEntries.size + 1)
                    for (e in cpEntries) {
                        if (e.isNotEmpty()) write(e)
                    }
                    writeShort(0x0021) // public super
                    writeShort(thisIdx)
                    writeShort(superIdx)
                    writeShort(0) // interfaces
                    writeShort(fields.size)
                    for (f in fields) write(f)
                    writeShort(methods.size)
                    for (m in methods) write(m)
                    writeShort(0) // class attrs
                }
            }.toByteArray()
        }
    }

    private fun buildBaseCanvasClass(): ByteArray {
        val b = MiniClassBuilder("BaseCanvas", "javax/microedition/lcdui/Canvas")
        val superInit = b.methodRef("javax/microedition/lcdui/Canvas", "<init>", "()V")
        val baseFieldRef = b.fieldRef("BaseCanvas", "baseField", "I")
        b.addField(0x0001, "baseField", "I")
        b.addMethod(
            0x0001, "<init>", "()V", 4, 2,
            byteArrayOf(
                0x2A, // aload_0
                0xB7.toByte(), (superInit ushr 8).toByte(), superInit.toByte(), // invokespecial Canvas.<init>
                0x2A, // aload_0
                0x10, 10, // bipush 10
                0xB5.toByte(), (baseFieldRef ushr 8).toByte(), baseFieldRef.toByte(), // putfield baseField
                0xB1.toByte() // return
            )
        )
        return b.build()
    }

    private fun buildTestCanvasClass(): ByteArray {
        val b = MiniClassBuilder("TestCanvas", "BaseCanvas")
        val superInit = b.methodRef("BaseCanvas", "<init>", "()V")
        val baseFieldRef = b.fieldRef("TestCanvas", "baseField", "I")
        val subFieldRef = b.fieldRef("TestCanvas", "subField", "I")
        val paintCountRef = b.fieldRef("TestCanvas", "paintCount", "I")
        val bonusConst = b.intConst(20)
        val bonusRef = b.fieldRef("TestCanvas", "BONUS", "I")
        val redConst = b.intConst(0xFF0000)
        val fourLong = b.longConst(4L)
        val setColorRef = b.methodRef("javax/microedition/lcdui/Graphics", "setColor", "(I)V")
        val fillRectRef = b.methodRef("javax/microedition/lcdui/Graphics", "fillRect", "(IIII)V")
        val runtimeExClass = b.classRef("java/lang/RuntimeException")

        b.addField(0x0001, "subField", "I")
        b.addField(0x0001, "paintCount", "I")
        b.addField(0x0019, "BONUS", "I", bonusConst)

        // <init>()V
        b.addMethod(
            0x0001, "<init>", "()V", 4, 2,
            byteArrayOf(
                0x2A,
                0xB7.toByte(), (superInit ushr 8).toByte(), superInit.toByte(),
                0x2A, 0x08, // iconst_5
                0xB5.toByte(), (subFieldRef ushr 8).toByte(), subFieldRef.toByte(),
                0xB1.toByte()
            )
        )

        // paint(Graphics g)V
        // pc 0: aload_0 (1)
        // pc 1: getfield paintCount (3)
        // pc 4: ifne +27 -> pc 31 (3)
        // pc 7: aload_0, iconst_1, putfield paintCount (5) -> pc 12
        // pc 12: aload_1, ldc_w redConst, invokevirtual setColor (7) -> pc 19
        // pc 19: aload_1, iconst_0, iconst_0, bipush 16, bipush 16, invokevirtual fillRect (10) -> pc 29
        // pc 29: return (1) -> pc 30
        // pc 30: nop (1) -> pc 31
        // pc 31: aload_1, iconst_0, invokevirtual setColor (5) -> pc 36
        // pc 36: aload_1, iconst_0, iconst_0, bipush 16, bipush 16, invokevirtual fillRect (10) -> pc 46
        // pc 46: new RuntimeException, athrow (4)
        b.addMethod(
            0x0001, "paint", "(Ljavax/microedition/lcdui/Graphics;)V", 8, 3,
            byteArrayOf(
                0x2A,
                0xB4.toByte(), (paintCountRef ushr 8).toByte(), paintCountRef.toByte(),
                0x9A.toByte(), 0x00, 27, // ifne -> pc 31
                0x2A, 0x04,
                0xB5.toByte(), (paintCountRef ushr 8).toByte(), paintCountRef.toByte(),
                0x2B,
                0x13, (redConst ushr 8).toByte(), redConst.toByte(),
                0xB6.toByte(), (setColorRef ushr 8).toByte(), setColorRef.toByte(),
                0x2B, 0x03, 0x03, 0x10, 16, 0x10, 16,
                0xB6.toByte(), (fillRectRef ushr 8).toByte(), fillRectRef.toByte(),
                0xB1.toByte(),
                0x00,
                // else (pc 31): paint black then throw!
                0x2B, 0x03,
                0xB6.toByte(), (setColorRef ushr 8).toByte(), setColorRef.toByte(),
                0x2B, 0x03, 0x03, 0x10, 16, 0x10, 16,
                0xB6.toByte(), (fillRectRef ushr 8).toByte(), fillRectRef.toByte(),
                0xBB.toByte(), (runtimeExClass ushr 8).toByte(), runtimeExClass.toByte(),
                0xBF.toByte() // athrow
            )
        )

        // compute(int a [local 1], long b [locals 2..3], float c [local 4])I
        b.addMethod(
            0x0001, "compute", "(IJF)I", 8, 6,
            byteArrayOf(
                0x2A, 0xB4.toByte(), (baseFieldRef ushr 8).toByte(), baseFieldRef.toByte(), // 10
                0x2A, 0xB4.toByte(), (subFieldRef ushr 8).toByte(), subFieldRef.toByte(), // 5
                0x60, // iadd -> 15
                0xB2.toByte(), (bonusRef ushr 8).toByte(), bonusRef.toByte(), // 20
                0x60, // iadd -> 35
                0x1B, // iload_1 (a = 7)
                0x60, // iadd -> 42
                0x20, // lload_2 (b = 100L)
                0x14, (fourLong ushr 8).toByte(), fourLong.toByte(), // ldc2_w 4L
                0x6D, // ldiv -> 25L
                0x88.toByte(), // l2i -> 25
                0x60, // iadd -> 67
                0x17, 4, // fload 4 (c = 2.5f)
                0x0D, // fconst_2
                0x6A, // fmul -> 5.0f
                0x8B.toByte(), // f2i -> 5
                0x60, // iadd -> 72
                0xAC.toByte() // ireturn
            )
        )

        return b.build()
    }

    private fun buildTestMidletClass(): ByteArray {
        val b = MiniClassBuilder("TestMidlet", "javax/microedition/midlet/MIDlet")
        val superInit = b.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
        val testCanvasClass = b.classRef("TestCanvas")
        val testCanvasInit = b.methodRef("TestCanvas", "<init>", "()V")
        val getDisplayRef = b.methodRef("javax/microedition/lcdui/Display", "getDisplay", "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;")
        val setCurrentRef = b.methodRef("javax/microedition/lcdui/Display", "setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V")

        b.addMethod(
            0x0001, "<init>", "()V", 2, 1,
            byteArrayOf(
                0x2A,
                0xB7.toByte(), (superInit ushr 8).toByte(), superInit.toByte(),
                0xB1.toByte()
            )
        )

        b.addMethod(
            0x0001, "startApp", "()V", 6, 2,
            byteArrayOf(
                0x2A,
                0xB8.toByte(), (getDisplayRef ushr 8).toByte(), getDisplayRef.toByte(),
                0xBB.toByte(), (testCanvasClass ushr 8).toByte(), testCanvasClass.toByte(),
                0x59, // dup
                0xB7.toByte(), (testCanvasInit ushr 8).toByte(), testCanvasInit.toByte(),
                0xB6.toByte(), (setCurrentRef ushr 8).toByte(), setCurrentRef.toByte(),
                0xB1.toByte()
            )
        )

        return b.build()
    }

    @Test
    fun superinstructionsLeafInliningAndIterativeFramesWithExceptionUnwinding() {
        val jarFile = File.createTempFile("kafeme_opt_test_", ".jar")
        val rmsDir = File.createTempFile("kafeme_opt_rms_", "").apply {
            delete()
            mkdirs()
        }
        try {
            val engineBytes = buildOptEngineClass()
            ZipOutputStream(FileOutputStream(jarFile)).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zip.write("Manifest-Version: 1.0\nMIDlet-Name: OptTest\nMIDlet-1: OptTest, , OptMidlet\n".toByteArray())
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("OptMidlet.class"))
                zip.write(buildOptMidletClass())
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("OptEngine.class"))
                zip.write(engineBytes)
                zip.closeEntry()
            }

            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir,
                probeMode = false
            )
            assertTrue(vm.loadAndStart("OptMidlet"))

            val engineCls = ClassFileParser.parse(engineBytes)!!
            val engine = vm.instantiateClass("OptEngine")!!

            // 1. Verify leaf method IR classification & runtime inlining
            val irNoop = BytecodeIrCompiler.compile(engineCls, engineCls.methods.first { it.name == "noop" })!!
            assertEquals(LeafKind.EMPTY_VOID, irNoop.leafKind)
            val irConst = BytecodeIrCompiler.compile(engineCls, engineCls.methods.first { it.name == "const42" })!!
            assertEquals(LeafKind.CONST_INT, irConst.leafKind)
            val irGetter = BytecodeIrCompiler.compile(
                engineCls,
                engineCls.methods.first { it.name == "getVal" },
                resolveFieldSlot = { FieldSlot(0, VmTypeKind.INT, true) }
            )!!
            assertEquals(LeafKind.GET_THIS_PRIM, irGetter.leafKind)
            val irSetter = BytecodeIrCompiler.compile(
                engineCls,
                engineCls.methods.first { it.name == "setVal" },
                resolveFieldSlot = { FieldSlot(0, VmTypeKind.INT, true) }
            )!!
            assertEquals(LeafKind.PUT_THIS_PRIM, irSetter.leafKind)

            val leafRes = vm.invokeVirtual(engine, "testLeaves", "()I", arrayOf(engine))
            // setVal(99) -> noop() -> getVal() + const42() = 99 + 42 = 141
            assertEquals(141, leafRes)

            // 2. Verify unsigned byte reads, fixed-point shifts/masks/math, and fused array stores
            val localBytes = byteArrayOf(0xFE.toByte(), 0x80.toByte(), 0x7F.toByte())
            val outInts = IntArray(4)
            val outShorts = ShortArray(4)
            val outBytes = ByteArray(4)
            val superRes = vm.invokeVirtual(
                engine,
                "testSuperOps",
                "([B[I[S[B)I",
                arrayOf(engine, localBytes, outInts, outShorts, outBytes)
            )
            // localBytes[0] & 0xFF = 254
            // fieldBytes[1] & 0xFF = 200 (0xC8)
            // staticBytes[0] & 0xFF = 240 (0xF0)
            // fixed-point: ((254 << 4) >> 2) & 0xFF = (4064 >> 2) & 0xFF = 1016 & 0xFF = 248
            // diff = 254 - 200 = 54, prod = 54 * 240 = 12960
            // returns 248 + 12960 = 13208
            assertEquals(13208, superRes)
            assertEquals(248, outInts[1])
            assertEquals(54.toShort(), outShorts[2])
            assertEquals(0xC8.toByte(), outBytes[3])

            // 3. Verify iterative call-frame stack: recursion + 80-deep chain
            val fact10 = vm.invokeVirtual(engine, "fact", "(I)I", arrayOf(engine, 10))
            assertEquals(3628800, fact10)
            val deepSum = vm.invokeVirtual(engine, "sumTo", "(I)I", arrayOf(engine, 80))
            assertEquals(3240, deepSum)

            // 4. Verify exception unwinding across 3 iterative call frames (outerCatch -> midCall -> innerThrow)
            val caught = vm.invokeVirtual(engine, "outerCatch", "(I)I", arrayOf(engine, 77))
            // outerCatch preserves its local `x = 77` across iterative call + unwind and adds 1000 in catch!
            assertEquals(1077, caught)

            vm.stopAll()
        } finally {
            jarFile.delete()
            rmsDir.deleteRecursively()
        }
    }

    @Test
    fun nokiaDirectGraphicsLutDecodes4444And565Accurately() {
        val jarFile = File.createTempFile("kafeme_lut_test_", ".jar")
        val rmsDir = File.createTempFile("kafeme_lut_rms_", "").apply {
            delete()
            mkdirs()
        }
        try {
            writeSyntheticTestJar(jarFile)
            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(jarFile, 240, 320, synth, rmsDir)
            val bridge = MidpNativeBridge(vm, rmsDir)
            val fb = J2meFramebuffer.createOffscreen(16, 16)
            fb.clear(0xFF000000.toInt())

            // ARGB4444 with transparency:
            // 0x0FFF -> alpha=0 (transparent, destination remains black)
            // 0xFF00 -> opaque red (0xFFFF0000)
            // 0xF0F0 -> opaque green (0xFF00FF00)
            // 0xF00F -> opaque blue (0xFF0000FF)
            val px4444 = shortArrayOf(0x0FFF.toShort(), 0xFF00.toShort(), 0xF0F0.toShort(), 0xF00F.toShort())
            bridge.drawNokiaShortPixels(fb, px4444, true, 0, 2, 0, 0, 2, 2, 0, 4444)
            assertEquals(0xFF000000.toInt(), fb.pixels[0])
            assertEquals(0xFFFF0000.toInt(), fb.pixels[1])
            assertEquals(0xFF00FF00.toInt(), fb.pixels[16])
            assertEquals(0xFF0000FF.toInt(), fb.pixels[17])

            // RGB565 with stride > width: pure white (0xFFFF) and pure red (0xF800)
            val px565 = shortArrayOf(
                0xFFFF.toShort(), 0xF800.toShort(), 0x0000, // row 0 (stride 3, width 2)
                0x07E0.toShort(), 0x001F.toShort(), 0x0000  // row 1
            )
            bridge.drawNokiaShortPixels(fb, px565, false, 0, 3, 4, 0, 2, 2, 0, 565)
            assertEquals(0xFFFFFFFF.toInt(), fb.pixels[4])
            assertEquals(0xFFFF0000.toInt(), fb.pixels[5])
            assertEquals(0xFF00FF00.toInt(), fb.pixels[16 + 4])
            assertEquals(0xFF0000FF.toInt(), fb.pixels[16 + 5])

            vm.stopAll()
        } finally {
            jarFile.delete()
            rmsDir.deleteRecursively()
        }
    }

    private fun buildOptMidletClass(): ByteArray {
        val b = MiniClassBuilder("OptMidlet", "javax/microedition/midlet/MIDlet")
        val superInit = b.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
        b.addMethod(0x0001, "<init>", "()V", 2, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInit ushr 8).toByte(), superInit.toByte(), 0xB1.toByte()))
        b.addMethod(0x0001, "startApp", "()V", 1, 1, byteArrayOf(0xB1.toByte()))
        return b.build()
    }

    private fun buildOptEngineClass(): ByteArray {
        val b = MiniClassBuilder("OptEngine", "java/lang/Object")
        val objInit = b.methodRef("java/lang/Object", "<init>", "()V")
        val valField = b.fieldRef("OptEngine", "val", "I")
        val fBytesField = b.fieldRef("OptEngine", "fBytes", "[B")
        val sBytesField = b.fieldRef("OptEngine", "sBytes", "[B")
        val noopRef = b.methodRef("OptEngine", "noop", "()V")
        val const42Ref = b.methodRef("OptEngine", "const42", "()I")
        val getValRef = b.methodRef("OptEngine", "getVal", "()I")
        val setValRef = b.methodRef("OptEngine", "setVal", "(I)V")
        val factRef = b.methodRef("OptEngine", "fact", "(I)I")
        val sumToRef = b.methodRef("OptEngine", "sumTo", "(I)I")
        val midCallRef = b.methodRef("OptEngine", "midCall", "(I)I")
        val innerThrowRef = b.methodRef("OptEngine", "innerThrow", "(I)I")
        val rtExClass = b.classRef("java/lang/RuntimeException")
        val rtExInit = b.methodRef("java/lang/RuntimeException", "<init>", "()V")

        b.addField(0x0001, "val", "I")
        b.addField(0x0001, "fBytes", "[B")
        b.addField(0x0009, "sBytes", "[B") // public static

        // <clinit>: sBytes = new byte[] { 0xF0 }
        b.addMethod(
            0x0008, "<clinit>", "()V", 4, 0,
            byteArrayOf(
                0x04, 0xBC.toByte(), 8, // newarray byte[1]
                0x59, 0x03, 0x10, 0xF0.toByte(), 0x54, // dup, iconst_0, bipush -16, bastore
                0xB3.toByte(), (sBytesField ushr 8).toByte(), sBytesField.toByte(),
                0xB1.toByte()
            )
        )

        // <init>: super(); fBytes = new byte[] { 0, 0xC8 }
        b.addMethod(
            0x0001, "<init>", "()V", 4, 1,
            byteArrayOf(
                0x2A, 0xB7.toByte(), (objInit ushr 8).toByte(), objInit.toByte(),
                0x2A, 0x05, 0xBC.toByte(), 8, // newarray byte[2]
                0x59, 0x04, 0x10, 0xC8.toByte(), 0x54, // dup, iconst_1, bipush -56 (0xC8), bastore
                0xB5.toByte(), (fBytesField ushr 8).toByte(), fBytesField.toByte(),
                0xB1.toByte()
            )
        )

        // Leaf methods
        b.addMethod(0x0001, "noop", "()V", 1, 1, byteArrayOf(0xB1.toByte()))
        b.addMethod(0x0001, "const42", "()I", 1, 1, byteArrayOf(0x10, 42, 0xAC.toByte()))
        b.addMethod(0x0001, "getVal", "()I", 1, 1, byteArrayOf(0x2A, 0xB4.toByte(), (valField ushr 8).toByte(), valField.toByte(), 0xAC.toByte()))
        b.addMethod(0x0001, "setVal", "(I)V", 2, 2, byteArrayOf(0x2A, 0x1B, 0xB5.toByte(), (valField ushr 8).toByte(), valField.toByte(), 0xB1.toByte()))

        // testLeaves(): setVal(99); noop(); return getVal() + const42();
        b.addMethod(
            0x0001, "testLeaves", "()I", 4, 1,
            byteArrayOf(
                0x2A, 0x10, 99, 0xB6.toByte(), (setValRef ushr 8).toByte(), setValRef.toByte(),
                0x2A, 0xB6.toByte(), (noopRef ushr 8).toByte(), noopRef.toByte(),
                0x2A, 0xB6.toByte(), (getValRef ushr 8).toByte(), getValRef.toByte(),
                0x2A, 0xB6.toByte(), (const42Ref ushr 8).toByte(), const42Ref.toByte(),
                0x60, 0xAC.toByte()
            )
        )

        // testSuperOps(byte[] localBytes [1], int[] outI [2], short[] outS [3], byte[] outB [4])I
        // local 5 = idx0 (0), local 6 = idx1 (1), local 7 = a, local 8 = b, local 9 = c, local 10 = fp, local 11 = diff, local 12 = idx2 (2), local 13 = idx3 (3)
        val superCode = ByteArrayOutputStream().apply {
            // idx0 = 0, idx1 = 1, idx2 = 2, idx3 = 3
            write(0x03); write(0x36); write(5) // istore 5 = 0
            write(0x04); write(0x36); write(6) // istore 6 = 1
            write(0x05); write(0x36); write(12) // istore 12 = 2
            write(0x06); write(0x36); write(13) // istore 13 = 3
            // a = localBytes[idx0] & 0xFF (ALOAD_ILOAD_BALOAD_U8)
            write(0x2B); write(0x15); write(5); write(0x33); write(0x11); write(0x00); write(0xFF); write(0x7E)
            write(0x36); write(7)
            // b = this.fBytes[idx1] & 0xFF (Q_ALOAD0_GETFIELD_ILOAD_BALOAD_U8)
            write(0x2A); write(0xB4); write(fBytesField ushr 8); write(fBytesField and 0xFF)
            write(0x15); write(6); write(0x33); write(0x11); write(0x00); write(0xFF); write(0x7E)
            write(0x36); write(8)
            // c = sBytes[idx0] & 0xFF (Q_GETSTATIC_ILOAD_BALOAD_U8)
            write(0xB2); write(sBytesField ushr 8); write(sBytesField and 0xFF)
            write(0x15); write(5); write(0x33); write(0x11); write(0x00); write(0xFF); write(0x7E)
            write(0x36); write(9)
            // fp = ((a << 4) >> 2) & 0xFF (ILOAD_CONST_ISHL, ILOAD_CONST_ISHR, ILOAD_CONST_IAND)
            write(0x15); write(7); write(0x07); write(0x78) // a << 4
            write(0x36); write(10)
            write(0x15); write(10); write(0x05); write(0x7A) // fp >> 2
            write(0x36); write(10)
            write(0x15); write(10); write(0x11); write(0x00); write(0xFF); write(0x7E) // fp & 0xFF
            write(0x36); write(10)
            // diff = a - b (ILOAD_ILOAD_ISUB)
            write(0x15); write(7); write(0x15); write(8); write(0x64)
            write(0x36); write(11)
            // outI[idx1] = fp (ALOAD_ILOAD_ILOAD_IASTORE)
            write(0x2C); write(0x15); write(6); write(0x15); write(10); write(0x4F)
            // outS[idx2] = diff (ALOAD_ILOAD_ILOAD_SASTORE)
            write(0x2D); write(0x15); write(12); write(0x15); write(11); write(0x56)
            // outB[idx3] = b (ALOAD_ILOAD_ILOAD_BASTORE)
            write(0x19); write(4); write(0x15); write(13); write(0x15); write(8); write(0x54)
            // return fp + (diff * c) (ILOAD_ILOAD_IMUL)
            write(0x15); write(10)
            write(0x15); write(11); write(0x15); write(9); write(0x68)
            write(0x60)
            write(0xAC)
        }.toByteArray()
        b.addMethod(0x0001, "testSuperOps", "([B[I[S[B)I", 6, 14, superCode)

        // fact(int n): if (n <= 1) return 1; return n * fact(n - 1);
        b.addMethod(
            0x0001, "fact", "(I)I", 4, 2,
            byteArrayOf(
                0x1B, 0x04, 0xA3.toByte(), 0x00, 0x05, // iload_1, iconst_1, if_icmpgt +5 (pc 7)
                0x04, 0xAC.toByte(), // pc 5..6: iconst_1, ireturn
                0x1B, 0x2A, 0x1B, 0x04, 0x64, // pc 7..11: iload_1, aload_0, iload_1, iconst_1, isub
                0xB6.toByte(), (factRef ushr 8).toByte(), factRef.toByte(), // pc 12..14
                0x68, 0xAC.toByte() // pc 15..16: imul, ireturn
            )
        )

        // sumTo(int n): if (n <= 0) return 0; return n + sumTo(n - 1);
        b.addMethod(
            0x0001, "sumTo", "(I)I", 4, 2,
            byteArrayOf(
                0x1B, 0x9D.toByte(), 0x00, 0x05, // iload_1, ifgt +5 (pc 6)
                0x03, 0xAC.toByte(), // pc 4..5: iconst_0, ireturn
                0x1B, 0x2A, 0x1B, 0x04, 0x64, // pc 6..10
                0xB6.toByte(), (sumToRef ushr 8).toByte(), sumToRef.toByte(), // pc 11..13
                0x60, 0xAC.toByte() // pc 14..15: iadd, ireturn
            )
        )

        // innerThrow(int x): throw new RuntimeException();
        b.addMethod(
            0x0001, "innerThrow", "(I)I", 3, 2,
            byteArrayOf(
                0xBB.toByte(), (rtExClass ushr 8).toByte(), rtExClass.toByte(),
                0x59,
                0xB7.toByte(), (rtExInit ushr 8).toByte(), rtExInit.toByte(),
                0xBF.toByte()
            )
        )

        // midCall(int x): return innerThrow(x + 1);
        b.addMethod(
            0x0001, "midCall", "(I)I", 4, 2,
            byteArrayOf(
                0x2A, 0x1B, 0x04, 0x60,
                0xB6.toByte(), (innerThrowRef ushr 8).toByte(), innerThrowRef.toByte(),
                0xAC.toByte()
            )
        )

        // outerCatch(int x): try { return midCall(x); } catch (RuntimeException e) { return x + 1000; }
        // pc 0..5: aload_0, iload_1, invokevirtual midCall, ireturn
        // pc 6..13: astore_2, iload_1, sipush 1000, iadd, ireturn
        b.addMethod(
            0x0001, "outerCatch", "(I)I", 4, 3,
            byteArrayOf(
                0x2A, 0x1B,
                0xB6.toByte(), (midCallRef ushr 8).toByte(), midCallRef.toByte(),
                0xAC.toByte(),
                0x4D, // pc 6: astore_2
                0x1B, // pc 7: iload_1 (must still be 77!)
                0x11, 0x03, 0xE8.toByte(), // pc 8..10: sipush 1000
                0x60, // pc 11: iadd
                0xAC.toByte() // pc 12: ireturn
            ),
            exceptions = listOf(intArrayOf(0, 6, 6, rtExClass))
        )

        return b.build()
    }
}
