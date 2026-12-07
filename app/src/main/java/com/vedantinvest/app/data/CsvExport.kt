package com.vedantinvest.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * CSV files like the website's exports (every value quoted, CRLF lines, a UTF-8 BOM so Excel
 * reads ₹ and Indian names correctly), shared through Android's share sheet: WhatsApp, Gmail,
 * Drive, or save to the phone.
 */
object CsvExport {
    private const val BOM = 0xFEFF

    fun csv(header: List<String>, rows: List<List<Any?>>): String =
        BOM.toChar() + (listOf(header) + rows).joinToString("\r\n") { row ->
            row.joinToString(",") { value -> "\"" + (value?.toString() ?: "").replace("\"", "\"\"") + "\"" }
        }

    fun share(context: Context, fileName: String, header: List<String>, rows: List<List<Any?>>) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeText(csv(header, rows), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, fileName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
