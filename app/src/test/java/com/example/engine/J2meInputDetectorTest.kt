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

    private fun loadJarForDetection(jar: java.io.File): Pair<Map<String, ParsedClassFile>, Map<String, String>> {
        val classes = HashMap<String, ParsedClassFile>()
        val manifest = LinkedHashMap<String, String>()
        java.util.zip.ZipFile(jar).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (e.isDirectory) continue
                if (e.name.equals("META-INF/MANIFEST.MF", true)) {
                    val txt = zip.getInputStream(e).use { it.readBytes() }.toString(Charsets.UTF_8)
                    for (line in txt.lineSequence()) {
                        val idx = line.indexOf(':')
                        if (idx > 0) manifest[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                    }
                } else if (e.name.endsWith(".class", true)) {
                    val bytes = zip.getInputStream(e).use { it.readBytes() }
                    com.example.engine.vm.ClassFileParser.parse(bytes)?.let { classes[it.thisClassName] = it }
                }
            }
        }
        return classes to manifest
    }

    @Test
    fun ignoresNoisyTier2ConstantsWhenTier1HasNokiaSoftkeys() {
        val canvas = makeCanvasClass(keyPressedCode = buildBipushKeyPressedCode(-6, -7, 50, 52, 54, 56))
        val noiseCode = buildBipushKeyPressedCode(
            -59, -60, -61, -62, -21, -22, -1, -4, 48, 49, 50, 51, 10, 11, 12, 13, 14, 15, 16, 17,
            18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37,
            38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 60, 61, 62, 63, 64, 65
        )
        val noiseCls = ParsedClassFile(
            thisClassName = "LevelData",
            superClassName = "java/lang/Object",
            interfaces = emptyList(),
            constantPool = arrayOfNulls<CpEntry>(2),
            fields = emptyList(),
            methods = listOf(
                ParsedMethod(
                    accessFlags = 1,
                    name = "drawSprites",
                    descriptor = "()V",
                    maxStack = 2,
                    maxLocals = 2,
                    code = noiseCode
                )
            )
        )
        val profile = J2meInputDetector.detect(
            classes = mapOf(canvas.thisClassName to canvas, noiseCls.thisClassName to noiseCls),
            manifest = emptyMap(),
            jarFileName = "game_12345.jar"
        )
        assertEquals(HandsetInputVendor.NOKIA, profile.vendor)
        assertEquals(-6, profile.softLeftKey)
        assertEquals(-7, profile.softRightKey)
    }

    @Test
    fun stillDetectsDedicatedSiemensClinitKeyTable() {
        val canvas = makeCanvasClass(keyPressedCode = buildBipushKeyPressedCode(50, 52, 54, 56))
        val keysCls = ParsedClassFile(
            thisClassName = "Keys",
            superClassName = "java/lang/Object",
            interfaces = emptyList(),
            constantPool = arrayOfNulls<CpEntry>(2),
            fields = emptyList(),
            methods = listOf(
                ParsedMethod(
                    accessFlags = 8,
                    name = "<clinit>",
                    descriptor = "()V",
                    maxStack = 2,
                    maxLocals = 1,
                    code = buildBipushKeyPressedCode(-59, -60, -61, -62, -1, -4)
                )
            )
        )
        val profile = J2meInputDetector.detect(
            classes = mapOf(canvas.thisClassName to canvas, keysCls.thisClassName to keysCls),
            manifest = emptyMap(),
            jarFileName = "siemens_keys.jar"
        )
        assertEquals(HandsetInputVendor.SIEMENS, profile.vendor)
        assertEquals(-1, profile.softLeftKey)
        assertEquals(-4, profile.softRightKey)
    }

    @Test
    fun castlevaniaDawnOfSorrowUsesNokiaSoftkeysEvenWithoutFilenameHint() {
        val romRoot = java.io.File("/home/antigravity/KafeME/KafeME-DB/Roms")
        if (!romRoot.exists()) return
        val targets = listOf(
            "Portrait/glu_castledos_nokia_n95_de_en_es_fr_it_pt_v1_0_0_full.jar",
            "Landscape/glu_castledos_nokia_e71_de_en_es_fr_it_pt_v1_0_0_full.jar",
            "Portrait/connect2media_f_SonyEricsson_A100i_K800i_en_castlevaniaorderofshadows_v0_0_7.jar"
        )
        for (rel in targets) {
            val jar = java.io.File(romRoot, rel)
            assertTrue("Expected ROM at ${jar.path}", jar.exists())
            val (classes, manifest) = loadJarForDetection(jar)
            val profile = J2meInputDetector.detect(classes, manifest, "game_12345.jar")
            assertEquals("Expected Nokia for $rel (got ${profile.variantLabel}, reason=${profile.detectionReason})", HandsetInputVendor.NOKIA, profile.vendor)
            assertEquals(-6, profile.softLeftKey)
            assertEquals(-7, profile.softRightKey)
            assertFalse("Unexpected Tier 2 Siemens reason for $rel: ${profile.detectionReason}", profile.detectionReason.contains("Siemens"))
            assertFalse("Unexpected Tier 2 Motorola reason for $rel: ${profile.detectionReason}", profile.detectionReason.contains("Motorola"))
        }

        // Verify all 38 Store ROMs classify consistently with generic UUID filenames
        val jars = romRoot.walkTopDown().filter { it.isFile && it.extension.equals("jar", true) }.sortedBy { it.path }.toList()
        for (jar in jars) {
            val (classes, manifest) = loadJarForDetection(jar)
            val pUuid = J2meInputDetector.detect(classes, manifest, "game_12345.jar")
            val pOrig = J2meInputDetector.detect(classes, manifest, jar.name)
            assertEquals(
                "Filename should not flip vendor for ${jar.name} (uuid=${pUuid.vendor}, orig=${pOrig.vendor}, reason=${pUuid.detectionReason})",
                pOrig.vendor,
                pUuid.vendor
            )
            val dirName = jar.parentFile?.name.orEmpty()
            println("$dirName/${jar.name} -> ${pUuid.variantLabel} (L:${pUuid.softLeftKey} R:${pUuid.softRightKey} imm=${pUuid.requiresImmediateMode}) reason='${pUuid.detectionReason}'")
            val expectImm = jar.name == "glu_castlevaniaaos_motorola_e1000_de_en_es_fr_it_pt_v1_0_0_full.jar"
            assertEquals(
                "Unexpected requiresImmediateMode for ${jar.name}",
                expectImm,
                pUuid.requiresImmediateMode
            )
        }
        val aosJar = java.io.File(romRoot, "Portrait/glu_castlevaniaaos_motorola_e1000_de_en_es_fr_it_pt_v1_0_0_full.jar")
        val (aosClasses, aosManifest) = loadJarForDetection(aosJar)
        val aosProfile = J2meInputDetector.detect(aosClasses, aosManifest, "Castlevania: Aria Of Sorrow game_12345.jar")
        println("AOS_PORTRAIT_FULL=$aosProfile")
        assertEquals(HandsetInputVendor.MOTOROLA, aosProfile.vendor)
        assertEquals(-21, aosProfile.softLeftKey)
        assertEquals(-22, aosProfile.softRightKey)
        assertEquals(-1, aosProfile.upKey)
        assertEquals(-6, aosProfile.downKey)
        assertEquals(-2, aosProfile.leftKey)
        assertEquals(-5, aosProfile.rightKey)
        assertEquals(-20, aosProfile.fireKey)
        assertTrue("Expected preferDpadForCardinals=true for AoS", aosProfile.preferDpadForCardinals)
        assertFalse("Expected preferFireKeyForNum5=false for AoS", aosProfile.preferFireKeyForNum5)
        assertTrue("Expected requiresImmediateMode=true for Portrait AoS", aosProfile.requiresImmediateMode)
    }
}
