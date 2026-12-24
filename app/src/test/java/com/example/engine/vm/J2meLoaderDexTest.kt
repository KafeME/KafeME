package com.example.engine.vm

import com.android.dx.command.dexer.Main as DexMain
import com.example.data.model.ResolutionProfile
import com.example.engine.JarResolutionValidator
import com.example.engine.JarValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class J2meLoaderDexTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun rejectsUnsupportedResolutionManifest() {
        val jar = tempFolder.newFile("bad_176x220.jar")
        ZipOutputStream(jar.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            val mf = """
                Manifest-Version: 1.0
                MIDlet-Name: Test Bad Res
                MIDlet-Vendor: Test
                MIDlet-Version: 1.0
                MIDlet-1: Bad, , BadMIDlet
                Nokia-MIDlet-Original-Display-Size: 176,220
            """.trimIndent() + "\r\n\r\n"
            zos.write(mf.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("BadMIDlet.class"))
            zos.write(byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte()))
            zos.closeEntry()
        }

        val result = JarResolutionValidator.validateJarFile(jar, "bad_176x220.jar")
        assertTrue("Expected rejection for 176x220, got $result", result is JarValidationResult.Rejected)
    }

    @Test
    fun acceptsSupported240x320And320x240() {
        assertEquals(ResolutionProfile.PORTRAIT_240X320, ResolutionProfile.fromDimensions(240, 320))
        assertEquals(ResolutionProfile.LANDSCAPE_320X240, ResolutionProfile.fromDimensions(320, 240))
        assertEquals(null, ResolutionProfile.fromDimensions(176, 220))
        assertEquals(null, ResolutionProfile.fromDimensions(360, 640))
    }

    @Test
    fun dexesAllLargeAssassinsCreedRomsIfPresent() {
        val romsRoot = File(System.getProperty("user.dir") ?: ".", "../../KafeME-DB/Roms")
        if (!romsRoot.isDirectory) return

        val jars = romsRoot.walkTopDown()
            .filter { it.isFile && it.extension.equals("jar", ignoreCase = true) }
            .sortedBy { it.name }
            .toList()
        if (jars.isEmpty()) return

        for (jar in jars) {
            val outDex = File(tempFolder.root, "${jar.parentFile?.name}_${jar.nameWithoutExtension}.dex")
            DexMain.main(
                arrayOf(
                    "--no-optimize",
                    "--core-library",
                    "--output=${outDex.absolutePath}",
                    jar.absolutePath
                )
            )
            assertTrue("Expected DEX output for ${jar.name}", outDex.exists() && outDex.length() > 1024L)
        }
    }
}
