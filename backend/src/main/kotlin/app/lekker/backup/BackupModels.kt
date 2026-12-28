package app.lekker.backup

import kotlinx.serialization.Serializable

/** How often a household is backed up by itself: off, daily or weekly. */
val BACKUP_EVERY = setOf("off", "daily", "weekly")

/** The most automatic backups a household can keep. */
const val MAX_BACKUPS_KEPT = 30

/** How many of the backups someone asked for are kept, on top of the automatic ones. */
const val ASKED_FOR_KEPT = 5

@Serializable
data class BackupSettings(val every: String, val keep: Int)

@Serializable
data class BackupDto(
    val id: Long,
    val madeAt: String,
    val automatic: Boolean,
    val madeBy: String? = null,
    val sizeBytes: Long,
    val recipes: Int,
    val meals: Int,
    val photos: Int,
)

@Serializable
data class BackupsDto(
    val settings: BackupSettings,
    /** Set when the last automatic backup went wrong and there hasn't been a good one since. */
    val failedAt: String? = null,
    /** Newest first. */
    val backups: List<BackupDto>,
)
