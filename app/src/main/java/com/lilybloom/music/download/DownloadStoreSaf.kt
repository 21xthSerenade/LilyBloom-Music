package com.lilybloom.music.download

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.content.Intent
import android.os.Environment
import android.os.storage.StorageManager
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.settings.AppSettings

/** Storage Access Framework destination for a user-chosen folder, such as an SD card. */
internal object DownloadStoreSaf {
    private const val TAG = "LilyBloom Music"

    class UnavailableException(message: String) : IllegalStateException(message)

    fun treeUri(): Uri? = AppSettings.customDownloadTreeUri.value
        .takeIf { it.isNotBlank() }
        ?.let(Uri::parse)

    fun displayName(context: Context, tree: Uri): String = "Music/LilyBloom Music"

    /** Picker intent rooted at the removable volume's Music folder when Android exposes one. */
    fun sdMusicPickerIntent(context: Context): Intent {
        val storage = context.getSystemService(StorageManager::class.java)
        val volume = storage?.storageVolumes?.firstOrNull {
            it.isRemovable && it.state == Environment.MEDIA_MOUNTED
        }
        val intent = volume?.createOpenDocumentTreeIntent()
            ?: Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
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
                    "com.android.externalstorage.documents",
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
        val available = runCatching {
            context.contentResolver.query(
                document,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )?.use { it.moveToFirst() } == true
        }.getOrDefault(false)
        if (!available) {
            throw UnavailableException(
                "The chosen download folder is unavailable. Reinsert the SD card or choose another folder",
            )
        }
        return tree
    }

    fun existing(context: Context, name: String): Uri? {
        val tree = requireTree(context)
        val target = targetFolder(context, tree, create = false) ?: return null
        return children(context, tree, target.documentId)
            .firstOrNull { it.name == name }?.uri
    }

    fun begin(context: Context, name: String, mimeType: String): DownloadStore.Pending {
        val tree = requireTree(context)
        val target = targetFolder(context, tree, create = true)
            ?: throw UnavailableException("Could not open Music/LilyBloom Music on the SD card")
        val partName = ".$name.part"
        children(context, tree, target.documentId)
            .firstOrNull { it.name == partName }
            ?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it.uri) } }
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
            safTreeUri = parent,
            safMimeType = mimeType,
        )
    }

    fun commit(
        context: Context,
        tree: Uri,
        part: Uri,
        name: String,
        mimeType: String,
    ): Uri {
        val renamed = runCatching {
            DocumentsContract.renameDocument(context.contentResolver, part, name)
        }.onFailure {
            Log.w(TAG, "could not rename SAF download $name: ${it.message}")
        }.getOrNull()
        if (renamed != null && queryName(context, renamed) == name) return renamed

        val parent = tree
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
                    val matches = documentId == treeDocumentId ||
                        (!rootId.isNullOrBlank() && treeDocumentId.startsWith(rootId))
                    if (matches && availableIndex >= 0 && !cursor.isNull(availableIndex)) {
                        return@use cursor.getLong(availableIndex)
                    }
                }
                Long.MAX_VALUE
            } ?: Long.MAX_VALUE
        }.getOrDefault(Long.MAX_VALUE)
    }

    /** Whether [uri] belongs to the chosen tree but cannot currently be reached. */
    fun isUnavailable(context: Context, uri: Uri): Boolean {
        val tree = treeUri() ?: return false
        if (uri.authority != tree.authority) return false
        val treeDocumentId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            ?: return false
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            ?: return false
        val root = treeDocumentId.substringBefore(':')
        if (!documentId.startsWith(root)) return false
        return runCatching { requireTree(context) }.isFailure
    }

    private data class Child(val uri: Uri, val name: String, val documentId: String = "")

    /** Music/LilyBloom Music under the granted SD root or its Music folder. */
    private fun targetFolder(context: Context, tree: Uri, create: Boolean): Child? {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val root = Child(
            DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
            queryName(context, DocumentsContract.buildDocumentUriUsingTree(tree, rootId)).orEmpty(),
            rootId,
        )
        val music = if (root.name.equals("Music", ignoreCase = true)) {
            root
        } else {
            childFolder(context, tree, root, "Music", create) ?: return null
        }
        return childFolder(context, tree, music, "LilyBloom Music", create)
    }

    private fun childFolder(
        context: Context,
        tree: Uri,
        parent: Child,
        name: String,
        create: Boolean,
    ): Child? {
        children(context, tree, parent.documentId)
            .firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?.let { return it }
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
        return Child(uri, queryName(context, uri) ?: name, documentId)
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
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                buildList {
                    while (cursor.moveToNext()) {
                        val id = if (idIndex >= 0) cursor.getString(idIndex) else null
                        val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                        if (!id.isNullOrBlank() && !name.isNullOrBlank()) {
                            add(
                                Child(
                                    DocumentsContract.buildDocumentUriUsingTree(tree, id),
                                    name,
                                    id,
                                ),
                            )
                        }
                    }
                }
            }.orEmpty()
        }.getOrElse { cause ->
            throw UnavailableException(
                "The chosen download folder is unavailable: ${cause.message ?: "folder unavailable"}",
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
