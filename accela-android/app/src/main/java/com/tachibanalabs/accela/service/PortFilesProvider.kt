package com.tachibanalabs.accela.service

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.data.GameNativeConfigFile
import com.tachibanalabs.accela.data.ports.PortStore
import com.tachibanalabs.accela.ui.i18n.tr
import java.io.File
import java.io.FileNotFoundException

/**
 * "ACCELA" in Android's file picker. When an Android version asks for a file of the game, or GameNative
 * for a configuration, the file is right there, among the recent ones, instead of three folders deep.
 * It never shows anything else, and Android only lets the picker itself in.
 */
class PortFilesProvider : DocumentsProvider() {
    private val files: List<File>
        get() = requireNotNull(context).filesDir.let { GameNativeConfigFile.offered(it) + PortStore.of(it).files() }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: ROOT).apply {
        if (files.isEmpty()) return@apply
        newRow()
            .add(Root.COLUMN_ROOT_ID, ID)
            .add(Root.COLUMN_DOCUMENT_ID, ID)
            .add(Root.COLUMN_TITLE, "ACCELA")
            .add(Root.COLUMN_SUMMARY, tr("Files for your games", "Arquivos para seus jogos"))
            .add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            .add(Root.COLUMN_FLAGS, Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_RECENTS)
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = MatrixCursor(projection ?: DOCUMENT).apply {
        if (documentId == ID) {
            newRow()
                .add(Document.COLUMN_DOCUMENT_ID, ID)
                .add(Document.COLUMN_DISPLAY_NAME, "ACCELA")
                .add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                .add(Document.COLUMN_FLAGS, 0)
        } else {
            add(find(documentId))
        }
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor = list(projection)

    override fun queryRecentDocuments(rootId: String, projection: Array<out String>?): Cursor = list(projection)

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        return ParcelFileDescriptor.open(find(documentId), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun list(projection: Array<out String>?) = MatrixCursor(projection ?: DOCUMENT).apply { files.forEach { add(it) } }

    private fun MatrixCursor.add(file: File) {
        newRow()
            .add(Document.COLUMN_DOCUMENT_ID, file.path)
            .add(Document.COLUMN_DISPLAY_NAME, file.name)
            .add(Document.COLUMN_SUMMARY, file.parentFile?.name)
            .add(Document.COLUMN_SIZE, file.length())
            .add(Document.COLUMN_MIME_TYPE, mimeType(file))
            .add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            .add(Document.COLUMN_FLAGS, 0)
    }

    private fun find(id: String): File = files.firstOrNull { it.path == id } ?: throw FileNotFoundException(id)

    private fun mimeType(file: File) = when (file.extension.lowercase()) {
        "zip" -> "application/zip"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }

    companion object {
        private const val ID = "accela"
        private val ROOT = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_ICON, Root.COLUMN_FLAGS)
        private val DOCUMENT = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SUMMARY, Document.COLUMN_SIZE,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )

        fun authority(packageName: String) = "$packageName.files"
        fun rootsUri(packageName: String) = android.provider.DocumentsContract.buildRootsUri(authority(packageName))
    }
}
