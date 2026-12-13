package com.drivefoldersync.app.data

enum class SyncDirection(val label: String, val description: String) {
    BIDIRECTIONAL(
        label = "Bidirectional (Two-Way)",
        description = "Syncs changes both ways between your phone folder and Google Drive."
    ),
    UPLOAD_ONLY(
        label = "Upload Only (Phone -> Drive)",
        description = "Copies new and updated phone files to Google Drive without altering phone files."
    ),
    DOWNLOAD_ONLY(
        label = "Download Only (Drive -> Phone)",
        description = "Downloads new and updated Google Drive files to your phone without altering Drive."
    )
}

enum class ConflictPolicy(val label: String, val description: String) {
    KEEP_BOTH(
        label = "Keep Both (Safest)",
        description = "Saves a conflict copy when both sides were edited since the last sync."
    ),
    NEWEST_WINS(
        label = "Newest File Wins",
        description = "Keeps whichever file has the newer modification timestamp."
    ),
    LOCAL_WINS(
        label = "Phone Wins",
        description = "Overwrites the Google Drive version with the phone version."
    ),
    REMOTE_WINS(
        label = "Google Drive Wins",
        description = "Overwrites the phone version with the Google Drive version."
    )
}

enum class SyncInterval(val label: String, val minutes: Long) {
    MANUAL("Manual only", 0L),
    MINUTES_15("Every 15 minutes", 15L),
    MINUTES_30("Every 30 minutes", 30L),
    HOURLY("Every hour", 60L),
    EVERY_6_HOURS("Every 6 hours", 360L),
    DAILY("Once a day", 1440L)
}
