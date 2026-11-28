package com.vedantinvest.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.firebase.Firebase
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** A file picked on the phone */
data class PickedFile(val uri: Uri, val name: String, val size: Long, val mimeType: String)

const val MAX_ATTACHMENT_BYTES = 25L * 1024 * 1024

data class UploadedFile(val fileName: String, val fileId: String, val downloadURL: String, val fileType: String, val fileSize: Long)

/**
 * Uploads to Firebase Storage under the same paths and with the same settings as the website
 * (src/services/fileService.ts and taskService.ts), so files work the same from either.
 */
object Files {
    fun describe(context: Context, uri: Uri): PickedFile {
        var name = "file"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return PickedFile(uri, name, size, mime)
    }

    private suspend fun upload(context: Context, file: PickedFile, folder: String, metadata: StorageMetadata): UploadedFile {
        val path = "$folder/${System.currentTimeMillis()}_${file.name}"
        val ref = Firebase.storage.reference.child(path)
        val bytes = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
        } ?: throw IllegalStateException("Couldn't read ${file.name}")
        ref.putBytes(bytes, metadata).await()
        val url = ref.downloadUrl.await().toString()
        return UploadedFile(file.name, path, url, file.mimeType, bytes.size.toLong())
    }

    /** Opens in the browser (policy PDFs, client folder documents) */
    private fun viewMetadata(file: PickedFile) = StorageMetadata.Builder()
        .setContentType(file.mimeType)
        .setCustomMetadata("Access-Control-Allow-Origin", "*")
        .setCustomMetadata("uploadedBy", "vedant-investment-app")
        .build()

    /** Downloads when opened (claim documents) */
    private fun downloadMetadata(file: PickedFile) = StorageMetadata.Builder()
        .setContentType(file.mimeType)
        .setContentDisposition("attachment; filename=\"${file.name}\"")
        .setCacheControl("public, max-age=31536000")
        .build()

    suspend fun uploadPolicyDocument(context: Context, file: PickedFile, policyId: String? = null) =
        upload(context, file, if (policyId != null) "policies/$policyId" else "temp", viewMetadata(file))

    /**
     * Extra documents kept with a policy (its documentsFolder), in the folder the website uses:
     * {policyId}/documents/{folderName}
     */
    suspend fun uploadPolicyExtraDocument(context: Context, file: PickedFile, policyId: String, folderName: String) =
        upload(context, file, "policies/$policyId/documents/$folderName", viewMetadata(file))

    suspend fun uploadClaimDocument(context: Context, file: PickedFile, policyId: String) =
        upload(context, file, "claims/$policyId", downloadMetadata(file))

    suspend fun uploadClientFolderDocument(context: Context, file: PickedFile, folderId: String) =
        upload(context, file, "clientFolders/$folderId", viewMetadata(file))

    suspend fun uploadTaskAttachment(context: Context, file: PickedFile, taskId: String): TaskAttachment {
        val metadata = StorageMetadata.Builder()
            .setContentType(file.mimeType)
            .setContentDisposition("inline; filename=\"${file.name}\"")
            .setCacheControl("public, max-age=31536000")
            .build()
        val uploaded = upload(context, file, "tasks/$taskId", metadata)
        return TaskAttachment(uploaded.fileName, uploaded.downloadURL, uploaded.fileId, uploaded.fileSize, uploaded.fileType)
    }

    suspend fun delete(path: String) {
        runCatching { Firebase.storage.reference.child(path).delete().await() }
    }
}

fun StoredDocument.toMap(): Map<String, Any?> = mapOf(
    "fileName" to fileName,
    "fileId" to fileId,
    "downloadURL" to downloadURL,
    "fileType" to fileType,
    "fileSize" to fileSize,
    "uploadedAt" to uploadedAt?.let { com.google.firebase.Timestamp(it) },
    "uploadedByName" to uploadedByName,
).withoutNulls()
