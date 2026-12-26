package com.lilybloom.music.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.settings.AppSettings
import java.io.FileNotFoundException

/** Storage Access Framework destination for a user-chosen folder, such as an SD card. */
internal object DownloadStoreSaf {
    private const val TAG = "LilyBloom Music"
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /** What an older build stored for every folder, right or wrong. */
    private const val LEGACY_LABEL = "Music/LilyBloom Music"

    class UnavailableException(message: String) : IllegalStateException(message)

    fun treeUri(): Uri? = AppSettings.customDownloadTreeUri.value
        .takeIf { it.isNotBlank() }
        ?.let(Uri::parse)

    /** Destination label from the granted tree itself. */
    fun displayName(tree: Uri, storedName: String = ""): String {
        val documentId = runCatching {
            if (DocumentsContract.isTreeUri(tree)) DocumentsContract.getTreeDocumentId(tree) else null
        }.getOrNull()
        if (documentId != null && DownloadFileIdentity.volumeOfDocumentId(documentId) != null) {
            return destinationLabel(documentId, displayName = null)
        }
        return storedName.takeIf { it.isNotBlank() && it != LEGACY_LABEL }
            ?: "Custom folder · Music/LilyBloom Music"
    }

    /** Validates the picked tree before its grant is persisted. */
    fun validateTree(context: Context, tree: Uri): String? {
        if (!DocumentsContract.isTreeUri(tree)) return null
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            ?: return null
        val document = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
        val info = runCatching { queryDocument(context, document) }.getOrNull() ?: return null
        if (info.mimeType != DocumentsContract.Document.MIME_TYPE_DIR) return null
        // A provider that reports flags and offers neither creating children
        // nor writing cannot take a download, however reachable it looks.
        val flags = info.flags
        if (flags != null &&
            flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE == 0 &&
            flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE == 0
        ) {
            return null
        }
        return destinationLabel(documentId, info.name)
    }

    /** Picker intent rooted at the removable volume's Music folder when Android exposes one. */
    fun sdMusicPickerIntent(context: Context): Intent {
        val storage = context.getSystemService(StorageManager::class.java)
        val volume = storage?.storageVolumes.orEmpty().firstOrNull {
            it.isRemovable && it.state == Environment.MEDIA_MOUNTED
        }
        // StorageVolume.createOpenDocumentTreeIntent arrived in API 29 and
        // this app still runs on API 26, where calling it crashes the picker.
        // The generic tree picker plus an initial uri roots those versions at
        // the same Music folder.
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            volume?.createOpenDocumentTreeIntent()
                ?: Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        }
        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
        )
        volume?.uuid?.takeIf { it.isNotBlank() }?.let { uuid ->
            intent.putExtra(
                DocumentsContract.EXTRA_INITIAL_URI,
                DocumentsContract.buildTreeDocumentUri(
                    EXTERNAL_STORAGE_AUTHORITY,
                    "$uuid:Music",
                ),
            )
        }
        return intent
    }

    fun requireTree(context: Context): Uri {
        val tree = treeUri() ?: throw UnavailableException(
            "Choose a download folder in Settings before downloading",
        )
        if (!DocumentsContract.isTreeUri(tree)) {
            throw UnavailableException(
                "The chosen download folder is not valid. Choose it again in Settings",
            )
        }
        val permitted = context.contentResolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && it.isWritePermission
        }
        if (!permitted) {
            throw UnavailableException(
                "Access to the chosen download folder was removed. Choose it again in Settings",
            )
        }
        val document = DocumentsContract.buildDocumentUriUsingTree(
            tree,
            DocumentsContract.getTreeDocumentId(tree),
        )
        val info = runCatching { queryDocument(context, document) }.getOrNull()
        if (info == null || info.mimeType != DocumentsContract.Document.MIME_TYPE_DIR) {
            throw UnavailableException(
                "The chosen download folder is unavailable. Reinsert the SD card or choose another folder",
            )
        }
        return tree
    }

    fun existing(context: Context, name: String): Uri? {
        val tree = requireTree(context)
        val target = targetFolder(context, tree, create = false) ?: return null
        // FAT volumes are case-insensitive: "Song.m4a" already there means a
        // second "song.m4a" would be renamed by the provider, not created.
        val matches = children(context, tree, target.documentId)
            .filter { it.name.equals(name, ignoreCase = true) }
        return (matches.firstOrNull { !it.isDirectory } ?: matches.firstOrNull())?.uri
    }

    fun begin(context: Context, name: String, mimeType: String): DownloadStore.Pending {
        val tree = requireTree(context)
        val target = targetFolder(context, tree, create = true)
            ?: throw UnavailableException("Could not open Music/LilyBloom Music on the SD card")
        val partName = ".$name.part"
        children(context, tree, target.documentId)
            .filter { it.name.equals(partName, ignoreCase = true) }
            .forEach { stale ->
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, stale.uri) }
            }
        val parent = target.uri
        val part = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parent,
                "application/octet-stream",
                partName,
            )
        }.getOrElse { cause ->
            throw UnavailableException(
                "Could not create a download in the chosen folder: ${cause.message ?: "folder unavailable"}",
            )
        } ?: throw UnavailableException("Could not create a download in the chosen folder")
        return DownloadStore.Pending(
            context = context,
            uri = part,
            name = name,
            part = null,
            target = null,
            safPartUri = part,
            safParentUri = parent,
            safMimeType = mimeType,
        )
    }

    fun commit(
        context: Context,
        parent: Uri,
        part: Uri,
        name: String,
        mimeType: String,
    ): Uri {
        val renamed = runCatching {
            DocumentsContract.renameDocument(context.contentResolver, part, name)
        }.onFailure {
            Log.w(TAG, "could not rename SAF download $name: ${it.message}")
        }.getOrNull()
        // A non-null rename moved the file, whatever the provider decided to
        // call it ("Name (1).m4a" when a same-named file appeared meanwhile).
        // Copying it again under the wanted name would leave two of them.
        if (renamed != null && acceptRenamed(queryName(context, renamed), name)) return renamed

        val target = DocumentsContract.createDocument(
            context.contentResolver,
            parent,
            mimeType,
            name,
        ) ?: error("Could not finish writing $name in the chosen folder")
        try {
            val input = context.contentResolver.openInputStream(part)
                ?: error("Could not read the finished download")
            val output = context.contentResolver.openOutputStream(target, "wt")
                ?: error("Could not finish writing $name in the chosen folder")
            input.use { source -> output.use { sink -> source.copyTo(sink) } }
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
            throw t
        }
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, part) }
        return target
    }

    /** Whether a rename result is the finished file, rather than the `.part` left as it was. */
    internal fun acceptRenamed(renamedName: String?, wantedName: String): Boolean =
        !renamedName.isNullOrBlank() &&
            !renamedName.equals(".$wantedName.part", ignoreCase = true)

    fun abort(context: Context, part: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, part) }
    }

    fun availableBytes(context: Context): Long {
        val tree = requireTree(context)
        val treeDocumentId = DocumentsContract.getTreeDocumentId(tree)
        val roots = DocumentsContract.buildRootsUri(tree.authority ?: return Long.MAX_VALUE)
        return runCatching {
            context.contentResolver.query(
                roots,
                arrayOf(
                    DocumentsContract.Root.COLUMN_ROOT_ID,
                    DocumentsContract.Root.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Root.COLUMN_AVAILABLE_BYTES,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val rootIdIndex = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_ROOT_ID)
                val documentIndex = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_DOCUMENT_ID)
                val availableIndex = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES)
                while (cursor.moveToNext()) {
                    val rootId = if (rootIdIndex >= 0) cursor.getString(rootIdIndex) else null
                    val documentId = if (documentIndex >= 0) cursor.getString(documentIndex) else null
                    if (rootMatches(treeDocumentId, rootId, documentId) &&
                        availableIndex >= 0 && !cursor.isNull(availableIndex)
                    ) {
                        return@use cursor.getLong(availableIndex)
                    }
                }
                Long.MAX_VALUE
            } ?: Long.MAX_VALUE
        }.getOrDefault(Long.MAX_VALUE)
    }

    /** Whether one roots row is the volume [treeDocumentId] sits on. */
    internal fun rootMatches(treeDocumentId: String, rootId: String?, rootDocumentId: String?): Boolean {
        if (!rootDocumentId.isNullOrBlank()) {
            if (treeDocumentId == rootDocumentId) return true
            // A volume root id ends at the colon ("XXXX:"); anything under it
            // starts with it. A plain prefix test would also match a sibling
            // volume whose id merely begins with the same characters.
            if (rootDocumentId.endsWith(':') && treeDocumentId.startsWith(rootDocumentId)) return true
            if (treeDocumentId.startsWith("$rootDocumentId/")) return true
        }
        val volume = DownloadFileIdentity.volumeOfDocumentId(treeDocumentId) ?: return false
        return !rootId.isNullOrBlank() && rootId.equals(volume, ignoreCase = true)
    }

    /** Unreachable now, as opposed to deleted from a mounted volume. */
    fun isUnavailable(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val volume = DownloadFileIdentity.volumeOfPath(uri.path) ?: return false
            return volume != "primary" && !volumeMounted(context, volume)
        }
        if (uri.authority == MediaStore.AUTHORITY) return mediaStoreUnavailable(context, uri)
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            ?: return false
        if (uri.authority == EXTERNAL_STORAGE_AUTHORITY) {
            val volume = DownloadFileIdentity.volumeOfDocumentId(documentId) ?: return false
            if (volume != "primary" && !volumeMounted(context, volume)) return true
            return try {
                // The volume is mounted: no row means the file was deleted,
                // while a row that will not open is still a file to keep.
                queryDocument(context, uri) != null
            } catch (e: SecurityException) {
                true
            } catch (e: FileNotFoundException) {
                false
            } catch (e: Exception) {
                // The provider itself is not answering; that is not a deletion.
                true
            }
        }
        return try {
            queryDocument(context, uri) != null
        } catch (e: Exception) {
            // Another provider (a cloud drive, say) being unreachable or
            // refusing access says nothing about whether the file exists.
            true
        }
    }

    /**
     * A MediaStore row carries no volume in its uri, and the scanner drops a
     * card's rows while the card is out. A missing row therefore only proves
     * deletion when no removable volume is sitting unmounted.
     */
    private fun mediaStoreUnavailable(context: Context, uri: Uri): Boolean {
        val rowExists = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID),
                null,
                null,
                null,
            )?.use { it.moveToFirst() } == true
        }.getOrElse { return true }
        if (rowExists) return true
        return removableVolumeUnmounted(context)
    }

    private fun volumeMounted(context: Context, volume: String): Boolean {
        if (volume.equals("primary", ignoreCase = true)) return true
        val storage = context.getSystemService(StorageManager::class.java) ?: return false
        val match = storage.storageVolumes.firstOrNull {
            it.uuid?.equals(volume, ignoreCase = true) == true
        } ?: return false
        return isMounted(match)
    }

    private fun removableVolumeUnmounted(context: Context): Boolean {
        val storage = context.getSystemService(StorageManager::class.java) ?: return false
        return storage.storageVolumes.any { it.isRemovable && !isMounted(it) }
    }

    private fun isMounted(volume: StorageVolume): Boolean =
        volume.state == Environment.MEDIA_MOUNTED ||
            volume.state == Environment.MEDIA_MOUNTED_READ_ONLY

    /**
    internal fun targetSegments(documentId: String?, displayName: String?): List<String> =
        DownloadSafPath.targetSegments(documentId, displayName)

    internal fun destinationLabel(documentId: String?, displayName: String?): String =
        DownloadSafPath.destinationLabel(documentId, displayName)

    private data class Child(
        val uri: Uri,
        val name: String,
        val documentId: String = "",
        val mimeType: String? = null,
    ) {
        val isDirectory: Boolean get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    private data class DocumentInfo(val name: String?, val mimeType: String?, val flags: Int?)

    /** Music/LilyBloom Music under the granted tree, without nesting it inside itself. */
    private fun targetFolder(context: Context, tree: Uri, create: Boolean): Child? {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        var folder = Child(rootUri, queryName(context, rootUri).orEmpty(), rootId)
        for (segment in targetSegments(rootId, folder.name)) {
            folder = childFolder(context, tree, folder, segment, create) ?: return null
        }
        return folder
    }

    private fun childFolder(
        context: Context,
        tree: Uri,
        parent: Child,
        name: String,
        create: Boolean,
    ): Child? {
        val matches = children(context, tree, parent.documentId)
            .filter { it.name.equals(name, ignoreCase = true) }
        matches.firstOrNull { it.isDirectory }?.let { return it }
        if (matches.isNotEmpty()) {
            throw UnavailableException(
                "A file named $name is in the way of the download folder. Rename it or choose another folder",
            )
        }
        if (!create) return null
        val uri = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parent.uri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            )
        }.getOrNull() ?: return null
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            ?: return null
        return Child(
            uri,
            queryName(context, uri) ?: name,
            documentId,
            DocumentsContract.Document.MIME_TYPE_DIR,
        )
    }

    private fun children(
        context: Context,
        tree: Uri,
        parentDocumentId: String = DocumentsContract.getTreeDocumentId(tree),
    ): List<Child> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree,
            parentDocumentId,
        )
        return runCatching {
            val cursor = context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null,
                null,
                null,
            ) ?: throw UnavailableException("The chosen download folder is unavailable")
            cursor.use {
                val idIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                buildList {
                    while (it.moveToNext()) {
                        val id = if (idIndex >= 0) it.getString(idIndex) else null
                        val name = if (nameIndex >= 0) it.getString(nameIndex) else null
                        if (!id.isNullOrBlank() && !name.isNullOrBlank()) {
                            add(
                                Child(
                                    DocumentsContract.buildDocumentUriUsingTree(tree, id),
                                    name,
                                    id,
                                    if (mimeIndex >= 0) it.getString(mimeIndex) else null,
                                ),
                            )
                        }
                    }
                }
            }
        }.getOrElse { cause ->
            if (cause is UnavailableException) throw cause
            throw UnavailableException(
                "The chosen download folder is unavailable: ${cause.message ?: "folder unavailable"}",
            )
        }
    }

    private fun queryDocument(context: Context, uri: Uri): DocumentInfo? {
        val cursor = context.contentResolver.query(
            uri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_FLAGS,
            ),
            null,
            null,
            null,
        ) ?: return null
        return cursor.use {
            if (!it.moveToFirst()) return@use null
            val nameIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val flagsIndex = it.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            DocumentInfo(
                name = if (nameIndex >= 0) it.getString(nameIndex) else null,
                mimeType = if (mimeIndex >= 0) it.getString(mimeIndex) else null,
                flags = if (flagsIndex >= 0 && !it.isNull(flagsIndex)) it.getInt(flagsIndex) else null,
            )
        }
    }

    private fun queryName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
