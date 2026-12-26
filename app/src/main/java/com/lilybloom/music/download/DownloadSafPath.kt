package com.lilybloom.music.download

internal object DownloadSafPath {
    /** The folders to create under the chosen tree to reach the downloads folder.
     *
     * Choosing the SD root, its Music folder or the LilyBloom Music folder
     * itself all land in the same place; appending Music/LilyBloom Music
     * blindly nested a second copy inside the last two.
     */
    internal fun targetSegments(documentId: String?, displayName: String?): List<String> {
        val path = pathSegments(documentId, displayName)
        return when {
            path.lastOrNull().equals(DownloadStore.FOLDER, ignoreCase = true) -> emptyList()
            path.lastOrNull().equals("Music", ignoreCase = true) -> listOf(DownloadStore.FOLDER)
            else -> listOf("Music", DownloadStore.FOLDER)
        }
    }

    /** Where downloads under this tree will live, for the Settings row. */
    internal fun destinationLabel(documentId: String?, displayName: String?): String {
        val volume = DownloadFileIdentity.volumeOfDocumentId(documentId)
        val path = pathSegments(documentId, displayName) + targetSegments(documentId, displayName)
        val folder = path.joinToString("/").ifBlank { "Music/${DownloadStore.FOLDER}" }
        return when (volume) {
            null -> folder
            "primary" -> "Internal storage · $folder"
            else -> "SD card · $folder"
        }
    }

    /** The chosen folder's own path segments, from its document id when it has one. */
    private fun pathSegments(documentId: String?, displayName: String?): List<String> {
        if (DownloadFileIdentity.volumeOfDocumentId(documentId) != null) {
            return documentId.orEmpty()
                .substringAfter(':', "")
                .split('/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        // An opaque provider id says nothing about the path; the folder's own
        // name is all there is, and it still tells Music from LilyBloom Music.
        return listOfNotNull(displayName?.trim()?.takeIf { it.isNotEmpty() })
    }

}
