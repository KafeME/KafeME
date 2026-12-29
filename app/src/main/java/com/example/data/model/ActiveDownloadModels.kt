package com.example.data.model

enum class ActiveDownloadKind {
    GAME,
    SYSTEM_ROM,
    APP_UPDATE
}

enum class ActiveDownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    INSTALLING,
    READY_TO_INSTALL,
    ERROR
}

data class ActiveDownloadItem(
    val id: String,
    val kind: ActiveDownloadKind,
    val fileName: String,
    val subtitle: String = "",
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val progressFraction: Float? = null,
    val status: ActiveDownloadStatus = ActiveDownloadStatus.DOWNLOADING,
    val errorMessage: String? = null,
    val storeKey: String? = null,
    val displayName: String? = null,
    val iconUrl: String? = null
) {
    val percentageInt: Int?
        get() = progressFraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
            ?: if (totalBytes > 0L && bytesDownloaded >= 0L) {
                ((bytesDownloaded.toFloat() / totalBytes.toFloat()) * 100f).toInt().coerceIn(0, 100)
            } else {
                null
            }

    val effectiveFraction: Float?
        get() = progressFraction
            ?: if (totalBytes > 0L && bytesDownloaded >= 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }

    val pillName: String
        get() = displayName?.takeIf { it.isNotBlank() } ?: fileName

    val pillStatusLabel: String
        get() = when (status) {
            ActiveDownloadStatus.READY_TO_INSTALL -> "Ready to install"
            ActiveDownloadStatus.QUEUED -> subtitle
                .removePrefix("Queued · ")
                .removePrefix("Queued • ")
                .ifBlank { "Waiting to start" }
            ActiveDownloadStatus.PAUSED -> "Paused"
            ActiveDownloadStatus.INSTALLING -> subtitle.ifBlank { "Installing…" }
            ActiveDownloadStatus.ERROR -> errorMessage?.takeIf { it.isNotBlank() } ?: "Download failed"
            ActiveDownloadStatus.DOWNLOADING -> "Downloading…"
        }

    val pillTitle: String
        get() = when (status) {
            ActiveDownloadStatus.READY_TO_INSTALL -> "Ready to install"
            ActiveDownloadStatus.QUEUED -> "Queued ($pillName)"
            ActiveDownloadStatus.PAUSED -> "Paused ($pillName)"
            ActiveDownloadStatus.INSTALLING -> "Installing $pillName"
            ActiveDownloadStatus.ERROR -> "Failed ($pillName)"
            ActiveDownloadStatus.DOWNLOADING -> "Downloading $pillName"
        }
}

fun formatDownloadSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${Math.round(bytes / 1024.0)} KB"
    else -> "$bytes B"
}
