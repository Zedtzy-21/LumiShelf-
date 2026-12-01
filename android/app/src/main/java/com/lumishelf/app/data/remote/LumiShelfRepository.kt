package com.lumishelf.app.data.remote

import com.google.gson.Gson
import com.lumishelf.app.data.local.DownloadedFileRecord
import com.lumishelf.app.data.local.LocalDownloadsStore

class LumiShelfRepository(private val api: LumiShelfApi, private val localDownloads: LocalDownloadsStore) {
 private val gson = Gson()

 suspend fun fetchAllBooks(): List<BookDto> {
  val all = mutableListOf<BookDto>()
  var offset = 0
  while (true) {
   val r = api.books(limit = 100, offset = offset)
   if (!r.isSuccessful) throw apiError(r.code(), r.errorBody()?.string())
   val page = r.body().orEmpty()
   all += page
   if (page.size < 100) break
   offset += page.size
   if (offset >= 5000) break
  }
  return all.distinctBy { it.cleanId.ifBlank { it.title ?: it.hashCode().toString() } }
 }

 suspend fun categories() = checked(api.categories())
 suspend fun stats() = checked(api.stats())
 suspend fun quota() = checked(api.quota())
 suspend fun favorites() = checked(api.favorites())
 suspend fun addFavorite(id: String) = checked(api.addFavorite(id.trim()))
 suspend fun removeFavorite(id: String) = checked(api.removeFavorite(id.trim()))
 suspend fun chat(message: String, history: List<AiHistoryTurn>) =
  checked(api.chat(AiChatRequest(message, history.takeLast(6))))
 suspend fun read(id: String) = checked(api.read(id.trim()))
 suspend fun requestDownload(id: String) = checked(api.download(id.trim()))

 val downloadedFiles get() = localDownloads.records
 suspend fun recordDownload(record: DownloadedFileRecord) = localDownloads.add(record)

 private fun <T> checked(r: retrofit2.Response<T>): T {
  if (!r.isSuccessful) throw apiError(r.code(), r.errorBody()?.string())
  return r.body() ?: throw IllegalStateException("The server returned an empty response.")
 }

 private fun apiError(code: Int, raw: String?): IllegalStateException {
  val e = runCatching { gson.fromJson(raw, ApiErrorDto::class.java) }.getOrNull()
  val msg = e?.error ?: "Request failed (HTTP $code)."
  return IllegalStateException(if (code == 403 || code == 429) "$msg|QUOTA:$code" else msg)
 }
}