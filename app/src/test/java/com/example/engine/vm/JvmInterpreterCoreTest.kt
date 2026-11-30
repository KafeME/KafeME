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

        fun addMethod(flags: Int, name: String, desc: String, maxStack: Int, maxLocals: Int, code: ByteArray) {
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
                    writeInt(12 + code.size)
                    writeShort(maxStack)
                    writeShort(maxLocals)
                    writeInt(code.size)
                    write(code)
                    writeShort(0) // exception table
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
}
