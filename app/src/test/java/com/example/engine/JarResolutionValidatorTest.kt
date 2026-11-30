package com.example.engine

import com.example.data.model.ResolutionProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class JarResolutionValidatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun acceptsManifest240x320Portrait() {
        val jar = buildSyntheticJar(
            name = "game.jar",
            manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Retro Runner
                MIDlet-Vendor: TestStudio
                MIDlet-Version: 1.2.0
                MIDlet-1: Retro Runner, /icon.png, MainMIDlet
                Nokia-MIDlet-Original-Display-Size: 240,320
            """.trimIndent()
        )
        val result = JarResolutionValidator.validateJarFile(jar, "game.jar")
        assertTrue(result is JarValidationResult.Accepted)
        val accepted = result as JarValidationResult.Accepted
        assertEquals(ResolutionProfile.PORTRAIT_240X320, accepted.resolution)
    }

    @Test
    fun acceptsFilenameWithYearAnd240x320() {
        val jar = buildSyntheticJar(
            name = "Game_2008_240x320.jar",
            manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Classic Racer
                MIDlet-Vendor: Studio
                MIDlet-Version: 1.0
                MIDlet-1: Classic Racer, , MainMIDlet
            """.trimIndent()
        )
        val result = JarResolutionValidator.validateJarFile(jar, "Game_2008_240x320.jar")
        assertTrue("Expected Accepted, got $result", result is JarValidationResult.Accepted)
        assertEquals(ResolutionProfile.PORTRAIT_240X320, (result as JarValidationResult.Accepted).resolution)
    }

    @Test
    fun acceptsExtensionlessPng240x320Alongside128x128Atlas() {
        val jar = buildSyntheticJar(
            name = "BounceTales.jar",
            manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Bounce Tales
                MIDlet-Vendor: Nokia
                MIDlet-Version: 2.0.25
                MIDlet-1: Bounce Tales, /i.png, Main
            """.trimIndent(),
            extraEntries = mapOf(
                "tiles.png" to makePngHeader(128, 128),
                "res/0" to makePngHeader(240, 320)
            )
        )
        val result = JarResolutionValidator.validateJarFile(jar, "BounceTales.jar")
        assertTrue("Expected Accepted, got $result", result is JarValidationResult.Accepted)
        assertEquals(ResolutionProfile.PORTRAIT_240X320, (result as JarValidationResult.Accepted).resolution)
    }

    @Test
    fun acceptsLandscape320x240FromBytecodeAndOrientation() {
        val jar = buildSyntheticJar(
            name = "Racing.jar",
            manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Racing 3D
                MIDlet-Vendor: Studio
                MIDlet-Version: 1.0
                MIDlet-1: Racing 3D, , Main
                Nokia-MIDlet-App-Orientation: landscape
            """.trimIndent(),
            extraEntries = mapOf(
                "Main.class" to makeMinimalClassWithInts(320, 240)
            )
        )
        val result = JarResolutionValidator.validateJarFile(jar, "Racing.jar")
        assertTrue("Expected Accepted, got $result", result is JarValidationResult.Accepted)
        assertEquals(ResolutionProfile.LANDSCAPE_320X240, (result as JarValidationResult.Accepted).resolution)
    }

    @Test
    fun rejects176x220FromFilenameAndAssets() {
        val jar = buildSyntheticJar(
            name = "Classic_176x220.jar",
            manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Old Game
                MIDlet-Vendor: Studio
                MIDlet-Version: 1.0
                MIDlet-1: Old Game, , Main
            """.trimIndent()
        )
        val result = JarResolutionValidator.validateJarFile(jar, "Classic_176x220.jar")
        assertTrue("Expected Rejected, got $result", result is JarValidationResult.Rejected)
        assertEquals("176×220", (result as JarValidationResult.Rejected).detectedResolution)
    }

    @Test
    fun rejects360x640FromSplashPng() {
        val jar = buildSyntheticJar(
            name = "TouchGame.jar",
            manifest = """
                Manifest-Version: 1.0
                MIDlet-Name: Touch Game
                MIDlet-Vendor: Studio
                MIDlet-Version: 1.0
                MIDlet-1: Touch Game, , Main
            """.trimIndent(),
            extraEntries = mapOf(
                "splash.png" to makePngHeader(360, 640)
            )
        )
        val result = JarResolutionValidator.validateJarFile(jar, "TouchGame.jar")
        assertTrue("Expected Rejected, got $result", result is JarValidationResult.Rejected)
        assertEquals("360×640", (result as JarValidationResult.Rejected).detectedResolution)
    }

    private fun buildSyntheticJar(
        name: String,
        manifest: String,
        extraEntries: Map<String, ByteArray> = emptyMap()
    ): File {
        val outFile = tempFolder.newFile(name)
        ZipOutputStream(outFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zos.write((manifest + "\n").toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            for ((entryName, bytes) in extraEntries) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return outFile
    }

    private fun makePngHeader(width: Int, height: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        dos.writeInt(13)
        dos.writeBytes("IHDR")
        dos.writeInt(width)
        dos.writeInt(height)
        dos.write(ByteArray(8))
        return baos.toByteArray()
    }

    private fun makeMinimalClassWithInts(v1: Int, v2: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeInt(0xCAFEBABE.toInt())
        dos.writeShort(0)
        dos.writeShort(47)
        dos.writeShort(3) // cp_count = 3 (entries 1 and 2)
        dos.writeByte(3) // CONSTANT_Integer
        dos.writeInt(v1)
        dos.writeByte(3) // CONSTANT_Integer
        dos.writeInt(v2)
        // sipush v1, sipush v2
        dos.writeByte(0x11)
        dos.writeShort(v1)
        dos.writeByte(0x11)
        dos.writeShort(v2)
        return baos.toByteArray()
    }
}
