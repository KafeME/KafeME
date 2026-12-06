package com.example.engine

import com.example.engine.vm.BytecodeIrCompiler
import com.example.engine.vm.ClassFileParser
import com.example.engine.vm.IrOp
import com.example.engine.vm.J2meEventQueue
import com.example.engine.vm.JvmInterpreter
import com.example.engine.vm.MidpNativeBridge
import com.example.engine.vm.VmGraphics
import com.example.engine.vm.VmMidpImage
import com.example.engine.vm.VmObject
import com.example.engine.vm.VmThrowable
import com.example.engine.vm.VmVideoControl
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Verifies KafeME's pure-Kotlin CLDC 1.1 / MIDP 2.0 JVM bytecode interpreter
 * using a genuine compiled-format 0xCAFEBABE MIDlet + Runnable Canvas inside a .jar archive.
 */
class JvmInterpreterTest {

    @Test
    fun runsMidletWithRunnableThreadAndKeyInputAndPaintsFramebuffer() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_vm_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val jarFile = File(tempDir, "SyntheticGame_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }

        try {
            buildSyntheticMidletJar(jarFile)

            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir
            )

            val started = vm.loadAndStart("TestMidlet")
            assertTrue("VM should load and start synthetic MIDlet", started)
            assertEquals("Should load both TestMidlet and TestCanvas", 2, vm.loadedClassCount)

            // Let the background Runnable thread execute at least a few ticks
            Thread.sleep(120)
            vm.tickHost()

            assertTrue("Canvas should have painted at least one frame", vm.hasRenderedFrame())

            val fbBefore = J2meFramebuffer(240, 320)
            vm.copyFrontBufferTo(fbBefore)

            // Background pixel (200, 200) should be 0xFF112233 before key press
            assertEquals(0xFF112233.toInt(), fbBefore.pixels[200 * 240 + 200])

            // Foreground red box (0xFFFF0000) should exist along y = 30
            var redCount = 0
            for (x in 0 until 240) {
                if (fbBefore.pixels[30 * 240 + x] == 0xFFFF0000.toInt()) redCount++
            }
            assertTrue("Expected red rectangle pixels drawn by bytecode paint()", redCount >= 20)

            // Press KEY_NUM5 (53) -> bytecode flips background color to 0x00FF88
            vm.dispatchKeyPressed(J2meKeyCode.KEY_NUM5)
            vm.serviceRepaintNow()

            val fbAfter = J2meFramebuffer(240, 320)
            vm.copyFrontBufferTo(fbAfter)
            assertEquals(0xFF00FF88.toInt(), fbAfter.pixels[200 * 240 + 200])

            vm.stopAll()
            Thread.sleep(60)
            assertEquals("All VM threads should stop cleanly", 0, vm.activeThreadCount())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun proGuardOverloadedFieldsAndGetClassResourceLoadingAndCallSeriallyWork() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_pg_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val jarFile = File(tempDir, "ProGuardGame_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }

        try {
            buildProGuardLoaderJar(jarFile)
            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir
            )

            assertTrue(vm.loadAndStart("a"))
            // Tick twice so Display.callSerially steps loader and repaints final color from /data.bin
            vm.tickHost()
            vm.tickHost()

            assertTrue(vm.hasRenderedFrame())
            val fb = J2meFramebuffer(240, 320)
            vm.copyFrontBufferTo(fb)
            // Byte from /data.bin (0x55) combined with int field a (0x22) -> color 0x220055 -> 0xFF220055
            assertEquals(0xFF220055.toInt(), fb.pixels[100 * 240 + 100])
            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun autoSaveRmsPersistsAcrossRestartsAndNotifyDestroyedExitsToLibrary() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_save_exit_${System.nanoTime()}").apply {
            mkdirs()
        }
        val jarFile = File(tempDir, "SaveExitMidlet_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }

        try {
            buildSaveAndExitMidletJar(jarFile)
            val synth = RetroToneSynth().apply { enabled = false }

            var exitTriggered = false
            var autoSaveCount = 0

            val vm1 = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir,
                onMidletExit = { exitTriggered = true },
                onAutoSaved = { autoSaveCount++ }
            )

            assertTrue(vm1.loadAndStart("SaveExitMidlet"))
            assertTrue("MIDlet.notifyDestroyed() should trigger host exit-to-library callback", exitTriggered)
            assertTrue("hasMidletExited() should be true after notifyDestroyed()", vm1.hasMidletExited())
            assertTrue("RMS write + exit should invoke auto-save callback", autoSaveCount >= 1)

            // Verify record file exists on disk inside rmsDir/GameSave/rec_1.bin with payload 0x42
            val savedRec = File(File(rmsDir, "GameSave"), "rec_1.bin")
            assertTrue("Auto-saved RMS record file must exist on disk", savedRec.exists())
            assertEquals(0x42.toByte(), savedRec.readBytes()[0])
            vm1.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun mmapiAudioPlayerDetectsMidiWritesCacheAndControlsVolume() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_audio_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val jarFile = File(tempDir, "AudioDummy_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }

        try {
            buildSyntheticMidletJar(jarFile)
            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir
            )

            // Minimal MIDI header bytes ("MThd" ...)
            val midiBytes = byteArrayOf(
                'M'.code.toByte(), 'T'.code.toByte(), 'h'.code.toByte(), 'd'.code.toByte(),
                0, 0, 0, 6, 0, 0, 0, 1, 0, 96
            )
            val player = vm.mediaManager.createStreamPlayer(midiBytes, null)
            assertEquals("audio/midi", player.contentType)
            assertEquals(100, player.state)

            player.realize()
            assertEquals(200, player.state)
            val cachedMidi = File(File(rmsDir, "_audio_cache"), "track_1.mid")
            assertTrue("Realized MIDI stream should be written to temp .mid file", cachedMidi.exists())
            assertEquals(midiBytes.size, cachedMidi.readBytes().size)

            player.volumeControl.player.setVolumeLevel(75)
            assertEquals(75, player.volumeLevel)
            player.setMuted(true)
            assertTrue(player.muted)
            player.setMuted(false)

            player.prefetch()
            assertEquals(300, player.state)
            player.start()
            assertEquals(400, player.state)
            player.stop()
            assertEquals(300, player.state)
            player.close()
            assertEquals(0, player.state)

            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun mmapiVideoPlayerDetects3gpExposesVideoControlAndSystemProperties() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_video_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val jarFile = File(tempDir, "VideoDummy_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }

        try {
            buildSyntheticMidletJar(jarFile)
            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(
                jarFile = jarFile,
                screenWidth = 240,
                screenHeight = 320,
                synth = synth,
                rmsRootDir = rmsDir
            )
            val bridge = MidpNativeBridge(vm, rmsDir)

            // ISO-BMFF 3GPP header: size(4) + "ftyp" + "3gp4"
            val videoBytes = byteArrayOf(
                0x00, 0x00, 0x00, 0x14,
                'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                '3'.code.toByte(), 'g'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(),
                0x00, 0x00, 0x02, 0x00,
                'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte()
            )
            val player = vm.mediaManager.createStreamPlayer(videoBytes, null)
            assertEquals("video/3gpp", player.contentType)
            assertTrue("3gp stream must be flagged as video player", player.isVideo)

            val vcObj = bridge.invokeNative(
                "javax/microedition/media/Player",
                "getControl",
                "(Ljava/lang/String;)Ljavax/microedition/media/Control;",
                arrayOf(player, "VideoControl"),
                false
            ).second
            assertTrue("getControl(\"VideoControl\") must return VmVideoControl", vcObj is VmVideoControl)
            val vc = vcObj as VmVideoControl

            bridge.invokeNative(
                "javax/microedition/media/control/VideoControl",
                "initDisplayMode",
                "(ILjava/lang/Object;)Ljava/lang/Object;",
                arrayOf(vc, 1, null),
                false
            )
            bridge.invokeNative(
                "javax/microedition/media/control/VideoControl",
                "setDisplayLocation",
                "(II)V",
                arrayOf(vc, 12, 24),
                false
            )
            bridge.invokeNative(
                "javax/microedition/media/control/VideoControl",
                "setDisplaySize",
                "(II)V",
                arrayOf(vc, 200, 150),
                false
            )
            bridge.invokeNative(
                "javax/microedition/media/control/VideoControl",
                "setVisible",
                "(Z)V",
                arrayOf(vc, 1),
                false
            )

            assertEquals(12, vc.displayX)
            assertEquals(24, vc.displayY)
            assertEquals(200, vc.effectiveDisplayWidth())
            assertEquals(150, vc.effectiveDisplayHeight())
            assertTrue(vc.visible)

            bridge.invokeNative(
                "javax/microedition/media/control/VideoControl",
                "setDisplayFullScreen",
                "(Z)V",
                arrayOf(vc, 1),
                false
            )
            assertEquals(240, vc.effectiveDisplayWidth())
            assertEquals(320, vc.effectiveDisplayHeight())

            // Verify MMAPI system properties & supported content types advertise video
            val mediaVer = bridge.invokeNative(
                "java/lang/System",
                "getProperty",
                "(Ljava/lang/String;)Ljava/lang/String;",
                arrayOf("microedition.media.version"),
                true
            ).second
            assertEquals("1.1", mediaVer)

            val videoEncodings = bridge.invokeNative(
                "java/lang/System",
                "getProperty",
                "(Ljava/lang/String;)Ljava/lang/String;",
                arrayOf("video.encodings"),
                true
            ).second as? String
            assertNotNull(videoEncodings)
            assertTrue(videoEncodings!!.contains("video/3gpp"))

            val types = bridge.invokeNative(
                "javax/microedition/media/Manager",
                "getSupportedContentTypes",
                "(Ljava/lang/String;)[Ljava/lang/String;",
                arrayOf(null),
                true
            ).second as Array<*>
            assertTrue(types.contains("video/3gpp"))
            assertTrue(types.contains("video/mp4"))

            // Verify built-in hierarchy checks for VideoControl & MIDP Canvas
            assertTrue(vm.isSubclassOf("javax/microedition/media/control/VideoControl", "javax/microedition/media/control/GUIControl"))
            assertTrue(vm.isSubclassOf("javax/microedition/media/control/VideoControl", "javax/microedition/media/Control"))
            assertTrue(vm.isSubclassOf("javax/microedition/lcdui/game/GameCanvas", "javax/microedition/lcdui/Displayable"))

            player.close()
            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun framebufferZeroAlphaFillRectAndFastBlitRegionBehaveAccurately() {
        val fb = J2meFramebuffer.createOffscreen(8, 8)
        fb.clear(0xFF112233.toInt())

        // Zero-alpha fillRect (e.g. DirectGraphics.setARGBColor(0x00000000) during cutscene fades)
        // must NOT overwrite existing pixels with opaque black.
        fb.fillRect(0, 0, 8, 8, 0x00000000)
        assertEquals(0xFF112233.toInt(), fb.pixels[0])
        assertEquals(0xFF112233.toInt(), fb.pixels[4 * 8 + 4])

        // Opaque 2x2 sprite blitted with srcOpaque = true (transform = 0)
        val sprite = intArrayOf(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(),
            0xFF0000FF.toInt(), 0xFFFFFF00.toInt()
        )
        fb.blitRegion(
            srcPixels = sprite, srcFullW = 2, srcFullH = 2,
            srcX = 0, srcY = 0, regionW = 2, regionH = 2,
            transform = 0, dstX = 1, dstY = 1,
            srcOpaque = true
        )
        assertEquals(0xFFFF0000.toInt(), fb.pixels[1 * 8 + 1])
        assertEquals(0xFF00FF00.toInt(), fb.pixels[1 * 8 + 2])
        assertEquals(0xFF0000FF.toInt(), fb.pixels[2 * 8 + 1])
        assertEquals(0xFFFFFF00.toInt(), fb.pixels[2 * 8 + 2])

        // Horizontally mirrored (transform = 2) at (4, 1)
        fb.blitRegion(
            srcPixels = sprite, srcFullW = 2, srcFullH = 2,
            srcX = 0, srcY = 0, regionW = 2, regionH = 2,
            transform = 2, dstX = 4, dstY = 1,
            srcOpaque = true
        )
        assertEquals(0xFF00FF00.toInt(), fb.pixels[1 * 8 + 4])
        assertEquals(0xFFFF0000.toInt(), fb.pixels[1 * 8 + 5])
        assertEquals(0xFFFFFF00.toInt(), fb.pixels[2 * 8 + 4])
        assertEquals(0xFF0000FF.toInt(), fb.pixels[2 * 8 + 5])
    }

    @Test
    fun nokiaTransformsImageGetGraphicsResetAndCldcBridgeMethodsWork() {
        // Nokia DirectGraphics combined manipulation bitmasks
        assertEquals(0, MidpNativeBridge.nokiaManipulationToTransform(0))
        assertEquals(2, MidpNativeBridge.nokiaManipulationToTransform(0x2000)) // FLIP_HORIZONTAL -> TRANS_MIRROR
        assertEquals(1, MidpNativeBridge.nokiaManipulationToTransform(0x4000)) // FLIP_VERTICAL -> TRANS_MIRROR_ROT180
        assertEquals(3, MidpNativeBridge.nokiaManipulationToTransform(0x2000 or 0x4000)) // both -> TRANS_ROT180
        assertEquals(6, MidpNativeBridge.nokiaManipulationToTransform(90)) // ROTATE_90 CCW -> TRANS_ROT270
        assertEquals(4, MidpNativeBridge.nokiaManipulationToTransform(0x2000 or 90)) // FLIP_H | 90 -> TRANS_MIRROR_ROT270
        assertEquals(7, MidpNativeBridge.nokiaManipulationToTransform(0x4000 or 90)) // FLIP_V | 90 -> TRANS_MIRROR_ROT90
        assertEquals(7, MidpNativeBridge.nokiaManipulationToTransform(0x2000 or 270)) // FLIP_H | 270 -> TRANS_MIRROR_ROT90

        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_cldc_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val jarFile = File(tempDir, "CldcDummy_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }
        try {
            buildSyntheticMidletJar(jarFile)
            val synth = RetroToneSynth().apply { enabled = false }
            val vm = JvmInterpreter(jarFile, 240, 320, synth, rmsDir)
            val bridge = MidpNativeBridge(vm, rmsDir)

            // Image.getGraphics() resets clip and translate on a reused mutable image
            val img = VmMidpImage.createMutable(32, 32)
            val g1 = bridge.invokeNative(
                "javax/microedition/lcdui/Image",
                "getGraphics",
                "()Ljavax/microedition/lcdui/Graphics;",
                arrayOf(img),
                false
            ).second as VmGraphics
            g1.fb.translate(10, 12)
            g1.fb.setClip(2, 2, 5, 5)
            val g2 = bridge.invokeNative(
                "javax/microedition/lcdui/Image",
                "getGraphics",
                "()Ljavax/microedition/lcdui/Graphics;",
                arrayOf(img),
                false
            ).second as VmGraphics
            assertEquals(0, g2.fb.translateX)
            assertEquals(0, g2.fb.translateY)
            assertEquals(32, g2.fb.clipW)
            assertEquals(32, g2.fb.clipH)

            // Integer.parseInt handles '+42' and throws VmThrowable(NumberFormatException) on invalid input
            assertEquals(
                42,
                bridge.invokeNative("java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", arrayOf("+42"), true).second
            )
            try {
                bridge.invokeNative("java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", arrayOf("not_a_number"), true)
                fail("Expected NumberFormatException VmThrowable")
            } catch (ex: VmThrowable) {
                assertEquals("java/lang/NumberFormatException", ex.vmObj.className)
            }

            // String.startsWith(prefix, offset), regionMatches, and intern
            assertEquals(
                1,
                bridge.invokeNative("java/lang/String", "startsWith", "(Ljava/lang/String;I)Z", arrayOf("assassin", "sass", 2), false).second
            )
            assertEquals(
                1,
                bridge.invokeNative(
                    "java/lang/String",
                    "regionMatches",
                    "(ZILjava/lang/String;II)Z",
                    arrayOf("HelloWorld", 1, 5, "world", 0, 5),
                    false
                ).second
            )
            val internedA = bridge.invokeNative("java/lang/String", "intern", "()Ljava/lang/String;", arrayOf(String("ac3".toCharArray())), false).second
            val internedB = bridge.invokeNative("java/lang/String", "intern", "()Ljava/lang/String;", arrayOf(String("ac3".toCharArray())), false).second
            assertSame(internedA, internedB)

            // Ensure non-mutable RGB image without alpha is marked opaque
            val opaqueImg = bridge.invokeNative(
                "javax/microedition/lcdui/Image",
                "createRGBImage",
                "([IIIZ)Ljavax/microedition/lcdui/Image;",
                arrayOf(intArrayOf(0x112233, 0x445566), 2, 1, 0),
                true
            ).second as VmMidpImage
            assertTrue(opaqueImg.isFullyOpaque)
            assertFalse(img.isFullyOpaque)

            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun bytecodeIrSuperinstructionsAndExceptionRangesExecuteAccurately() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_ir_test_${System.nanoTime()}").apply { mkdirs() }
        val jarFile = File(tempDir, "IrLoop.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }
        try {
            val cp = ConstantPoolBuilder()
            val clsRef = cp.classRef("IrBench")
            val superRef = cp.classRef("javax/microedition/midlet/MIDlet")
            val superInit = cp.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
            val oobCls = cp.classRef("java/lang/ArrayIndexOutOfBoundsException")
            val codeAttr = cp.utf8("Code")

            // sumLoop(int[] arr): local0=this, local1=arr, local2=sum, local3=i
            //   0: 0x03 (iconst_0); 1: 0x3D (istore_2)       -> CONST_ISTORE
            //   2: 0x03 (iconst_0); 3: 0x3E (istore_3)       -> CONST_ISTORE
            //   4: 0x1D (iload_3); 5: 0x08 (iconst_5); 6: 0xA2 +15 (if_icmpge -> 21) -> ILOAD_CONST_IF_ICMP
            //   9: 0x1C (iload_2)
            //  10: 0x2B (aload_1); 11: 0x1D (iload_3); 12: 0x2E (iaload) -> ALOAD_ILOAD_IALOAD
            //  13: 0x60 (iadd); 14: 0x3D (istore_2)
            //  15: 0x84 3 1 (iinc 3,+1); 18: 0xA7 -14 (goto -> 4)        -> IINC_GOTO
            //  21: 0x1C (iload_2); 22: 0xAC (ireturn)
            val sumCode = byteArrayOf(
                0x03, 0x3D,
                0x03, 0x3E,
                0x1D, 0x08, 0xA2.toByte(), 0x00, 0x0F,
                0x1C,
                0x2B, 0x1D, 0x2E,
                0x60, 0x3D,
                0x84.toByte(), 0x03, 0x01,
                0xA7.toByte(), 0xFF.toByte(), 0xF2.toByte(),
                0x1C, 0xAC.toByte()
            )

            // caughtOob(int[] arr): reads arr[99] inside try/catch(ArrayIndexOutOfBoundsException) -> returns 777
            val oobCode = byteArrayOf(
                0x2B, 0x10, 99, 0x2E, 0xAC.toByte(),
                0x57, 0x11, 0x03, 0x09, 0xAC.toByte()
            )

            val clsBytes = assembleClassFile(
                cp = cp,
                thisClass = clsRef,
                superClass = superRef,
                interfaces = emptyList(),
                methods = listOf(
                    MethodDef(
                        cp.utf8("<init>"), cp.utf8("()V"), codeAttr, 2, 1,
                        byteArrayOf(0x2A, 0xB7.toByte(), (superInit shr 8).toByte(), (superInit and 0xFF).toByte(), 0xB1.toByte())
                    ),
                    MethodDef(cp.utf8("startApp"), cp.utf8("()V"), codeAttr, 1, 1, byteArrayOf(0xB1.toByte())),
                    MethodDef(cp.utf8("sumLoop"), cp.utf8("([I)I"), codeAttr, 4, 4, sumCode),
                    MethodDef(
                        cp.utf8("caughtOob"), cp.utf8("([I)I"), codeAttr, 3, 2, oobCode,
                        exceptions = listOf(ExHandlerDef(0, 5, 5, oobCls))
                    )
                )
            )

            // Verify BytecodeIrCompiler fused all 4 loop superinstructions
            val parsed = ClassFileParser.parse(clsBytes)!!
            val sumMethod = parsed.methods.first { it.name == "sumLoop" }
            val compiled = BytecodeIrCompiler.compile(parsed, sumMethod)
            assertNotNull(compiled)
            val opsList = compiled!!.ops.map { it.toInt() and 0xFF }
            assertTrue("Expected CONST_ISTORE fusion", IrOp.CONST_ISTORE in opsList)
            assertTrue("Expected ILOAD_CONST_IF_ICMP fusion", IrOp.ILOAD_CONST_IF_ICMP in opsList)
            assertTrue("Expected ALOAD_ILOAD_IALOAD fusion", IrOp.ALOAD_ILOAD_IALOAD in opsList)
            assertTrue("Expected IINC_GOTO fusion", IrOp.IINC_GOTO in opsList)

            // Execute inside JvmInterpreter and verify exact results
            ZipOutputStream(FileOutputStream(jarFile)).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zos.write("Manifest-Version: 1.0\nMIDlet-Name: IrBench\nMIDlet-1: IrBench, , IrBench\n".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("IrBench.class"))
                zos.write(clsBytes)
                zos.closeEntry()
            }

            val vm = JvmInterpreter(jarFile, 240, 320, RetroToneSynth().apply { enabled = false }, rmsDir)
            assertTrue(vm.loadAndStart("IrBench"))
            val inst = vm.newVmObject("IrBench")
            val sumRes = vm.invokeVirtual(inst, "sumLoop", "([I)I", arrayOf(inst, intArrayOf(10, 20, 30, 40, 50)))
            assertEquals(150, sumRes)
            val oobRes = vm.invokeVirtual(inst, "caughtOob", "([I)I", arrayOf(inst, intArrayOf(1, 2)))
            assertEquals(777, oobRes)
            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun eventQueueSerializesKeysAutoRepeatsAndSynchronizesServiceRepaints() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_eq_test_${System.nanoTime()}").apply { mkdirs() }
        val jarFile = File(tempDir, "EqGame_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }
        try {
            buildSyntheticMidletJar(jarFile)
            val vm = JvmInterpreter(jarFile, 240, 320, RetroToneSynth().apply { enabled = false }, rmsDir)
            val eq = J2meEventQueue("KafeME-Test-EQ", vm)
            vm.attachEventQueue(eq)
            eq.start("TestMidlet")

            // Wait for EventQueue boot + initial paint
            val deadline = System.currentTimeMillis() + 1500L
            while (!vm.hasRenderedFrame() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertTrue("EventQueue should boot MIDlet and paint initial frame", vm.hasRenderedFrame())

            // Post key 53 via EventQueue and verify serviceRepaintsBarrier completes a fresh paint
            eq.postKeyPressed(53)
            Thread.sleep(60)
            val genBefore = vm.currentFrameGeneration()
            vm.requestRepaint()
            eq.serviceRepaintsBarrier()
            assertTrue("serviceRepaintsBarrier should advance frame generation", vm.currentFrameGeneration() > genBefore)

            val fb = J2meFramebuffer(240, 320)
            vm.copyFrontBufferTo(fb)
            assertEquals("Key 53 dispatched through EventQueue should switch background to 0xFF00FF88", 0xFF00FF88.toInt(), fb.pixels[0])

            eq.postKeyReleased(53)
            eq.stop()
            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun framebufferSoftwareFallbackDrawsRoundRectArcAndPolygon() {
        val fb = J2meFramebuffer.createOffscreen(64, 64)
        fb.clear(0xFF000000.toInt())

        fb.setColor(0x00FF00)
        fb.fillRoundRect(4, 4, 20, 16, 6, 6)
        assertEquals(0xFF00FF00.toInt(), fb.pixels[10 * 64 + 12])

        fb.setColor(0x0000FF)
        fb.fillArc(32, 4, 24, 24, 0, 360)
        assertEquals(0xFF0000FF.toInt(), fb.pixels[16 * 64 + 44])

        fb.setColor(0xFF0000)
        fb.fillPolygon(intArrayOf(10, 30, 20), 0, intArrayOf(40, 40, 58), 0, 3, 0xFFFF0000.toInt())
        assertEquals(0xFFFF0000.toInt(), fb.pixels[46 * 64 + 20])
    }

    @Test
    fun callSeriallyLoopNeverStarvesKeysAndGameCanvasLatchesShortTaps() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_serial_loop_${System.nanoTime()}").apply { mkdirs() }
        val jarFile = File(tempDir, "SerialLoop_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }
        try {
            // MIDlet whose callSerially(canvas) runs an infinite while(true) loop calling repaint()+serviceRepaints()+sleep(15)
            ZipOutputStream(FileOutputStream(jarFile)).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zos.write("Manifest-Version: 1.0\nMIDlet-Name: SerialLoop\nMIDlet-1: SerialLoop, , LoopMidlet\n".toByteArray())
                zos.closeEntry()

                val cpA = ConstantPoolBuilder()
                val clsA = cpA.classRef("LoopMidlet")
                val superA = cpA.classRef("javax/microedition/midlet/MIDlet")
                val clsB = cpA.classRef("LoopCanvas")
                val superInitA = cpA.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
                val initB = cpA.methodRef("LoopCanvas", "<init>", "()V")
                val getDisp = cpA.methodRef("javax/microedition/lcdui/Display", "getDisplay", "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;")
                val setCur = cpA.methodRef("javax/microedition/lcdui/Display", "setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V")
                val callSer = cpA.methodRef("javax/microedition/lcdui/Display", "callSerially", "(Ljava/lang/Runnable;)V")
                val codeA = cpA.utf8("Code")
                val startA = ByteArrayOutputStream().apply {
                    write(0xBB); write(clsB shr 8); write(clsB and 0xFF)
                    write(0x59)
                    write(0xB7); write(initB shr 8); write(initB and 0xFF)
                    write(0x4C)
                    write(0x2A); write(0xB8); write(getDisp shr 8); write(getDisp and 0xFF); write(0x4D)
                    write(0x2C); write(0x2B); write(0xB6); write(setCur shr 8); write(setCur and 0xFF)
                    write(0x2C); write(0x2B); write(0xB6); write(callSer shr 8); write(callSer and 0xFF)
                    write(0xB1)
                }.toByteArray()
                zos.putNextEntry(ZipEntry("LoopMidlet.class"))
                zos.write(
                    assembleClassFile(
                        cpA, clsA, superA, emptyList(),
                        listOf(
                            MethodDef(cpA.utf8("<init>"), cpA.utf8("()V"), codeA, 2, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInitA shr 8).toByte(), (superInitA and 0xFF).toByte(), 0xB1.toByte())),
                            MethodDef(cpA.utf8("startApp"), cpA.utf8("()V"), codeA, 4, 3, startA)
                        )
                    )
                )
                zos.closeEntry()

                val cpB = ConstantPoolBuilder()
                val thisB = cpB.classRef("LoopCanvas")
                val superB = cpB.classRef("javax/microedition/lcdui/Canvas")
                val runIf = cpB.classRef("java/lang/Runnable")
                val superInitB = cpB.methodRef("javax/microedition/lcdui/Canvas", "<init>", "()V")
                val pressedFld = cpB.fieldRef("LoopCanvas", "pressed", "I")
                val repaintRef = cpB.methodRef("LoopCanvas", "repaint", "()V")
                val serviceRef = cpB.methodRef("LoopCanvas", "serviceRepaints", "()V")
                val sleepRef = cpB.methodRef("java/lang/Thread", "sleep", "(J)V")
                val setColorRef = cpB.methodRef("javax/microedition/lcdui/Graphics", "setColor", "(I)V")
                val fillRectRef = cpB.methodRef("javax/microedition/lcdui/Graphics", "fillRect", "(IIII)V")
                val colIdle = cpB.intConst(0x112233)
                val colActive = cpB.intConst(0x22EE66)
                val codeB = cpB.utf8("Code")

                // run(): while (true) { this.repaint(); this.serviceRepaints(); Thread.sleep(10L); }
                val runB = ByteArrayOutputStream().apply {
                    // 0: aload_0; invokevirtual repaint (4 bytes)
                    write(0x2A); write(0xB6); write(repaintRef shr 8); write(repaintRef and 0xFF)
                    // 4: aload_0; invokevirtual serviceRepaints (4 bytes)
                    write(0x2A); write(0xB6); write(serviceRef shr 8); write(serviceRef and 0xFF)
                    // 8: bipush 10; i2l; invokestatic Thread.sleep (6 bytes)
                    write(0x10); write(10); write(0x85); write(0xB8); write(sleepRef shr 8); write(sleepRef and 0xFF)
                    // 14: goto -14 (back to 0)
                    write(0xA7); write(0xFF); write(0xF2)
                }.toByteArray()

                // keyPressed(int k): if (k == 53) this.pressed = 1;
                val keyB = ByteArrayOutputStream().apply {
                    write(0x1B); write(0x10); write(53) // iload_1, bipush 53
                    write(0xA0); write(0x00); write(0x08) // if_icmpne +8 -> pc=11 (return)
                    write(0x2A); write(0x04); write(0xB5); write(pressedFld shr 8); write(pressedFld and 0xFF)
                    write(0xB1)
                }.toByteArray()

                // paint(Graphics g): g.setColor(pressed == 0 ? 0x112233 : 0x22EE66); g.fillRect(0,0,240,320);
                val paintB = ByteArrayOutputStream().apply {
                    write(0x2B) // aload_1 (g)
                    write(0x2A); write(0xB4); write(pressedFld shr 8); write(pressedFld and 0xFF)
                    write(0x9A); write(0x00); write(0x09) // ifne -> active (+9 from pc=5 -> pc=14)
                    write(0x13); write(colIdle shr 8); write(colIdle and 0xFF)
                    write(0xA7); write(0x00); write(0x06) // goto +6 from pc=11 -> pc=17
                    write(0x13); write(colActive shr 8); write(colActive and 0xFF)
                    write(0xB6); write(setColorRef shr 8); write(setColorRef and 0xFF)
                    write(0x2B); write(0x03); write(0x03)
                    write(0x11); write(0x00); write(240)
                    write(0x11); write(0x01); write(0x40)
                    write(0xB6); write(fillRectRef shr 8); write(fillRectRef and 0xFF)
                    write(0xB1)
                }.toByteArray()

                zos.putNextEntry(ZipEntry("LoopCanvas.class"))
                zos.write(
                    assembleClassFile(
                        cpB, thisB, superB, listOf(runIf),
                        listOf(
                            MethodDef(cpB.utf8("<init>"), cpB.utf8("()V"), codeB, 2, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInitB shr 8).toByte(), (superInitB and 0xFF).toByte(), 0xB1.toByte())),
                            MethodDef(cpB.utf8("run"), cpB.utf8("()V"), codeB, 4, 1, runB),
                            MethodDef(cpB.utf8("keyPressed"), cpB.utf8("(I)V"), codeB, 3, 2, keyB),
                            MethodDef(cpB.utf8("paint"), cpB.utf8("(Ljavax/microedition/lcdui/Graphics;)V"), codeB, 6, 2, paintB)
                        ),
                        fields = listOf(FieldDef(cpB.utf8("pressed"), cpB.utf8("I")))
                    )
                )
                zos.closeEntry()
            }

            val vm = JvmInterpreter(jarFile, 240, 320, RetroToneSynth().apply { enabled = false }, rmsDir)
            val eq = J2meEventQueue("KafeME-SerialLoop-EQ", vm)
            vm.attachEventQueue(eq)
            eq.start("LoopMidlet")

            val deadline = System.currentTimeMillis() + 1500L
            while (!vm.hasRenderedFrame() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertTrue("LoopMidlet should render frames while callSerially loops", vm.hasRenderedFrame())

            // Short tap (press + immediate release): must be latched by getKeyStates() AND delivered to keyPressed()!
            eq.postKeyPressed(J2meKeyCode.KEY_NUM5)
            eq.postKeyReleased(J2meKeyCode.KEY_NUM5)
            val latchedStates = vm.getGameCanvasKeyStates()
            assertTrue("Short tap must be latched in GameCanvas.getKeyStates()", (latchedStates and (1 shl 8)) != 0)
            assertEquals("Latch should clear after getKeyStates() read when key is up", 0, vm.getGameCanvasKeyStates())

            // Wait for eventThread to deliver keyPressed(53) and repaint despite infinite callSerially loop
            val fb = J2meFramebuffer(240, 320)
            val keyDeadline = System.currentTimeMillis() + 1000L
            while (System.currentTimeMillis() < keyDeadline) {
                vm.copyFrontBufferTo(fb)
                if (fb.pixels[0] == 0xFF22EE66.toInt()) break
                Thread.sleep(20)
            }
            assertEquals("Infinite callSerially loop must NEVER starve keyPressed delivery", 0xFF22EE66.toInt(), fb.pixels[0])

            eq.stop()
            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun vmObjectStringConversionNeverLeaksKotlinVmObjectClassName() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "kafeme_vmstr_test_${System.nanoTime()}").apply { mkdirs() }
        val jarFile = File(tempDir, "StrDummy_240x320.jar")
        val rmsDir = File(tempDir, "rms").apply { mkdirs() }
        try {
            buildSyntheticMidletJar(jarFile)
            val vm = JvmInterpreter(jarFile, 240, 320, RetroToneSynth().apply { enabled = false }, rmsDir)
            val bridge = MidpNativeBridge(vm, rmsDir)

            // 1. VmObject wrapping java/lang/String created via new String(byte[], offset, len)
            val vmStr = VmObject("java/lang/String")
            bridge.invokeNative(
                "java/lang/String",
                "<init>",
                "([BII)V",
                arrayOf(vmStr, "MEET CECILE".toByteArray(Charsets.UTF_8), 0, 11),
                false
            )
            assertEquals("MEET CECILE", vmStr.toString())

            // 2. StringBuffer.append(String) with VmObject("java/lang/String")
            val sbObj = VmObject("java/lang/StringBuffer")
            bridge.invokeNative("java/lang/StringBuffer", "<init>", "()V", arrayOf(sbObj), false)
            bridge.invokeNative(
                "java/lang/StringBuffer",
                "append",
                "(Ljava/lang/String;)Ljava/lang/StringBuffer;",
                arrayOf(sbObj, vmStr),
                false
            )
            val built = bridge.invokeNative(
                "java/lang/StringBuffer",
                "toString",
                "()Ljava/lang/String;",
                arrayOf(sbObj),
                false
            ).second
            assertEquals("MEET CECILE", built)

            // 3. new String(StringBuffer)
            val strFromSb = VmObject("java/lang/String")
            bridge.invokeNative(
                "java/lang/String",
                "<init>",
                "(Ljava/lang/StringBuffer;)V",
                arrayOf(strFromSb, sbObj),
                false
            )
            assertEquals("MEET CECILE", strFromSb.getField("__str"))

            // 4. String.valueOf(Object) on VmObject("java/lang/String") and boxed Integer
            val valOfStr = bridge.invokeNative(
                "java/lang/String",
                "valueOf",
                "(Ljava/lang/Object;)Ljava/lang/String;",
                arrayOf(vmStr),
                true
            ).second
            assertEquals("MEET CECILE", valOfStr)

            val boxedInt = VmObject("java/lang/Integer").apply { setField("value", 250) }
            val valOfInt = bridge.invokeNative(
                "java/lang/String",
                "valueOf",
                "(Ljava/lang/Object;)Ljava/lang/String;",
                arrayOf(boxedInt),
                true
            ).second
            assertEquals("250", valOfInt)

            // 5. Generic VmObject.toString() uses Java class name rather than com.example.engine.vm.VmObject
            val customObj = VmObject("com/gameloft/Quest")
            assertFalse(customObj.toString().contains("VmObject", ignoreCase = true))
            assertTrue(customObj.toString().startsWith("com.gameloft.Quest@"))

            vm.stopAll()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /**
     * MIDlet whose startApp() writes byte[] { 0x42 } to RecordStore "GameSave",
     * closes the store, and immediately invokes this.notifyDestroyed() (simulating in-game Exit).
     */
    private fun buildSaveAndExitMidletJar(outFile: File) {
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zos.write("Manifest-Version: 1.0\nMIDlet-Name: SaveExit\nMIDlet-1: SaveExit, , SaveExitMidlet\n".toByteArray())
            zos.closeEntry()

            val cp = ConstantPoolBuilder()
            val clsRef = cp.classRef("SaveExitMidlet")
            val superRef = cp.classRef("javax/microedition/midlet/MIDlet")
            val superInit = cp.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
            val openRs = cp.methodRef("javax/microedition/rms/RecordStore", "openRecordStore", "(Ljava/lang/String;Z)Ljavax/microedition/rms/RecordStore;")
            val addRec = cp.methodRef("javax/microedition/rms/RecordStore", "addRecord", "([BII)I")
            val closeRs = cp.methodRef("javax/microedition/rms/RecordStore", "closeRecordStore", "()V")
            val notifyDestroyed = cp.methodRef("javax/microedition/midlet/MIDlet", "notifyDestroyed", "()V")
            val storeNameConst = cp.stringConst("GameSave")
            val codeAttr = cp.utf8("Code")

            val startCode = ByteArrayOutputStream().apply {
                // RecordStore rs = RecordStore.openRecordStore("GameSave", true);
                write(0x13); write(storeNameConst shr 8); write(storeNameConst and 0xFF)
                write(0x04) // iconst_1 (true)
                write(0xB8); write(openRs shr 8); write(openRs and 0xFF)
                write(0x4C) // astore_1 (rs)
                // byte[] b = new byte[1]; b[0] = 0x42;
                write(0x04); write(0xBC); write(8) // newarray byte[1]
                write(0x59); write(0x03); write(0x10); write(0x42); write(0x54) // dup, iconst_0, bipush 0x42, bastore
                write(0x4D) // astore_2 (b)
                // rs.addRecord(b, 0, 1);
                write(0x2B); write(0x2C); write(0x03); write(0x04)
                write(0xB6); write(addRec shr 8); write(addRec and 0xFF)
                write(0x57) // pop record id
                // rs.closeRecordStore();
                write(0x2B)
                write(0xB6); write(closeRs shr 8); write(closeRs and 0xFF)
                // this.notifyDestroyed();
                write(0x2A)
                write(0xB6); write(notifyDestroyed shr 8); write(notifyDestroyed and 0xFF)
                write(0xB1)
            }.toByteArray()

            zos.putNextEntry(ZipEntry("SaveExitMidlet.class"))
            zos.write(
                assembleClassFile(
                    cp = cp,
                    thisClass = clsRef,
                    superClass = superRef,
                    interfaces = emptyList(),
                    methods = listOf(
                        MethodDef(cp.utf8("<init>"), cp.utf8("()V"), codeAttr, 2, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInit shr 8).toByte(), (superInit and 0xFF).toByte(), 0xB1.toByte())),
                        MethodDef(cp.utf8("startApp"), cp.utf8("()V"), codeAttr, 6, 3, startCode)
                    )
                )
            )
            zos.closeEntry()
        }
    }

    /**
     * ProGuard-style JAR where Canvas class "b" declares BOTH:
     *   - int a;
     *   - byte[] a;
     * Loads "/data.bin" via this.getClass().getResourceAsStream("/data.bin") inside callSerially(),
     * stores loaded byte[0] (0x55) in byte[] a while keeping int a = 0x22 intact,
     * and fills screen with (this.a << 16) | (this.a[0] & 0xFF).
     */
    private fun buildProGuardLoaderJar(outFile: File) {
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zos.write("Manifest-Version: 1.0\nMIDlet-Name: PG\nMIDlet-1: PG, , a\n".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("data.bin"))
            zos.write(byteArrayOf(0x55.toByte(), 0x77.toByte()))
            zos.closeEntry()

            // Class "a" extends MIDlet: creates canvas "b", calls Display.setCurrent(b) & Display.callSerially(b)
            val cpA = ConstantPoolBuilder()
            val clsA = cpA.classRef("a")
            val superA = cpA.classRef("javax/microedition/midlet/MIDlet")
            val clsBRef = cpA.classRef("b")
            val superInitA = cpA.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
            val initB = cpA.methodRef("b", "<init>", "()V")
            val getDisp = cpA.methodRef("javax/microedition/lcdui/Display", "getDisplay", "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;")
            val setCur = cpA.methodRef("javax/microedition/lcdui/Display", "setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V")
            val callSer = cpA.methodRef("javax/microedition/lcdui/Display", "callSerially", "(Ljava/lang/Runnable;)V")
            val codeA = cpA.utf8("Code")

            val startA = ByteArrayOutputStream().apply {
                write(0xBB); write(clsBRef shr 8); write(clsBRef and 0xFF) // new b
                write(0x59) // dup
                write(0xB7); write(initB shr 8); write(initB and 0xFF)
                write(0x4C) // astore_1 (b)
                write(0x2A) // aload_0
                write(0xB8); write(getDisp shr 8); write(getDisp and 0xFF)
                write(0x4D) // astore_2 (display)
                write(0x2C); write(0x2B); write(0xB6); write(setCur shr 8); write(setCur and 0xFF)
                write(0x2C); write(0x2B); write(0xB6); write(callSer shr 8); write(callSer and 0xFF)
                write(0xB1)
            }.toByteArray()

            zos.putNextEntry(ZipEntry("a.class"))
            zos.write(
                assembleClassFile(
                    cp = cpA,
                    thisClass = clsA,
                    superClass = superA,
                    interfaces = emptyList(),
                    methods = listOf(
                        MethodDef(cpA.utf8("<init>"), cpA.utf8("()V"), codeA, 2, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInitA shr 8).toByte(), (superInitA and 0xFF).toByte(), 0xB1.toByte())),
                        MethodDef(cpA.utf8("startApp"), cpA.utf8("()V"), codeA, 4, 3, startA)
                    )
                )
            )
            zos.closeEntry()

            // Class "b" extends Canvas implements Runnable with overloaded fields `int a` and `byte[] a`
            val cpB = ConstantPoolBuilder()
            val clsB = cpB.classRef("b")
            val superB = cpB.classRef("javax/microedition/lcdui/Canvas")
            val runIface = cpB.classRef("java/lang/Runnable")
            val superInitB = cpB.methodRef("javax/microedition/lcdui/Canvas", "<init>", "()V")
            val fieldAInt = cpB.fieldRef("b", "a", "I")
            val fieldABytes = cpB.fieldRef("b", "a", "[B")
            val getClassRef = cpB.methodRef("java/lang/Object", "getClass", "()Ljava/lang/Class;")
            val getResRef = cpB.methodRef("java/lang/Class", "getResourceAsStream", "(Ljava/lang/String;)Ljava/io/InputStream;")
            val readRef = cpB.methodRef("java/io/InputStream", "read", "([B)I")
            val repaintRef = cpB.methodRef("b", "repaint", "()V")
            val setColorRef = cpB.methodRef("javax/microedition/lcdui/Graphics", "setColor", "(I)V")
            val fillRectRef = cpB.methodRef("javax/microedition/lcdui/Graphics", "fillRect", "(IIII)V")
            val pathConst = cpB.stringConst("/data.bin")
            val codeB = cpB.utf8("Code")

            // run():
            //   this.a (int) = 0x22;
            //   this.a (byte[]) = new byte[2];
            //   this.getClass().getResourceAsStream("/data.bin").read(this.a (byte[]));
            //   this.repaint();
            val runB = ByteArrayOutputStream().apply {
                write(0x2A); write(0x10); write(0x22); write(0xB5); write(fieldAInt shr 8); write(fieldAInt and 0xFF)
                write(0x2A); write(0x05); write(0xBC); write(8); write(0xB5); write(fieldABytes shr 8); write(fieldABytes and 0xFF)
                write(0x2A); write(0xB6); write(getClassRef shr 8); write(getClassRef and 0xFF)
                write(0x13); write(pathConst shr 8); write(pathConst and 0xFF)
                write(0xB6); write(getResRef shr 8); write(getResRef and 0xFF)
                write(0x2A); write(0xB4); write(fieldABytes shr 8); write(fieldABytes and 0xFF)
                write(0xB6); write(readRef shr 8); write(readRef and 0xFF)
                write(0x57) // pop read count
                write(0x2A); write(0xB6); write(repaintRef shr 8); write(repaintRef and 0xFF)
                write(0xB1)
            }.toByteArray()

            // paint(Graphics g):
            //   int color = (this.a << 16) | (this.a[0] & 0xFF);
            //   g.setColor(color);
            //   g.fillRect(0, 0, 240, 320);
            val paintB = ByteArrayOutputStream().apply {
                write(0x2B) // aload_1 (g)
                write(0x2A); write(0xB4); write(fieldAInt shr 8); write(fieldAInt and 0xFF)
                write(0x10); write(16); write(0x78) // ishl
                write(0x2A); write(0xB4); write(fieldABytes shr 8); write(fieldABytes and 0xFF)
                write(0x03); write(0x33) // iconst_0, baload
                write(0x11); write(0x00); write(0xFF); write(0x7E) // sipush 0xFF, iand
                write(0x80) // ior
                write(0xB6); write(setColorRef shr 8); write(setColorRef and 0xFF)
                write(0x2B); write(0x03); write(0x03)
                write(0x11); write(0x00); write(240)
                write(0x11); write(0x01); write(0x40) // 320
                write(0xB6); write(fillRectRef shr 8); write(fillRectRef and 0xFF)
                write(0xB1)
            }.toByteArray()

            zos.putNextEntry(ZipEntry("b.class"))
            zos.write(
                assembleClassFile(
                    cp = cpB,
                    thisClass = clsB,
                    superClass = superB,
                    interfaces = listOf(runIface),
                    fields = listOf(
                        FieldDef(cpB.utf8("a"), cpB.utf8("I")),
                        FieldDef(cpB.utf8("a"), cpB.utf8("[B"))
                    ),
                    methods = listOf(
                        MethodDef(cpB.utf8("<init>"), cpB.utf8("()V"), codeB, 2, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInitB shr 8).toByte(), (superInitB and 0xFF).toByte(), 0xB1.toByte())),
                        MethodDef(cpB.utf8("run"), cpB.utf8("()V"), codeB, 4, 1, runB),
                        MethodDef(cpB.utf8("paint"), cpB.utf8("(Ljavax/microedition/lcdui/Graphics;)V"), codeB, 6, 2, paintB)
                    )
                )
            )
            zos.closeEntry()
        }
    }

    /**
     * Produces a real .jar with META-INF/MANIFEST.MF, TestMidlet.class, and TestCanvas.class.
     *
     * Equivalent Java source:
     *   class TestMidlet extends MIDlet {
     *     public void startApp() {
     *       TestCanvas c = new TestCanvas();
     *       Display.getDisplay(this).setCurrent(c);
     *       c.startLoop();
     *     }
     *   }
     *   class TestCanvas extends Canvas implements Runnable {
     *     int pressed;
     *     int boxX;
     *     Thread runner;
     *     public void startLoop() {
     *       this.runner = new Thread(this);
     *       this.runner.start();
     *     }
     *     public void run() {
     *       while (Thread.currentThread() == this.runner) {
     *         this.boxX = (this.boxX + 4) & 63;
     *         this.repaint();
     *         Thread.sleep(15L);
     *       }
     *     }
     *     public void keyPressed(int k) {
     *       if (k == 53) this.pressed = 1;
     *     }
     *     public void paint(Graphics g) {
     *       if (this.pressed == 0) g.setColor(0x112233);
     *       else g.setColor(0x00FF88);
     *       g.fillRect(0, 0, this.getWidth(), this.getHeight());
     *       g.setColor(0xFF0000);
     *       g.fillRect(10 + this.boxX, 20, 40, 30);
     *     }
     *   }
     */
    private fun buildSyntheticMidletJar(outFile: File) {
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            val manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Synthetic Game
                MIDlet-Vendor: KafeTest
                MIDlet-Version: 1.0
                MIDlet-1: Synthetic, , TestMidlet
            """.trimIndent() + "\n"
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zos.write(manifest.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("TestMidlet.class"))
            zos.write(buildTestMidletClass())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("TestCanvas.class"))
            zos.write(buildTestCanvasClass())
            zos.closeEntry()
        }
    }

    private fun buildTestMidletClass(): ByteArray {
        val cp = ConstantPoolBuilder()
        val thisCls = cp.classRef("TestMidlet")
        val superCls = cp.classRef("javax/microedition/midlet/MIDlet")
        val canvasCls = cp.classRef("TestCanvas")
        val superInit = cp.methodRef("javax/microedition/midlet/MIDlet", "<init>", "()V")
        val canvasInit = cp.methodRef("TestCanvas", "<init>", "()V")
        val getDisplay = cp.methodRef("javax/microedition/lcdui/Display", "getDisplay", "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;")
        val setCurrent = cp.methodRef("javax/microedition/lcdui/Display", "setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V")
        val startLoop = cp.methodRef("TestCanvas", "startLoop", "()V")
        val codeAttr = cp.utf8("Code")

        val initName = cp.utf8("<init>")
        val voidDesc = cp.utf8("()V")
        val startAppName = cp.utf8("startApp")

        val initCode = byteArrayOf(
            0x2A, // aload_0
            0xB7.toByte(), (superInit shr 8).toByte(), (superInit and 0xFF).toByte(),
            0xB1.toByte() // return
        )

        val startAppCode = byteArrayOf(
            0xBB.toByte(), (canvasCls shr 8).toByte(), (canvasCls and 0xFF).toByte(), // new TestCanvas
            0x59, // dup
            0xB7.toByte(), (canvasInit shr 8).toByte(), (canvasInit and 0xFF).toByte(),
            0x4C, // astore_1 (canvas)
            0x2A, // aload_0 (this)
            0xB8.toByte(), (getDisplay shr 8).toByte(), (getDisplay and 0xFF).toByte(),
            0x2B, // aload_1
            0xB6.toByte(), (setCurrent shr 8).toByte(), (setCurrent and 0xFF).toByte(),
            0x2B, // aload_1
            0xB6.toByte(), (startLoop shr 8).toByte(), (startLoop and 0xFF).toByte(),
            0xB1.toByte()
        )

        return assembleClassFile(
            cp = cp,
            thisClass = thisCls,
            superClass = superCls,
            interfaces = emptyList(),
            methods = listOf(
                MethodDef(initName, voidDesc, codeAttr, maxStack = 2, maxLocals = 1, code = initCode),
                MethodDef(startAppName, voidDesc, codeAttr, maxStack = 4, maxLocals = 2, code = startAppCode)
            )
        )
    }

    private fun buildTestCanvasClass(): ByteArray {
        val cp = ConstantPoolBuilder()
        val thisCls = cp.classRef("TestCanvas")
        val superCls = cp.classRef("javax/microedition/lcdui/Canvas")
        val runnableIface = cp.classRef("java/lang/Runnable")
        val threadCls = cp.classRef("java/lang/Thread")

        val superInit = cp.methodRef("javax/microedition/lcdui/Canvas", "<init>", "()V")
        val threadInit = cp.methodRef("java/lang/Thread", "<init>", "(Ljava/lang/Runnable;)V")
        val threadStart = cp.methodRef("java/lang/Thread", "start", "()V")
        val threadCurrent = cp.methodRef("java/lang/Thread", "currentThread", "()Ljava/lang/Thread;")
        val threadSleep = cp.methodRef("java/lang/Thread", "sleep", "(J)V")
        val repaintRef = cp.methodRef("TestCanvas", "repaint", "()V")
        val getWidthRef = cp.methodRef("TestCanvas", "getWidth", "()I")
        val getHeightRef = cp.methodRef("TestCanvas", "getHeight", "()I")
        val setColorRef = cp.methodRef("javax/microedition/lcdui/Graphics", "setColor", "(I)V")
        val fillRectRef = cp.methodRef("javax/microedition/lcdui/Graphics", "fillRect", "(IIII)V")

        val fieldPressed = cp.fieldRef("TestCanvas", "pressed", "I")
        val fieldBoxX = cp.fieldRef("TestCanvas", "boxX", "I")
        val fieldRunner = cp.fieldRef("TestCanvas", "runner", "Ljava/lang/Thread;")

        val colorBg1 = cp.intConst(0x112233)
        val colorBg2 = cp.intConst(0x00FF88)
        val colorRed = cp.intConst(0xFF0000)

        val codeAttr = cp.utf8("Code")
        val initName = cp.utf8("<init>")
        val voidDesc = cp.utf8("()V")
        val startLoopName = cp.utf8("startLoop")
        val runName = cp.utf8("run")
        val keyPressedName = cp.utf8("keyPressed")
        val keyPressedDesc = cp.utf8("(I)V")
        val paintName = cp.utf8("paint")
        val paintDesc = cp.utf8("(Ljavax/microedition/lcdui/Graphics;)V")

        val initCode = byteArrayOf(
            0x2A,
            0xB7.toByte(), (superInit shr 8).toByte(), (superInit and 0xFF).toByte(),
            0xB1.toByte()
        )

        val startLoopCode = byteArrayOf(
            0x2A, // aload_0
            0xBB.toByte(), (threadCls shr 8).toByte(), (threadCls and 0xFF).toByte(),
            0x59, // dup
            0x2A, // aload_0
            0xB7.toByte(), (threadInit shr 8).toByte(), (threadInit and 0xFF).toByte(),
            0xB5.toByte(), (fieldRunner shr 8).toByte(), (fieldRunner and 0xFF).toByte(),
            0x2A, // aload_0
            0xB4.toByte(), (fieldRunner shr 8).toByte(), (fieldRunner and 0xFF).toByte(),
            0xB6.toByte(), (threadStart shr 8).toByte(), (threadStart and 0xFF).toByte(),
            0xB1.toByte()
        )

        // while (Thread.currentThread() == this.runner) {
        //   this.boxX = (this.boxX + 4) & 63;
        //   this.repaint();
        //   Thread.sleep(15L);
        // }
        val runCode = byteArrayOf(
            // pc 0:
            0xB8.toByte(), (threadCurrent shr 8).toByte(), (threadCurrent and 0xFF).toByte(), // 0..2
            0x2A, // 3: aload_0
            0xB4.toByte(), (fieldRunner shr 8).toByte(), (fieldRunner and 0xFF).toByte(), // 4..6
            0xA6.toByte(), 0x00, 0x1D, // 7..9: if_acmpne +29 -> pc 36 (return)
            0x2A, // 10: aload_0
            0x2A, // 11: aload_0
            0xB4.toByte(), (fieldBoxX shr 8).toByte(), (fieldBoxX and 0xFF).toByte(), // 12..14
            0x07, // 15: iconst_4
            0x60, // 16: iadd
            0x10, 63, // 17..18: bipush 63
            0x7E, // 19: iand
            0xB5.toByte(), (fieldBoxX shr 8).toByte(), (fieldBoxX and 0xFF).toByte(), // 20..22
            0x2A, // 23: aload_0
            0xB6.toByte(), (repaintRef shr 8).toByte(), (repaintRef and 0xFF).toByte(), // 24..26
            0x10, 15, // 27..28: bipush 15
            0x85.toByte(), // 29: i2l
            0xB8.toByte(), (threadSleep shr 8).toByte(), (threadSleep and 0xFF).toByte(), // 30..32
            0xA7.toByte(), 0xFF.toByte(), 0xDF.toByte(), // 33..35: goto -33 -> pc 0
            0xB1.toByte() // 36: return
        )

        // if (keyCode == 53) this.pressed = 1;
        val keyPressedCode = byteArrayOf(
            0x1B, // 0: iload_1
            0x10, 53, // 1..2: bipush 53
            0xA0.toByte(), 0x00, 0x08, // 3..5: if_icmpne +8 -> pc 11
            0x2A, // 6: aload_0
            0x04, // 7: iconst_1
            0xB5.toByte(), (fieldPressed shr 8).toByte(), (fieldPressed and 0xFF).toByte(), // 8..10
            0xB1.toByte() // 11: return
        )

        // paint(Graphics g):
        //   g.setColor(pressed == 0 ? 0x112233 : 0x00FF88);
        //   g.fillRect(0, 0, this.getWidth(), this.getHeight());
        //   g.setColor(0xFF0000);
        //   g.fillRect(10 + this.boxX, 20, 40, 30);
        val paintCode = byteArrayOf(
            0x2A, // 0: aload_0
            0xB4.toByte(), (fieldPressed shr 8).toByte(), (fieldPressed and 0xFF).toByte(), // 1..3
            0x9A.toByte(), 0x00, 0x0B, // 4..6: ifne +11 -> pc 15
            0x2B, // 7: aload_1 (g)
            0x13, (colorBg1 shr 8).toByte(), (colorBg1 and 0xFF).toByte(), // 8..10: ldc_w bg1
            0xA7.toByte(), 0x00, 0x07, // 11..13: goto +7 -> pc 18 (Wait: 11+7=18? Let's trace!)
            0x00, // 14: nop
            // pc 15:
            0x2B, // 15: aload_1
            0x13, (colorBg2 shr 8).toByte(), (colorBg2 and 0xFF).toByte(), // 16..18 -> Wait! 16,17,18 -> next is 19!
            // Let's fix offsets cleanly below!
        )
        // Build paintCode cleanly using ByteArrayOutputStream with exact offsets
        val paintOut = ByteArrayOutputStream().apply {
            // 0..3: aload_0, getfield pressed
            write(0x2A)
            write(0xB4); write(fieldPressed shr 8); write(fieldPressed and 0xFF)
            // 4..6: ifne +10 -> target = 14
            write(0x9A); write(0x00); write(10)
            // 7..13 (7 bytes): aload_1, ldc_w bg1, goto +7 -> target = 18
            write(0x2B) // 7
            write(0x13); write(colorBg1 shr 8); write(colorBg1 and 0xFF) // 8..10
            write(0xA7); write(0x00); write(7) // 11..13 -> 11 + 7 = 18
            // 14..17 (4 bytes): aload_1, ldc_w bg2
            write(0x2B) // 14
            write(0x13); write(colorBg2 shr 8); write(colorBg2 and 0xFF) // 15..17
            // 18: invokevirtual g.setColor(I)V
            write(0xB6); write(setColorRef shr 8); write(setColorRef and 0xFF)
            // g.fillRect(0, 0, this.getWidth(), this.getHeight())
            write(0x2B) // aload_1
            write(0x03) // iconst_0
            write(0x03) // iconst_0
            write(0x2A); write(0xB6); write(getWidthRef shr 8); write(getWidthRef and 0xFF)
            write(0x2A); write(0xB6); write(getHeightRef shr 8); write(getHeightRef and 0xFF)
            write(0xB6); write(fillRectRef shr 8); write(fillRectRef and 0xFF)
            // g.setColor(0xFF0000)
            write(0x2B)
            write(0x13); write(colorRed shr 8); write(colorRed and 0xFF)
            write(0xB6); write(setColorRef shr 8); write(setColorRef and 0xFF)
            // g.fillRect(10 + this.boxX, 20, 40, 30)
            write(0x2B)
            write(0x10); write(10)
            write(0x2A); write(0xB4); write(fieldBoxX shr 8); write(fieldBoxX and 0xFF)
            write(0x60) // iadd
            write(0x10); write(20)
            write(0x10); write(40)
            write(0x10); write(30)
            write(0xB6); write(fillRectRef shr 8); write(fillRectRef and 0xFF)
            write(0xB1) // return
        }.toByteArray()
        @Suppress("UNUSED_VARIABLE")
        val unused = paintCode

        return assembleClassFile(
            cp = cp,
            thisClass = thisCls,
            superClass = superCls,
            interfaces = listOf(runnableIface),
            methods = listOf(
                MethodDef(initName, voidDesc, codeAttr, maxStack = 2, maxLocals = 1, code = initCode),
                MethodDef(startLoopName, voidDesc, codeAttr, maxStack = 4, maxLocals = 1, code = startLoopCode),
                MethodDef(runName, voidDesc, codeAttr, maxStack = 4, maxLocals = 1, code = runCode),
                MethodDef(keyPressedName, keyPressedDesc, codeAttr, maxStack = 3, maxLocals = 2, code = keyPressedCode),
                MethodDef(paintName, paintDesc, codeAttr, maxStack = 6, maxLocals = 2, code = paintOut)
            )
        )
    }

    private data class ExHandlerDef(
        val startPc: Int,
        val endPc: Int,
        val handlerPc: Int,
        val catchTypeIdx: Int
    )

    private data class MethodDef(
        val nameIdx: Int,
        val descIdx: Int,
        val codeAttrIdx: Int,
        val maxStack: Int,
        val maxLocals: Int,
        val code: ByteArray,
        val exceptions: List<ExHandlerDef> = emptyList()
    )

    private class ConstantPoolBuilder {
        private val entries = ArrayList<ByteArray>()
        private val utf8Cache = HashMap<String, Int>()
        private val classCache = HashMap<String, Int>()

        val count: Int get() = entries.size + 1

        fun utf8(s: String): Int = utf8Cache.getOrPut(s) {
            val bytes = s.toByteArray(Charsets.UTF_8)
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(1)
                writeShort(bytes.size)
                write(bytes)
            }
            addEntry(baos.toByteArray())
        }

        fun intConst(v: Int): Int {
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(3)
                writeInt(v)
            }
            return addEntry(baos.toByteArray())
        }

        fun classRef(name: String): Int = classCache.getOrPut(name) {
            val nameIdx = utf8(name)
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(7)
                writeShort(nameIdx)
            }
            addEntry(baos.toByteArray())
        }

        fun nameAndType(name: String, desc: String): Int {
            val n = utf8(name)
            val d = utf8(desc)
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(12)
                writeShort(n)
                writeShort(d)
            }
            return addEntry(baos.toByteArray())
        }

        fun fieldRef(owner: String, name: String, desc: String): Int {
            val cls = classRef(owner)
            val nt = nameAndType(name, desc)
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(9)
                writeShort(cls)
                writeShort(nt)
            }
            return addEntry(baos.toByteArray())
        }

        fun methodRef(owner: String, name: String, desc: String): Int {
            val cls = classRef(owner)
            val nt = nameAndType(name, desc)
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(10)
                writeShort(cls)
                writeShort(nt)
            }
            return addEntry(baos.toByteArray())
        }

        private fun addEntry(bytes: ByteArray): Int {
            entries.add(bytes)
            return entries.size
        }

        fun stringConst(s: String): Int {
            val u = utf8(s)
            val baos = ByteArrayOutputStream()
            DataOutputStream(baos).apply {
                writeByte(8)
                writeShort(u)
            }
            return addEntry(baos.toByteArray())
        }

        fun writeTo(out: DataOutputStream) {
            out.writeShort(count)
            for (e in entries) out.write(e)
        }
    }

    private data class FieldDef(val nameIdx: Int, val descIdx: Int)

    private fun assembleClassFile(
        cp: ConstantPoolBuilder,
        thisClass: Int,
        superClass: Int,
        interfaces: List<Int>,
        methods: List<MethodDef>,
        fields: List<FieldDef> = emptyList()
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(0xCAFEBABE.toInt())
            out.writeShort(0)  // minor
            out.writeShort(47) // Java 1.3 (CLDC 1.1)
            cp.writeTo(out)
            out.writeShort(0x0021) // ACC_PUBLIC | ACC_SUPER
            out.writeShort(thisClass)
            out.writeShort(superClass)
            out.writeShort(interfaces.size)
            for (iface in interfaces) out.writeShort(iface)
            out.writeShort(fields.size)
            for (f in fields) {
                out.writeShort(0x0001) // ACC_PUBLIC
                out.writeShort(f.nameIdx)
                out.writeShort(f.descIdx)
                out.writeShort(0) // attributes_count
            }
            out.writeShort(methods.size)
            for (m in methods) {
                out.writeShort(0x0001) // ACC_PUBLIC
                out.writeShort(m.nameIdx)
                out.writeShort(m.descIdx)
                out.writeShort(1) // attributes_count (Code)
                out.writeShort(m.codeAttrIdx)
                val attrLen = 2 + 2 + 4 + m.code.size + 2 + m.exceptions.size * 8 + 2
                out.writeInt(attrLen)
                out.writeShort(m.maxStack)
                out.writeShort(m.maxLocals)
                out.writeInt(m.code.size)
                out.write(m.code)
                out.writeShort(m.exceptions.size) // exception_table_length
                for (ex in m.exceptions) {
                    out.writeShort(ex.startPc)
                    out.writeShort(ex.endPc)
                    out.writeShort(ex.handlerPc)
                    out.writeShort(ex.catchTypeIdx)
                }
                out.writeShort(0) // code attributes_count
            }
            out.writeShort(0) // class attributes_count
        }
        return baos.toByteArray()
    }
}
