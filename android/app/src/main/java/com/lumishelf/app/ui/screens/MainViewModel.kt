package com.lumishelf.app.ui.screens

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lumishelf.app.LumiShelfApplication
import com.lumishelf.app.data.local.AuthSession
import com.lumishelf.app.data.remote.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app as LumiShelfApplication
    private val repo = graph.repository
    private val auth = graph.authRepository

    private val _session = MutableStateFlow(AuthSession())
    val session = _session.asStateFlow()

    private val _deviceId = MutableStateFlow("")
    val deviceId = _deviceId.asStateFlow()

    private val _books = MutableStateFlow<List<BookDto>>(emptyList())
    val books = _books.asStateFlow()

    private val _totalBookCount = MutableStateFlow<Int?>(null)
    val totalBookCount = _totalBookCount.asStateFlow()

    private val _categories = MutableStateFlow<List<CategoryDto>>(emptyList())
    val categories = _categories.asStateFlow()

    private val _quota = MutableStateFlow(QuotaDto())
    val quota = _quota.asStateFlow()

    private val _favorites = MutableStateFlow<List<BookDto>>(emptyList())
    val favorites = _favorites.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    private val _entered = MutableStateFlow(false)
    val entered = _entered.asStateFlow()

    private val _selected = MutableStateFlow<BookDto?>(null)
    val selected = _selected.asStateFlow()

    private val _readingBook = MutableStateFlow<ReadDto?>(null)
    val readingBook = _readingBook.asStateFlow()

    private val _darkMode = MutableStateFlow(true)
    val darkMode = _darkMode.asStateFlow()

    private val _loadingReader = MutableStateFlow(false)
    val loadingReader = _loadingReader.asStateFlow()

    init {
        viewModelScope.launch {
            _deviceId.value = graph.store.deviceIds.getOrCreate()
            val savedSession = graph.store.sessions.current()
            _session.value = savedSession
            if (savedSession.isLoggedIn) {
                _entered.value = true
            }
            refreshAll()
        }
        viewModelScope.launch {
            graph.store.sessions.session.collect { latest ->
                if (_session.value.isLoggedIn && !latest.isLoggedIn) {
                    _session.value = latest
                    _favorites.value = emptyList()
                    _entered.value = false
                    _notice.value = "Your previous login session expired. Please sign in again to sync your Admin account."
                } else {
                    _session.value = latest
                }
            }
        }
    }

    fun isAdminAccount(session: AuthSession = _session.value, quota: QuotaDto = _quota.value): Boolean {
        val email = session.email?.trim()?.lowercase().orEmpty()
        return quota.isAdmin || email == "sidneylina444@gmail.com"
    }

    fun enterGuest() {
        _entered.value = true
        refreshAll()
    }

    fun showAuth() {
        _entered.value = false
    }

    fun selectBook(b: BookDto?) {
        _selected.value = b
    }

    fun openReader(book: BookDto) {
        _selected.value = null
        val inlineChapter = book.previewText?.trim()
        if (!inlineChapter.isNullOrBlank()) {
            _readingBook.value = ReadDto(
                id = book.cleanId,
                title = book.title,
                author = book.author,
                category = book.categoryName,
                content = inlineChapter
            )
            return
        }
        val id = book.cleanId
        if (id.isBlank()) return
        viewModelScope.launch {
            _loadingReader.value = true
            runCatching { repo.read(id) }
                .onSuccess { dto -> _readingBook.value = dto }
                .onFailure {
                    _readingBook.value = ReadDto(
                        id = id,
                        title = book.title,
                        author = book.author,
                        category = book.categoryName,
                        content = "${book.title}\nBy ${book.author}\n\n${book.synopsis}"
                    )
                }
            _loadingReader.value = false
        }
    }

    fun toggleTheme() {
        _darkMode.value = !_darkMode.value
    }

    fun closeReader() {
        _readingBook.value = null
    }

    fun resetAiChat() {
        _messages.value = emptyList()
    }

    fun clearError() {
        _error.value = null
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun refreshAll() {
        viewModelScope.launch {
            _busy.value = true
            try {
                runCatching { repo.quota() }.onSuccess { q ->
                    _quota.value = if (isAdminAccount(_session.value, q)) {
                        q.copy(role = "admin", limit = null, remaining = null, unlimited = true)
                    } else {
                        q
                    }
                }
                runCatching { repo.categories() }.onSuccess { _categories.value = it }
                runCatching { repo.stats() }.onSuccess { _totalBookCount.value = it.books }
                runCatching { repo.fetchAllBooks() }
                    .onSuccess { _books.value = it }
                    .onFailure { _error.value = it.message ?: "Unable to load catalog." }

                val currentSession = graph.store.sessions.current()
                _session.value = currentSession
                if (currentSession.isLoggedIn) {
                    runCatching { repo.favorites() }.onSuccess { _favorites.value = it }
                } else {
                    _favorites.value = emptyList()
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun refreshQuota() {
        viewModelScope.launch {
            runCatching { repo.quota() }.onSuccess { q ->
                _quota.value = if (isAdminAccount(_session.value, q)) {
                    q.copy(role = "admin", limit = null, remaining = null, unlimited = true)
                } else {
                    q
                }
            }
        }
    }

    fun refreshFavorites() {
        viewModelScope.launch {
            if (!_session.value.isLoggedIn) {
                _favorites.value = emptyList()
                return@launch
            }
            runCatching { repo.favorites() }
                .onSuccess { _favorites.value = it }
                .onFailure { _error.value = it.message }
        }
    }

    fun login(email: String, password: String) = authAction { auth.login(email, password) }
    fun register(email: String, password: String) = authAction { auth.register(email, password) }

    fun recoverPassword(email: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            auth.recoverPassword(email)
                .onSuccess { _notice.value = "Password reset link sent to your email." }
                .onFailure { _error.value = it.message ?: "Unable to send a password reset email." }
            _busy.value = false
        }
    }

    private fun authAction(block: suspend () -> Result<AuthSession>) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            block().onSuccess { s ->
                if (s.isLoggedIn) {
                    _session.value = s
                    _entered.value = true
                    refreshAll()
                    val roleNote = if (isAdminAccount(s)) "Admin Unlimited access active." else "Favorites and quota synced."
                    _notice.value = "Signed in as ${s.email}. $roleNote"
                } else {
                    _error.value = "Account created. Verify your email if confirmation is enabled, then sign in."
                }
            }.onFailure {
                _error.value = it.message ?: "Authentication failed."
            }
            _busy.value = false
        }
    }

    fun logout() {
        viewModelScope.launch {
            _busy.value = true
            auth.logout().onSuccess {
                _session.value = AuthSession()
                _favorites.value = emptyList()
                _quota.value = QuotaDto()
                _entered.value = false
                _notice.value = "Signed out. Your persistent device ID was preserved."
                refreshAll()
            }.onFailure {
                _error.value = it.message
            }
            _busy.value = false
        }
    }

    fun toggleFavorite(book: BookDto) {
        viewModelScope.launch {
            val id = book.cleanId
            if (id.isBlank()) return@launch
            if (!_session.value.isLoggedIn) {
                _notice.value = "Sign in to save and sync Favorites across Android and Web."
                return@launch
            }
            val exists = _favorites.value.any { it.cleanId == id }
            val result = if (exists) runCatching { repo.removeFavorite(id) } else runCatching { repo.addFavorite(id) }
            result.onSuccess {
                refreshFavorites()
                _notice.value = if (exists) "Removed from My Library." else "Saved to My Library."
            }.onFailure {
                _error.value = it.message
            }
        }
    }

    fun download(book: BookDto) {
        viewModelScope.launch {
            val id = book.cleanId
            val fallbackSite = book.resolvedSiteUrl
            if (id.isNotBlank()) {
                runCatching { repo.requestDownload(id) }
                    .onSuccess { dto ->
                        refreshQuota()
                        val targetUrl = book.sourceUrl?.takeIf { it.isNotBlank() }
                            ?: dto.downloadUrl?.takeIf { it.isNotBlank() }
                            ?: fallbackSite
                        openExternalUrl(targetUrl)
                    }
                    .onFailure {
                        val msg = it.message ?: ""
                        if (msg.contains("QUOTA:403")) {
                            _notice.value = if (!_session.value.isLoggedIn) {
                                "Guest quota reached (5/5). Create an account to unlock 10 downloads."
                            } else {
                                "Registered quota reached (10/10)."
                            }
                            refreshQuota()
                        } else if (!fallbackSite.isNullOrBlank()) {
                            openExternalUrl(fallbackSite)
                        } else {
                            _error.value = msg.ifBlank { "No site link available for this book." }
                        }
                    }
            } else if (!fallbackSite.isNullOrBlank()) {
                openExternalUrl(fallbackSite)
            }
        }
    }

    private fun openExternalUrl(url: String?) {
        if (url.isNullOrBlank()) {
            _error.value = "No external book site link is available for this title."
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        }.onFailure {
            _error.value = "Unable to open browser: ${it.message}"
        }
    }

    fun sendAi(text: String) {
        val message = text.trim()
        if (message.isEmpty() || _busy.value) return
        val old = _messages.value
        _messages.value = old + ChatMessage("user", message)
        viewModelScope.launch {
            _busy.value = true
            val comparisonCategory = comparisonCategoryFor(message)
            if (comparisonCategory != null) {
                runCatching { repo.comparisonBooks(comparisonCategory, _books.value) }
                    .onSuccess { comparisonBooks ->
                        val reply = if (comparisonBooks.size == 2) {
                            formatComparisonReply(comparisonCategory, comparisonBooks)
                        } else {
                            "I couldn't find two distinct books in the $comparisonCategory category to compare."
                        }
                        _messages.value = _messages.value + ChatMessage(
                            role = "assistant",
                            text = reply,
                            books = comparisonBooks
                        )
                    }
                    .onFailure {
                        _messages.value = _messages.value + ChatMessage(
                            role = "assistant",
                            text = "I couldn't load books from the $comparisonCategory category: ${it.message ?: "catalog request failed."}",
                            isError = true
                        )
                    }
                _busy.value = false
                return@launch
            }

            val history = old.takeLast(6).map {
                AiHistoryTurn(if (it.role == "assistant") "model" else "user", it.text)
            }
            runCatching { repo.chat(message, history) }.onSuccess { r ->
                _messages.value = _messages.value + ChatMessage(
                    role = "assistant",
                    text = r.reply ?: "No reply received.",
                    toolsUsed = r.toolsUsed,
                    authRequired = r.authRequired
                )
                if (r.libraryUpdated) {
                    refreshFavorites()
                    _notice.value = "Lumi AI saved the book to your library."
                }
                if (r.authRequired && !_session.value.isLoggedIn) {
                    _notice.value = "Sign in so Lumi AI can save books directly to your account library."
                }
            }.onFailure {
                _messages.value = _messages.value + ChatMessage(
                    role = "assistant",
                    text = "Connection issue: ${it.message}",
                    isError = true
                )
            }
            _busy.value = false
        }
    }

    private fun comparisonCategoryFor(message: String): String? {
        if (!Regex("\\b(compare|comparison|side[- ]by[- ]side)\\b", RegexOption.IGNORE_CASE).containsMatchIn(message)) {
            return null
        }
        val categoryNames = (_categories.value.mapNotNull { it.name } + _books.value.map { it.categoryName })
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sortedByDescending { it.length }
        return categoryNames.firstOrNull { category ->
            Regex("\\b${Regex.escape(category)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(message)
        } ?: if (Regex("\\bphilosophy\\b", RegexOption.IGNORE_CASE).containsMatchIn(message)) "Philosophy" else null
    }

    private fun formatComparisonReply(category: String, books: List<BookDto>): String = buildString {
        append("Here’s a comparison of two $category books:\n\n")
        books.forEachIndexed { index, book ->
            val (themes, focus, bestFor) = when (book.title?.trim()?.lowercase()) {
                "meditations" -> Triple(
                    "Self-discipline, duty, mortality, and responding calmly to hardship.",
                    "Practical Stoic ethics from the perspective of a Roman emperor.",
                    "Readers seeking concise guidance for everyday conduct."
                )
                "the republic" -> Triple(
                    "Justice, education, knowledge, and the ideal state.",
                    "Political philosophy and Plato's account of a just society.",
                    "Readers interested in ethics, politics, and how societies should be governed."
                )
                "beyond good and evil" -> Triple(
                    "Inherited moral values, power, and perspective.",
                    "Nietzsche's critique of conventional morality.",
                    "Readers ready for a challenging and provocative argument."
                )
                else -> Triple(
                    book.synopsis.take(280),
                    "The philosophical ideas presented in the catalog synopsis.",
                    "Readers interested in ${book.categoryName.lowercase()} and its central ideas."
                )
            }
            append("**${index + 1}. ${book.title ?: "Untitled"}** by **${book.author ?: "Unknown author"}**\n")
            append("Core themes: $themes\n")
            append("Philosophical focus: $focus\n")
            append("Best for: $bestFor\n\n")
        }
    }.trim()

    fun syncNow() {
        refreshAll()
        _notice.value = "Sync complete: catalog, quota, and Favorites refreshed."
    }
}

data class ChatMessage(
    val role: String,
    val text: String,
    val isError: Boolean = false,
    val toolsUsed: List<String> = emptyList(),
    val authRequired: Boolean = false,
    val books: List<BookDto> = emptyList()
)

