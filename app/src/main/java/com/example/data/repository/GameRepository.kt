package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.GameDao
import com.example.data.model.GamePlatform
import com.example.data.model.GameSourceType
import com.example.data.model.J2meGame
import com.example.data.model.ResolutionProfile
import com.example.engine.JarResolutionValidator
import com.example.engine.JarValidationResult
import com.example.engine.symbian.SymbianDeviceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

sealed class ExternalImportResult {
    data class Accepted(val validation: JarValidationResult.Accepted) : ExternalImportResult()
    data class ResolutionRejected(val rejection: JarValidationResult.Rejected) : ExternalImportResult()
    data class SymbianRejected(val fileName: String, val reason: String) : ExternalImportResult()
}

data class SoundBankInfo(
    val fileName: String,
    val sizeBytes: Long
)

sealed class SoundBankImportResult {
    data class Imported(val info: SoundBankInfo) : SoundBankImportResult()
    data class Invalid(val message: String) : SoundBankImportResult()
}

class GameRepository(
    private val context: Context,
    private val gameDao: GameDao
) {
    val allGames: Flow<List<J2meGame>> = gameDao.observeAllGames()

    suspend fun removeDefaultBundledGames() = withContext(Dispatchers.IO) {
        gameDao.deleteBySourceType(GameSourceType.BUNDLED_MIDLET.name)
        val savesDir = File(context.filesDir, "saves")
        if (savesDir.isDirectory) {
            savesDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("bundled_")) {
                    file.delete()
                }
            }
        }
    }

    suspend fun importJarFromUri(uri: Uri): ExternalImportResult = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "imported_game.jar"
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
        if (SymbianDeviceManager.isSymbianFileName(displayName) ||
            mime.contains("symbian") || mime.contains("epoc")
        ) {
            return@withContext ExternalImportResult.SymbianRejected(
                fileName = displayName,
                reason = SymbianDeviceManager.EXTERNAL_REJECT_MESSAGE
            )
        }
        val jarsDir = File(context.filesDir, "jars").apply { mkdirs() }
        val tempFile = File(jarsDir, "staging_${UUID.randomUUID()}.jar")

        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext ExternalImportResult.ResolutionRejected(
                    JarValidationResult.Rejected(
                        title = displayName,
                        detectedResolution = null,
                        reason = "Unable to read the selected file from device storage."
                    )
                )

            input.use { src ->
                tempFile.outputStream().use { dst -> src.copyTo(dst) }
            }

            when (val result = importJarFile(tempFile, displayName, customIconFile = null, titleOverride = null)) {
                is JarValidationResult.Accepted -> ExternalImportResult.Accepted(result)
                is JarValidationResult.Rejected -> ExternalImportResult.ResolutionRejected(result)
            }
        } catch (e: Exception) {
            tempFile.delete()
            ExternalImportResult.ResolutionRejected(
                JarValidationResult.Rejected(
                    title = displayName,
                    detectedResolution = null,
                    reason = "Failed to import archive: ${e.message ?: "Unexpected I/O error"}"
                )
            )
        }
    }

    suspend fun importJarFile(
        stagingJar: File,
        displayName: String,
        customIconFile: File? = null,
        titleOverride: String? = null,
        preferredResolution: ResolutionProfile? = null
    ): JarValidationResult = withContext(Dispatchers.IO) {
        val jarsDir = File(context.filesDir, "jars").apply { mkdirs() }
        val iconsDir = File(context.filesDir, "icons").apply { mkdirs() }

        try {
            val validation = JarResolutionValidator.validateJarFile(
                file = stagingJar,
                originalDisplayName = displayName,
                preferredResolution = preferredResolution
            )
            when (validation) {
                is JarValidationResult.Rejected -> {
                    stagingJar.delete()
                    customIconFile?.delete()
                    validation
                }
                is JarValidationResult.Accepted -> {
                    val finalJar = File(jarsDir, "${UUID.randomUUID()}.jar")
                    if (!stagingJar.renameTo(finalJar)) {
                        stagingJar.copyTo(finalJar, overwrite = true)
                        stagingJar.delete()
                    }

                    val resolvedTitle = titleOverride?.trim()?.takeIf { it.isNotEmpty() } ?: validation.title
                    val extractedIconPath = if (customIconFile != null && customIconFile.exists() && customIconFile.length() > 0L) {
                        val destIcon = File(iconsDir, "store_icon_${UUID.randomUUID()}.png")
                        if (!customIconFile.renameTo(destIcon)) {
                            customIconFile.copyTo(destIcon, overwrite = true)
                            customIconFile.delete()
                        }
                        destIcon.absolutePath
                    } else {
                        customIconFile?.delete()
                        extractIconFromJar(finalJar, validation.iconEntryPath, iconsDir)
                    }

                    val accentPalette = listOf(0xFF56E2FF, 0xFFFF7CE5, 0xFFB39DFF, 0xFF39D353, 0xFFFF9F1C)
                    val accent = accentPalette[kotlin.math.abs(resolvedTitle.hashCode()) % accentPalette.size]

                    gameDao.insertGame(
                        J2meGame(
                            title = resolvedTitle,
                            vendor = validation.vendor,
                            version = validation.version,
                            midletClass = validation.midletClass,
                            resolutionKey = validation.resolution.name,
                            sourceType = GameSourceType.IMPORTED_JAR.name,
                            jarLocalPath = finalJar.absolutePath,
                            iconLocalPath = extractedIconPath,
                            description = "Verified via ${validation.detectionSource}",
                            accentHex = accent,
                            addedAt = System.currentTimeMillis()
                        )
                    )
                    validation.copy(title = resolvedTitle)
                }
            }
        } catch (e: Exception) {
            stagingJar.delete()
            customIconFile?.delete()
            JarValidationResult.Rejected(
                title = displayName,
                detectedResolution = null,
                reason = "Failed to import archive: ${e.message ?: "Unexpected I/O error"}"
            )
        }
    }

    suspend fun importStoreSymbianGame(
        stagingPackage: File,
        displayName: String,
        title: String,
        vendor: String,
        customIconFile: File?,
        linkedJ2meId: String?,
        resolutionHint: ResolutionProfile?,
        deviceProfile: com.example.engine.symbian.SymbianDeviceProfile =
            SymbianDeviceManager.profileForResolution(resolutionHint?.label)
    ): Result<J2meGame> = withContext(Dispatchers.IO) {
        val iconsDir = File(context.filesDir, "icons").apply { mkdirs() }
        try {
            val outcome = SymbianDeviceManager.installGamePackage(
                context = context,
                packageFile = stagingPackage,
                fallbackTitle = title,
                profile = deviceProfile
            ).getOrElse { return@withContext Result.failure(it) }

            val iconPath = if (customIconFile != null && customIconFile.exists() && customIconFile.length() > 0L) {
                val destIcon = File(iconsDir, "symbian_icon_${UUID.randomUUID()}.png")
                if (!customIconFile.renameTo(destIcon)) {
                    customIconFile.copyTo(destIcon, overwrite = true)
                    customIconFile.delete()
                }
                destIcon.absolutePath
            } else {
                customIconFile?.delete()
                outcome.iconPath?.takeIf { File(it).exists() } ?: outcome.iconBitmap?.let { bmp ->
                    val destIcon = File(iconsDir, "symbian_icon_${UUID.randomUUID()}.png")
                    runCatching {
                        destIcon.outputStream().use { out ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                        }
                        destIcon.absolutePath
                    }.getOrNull()
                }
            }

            stagingPackage.delete()
            val resolvedRes = resolutionHint ?: if (deviceProfile == com.example.engine.symbian.SymbianDeviceProfile.E71) {
                ResolutionProfile.LANDSCAPE_320X240
            } else {
                ResolutionProfile.PORTRAIT_240X320
            }
            val entity = J2meGame(
                title = title.trim().ifEmpty { outcome.appName },
                vendor = vendor.trim().ifEmpty { "Symbian S60v3" },
                version = if (deviceProfile == com.example.engine.symbian.SymbianDeviceProfile.E71) "E71" else "N95",
                midletClass = "0x${outcome.uid.toString(16).uppercase()}",
                resolutionKey = resolvedRes.name,
                sourceType = GameSourceType.STORE_SYMBIAN.name,
                jarLocalPath = null,
                iconLocalPath = iconPath,
                description = "High Resolution Symbian S60v3 (Nokia N95)",
                accentHex = 0xFF22C55E,
                addedAt = System.currentTimeMillis(),
                platform = GamePlatform.SYMBIAN.name,
                symbianUid = outcome.uid,
                symbianPackagePath = displayName,
                linkedJ2meId = linkedJ2meId?.takeIf { it.isNotBlank() }
            )
            val newId = gameDao.insertGame(entity)
            Result.success(entity.copy(id = newId))
        } catch (t: Throwable) {
            stagingPackage.delete()
            customIconFile?.delete()
            Result.failure(t)
        }
    }

    suspend fun markGamePlayed(id: Long) = withContext(Dispatchers.IO) {
        gameDao.markPlayed(id)
    }

    suspend fun deleteGame(game: J2meGame) = withContext(Dispatchers.IO) {
        deleteGameFilesOnDisk(game)
        gameDao.deleteById(game.id)
    }

    suspend fun deleteGames(games: List<J2meGame>) = withContext(Dispatchers.IO) {
        if (games.isEmpty()) return@withContext
        games.forEach(::deleteGameFilesOnDisk)
        gameDao.deleteByIds(games.map { it.id })
    }

    private fun deleteGameFilesOnDisk(game: J2meGame) {
        game.jarLocalPath?.let { File(it).delete() }
        game.iconLocalPath?.let { File(it).delete() }
        game.symbianPackagePath?.let { File(it).delete() }
        val convertedDir = File(context.filesDir, "j2me/converted/game_${game.id}")
        if (convertedDir.exists()) {
            convertedDir.deleteRecursively()
        }
    }

    suspend fun updateGameDetails(
        game: J2meGame,
        newTitle: String,
        newIconUri: Uri?,
        newSoundBank: String? = game.soundBank
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanTitle = newTitle.trim().ifEmpty { game.title }
        val resolvedIconPath = if (newIconUri != null) {
            saveCustomIconFromUri(newIconUri)?.also {
                game.iconLocalPath?.let { oldPath -> File(oldPath).delete() }
            } ?: game.iconLocalPath
        } else {
            game.iconLocalPath
        }
        val resolvedSoundBank = if (game.isSymbian) {
            null
        } else {
            newSoundBank
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { File(it).name }
                ?.takeIf { File(soundBanksDir(), it).exists() }
        }
        gameDao.updateTitleAndIcon(
            id = game.id,
            title = cleanTitle,
            iconLocalPath = resolvedIconPath,
            soundBank = resolvedSoundBank
        )
        true
    }

    suspend fun updateGameShaderPreset(gameId: Long, shaderPreset: String?) = withContext(Dispatchers.IO) {
        gameDao.updateShaderPreset(gameId, shaderPreset)
    }

    private fun soundBanksDir(): File = File(context.filesDir, "j2me/soundbanks").apply { mkdirs() }

    suspend fun listSoundBanks(): List<SoundBankInfo> = withContext(Dispatchers.IO) {
        soundBanksDir()
            .listFiles { file -> file.isFile && !file.name.startsWith(".") }
            ?.map { SoundBankInfo(fileName = it.name, sizeBytes = it.length()) }
            ?.sortedBy { it.fileName.lowercase() }
            .orEmpty()
    }

    suspend fun importSoundBank(uri: Uri): SoundBankImportResult = withContext(Dispatchers.IO) {
        val dir = soundBanksDir()
        val displayName = resolveDisplayName(uri).orEmpty().trim()
        val baseSanitized = displayName
            .ifEmpty { "custom_soundbank.dls" }
            .replace(Regex("[^A-Za-z0-9._() -]"), "_")
            .trim('.', ' ')
            .ifEmpty { "custom_soundbank.dls" }

        val tmpFile = File(dir, ".import_${UUID.randomUUID()}.tmp")
        try {
            val header = ByteArray(12)
            var headerRead = 0
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { src ->
                    tmpFile.outputStream().use { dst ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val n = src.read(buffer)
                            if (n <= 0) break
                            if (headerRead < 12) {
                                val take = minOf(12 - headerRead, n)
                                System.arraycopy(buffer, 0, header, headerRead, take)
                                headerRead += take
                            }
                            dst.write(buffer, 0, n)
                        }
                    }
                    true
                } ?: false
            }.getOrDefault(false)

            if (!copied || headerRead < 12) {
                tmpFile.delete()
                return@withContext SoundBankImportResult.Invalid("Could not read the selected file.")
            }

            val riffTag = String(header, 0, 4, Charsets.US_ASCII)
            val formTag = String(header, 8, 4, Charsets.US_ASCII)
            val targetExt = when {
                riffTag == "RIFF" && formTag == "DLS " -> ".dls"
                riffTag == "RIFF" && formTag == "sfbk" -> ".sf2"
                else -> {
                    tmpFile.delete()
                    return@withContext SoundBankImportResult.Invalid(
                        "Unsupported file. Please choose a valid .dls or .sf2 sound bank."
                    )
                }
            }

            val fileNameWithExt = if (baseSanitized.lowercase().endsWith(targetExt)) {
                baseSanitized
            } else {
                val stem = baseSanitized.substringBeforeLast('.').ifBlank { "custom_soundbank" }
                "$stem$targetExt"
            }

            var target = File(dir, fileNameWithExt)
            if (target.exists()) {
                val stem = fileNameWithExt.substringBeforeLast('.')
                var index = 2
                while (target.exists()) {
                    target = File(dir, "${stem}_$index$targetExt")
                    index++
                }
            }

            if (!tmpFile.renameTo(target)) {
                tmpFile.copyTo(target, overwrite = true)
                tmpFile.delete()
            }

            SoundBankImportResult.Imported(
                SoundBankInfo(fileName = target.name, sizeBytes = target.length())
            )
        } catch (t: Throwable) {
            tmpFile.delete()
            SoundBankImportResult.Invalid(t.message ?: "Failed to import sound bank.")
        }
    }

    suspend fun deleteSoundBank(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val cleanName = File(fileName).name
        if (cleanName.isBlank()) return@withContext false
        val target = File(soundBanksDir(), cleanName)
        val deleted = if (target.exists()) target.delete() else true
        if (deleted) {
            gameDao.clearSoundBankReferences(cleanName)
        }
        deleted
    }

    private fun saveCustomIconFromUri(uri: Uri): String? {
        return runCatching {
            val iconsDir = File(context.filesDir, "icons").apply { mkdirs() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 512) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val targetSize = 256
            val finalBitmap = if (decoded.width > targetSize || decoded.height > targetSize) {
                val scale = targetSize.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
                val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, w, h, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val outFile = File(iconsDir, "custom_icon_${UUID.randomUUID()}.png")
            outFile.outputStream().use { dst ->
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 95, dst)
            }
            finalBitmap.recycle()
            outFile.absolutePath
        }.getOrNull()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) return cursor.getString(idx)
                        }
                    }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun extractIconFromJar(jarFile: File, iconEntryPath: String?, iconsDir: File): String? {
        return runCatching {
            ZipFile(jarFile).use { zip ->
                val clean = iconEntryPath?.trim()?.removePrefix("/")?.takeIf { it.isNotBlank() }
                val entry = (if (clean != null) {
                    zip.getEntry(clean)
                        ?: zip.entries().asSequence().firstOrNull {
                            it.name.removePrefix("/").equals(clean, ignoreCase = true)
                        }
                } else null)
                    ?: zip.entries().asSequence().firstOrNull {
                        val lower = it.name.lowercase()
                        !it.isDirectory && (lower.endsWith("icon.png") || lower == "i.png" || lower.endsWith("/i.png"))
                    }
                    ?: return null
                val outFile = File(iconsDir, "icon_${UUID.randomUUID()}.png")
                zip.getInputStream(entry).use { src ->
                    outFile.outputStream().use { dst -> src.copyTo(dst) }
                }
                outFile.absolutePath
            }
        }.getOrNull()
    }
}
