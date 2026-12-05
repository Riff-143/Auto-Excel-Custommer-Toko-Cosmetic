package com.orderlist.ai.data.repo

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/** Writes the generated workbook to app storage and (on Android 10+) to the Downloads folder. */
class ExcelFileStore(private val context: Context) {

    fun exportsDirectory(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "exports").apply { mkdirs() }
    }

    fun write(fileName: String, bytes: ByteArray): File {
        val file = File(exportsDirectory(), fileName)
        file.writeBytes(bytes)
        return file
    }

    fun shareUri(file: File): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
    )

    /**
     * Copies the workbook into the public Downloads folder so it survives app data cleanup.
     * On Android 9 and older this needs a storage permission, so `null` is returned and the
     * caller falls back to the share sheet.
     */
    fun saveToDownloads(fileName: String, bytes: ByteArray): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ORDERLIST AI")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: return null
        resolver.openOutputStream(uri)?.use { output -> output.write(bytes) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    /** Deletes an exported file when its history entry is removed. */
    fun delete(filePath: String) {
        runCatching { File(filePath).delete() }
    }
}
