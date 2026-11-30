package com.example.engine

import com.example.engine.vm.CpEntry
import com.example.engine.vm.ParsedClassFile
import com.example.engine.vm.ParsedMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class J2meInputDetectorTest {

    private fun buildBipushKeyPressedCode(vararg keys: Int): ByteArray {
        val out = ByteArrayOutputStream()
        for (k in keys) {
            if (k == -1) {
                out.write(0x02) // iconst_m1
            } else {
                out.write(0x10) // bipush
                out.write(k and 0xFF)
            }
            out.write(0x57) // pop
        }
        out.write(0xB1) // return
        return out.toByteArray()
    }

    private fun buildLookupSwitchCode(vararg sortedKeys: Int): ByteArray {
        val bos = ByteArrayOutputStream()
        val dos = DataOutputStream(bos)
        dos.writeByte(0x1B) // iload_1 (pc 0)
        dos.writeByte(0xAB) // lookupswitch (pc 1)
        // align next byte (pc 2) to 4-byte boundary -> pad 2 bytes to pc 4
        dos.writeByte(0)
        dos.writeByte(0)
        dos.writeInt(0) // default
        dos.writeInt(sortedKeys.size)
        for (k in sortedKeys) {
            dos.writeInt(k)
            dos.writeInt(0)
        }
        dos.writeByte(0xB1) // return
        return bos.toByteArray()
    }

    private fun makeCanvasClass(
        name: String = "GameCanvasImpl",
        superName: String = "javax/microedition/lcdui/Canvas",
        keyPressedCode: ByteArray
    ): ParsedClassFile {
        return ParsedClassFile(
            thisClassName = name,
            superClassName = superName,
            interfaces = emptyList(),
            constantPool = arrayOfNulls<CpEntry>(2),
            fields = emptyList(),
            methods = listOf(
                ParsedMethod(
                    accessFlags = 1,
                    name = "keyPressed",
                    descriptor = "(I)V",
                    maxStack = 2,
                    maxLocals = 2,
                    code = keyPressedCode
                )
            )
        )
    }

    @Test
    fun detectsSiemensDpadAndSoftkeysAndTranslatesAccurately() {
        val code = buildLookupSwitchCode(-62, -61, -60, -59, -26, -4, -1)
        val cls = makeCanvasClass(keyPressedCode = code)
        val profile = J2meInputDetector.detect(
            classes = mapOf(cls.thisClassName to cls),
            manifest = emptyMap(),
            jarFileName = "game.jar"
        )

        assertEquals(HandsetInputVendor.SIEMENS, profile.vendor)
        assertEquals(-1, profile.translateControlKey(J2meKeyCode.KEY_SOFT_LEFT))
        assertEquals(-4, profile.translateControlKey(J2meKeyCode.KEY_SOFT_RIGHT))
        assertEquals(-59, profile.translateControlKey(J2meKeyCode.KEY_NUM2))
        assertEquals(-60, profile.translateControlKey(J2meKeyCode.KEY_NUM8))
        assertEquals(-61, profile.translateControlKey(J2meKeyCode.KEY_NUM4))
        assertEquals(-62, profile.translateControlKey(J2meKeyCode.KEY_NUM6))
        assertEquals(-26, profile.translateControlKey(J2meKeyCode.KEY_NUM5))
        assertEquals("SOFT1", profile.keyNameFor(-1))
        assertEquals("SOFT2", profile.keyNameFor(-4))
        assertEquals(J2meKeyCode.ACTION_UP, profile.toGameAction(-59))
        assertEquals(0, profile.toGameAction(-1)) // Siemens -1 is Soft Left, NOT Up!
    }

    @Test
    fun detectsMotorolaClassicP2kAndTranslatesAccurately() {
        val code = buildBipushKeyPressedCode(-21, -22, -20, -1, -6, -2, -5, 53)
        val cls = makeCanvasClass(keyPressedCode = code)
        val profile = J2meInputDetector.detect(
            classes = mapOf(cls.thisClassName to cls),
            manifest = emptyMap(),
            jarFileName = "game.jar"
        )

        assertEquals(HandsetInputVendor.MOTOROLA, profile.vendor)
        assertEquals(-21, profile.translateControlKey(J2meKeyCode.KEY_SOFT_LEFT))
        assertEquals(-22, profile.translateControlKey(J2meKeyCode.KEY_SOFT_RIGHT))
        assertEquals(-1, profile.translateControlKey(J2meKeyCode.KEY_NUM2))
        assertEquals(-6, profile.translateControlKey(J2meKeyCode.KEY_NUM8))
        assertEquals(-2, profile.translateControlKey(J2meKeyCode.KEY_NUM4))
        assertEquals(-5, profile.translateControlKey(J2meKeyCode.KEY_NUM6))
        assertEquals(J2meKeyCode.KEY_NUM5, profile.translateControlKey(J2meKeyCode.KEY_NUM5))
        assertEquals("SOFT1", profile.keyNameFor(-21))
        assertEquals("SOFT2", profile.keyNameFor(-22))
        assertEquals("DOWN", profile.keyNameFor(-6))
        assertEquals(J2meKeyCode.ACTION_DOWN, profile.toGameAction(-6))
        assertEquals(J2meKeyCode.ACTION_LEFT, profile.toGameAction(-2))
        assertEquals(J2meKeyCode.ACTION_RIGHT, profile.toGameAction(-5))
        assertEquals(J2meKeyCode.ACTION_FIRE, profile.toGameAction(-20))
    }

    @Test
    fun detectsMotorolaStandardDpadVariant() {
        val code = buildBipushKeyPressedCode(-21, -22, -1, -2, -3, -4, -5)
        val cls = makeCanvasClass(keyPressedCode = code)
        val profile = J2meInputDetector.detect(
            classes = mapOf(cls.thisClassName to cls),
            manifest = emptyMap(),
            jarFileName = "moto_v3x.jar"
        )

        assertEquals(HandsetInputVendor.MOTOROLA, profile.vendor)
        assertEquals(-21, profile.softLeftKey)
        assertEquals(-22, profile.softRightKey)
        assertEquals(-1, profile.upKey)
        assertEquals(-2, profile.downKey)
        assertEquals(-3, profile.leftKey)
        assertEquals(-4, profile.rightKey)
        assertEquals(-5, profile.fireKey)
    }

    @Test
    fun detectsNokiaNumpadOnlyAndKeepsKeypadCardinals() {
        val code = buildBipushKeyPressedCode(-6, -7, 50, 52, 54, 56, 53)
        val cls = makeCanvasClass(
            superName = "com/nokia/mid/ui/FullCanvas",
            keyPressedCode = code
        )
        val profile = J2meInputDetector.detect(
            classes = mapOf(cls.thisClassName to cls),
            manifest = emptyMap(),
            jarFileName = "nokia_game.jar"
        )

        assertEquals(HandsetInputVendor.NOKIA, profile.vendor)
        assertFalse(profile.preferDpadForCardinals)
        assertEquals(-6, profile.translateControlKey(J2meKeyCode.KEY_SOFT_LEFT))
        assertEquals(-7, profile.translateControlKey(J2meKeyCode.KEY_SOFT_RIGHT))
        assertEquals(J2meKeyCode.KEY_NUM2, profile.translateControlKey(J2meKeyCode.KEY_NUM2))
        assertEquals(J2meKeyCode.KEY_NUM8, profile.translateControlKey(J2meKeyCode.KEY_NUM8))
        assertEquals("SOFT1", profile.keyNameFor(-6))
        assertEquals("", profile.keyNameFor(-21))
    }

    @Test
    fun detectsNokiaDpadAndSyncsCardinals() {
        val code = buildBipushKeyPressedCode(-6, -7, -1, -2, -3, -4, -5)
        val cls = makeCanvasClass(keyPressedCode = code)
        val profile = J2meInputDetector.detect(
            classes = mapOf(cls.thisClassName to cls),
            manifest = emptyMap(),
            jarFileName = "game.jar"
        )

        assertEquals(HandsetInputVendor.NOKIA, profile.vendor)
        assertTrue(profile.preferDpadForCardinals)
        assertTrue(profile.preferFireKeyForNum5)
        assertEquals(-1, profile.translateControlKey(J2meKeyCode.KEY_NUM2))
        assertEquals(-2, profile.translateControlKey(J2meKeyCode.KEY_NUM8))
        assertEquals(-3, profile.translateControlKey(J2meKeyCode.KEY_NUM4))
        assertEquals(-4, profile.translateControlKey(J2meKeyCode.KEY_NUM6))
        assertEquals(-5, profile.translateControlKey(J2meKeyCode.KEY_NUM5))
    }
}
