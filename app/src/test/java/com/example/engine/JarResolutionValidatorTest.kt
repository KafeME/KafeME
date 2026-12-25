package com.example.engine

import com.example.data.model.ResolutionProfile
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JarResolutionValidatorTest {

    @Test
    fun silentHillMobile3PortraitAndLandscapeMatchTheirRealModes() {
        val sh3Portrait = File("/home/antigravity/KafeME/KafeME-DB/Roms/Portrait/connect2media_silenthillmobile3_en_Nokia_5320_v1_0_24_N73.jar")
        val sh3Landscape = File("/home/antigravity/KafeME/KafeME-DB/Roms/Landscape/connect2media_silenthillmobile3_en_Nokia_E61_v1_0_20_E71.jar")
        if (sh3Portrait.exists()) {
            val manual = JarResolutionValidator.validateJarFile(sh3Portrait, sh3Portrait.name)
            assertTrue("Expected SH3 5320 (manual) to be accepted, got: $manual", manual is JarValidationResult.Accepted)
            assertEquals(ResolutionProfile.PORTRAIT_240X320, (manual as JarValidationResult.Accepted).resolution)

            val store = JarResolutionValidator.validateJarFile(sh3Portrait, sh3Portrait.name, ResolutionProfile.PORTRAIT_240X320)
            assertTrue("Expected SH3 5320 (store) to be accepted, got: $store", store is JarValidationResult.Accepted)
            assertEquals(ResolutionProfile.PORTRAIT_240X320, (store as JarValidationResult.Accepted).resolution)
        }
        if (sh3Landscape.exists()) {
            val manual = JarResolutionValidator.validateJarFile(sh3Landscape, sh3Landscape.name)
            assertTrue("Expected SH3 E61 (manual) to be accepted, got: $manual", manual is JarValidationResult.Accepted)
            assertEquals(ResolutionProfile.LANDSCAPE_320X240, (manual as JarValidationResult.Accepted).resolution)

            val store = JarResolutionValidator.validateJarFile(sh3Landscape, sh3Landscape.name, ResolutionProfile.LANDSCAPE_320X240)
            assertTrue("Expected SH3 E61 (store) to be accepted, got: $store", store is JarValidationResult.Accepted)
            assertEquals(ResolutionProfile.LANDSCAPE_320X240, (store as JarValidationResult.Accepted).resolution)
        }
    }

    @Test
    fun allStoreRomsHonorCatalogOrientation() {
        val portraitDir = File("/home/antigravity/KafeME/KafeME-DB/Roms/Portrait")
        val landscapeDir = File("/home/antigravity/KafeME/KafeME-DB/Roms/Landscape")
        portraitDir.listFiles()?.filter { it.extension.equals("jar", ignoreCase = true) }?.forEach { jar ->
            val res = JarResolutionValidator.validateJarFile(jar, jar.name, ResolutionProfile.PORTRAIT_240X320)
            assertTrue("Portrait Store ROM ${jar.name} failed: $res", res is JarValidationResult.Accepted)
            assertEquals("Portrait Store ROM ${jar.name} wrong resolution", ResolutionProfile.PORTRAIT_240X320, (res as JarValidationResult.Accepted).resolution)
        }
        landscapeDir.listFiles()?.filter { it.extension.equals("jar", ignoreCase = true) }?.forEach { jar ->
            val res = JarResolutionValidator.validateJarFile(jar, jar.name, ResolutionProfile.LANDSCAPE_320X240)
            assertTrue("Landscape Store ROM ${jar.name} failed: $res", res is JarValidationResult.Accepted)
            assertEquals("Landscape Store ROM ${jar.name} wrong resolution", ResolutionProfile.LANDSCAPE_320X240, (res as JarValidationResult.Accepted).resolution)
        }
    }

    @Test
    fun acceptsPreviouslyRejectedStoreMultiResRoms() {
        val paths = listOf(
            "/home/antigravity/KafeME/KafeME-DB/Roms/Portrait/AssassinsCreedRevelations.jar",
            "/home/antigravity/KafeME/KafeME-DB/Roms/Landscape/AssassinsCreedRevelations.jar",
            "/home/antigravity/KafeME/KafeME-DB/Roms/Portrait/ParisNights_1MB_Nokia_N73_EN_IGPL_EU_111.jar",
            "/home/antigravity/KafeME/KafeME-DB/Roms/Landscape/ParisNights_Nokia_E5_EN_IGP_EU_103_E71.jar",
            "/home/antigravity/KafeME/KafeME-DB/Roms/Portrait/POPTHEFORGOTTENSANDS_1MB_SONYERICSSON_K800i_EN_IGP_EU_107.jar",
            "/home/antigravity/KafeME/KafeME-DB/Roms/Portrait/AlienShooter3D_EN_SerW900.jar",
            "/home/antigravity/KafeME/KafeME-DB/Roms/Portrait/glu_silenthill_motorola_v8_de_en_es_fr_it_pt_v0_1_0_full.jar"
        )
        for (p in paths) {
            val file = File(p)
            if (!file.exists()) continue
            val res = JarResolutionValidator.validateJarFile(file, file.name)
            assertTrue("Expected ${file.name} to be accepted, got: $res", res is JarValidationResult.Accepted)
        }
    }

    @Test
    fun dualResolutionManifestDefaultsTo320x240() {
        val jar = createTempJar(
            manifestText = """
                Manifest-Version: 1.0
                MIDlet-Name: DualRes Test
                MIDlet-1: DualRes Test, /icon.png, DualMidlet
                Nokia-MIDlet-Original-Display-Size: 240,320
                MIDlet-Screen-Size: 240x320, 320x240
            """.trimIndent(),
            classConstants = intArrayOf(240, 320, 128, 160, 176, 220)
        )
        try {
            val res = JarResolutionValidator.validateJarFile(jar, "DualRes_240x320_320x240.jar")
            assertTrue("Expected dual-res JAR to be accepted, got: $res", res is JarValidationResult.Accepted)
            assertEquals(ResolutionProfile.LANDSCAPE_320X240, (res as JarValidationResult.Accepted).resolution)
        } finally {
            jar.delete()
        }
    }

    @Test
    fun unsupportedOnlyJarIsStillRejected() {
        val jar = createTempJar(
            manifestText = """
                Manifest-Version: 1.0
                MIDlet-Name: TinyPhone Game
                MIDlet-1: TinyPhone Game, /icon.png, TinyMidlet
                Nokia-MIDlet-Original-Display-Size: 176,220
            """.trimIndent(),
            classConstants = intArrayOf(176, 220)
        )
        try {
            val res = JarResolutionValidator.validateJarFile(jar, "TinyGame_176x220.jar")
            assertTrue("Expected 176x220-only JAR to be rejected, got: $res", res is JarValidationResult.Rejected)
        } finally {
            jar.delete()
        }
    }

    private fun createTempJar(manifestText: String, classConstants: IntArray): File {
        val file = File.createTempFile("kafeme_res_test_", ".jar")
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeInt(0xCAFEBABE.toInt())
        dos.writeShort(0) // minor
        dos.writeShort(45) // major (Java 1.1)
        dos.writeShort(1 + classConstants.size) // constant pool count
        for (c in classConstants) {
            dos.writeByte(3) // CONSTANT_Integer
            dos.writeInt(c)
        }
        val fakeClass = baos.toByteArray()

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zip.write((manifestText + "\n").toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Dummy.class"))
            zip.write(fakeClass)
            zip.closeEntry()
        }
        return file
    }
}
