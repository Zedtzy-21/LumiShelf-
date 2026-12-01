package com.lumishelf.app.data.remote

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.lumishelf.app.data.local.DownloadedFileRecord

class DownloadCoordinator(private val context: Context) {
 fun enqueue(bookId: String, title: String, url: String): Long {
  require(url.startsWith("https://", true) || url.startsWith("http://", true)) {
   "The backend did not return a valid download URL."
  }
  val cleanId = bookId.trim().take(12)
  val safe = title.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifBlank { "LumiShelf_Book_$cleanId" }
  val extension = (Uri.parse(url).lastPathSegment?.substringAfterLast('.', "pdf") ?: "pdf")
   .lowercase()
   .let { if (it in listOf("pdf", "epub")) it else "pdf" }
  val req = DownloadManager.Request(Uri.parse(url))
   .setTitle(title)
   .setDescription("Downloading from LumiShelf")
   .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
   .setAllowedOverMetered(true)
   .setAllowedOverRoaming(true)
   .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "LumiShelf/${safe}_$cleanId.$extension")
  return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
 }

 fun status(downloadId: Long): Int? {
  val query = DownloadManager.Query().setFilterById(downloadId)
  val cursor = (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).query(query) ?: return null
  cursor.use {
   if (!it.moveToFirst()) return null
   return it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
  }
 }

 fun record(bookId: String, title: String, downloadId: Long) =
  DownloadedFileRecord(bookId.trim(), title, "Downloads/LumiShelf", downloadId, System.currentTimeMillis())
}