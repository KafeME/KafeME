package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ResolutionProfile(
    val width: Int,
    val height: Int,
    val label: String,
    val isLandscape: Boolean
) {
    PORTRAIT_240X320(
        width = 240,
        height = 320,
        label = "240×320",
        isLandscape = false
    ),
    LANDSCAPE_320X240(
        width = 320,
        height = 240,
        label = "320×240",
        isLandscape = true
    );

    companion object {
        fun fromDimensions(width: Int, height: Int): ResolutionProfile? = when {
            width == 240 && height == 320 -> PORTRAIT_240X320
            width == 320 && height == 240 -> LANDSCAPE_320X240
            else -> null
        }

        fun fromStorageKey(key: String): ResolutionProfile =
            entries.firstOrNull { it.name == key } ?: PORTRAIT_240X320
    }
}

enum class GamePlatform {
    J2ME,
    SYMBIAN
}

enum class GameSourceType {
    BUNDLED_MIDLET,
    IMPORTED_JAR,
    STORE_SYMBIAN
}

@Entity(tableName = "j2me_games")
data class J2meGame(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val vendor: String,
    val version: String,
    val midletClass: String,
    val resolutionKey: String,
    val sourceType: String,
    val bundledKey: String? = null,
    val jarLocalPath: String? = null,
    val iconLocalPath: String? = null,
    val description: String = "",
    val accentHex: Long = 0xFF7B2CBF,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val platform: String = GamePlatform.J2ME.name,
    val symbianUid: Long = 0L,
    val symbianPackagePath: String? = null,
    val linkedJ2meId: String? = null,
    val soundBank: String? = null,
    val shaderPreset: String? = null
) {
    val resolution: ResolutionProfile
        get() = ResolutionProfile.fromStorageKey(resolutionKey)

    val source: GameSourceType
        get() = when (sourceType) {
            GameSourceType.IMPORTED_JAR.name -> GameSourceType.IMPORTED_JAR
            GameSourceType.STORE_SYMBIAN.name -> GameSourceType.STORE_SYMBIAN
            else -> GameSourceType.BUNDLED_MIDLET
        }

    val isSymbian: Boolean
        get() = platform == GamePlatform.SYMBIAN.name || sourceType == GameSourceType.STORE_SYMBIAN.name
}
