package com.lumishelf.app.data.remote

import com.google.gson.annotations.SerializedName

data class CategoryDto(
    val id: String? = null,
    val name: String? = null,
    val slug: String? = null
)

data class StatsResponseDto(val books: Int? = null)

data class BookDto(
    val id: String? = null,
    @SerializedName("book_id") val bookId: String? = null,
    val title: String? = null,
    val author: String? = null,
    val description: String? = null,
    val subjects: String? = null,
    @SerializedName("preview_text") val previewText: String? = null,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("cover_image") val coverImage: String? = null,
    @SerializedName("source_url") val sourceUrl: String? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
    @SerializedName("source_name") val sourceName: String? = null,
    @SerializedName("gutenberg_id") val gutenbergId: String? = null,
    @SerializedName("published_year") val publishedYear: String? = null,
    val language: String? = null,
    val popularity: Int? = null,
    val categories: CategoryDto? = null,
    val category: String? = null
) {
    val cleanId: String get() = (id ?: bookId).orEmpty().trim()
    val categoryName: String get() = categories?.name ?: category ?: "General"

    val synopsis: String
        get() {
            val cleanDesc = description
                ?.replace(Regex("\\s*--\\s*"), " · ")
                ?.replace(Regex("\\s{2,}"), " ")
                ?.trim()
            if (!cleanDesc.isNullOrBlank()) return cleanDesc

            val cleanTopics = subjects
                ?.split(";")
                ?.map { part ->
                    part.replace(Regex("\\s*--\\s*"), ", ")
                        .replace(Regex("\\s{2,}"), " ")
                        .trim()
                }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.take(3)
                ?.joinToString(" · ")

            val authorLabel = author?.takeIf { it.isNotBlank() } ?: "a classic author"
            return if (!cleanTopics.isNullOrBlank()) {
                "An acclaimed ${categoryName.lowercase()} work by $authorLabel exploring $cleanTopics."
            } else {
                "A curated ${categoryName.lowercase()} edition by $authorLabel in the LumiShelf digital collection."
            }
        }

    val resolvedCoverUrl: String?
        get() {
            val raw = (coverUrl ?: coverImage)?.trim()
            if (!raw.isNullOrBlank()) return raw.replace("http://", "https://")
            val gid = gutenbergId?.trim()
            return if (!gid.isNullOrBlank()) "https://www.gutenberg.org/cache/epub/$gid/pg$gid.cover.medium.jpg" else null
        }

    val resolvedSiteUrl: String?
        get() = sourceUrl?.takeIf { it.isNotBlank() }
            ?: downloadUrl?.takeIf { it.isNotBlank() }
            ?: gutenbergId?.takeIf { it.isNotBlank() }?.let { "https://www.gutenberg.org/ebooks/$it" }
}

data class ReadDto(
    val id: String? = null,
    val title: String? = null,
    val author: String? = null,
    val category: String? = null,
    val content: String? = null,
    @SerializedName("preview_text") val previewText: String? = null
) {
    val readableText: String
        get() = content?.takeIf { it.isNotBlank() }
            ?: previewText?.takeIf { it.isNotBlank() }
            ?: "No chapter text is available for this edition."
}

data class DownloadResponseDto(
    @SerializedName("download_url") val downloadUrl: String? = null,
    val title: String? = null,
    val author: String? = null
)

data class QuotaDto(
    val role: String? = "guest",
    val used: Int = 0,
    val limit: Int? = 5,
    val remaining: Int? = 5,
    val unlimited: Boolean = false
) {
    val isAdmin: Boolean get() = unlimited || role.equals("admin", ignoreCase = true)
}

data class AiHistoryTurn(val role: String, val text: String)
data class AiChatRequest(val message: String, val history: List<AiHistoryTurn> = emptyList())
data class AiChatResponse(
    val reply: String? = null,
    @SerializedName("tools_used") val toolsUsed: List<String> = emptyList(),
    @SerializedName("library_updated") val libraryUpdated: Boolean = false,
    @SerializedName("auth_required") val authRequired: Boolean = false
)

data class FavoriteRequest(@SerializedName("book_id") val bookId: String)
data class FavoriteRowDto(
    val id: String? = null,
    @SerializedName("book_id") val bookId: String? = null,
    val books: BookDto? = null
)

data class FavoriteResponseDto(
    val ok: Boolean = true,
    val message: String? = null,
    val error: String? = null,
    @SerializedName("book_id") val bookId: String? = null
)

data class ApiErrorDto(
    val error: String? = null,
    val message: String? = null
)

data class SupabaseAuthRequest(val email: String, val password: String)
data class SupabaseRecoveryRequest(val email: String)
data class SupabaseUserDto(val id: String? = null, val email: String? = null)
data class SupabaseAuthResponse(
    @SerializedName("access_token") val access_token: String? = null,
    @SerializedName("refresh_token") val refresh_token: String? = null,
    val user: SupabaseUserDto? = null
)
data class SupabaseAuthError(
    val msg: String? = null,
    @SerializedName("error_description") val error_description: String? = null,
    val message: String? = null,
    val error: String? = null
)
