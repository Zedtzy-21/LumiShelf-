package com.lumishelf.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.lumishelf.app.R
import com.lumishelf.app.data.remote.BookDto
import com.lumishelf.app.data.remote.ReadDto

private val LumiFont = FontFamily.Default

@Immutable
private data class LumiPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val accent: Color,
    val accentText: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val border: Color
)

private val DarkPalette = LumiPalette(
    isDark = true,
    bg = Color(0xFF0B0F1E),
    surface = Color(0xFF11162B),
    card = Color(0xFF161D38),
    accent = Color(0xFFFBBF24),
    accentText = Color(0xFFFBBF24),
    onAccent = Color(0xFF0B0F1E),
    textPrimary = Color(0xFFF8FAFC),
    textMuted = Color(0xFF94A3B8),
    border = Color(0x2694A3B8)
)

// Strict Yellow, Black & White Light Mode palette (zero orange)
private val LightPalette = LumiPalette(
    isDark = false,
    bg = Color(0xFFFFFFFF),          // Pure white background
    surface = Color(0xFFFFFFFF),     // Pure white header & nav bar
    card = Color(0xFFFFFFFF),        // Pure white cards
    accent = Color(0xFFFFD600),      // Pure vibrant yellow (#FFD600)
    accentText = Color(0xFF000000),  // Crisp pure black text/icons on white (zero orange/brown)
    onAccent = Color(0xFF000000),    // Crisp pure black text on yellow buttons
    textPrimary = Color(0xFF000000), // Pure black primary text
    textMuted = Color(0xFF333333),   // Charcoal black secondary text
    border = Color(0x26000000)       // Subtle black hairline border
)

private val LocalLumiColors = staticCompositionLocalOf { DarkPalette }

/**
 * Parses **bold** spans in Lumi AI responses so important titles, authors, and keywords
 * render cleanly in bold with zero raw asterisks.
 */
private fun formatAiRichText(raw: String, boldColor: Color): AnnotatedString {
    return buildAnnotatedString {
        val regex = Regex("\\*\\*(.+?)\\*\\*")
        var lastIndex = 0
        for (match in regex.findAll(raw)) {
            if (match.range.first > lastIndex) {
                append(raw.substring(lastIndex, match.range.first))
            }
            withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = boldColor)) {
                append(match.groupValues[1])
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < raw.length) {
            append(raw.substring(lastIndex))
        }
    }
}

@Composable
fun LumiShelfApp(vm: MainViewModel) {
    val entered by vm.entered.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val readingBook by vm.readingBook.collectAsStateWithLifecycle()
    val loadingReader by vm.loadingReader.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val isDark by vm.darkMode.collectAsStateWithLifecycle()

    val palette = if (isDark) DarkPalette else LightPalette
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.bg,
            surface = palette.surface,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.bg,
            surface = palette.surface,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary
        )
    }

    CompositionLocalProvider(LocalLumiColors provides palette) {
        MaterialTheme(colorScheme = colorScheme) {
            if (!entered && !session.isLoggedIn) {
                WelcomeScreen(vm)
            } else {
                MainShell(vm)
            }

            selected?.let { book ->
                BookDetailDialog(book = book, vm = vm) { vm.selectBook(null) }
            }

            if (loadingReader) {
                Dialog(onDismissRequest = {}) {
                    Surface(color = palette.card, shape = RoundedCornerShape(18.dp)) {
                        Row(
                            Modifier.padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = palette.accent, modifier = Modifier.size(24.dp))
                            Text(
                                "Opening Chapter 1…",
                                color = palette.textPrimary,
                                fontFamily = LumiFont,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            readingBook?.let { chapter ->
                BookReaderDialog(readDto = chapter, onDismiss = vm::closeReader)
            }

            error?.let {
                AlertDialog(
                    onDismissRequest = vm::clearError,
                    containerColor = palette.surface,
                    title = { Text("LumiShelf", color = palette.accentText, fontFamily = LumiFont, fontWeight = FontWeight.ExtraBold) },
                    text = { Text(it, color = palette.textPrimary, fontFamily = LumiFont) },
                    confirmButton = {
                        TextButton(onClick = vm::clearError) {
                            Text("OK", color = palette.accentText, fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }

            notice?.let {
                AlertDialog(
                    onDismissRequest = vm::clearNotice,
                    containerColor = palette.surface,
                    title = { Text("LumiShelf", color = palette.accentText, fontFamily = LumiFont, fontWeight = FontWeight.ExtraBold) },
                    text = { Text(it, color = palette.textPrimary, fontFamily = LumiFont) },
                    confirmButton = {
                        TextButton(onClick = vm::clearNotice) {
                            Text("OK", color = palette.accentText, fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LumiBrandLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.lumishelf_logo),
        contentDescription = "LumiShelf logo",
        modifier = modifier.clip(CircleShape),
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun ModernSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null
) {
    val c = LocalLumiColors.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = CircleShape,
        placeholder = {
            Text(
                placeholder,
                color = c.textMuted,
                fontFamily = LumiFont,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = c.accentText) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onSubmit != null) {
                        IconButton(onClick = onSubmit) {
                            Icon(Icons.Default.ArrowForward, contentDescription = "Search", tint = c.accentText)
                        }
                    }
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = c.textMuted)
                    }
                }
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.card.copy(alpha = 0.94f),
            unfocusedContainerColor = c.card.copy(alpha = 0.90f),
            focusedBorderColor = c.accent,
            unfocusedBorderColor = c.border,
            focusedTextColor = c.textPrimary,
            unfocusedTextColor = c.textPrimary,
            cursorColor = c.accentText
        )
    )
}

@Composable
private fun WelcomeScreen(vm: MainViewModel) {
    val c = LocalLumiColors.current
    var register by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val busy by vm.busy.collectAsStateWithLifecycle()

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        IconButton(
            onClick = vm::toggleTheme,
            modifier = Modifier.align(Alignment.TopEnd)
        ) {
            Icon(
                if (c.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                contentDescription = "Toggle Dark or Light Mode",
                tint = c.accentText
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LumiBrandLogo(Modifier.size(82.dp))
            Text(
                "LumiShelf",
                fontSize = 32.sp,
                fontFamily = LumiFont,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.5).sp,
                color = if (c.isDark) c.accent else c.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                "Your AI-Powered Digital E-Library",
                color = c.textMuted,
                fontFamily = LumiFont,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = c.surface),
                border = BorderStroke(1.dp, c.border),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (register) "Create Your Account" else "Welcome Back",
                        fontSize = 22.sp,
                        fontFamily = LumiFont,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        if (register) "Join LumiShelf to sync your library & unlock 10 downloads."
                        else "Sign in to access your synced library & reading progress.",
                        fontSize = 13.sp,
                        fontFamily = LumiFont,
                        color = c.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email", fontFamily = LumiFont) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.border,
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                            focusedLabelColor = c.accentText,
                            unfocusedLabelColor = c.textMuted
                        )
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password", fontFamily = LumiFont) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                    tint = c.textMuted
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.border,
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                            focusedLabelColor = c.accentText,
                            unfocusedLabelColor = c.textMuted
                        )
                    )
                    if (!register) {
                        TextButton(
                            onClick = {
                                localError = if (!email.contains("@")) {
                                    "Enter your registered email address to reset your password."
                                } else {
                                    null
                                }
                                if (localError == null) vm.recoverPassword(email)
                            },
                            enabled = !busy,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                "Forgot Password?",
                                color = c.accentText,
                                fontFamily = LumiFont,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    localError?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = {
                            localError = when {
                                !email.contains("@") -> "Enter a valid email address."
                                password.length < 6 -> "Password must contain at least 6 characters."
                                else -> null
                            }
                            if (localError == null) {
                                if (register) vm.register(email, password) else vm.login(email, password)
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Text(
                            if (register) "Create Account" else "Sign In",
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    TextButton(
                        onClick = { register = !register; localError = null },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (register) "Already registered? Sign in" else "New to LumiShelf? Create an account",
                            color = c.accentText,
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                    HorizontalDivider(color = c.border)
                    OutlinedButton(
                        onClick = vm::enterGuest,
                        border = BorderStroke(1.5.dp, c.accent),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Text(
                            "Continue as Guest (5 Free Downloads)",
                            color = c.textPrimary,
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            Text(
                "Sign in with your LumiShelf web account to sync Favorites.",
                color = c.textMuted,
                fontFamily = LumiFont,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

private enum class Tab(val label: String) {
    Home("Home"),
    Books("Books"),
    Library("Library"),
    Ai("Lumi AI"),
    Account("Account")
}

@Composable
private fun MainShell(vm: MainViewModel) {
    val c = LocalLumiColors.current
    var tab by remember { mutableStateOf(Tab.Home) }
    var initialSearch by remember { mutableStateOf("") }
    var initialCategory by remember { mutableStateOf<String?>(null) }

    val session by vm.session.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val isAdmin = vm.isAdminAccount(session, quota)

    Scaffold(
        containerColor = c.bg,
        bottomBar = {
            NavigationBar(containerColor = c.surface) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = {
                            Icon(
                                when (item) {
                                    Tab.Home -> Icons.Default.Home
                                    Tab.Books -> Icons.Default.MenuBook
                                    Tab.Library -> Icons.Default.Favorite
                                    Tab.Ai -> Icons.Default.AutoAwesome
                                    Tab.Account -> Icons.Default.AccountCircle
                                },
                                contentDescription = item.label
                            )
                        },
                        label = {
                            Text(
                                item.label,
                                fontFamily = LumiFont,
                                fontWeight = if (tab == item) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = c.accentText,
                            selectedTextColor = c.accentText,
                            unselectedIconColor = c.textMuted,
                            unselectedTextColor = c.textMuted,
                            indicatorColor = c.accent.copy(alpha = 0.25f)
                        )
                    )
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Surface(color = c.surface, shadowElevation = if (c.isDark) 0.dp else 2.dp) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LumiBrandLogo(Modifier.size(38.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "LumiShelf",
                            fontSize = 21.sp,
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.4).sp,
                            color = if (c.isDark) c.accent else c.textPrimary
                        )
                        Text(
                            when {
                                isAdmin && session.isLoggedIn -> "Admin · ${session.email.orEmpty()}"
                                session.isLoggedIn -> session.email.orEmpty()
                                else -> "Guest Mode"
                            },
                            fontSize = 11.sp,
                            fontFamily = LumiFont,
                            color = c.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = vm::toggleTheme, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (c.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Switch Theme",
                            tint = c.accentText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    val quotaBadgeText = when {
                        isAdmin -> "Unlimited"
                        else -> "${quota.used}/${quota.limit ?: 5} Downloads"
                    }
                    Surface(
                        color = c.accent.copy(alpha = if (c.isDark) 0.16f else 0.28f),
                        border = BorderStroke(1.dp, c.accent),
                        shape = CircleShape
                    ) {
                        Text(
                            quotaBadgeText,
                            Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            color = if (c.isDark) c.accent else c.textPrimary,
                            fontFamily = LumiFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            when (tab) {
                Tab.Home -> HomeDashboardScreen(
                    vm = vm,
                    onOpenBooks = { q, cat ->
                        initialSearch = q
                        initialCategory = cat
                        tab = Tab.Books
                    },
                    onOpenLibrary = { tab = Tab.Library },
                    onOpenAi = { tab = Tab.Ai },
                    onOpenAccount = { tab = Tab.Account }
                )
                Tab.Books -> BooksCatalogScreen(
                    vm = vm,
                    presetSearch = initialSearch,
                    presetCategory = initialCategory
                )
                Tab.Library -> LibraryScreen(vm)
                Tab.Ai -> AiScreen(vm)
                Tab.Account -> AccountScreen(vm)
            }
        }
    }
}

@Composable
private fun HomeDashboardScreen(
    vm: MainViewModel,
    onOpenBooks: (String, String?) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenAccount: () -> Unit
) {
    val c = LocalLumiColors.current
    val books by vm.books.collectAsStateWithLifecycle()
    val totalCount by vm.totalBookCount.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val isAdmin = vm.isAdminAccount(session, quota)
    var homeQuery by remember { mutableStateOf("") }

    val popularBooks = remember(books) {
        books.sortedByDescending { it.popularity ?: 0 }.take(12)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = c.surface),
                border = BorderStroke(1.dp, c.accent.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(22.dp)
            ) {
                Box(Modifier.fillMaxWidth()) {
                    // Glowing portal-book illustration behind "Welcome back"
                    Image(
                        painter = painterResource(id = R.drawable.dashboard_hero),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = if (c.isDark) 0.52f else 0.28f,
                        modifier = Modifier.matchParentSize()
                    )
                    // High-contrast scrim so foreground text & buttons stay crisp in Dark and Light mode
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = if (c.isDark) {
                                        listOf(
                                            Color(0xD90B0F1E),
                                            Color(0x990B0F1E),
                                            Color(0xE60B0F1E)
                                        )
                                    } else {
                                        listOf(
                                            Color(0xEAFFFFFF),
                                            Color(0xC8FFFFFF),
                                            Color(0xF0FFFFFF)
                                        )
                                    }
                                )
                            )
                    )

                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            color = c.accent.copy(alpha = if (c.isDark) 0.18f else 0.30f),
                            border = BorderStroke(1.dp, c.accent),
                            shape = CircleShape
                        ) {
                            Text(
                                "✦ Reader Dashboard",
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = if (c.isDark) c.accent else c.textPrimary,
                                fontFamily = LumiFont,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = c.textPrimary)) { append("Welcome back, ") }
                                withStyle(SpanStyle(color = c.accentText)) {
                                    append(
                                        when {
                                            isAdmin -> "Admin"
                                            session.isLoggedIn -> session.email?.substringBefore("@").orEmpty().ifBlank { "Reader" }
                                            else -> "Guest"
                                        }
                                    )
                                }
                            },
                            fontSize = 24.sp,
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp
                        )

                        Text(
                            "Discover ${totalCount ?: books.size}+ timeless classics, read Chapter 1 in-app, or ask Lumi AI to curate your next favorite.",
                            fontSize = 13.sp,
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.Medium,
                            color = if (c.isDark) Color(0xFFE2E8F0) else c.textPrimary,
                            lineHeight = 19.sp
                        )

                        ModernSearchBar(
                            value = homeQuery,
                            onValueChange = { homeQuery = it },
                            placeholder = "Search ${totalCount ?: books.size} books by title or author…",
                            onSubmit = { onOpenBooks(homeQuery, null) }
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onOpenBooks(homeQuery, null) },
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1f).height(46.dp)
                            ) {
                                Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Explore Books",
                                    fontFamily = LumiFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenAi,
                                border = BorderStroke(1.dp, c.border),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = c.card.copy(alpha = 0.92f)),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.weight(1f).height(46.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = c.accentText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Ask Lumi AI",
                                    color = c.textPrimary,
                                    fontFamily = LumiFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    label = "Books",
                    value = "${totalCount ?: books.size} Titles",
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenBooks("", null) }
                )
                StatTile(
                    label = "Library",
                    value = "${favorites.size} Saved",
                    modifier = Modifier.weight(1f),
                    onClick = onOpenLibrary
                )
                StatTile(
                    label = "Quota",
                    value = if (isAdmin) "Unlimited" else "${quota.remaining ?: 0} Left",
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAccount
                )
            }
        }

        if (categories.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Browse by Genre", fontFamily = LumiFont, fontWeight = FontWeight.Bold, color = c.textPrimary, fontSize = 16.sp)
                        TextButton(onClick = { onOpenBooks("", null) }) {
                            Text("See all", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(categories) { cat ->
                            FilterChip(
                                selected = false,
                                onClick = { onOpenBooks("", cat.name) },
                                shape = CircleShape,
                                label = { Text(cat.name ?: "Category", color = c.textPrimary, fontFamily = LumiFont) },
                                colors = FilterChipDefaults.filterChipColors(containerColor = c.card)
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Popular & Featured Books", fontFamily = LumiFont, fontWeight = FontWeight.Bold, color = c.textPrimary, fontSize = 16.sp)
                TextButton(onClick = { onOpenBooks("", null) }) {
                    Text("View All (${books.size})", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }

        if (busy && popularBooks.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.accent)
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(popularBooks, key = { it.cleanId.ifBlank { it.hashCode().toString() } }) { book ->
                        Card(
                            onClick = { vm.selectBook(book) },
                            colors = CardDefaults.cardColors(containerColor = c.card),
                            border = BorderStroke(1.dp, c.border),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.width(156.dp)
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BookCoverArt(book = book, modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                                Box(Modifier.height(36.dp), contentAlignment = Alignment.CenterStart) {
                                    Text(
                                        book.title ?: "Untitled",
                                        fontFamily = LumiFont,
                                        fontWeight = FontWeight.Bold,
                                        color = c.textPrimary,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    book.author ?: "Unknown",
                                    fontFamily = LumiFont,
                                    color = c.textMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    onClick = { vm.openReader(book) },
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.fillMaxWidth().height(32.dp)
                                ) {
                                    Text("Read Now", fontFamily = LumiFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalLumiColors.current
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = c.card),
        border = BorderStroke(1.dp, c.border),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, fontFamily = LumiFont, fontSize = 11.sp, color = c.textMuted)
            Text(value, fontFamily = LumiFont, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = c.accentText)
        }
    }
}

@Composable
private fun BookCoverArt(book: BookDto, modifier: Modifier = Modifier) {
    val c = LocalLumiColors.current
    val context = LocalContext.current
    var fallbackStep by remember(book.cleanId, book.coverUrl, book.gutenbergId, book.title) {
        mutableStateOf(0)
    }

    val mirrorCoverUrl = remember(book.gutenbergId) {
        val gid = book.gutenbergId?.trim()
        if (!gid.isNullOrBlank()) {
            "https://gutenberg.pglaf.org/cache/epub/$gid/pg$gid.cover.medium.jpg"
        } else {
            null
        }
    }

    val openLibraryUrl = remember(book.title) {
        val encoded = Uri.encode((book.title ?: "").trim())
        if (encoded.isNotBlank()) "https://covers.openlibrary.org/b/title/$encoded-M.jpg?default=false" else null
    }

    val activeSrc = when {
        fallbackStep == 0 && !book.resolvedCoverUrl.isNullOrBlank() -> book.resolvedCoverUrl
        fallbackStep <= 1 && !mirrorCoverUrl.isNullOrBlank() -> mirrorCoverUrl
        fallbackStep <= 2 && !openLibraryUrl.isNullOrBlank() -> openLibraryUrl
        else -> null
    }

    val initials = remember(book.title) {
        (book.title ?: "LS")
            .replace(Regex("[^A-Za-z0-9\\s]"), "")
            .trim()
            .split(Regex("\\s+"))
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifBlank { "LS" }
    }

    if (activeSrc != null) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context)
                .data(activeSrc)
                .crossfade(true)
                .build(),
            onError = { fallbackStep += 1 },
            contentDescription = "Cover of ${book.title}",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(c.card)
                .border(1.dp, c.border, RoundedCornerShape(10.dp)),
            loading = {
                Box(
                    Modifier.fillMaxSize().background(c.surface),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                }
            },
            error = {
                MonogramPlaceholder(initials = initials, modifier = Modifier.fillMaxSize())
            }
        )
    } else {
        MonogramPlaceholder(initials = initials, modifier = modifier)
    }
}

@Composable
private fun MonogramPlaceholder(initials: String, modifier: Modifier = Modifier) {
    val c = LocalLumiColors.current
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(c.card, c.bg, c.surface)))
            .border(1.dp, c.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.MenuBook, null, tint = c.accentText, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(4.dp))
            Text(initials, color = c.textPrimary, fontFamily = LumiFont, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun BooksCatalogScreen(
    vm: MainViewModel,
    presetSearch: String = "",
    presetCategory: String? = null
) {
    val c = LocalLumiColors.current
    val books by vm.books.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    var search by remember(presetSearch) { mutableStateOf(presetSearch) }
    var category by remember(presetCategory) { mutableStateOf(presetCategory) }
    var gridView by remember { mutableStateOf(true) }

    val filtered = remember(books, search, category) {
        books.filter { b ->
            (search.isBlank() || (b.title.orEmpty() + " " + b.author.orEmpty()).contains(search, true)) &&
                (category == null || b.categoryName.equals(category, true))
        }
    }

    Column(Modifier.fillMaxSize()) {
        ModernSearchBar(
            value = search,
            onValueChange = { search = it },
            placeholder = "Search books by title or author…",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = category == null,
                    onClick = { category = null },
                    shape = CircleShape,
                    label = { Text("All", fontFamily = LumiFont) }
                )
            }
            items(cats) { cat ->
                FilterChip(
                    selected = category.equals(cat.name, ignoreCase = true),
                    onClick = { category = if (category.equals(cat.name, ignoreCase = true)) null else cat.name },
                    shape = CircleShape,
                    label = { Text(cat.name ?: "Category", fontFamily = LumiFont) }
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Books (${filtered.size})", color = c.textPrimary, fontFamily = LumiFont, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { gridView = !gridView }) {
                    Icon(
                        if (gridView) Icons.Default.ViewList else Icons.Default.GridView,
                        contentDescription = "Toggle layout",
                        tint = c.accentText
                    )
                }
                IconButton(onClick = vm::refreshAll) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = c.accentText)
                }
            }
        }

        if (busy && books.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("No matching books found.", color = c.textMuted, fontFamily = LumiFont)
                    Button(
                        onClick = vm::refreshAll,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                    ) {
                        Text("Reload Books", fontFamily = LumiFont, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (gridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.cleanId.ifBlank { it.title ?: it.hashCode().toString() } }) { b ->
                    val isFav = favorites.any { it.cleanId == b.cleanId }
                    Card(
                        onClick = { vm.selectBook(b) },
                        colors = CardDefaults.cardColors(containerColor = c.card),
                        border = BorderStroke(1.dp, c.border),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box {
                                BookCoverArt(book = b, modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                                Surface(
                                    onClick = { vm.toggleFavorite(b) },
                                    color = c.surface.copy(alpha = 0.90f),
                                    shape = CircleShape,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                ) {
                                    Icon(
                                        if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "Save Favorite",
                                        tint = if (isFav) c.accentText else c.textPrimary,
                                        modifier = Modifier.padding(6.dp).size(18.dp)
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(38.dp), contentAlignment = Alignment.CenterStart) {
                                Text(
                                    b.title ?: "Untitled",
                                    fontFamily = LumiFont,
                                    fontWeight = FontWeight.Bold,
                                    color = c.textPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                b.author ?: "Unknown author",
                                fontFamily = LumiFont,
                                color = c.textMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = { vm.openReader(b) },
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.weight(1f).height(34.dp)
                                ) {
                                    Text("Read Now", fontFamily = LumiFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { vm.download(b) },
                                    border = BorderStroke(1.5.dp, c.accent),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.OpenInBrowser, "Open Site", tint = c.accentText, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.cleanId.ifBlank { it.title ?: it.hashCode().toString() } }) { b ->
                    BookRow(
                        book = b,
                        onOpen = { vm.selectBook(b) },
                        onRead = { vm.openReader(b) },
                        onFavorite = { vm.toggleFavorite(b) },
                        isFavorite = favorites.any { it.cleanId == b.cleanId }
                    )
                }
            }
        }
    }
}

@Composable
private fun BookRow(
    book: BookDto,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    onFavorite: () -> Unit,
    isFavorite: Boolean = false
) {
    val c = LocalLumiColors.current
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = c.card),
        border = BorderStroke(1.dp, c.border),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverArt(book = book, modifier = Modifier.size(72.dp, 108.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(book.title ?: "Untitled", fontFamily = LumiFont, fontWeight = FontWeight.Bold, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(book.author ?: "Unknown author", fontFamily = LumiFont, color = c.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(book.categoryName, fontFamily = LumiFont, color = c.accentText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onRead,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Read Now", fontFamily = LumiFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("Details", fontFamily = LumiFont, color = c.textMuted, fontSize = 11.sp)
                    }
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) c.accentText else c.textMuted
                )
            }
        }
    }
}

@Composable
private fun BookDetailDialog(book: BookDto, vm: MainViewModel, onDismiss: () -> Unit) {
    val c = LocalLumiColors.current
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val isFavorite = favorites.any { it.cleanId == book.cleanId }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BookCoverArt(book = book, modifier = Modifier.size(64.dp, 96.dp))
                Column(Modifier.weight(1f)) {
                    Text(book.title ?: "Untitled", color = c.textPrimary, fontFamily = LumiFont, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(book.author ?: "Unknown author", color = c.textMuted, fontFamily = LumiFont, fontSize = 13.sp)
                    Text(book.categoryName, color = c.accentText, fontFamily = LumiFont, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(book.synopsis, color = c.textMuted, fontFamily = LumiFont, fontSize = 13.sp, lineHeight = 19.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.openReader(book) },
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.MenuBook, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Read Now",
                            fontFamily = LumiFont,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { vm.download(book) },
                        border = BorderStroke(1.5.dp, c.accent),
                        shape = CircleShape,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null, tint = c.accentText, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Book Site", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.toggleFavorite(book) }) {
                Text(if (isFavorite) "Saved ♥" else "Save Favorite", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = c.textMuted, fontFamily = LumiFont)
            }
        }
    )
}

@Composable
private fun BookReaderDialog(readDto: ReadDto, onDismiss: () -> Unit) {
    val c = LocalLumiColors.current
    var fontSizeSp by remember { mutableStateOf(16) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = c.bg,
            topBar = {
                Surface(color = c.surface, shadowElevation = if (c.isDark) 0.dp else 2.dp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Close Reader", tint = c.accentText)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                readDto.title ?: "Reader",
                                color = c.textPrimary,
                                fontFamily = LumiFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${readDto.author ?: "Classic"} · Chapter 1 Preview",
                                color = c.accentText,
                                fontFamily = LumiFont,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { if (fontSizeSp > 13) fontSizeSp -= 2 }) {
                            Text("A-", color = c.textPrimary, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { if (fontSizeSp < 24) fontSizeSp += 2 }) {
                            Text("A+", color = c.accentText, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        ) { pad ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Text(
                    text = readDto.readableText,
                    color = c.textPrimary,
                    fontFamily = LumiFont,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.65f).sp
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun LibraryScreen(vm: MainViewModel) {
    val c = LocalLumiColors.current
    val session by vm.session.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val pull = rememberPullRefreshState(busy, { vm.refreshFavorites() })

    Box(Modifier.fillMaxSize().pullRefresh(pull)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("My Library (${favorites.size})", fontFamily = LumiFont, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = c.textPrimary)
                TextButton(onClick = vm::refreshFavorites) { Text("Refresh", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(8.dp))
            if (!session.isLoggedIn) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = c.card),
                    border = BorderStroke(1.dp, c.border),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sync your reading life", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold)
                        Text("Sign in to sync Favorites with LumiShelf Web.", color = c.textMuted, fontFamily = LumiFont, fontSize = 13.sp)
                        Button(
                            onClick = vm::showAuth,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                        ) {
                            Text("Sign in / Create account", fontFamily = LumiFont, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (favorites.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No saved books yet. Save books from Books or ask Lumi AI.", color = c.textMuted, fontFamily = LumiFont)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(favorites, key = { it.cleanId.ifBlank { it.title ?: it.hashCode().toString() } }) {
                        BookRow(
                            book = it,
                            onOpen = { vm.selectBook(it) },
                            onRead = { vm.openReader(it) },
                            onFavorite = { vm.toggleFavorite(it) },
                            isFavorite = true
                        )
                    }
                }
            }
        }
        PullRefreshIndicator(busy, pull, Modifier.align(Alignment.TopCenter), contentColor = c.accentText)
    }
}

@Composable
private fun AiScreen(vm: MainViewModel) {
    val c = LocalLumiColors.current
    val messages by vm.messages.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val books by vm.books.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }

    val starterPrompts = remember {
        listOf(
            "Recommend science books.",
            "Compare philosophy books.",
            "Find an adventure novel and save it to my favorites.",
            "Save Anna Karenina to my library."
        )
    }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isNotEmpty()) {
                    IconButton(onClick = vm::resetAiChat) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back to predefined prompts", tint = c.accentText)
                    }
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = c.accentText)
                }
                Column {
                    Text("Lumi AI Assistant", fontFamily = LumiFont, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.textPrimary)
                    Text(
                        if (messages.isNotEmpty()) "Tap back to return to predefined prompts" else "Ask for recommendations, comparisons, or save books.",
                        color = c.textMuted,
                        fontFamily = LumiFont,
                        fontSize = 11.sp
                    )
                }
            }
            if (messages.isNotEmpty()) {
                OutlinedButton(
                    onClick = vm::resetAiChat,
                    border = BorderStroke(1.5.dp, c.accent),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text("Prompts", color = c.accentText, fontFamily = LumiFont, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Try a predefined prompt:", color = c.accentText, fontFamily = LumiFont, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        starterPrompts.forEach { prompt ->
                            Surface(
                                onClick = { vm.sendAi(prompt) },
                                color = c.card,
                                border = BorderStroke(1.dp, c.accent.copy(alpha = 0.6f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(prompt, color = c.textPrimary, fontFamily = LumiFont, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Icon(Icons.Default.Send, null, tint = c.accentText, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            items(messages) { m ->
                Surface(
                    color = if (m.role == "user") c.surface else c.card,
                    border = BorderStroke(1.dp, if (m.role == "user") c.accent else c.border),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (m.role == "user") "You" else "Lumi AI",
                            color = c.accentText,
                            fontFamily = LumiFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        // Render important **bold** phrases cleanly highlighted
                        Text(
                            text = formatAiRichText(m.text, boldColor = c.accentText),
                            color = c.textPrimary,
                            fontFamily = LumiFont,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp
                        )
                        if (m.toolsUsed.isNotEmpty()) {
                            Text(
                                "Tools used: ${m.toolsUsed.joinToString(", ")}",
                                color = c.accentText,
                                fontFamily = LumiFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            val last = messages.lastOrNull { it.role == "assistant" }
            if (last != null) {
                val matches = last.books.takeIf { it.isNotEmpty() }
                    ?: books.filter { !it.title.isNullOrBlank() && last.text.contains(it.title!!, true) }
                        .distinctBy { it.cleanId }
                        .take(4)
                items(matches) { b ->
                    Card(
                        onClick = { vm.selectBook(b) },
                        colors = CardDefaults.cardColors(containerColor = c.card),
                        border = BorderStroke(1.dp, c.border),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(b.title ?: "Book", color = c.textPrimary, fontFamily = LumiFont, fontWeight = FontWeight.Bold)
                            Text(b.author ?: "Unknown author", color = c.textMuted, fontFamily = LumiFont, fontSize = 12.sp)
                            Text(
                                b.synopsis,
                                color = c.textMuted,
                                fontFamily = LumiFont,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { vm.openReader(b) }) { Text("Read", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold) }
                                TextButton(onClick = { vm.toggleFavorite(b) }) { Text("Save", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                placeholder = { Text("Ask Lumi AI…", fontFamily = LumiFont) },
                maxLines = 2
            )
            IconButton(
                onClick = { vm.sendAi(input); input = "" },
                enabled = input.isNotBlank() && !busy
            ) {
                Icon(Icons.Default.Send, null, tint = c.accentText)
            }
        }
    }
}

@Composable
private fun AccountScreen(vm: MainViewModel) {
    val c = LocalLumiColors.current
    val errorColor = MaterialTheme.colorScheme.error
    val session by vm.session.collectAsStateWithLifecycle()
    val id by vm.deviceId.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val isAdmin = vm.isAdminAccount(session, quota)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Account & Sync",
            fontFamily = LumiFont,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = c.textPrimary
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = c.card),
            border = BorderStroke(1.dp, c.border),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val roleTitle = when {
                    isAdmin -> "Admin Account · Unlimited Access"
                    session.isLoggedIn -> "Registered Account (10 Downloads)"
                    else -> "Guest Mode (5 Free Downloads)"
                }
                Text(roleTitle, color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    if (session.isLoggedIn) session.email.orEmpty()
                    else "Device ID: ${id.take(8)}…${id.takeLast(4)}",
                    color = c.textPrimary,
                    fontFamily = LumiFont,
                    fontSize = 14.sp
                )
                Text(
                    if (isAdmin) "Admin management tools remain available on LumiShelf Web."
                    else "The device UUID remains stored locally after logout.",
                    color = c.textMuted,
                    fontFamily = LumiFont,
                    fontSize = 12.sp
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = c.card),
            border = BorderStroke(1.dp, c.border),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Download Allowance", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    if (isAdmin) "Used: ${quota.used} · Allowance: Unlimited"
                    else "Used: ${quota.used} / ${quota.limit ?: 5} (${quota.remaining ?: 0} remaining)",
                    color = c.textPrimary,
                    fontFamily = LumiFont,
                    fontSize = 14.sp
                )
                Text(
                    if (isAdmin) "Unlimited catalog & external site access active."
                    else "Allowance resets per registered or guest quota policy.",
                    color = c.textMuted,
                    fontFamily = LumiFont,
                    fontSize = 12.sp
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = c.card),
            border = BorderStroke(1.dp, c.border),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Appearance", color = c.accentText, fontFamily = LumiFont, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        if (c.isDark) "Dark Mode (Midnight Navy)" else "Light Mode (Golden Daylight)",
                        color = c.textPrimary,
                        fontFamily = LumiFont,
                        fontSize = 13.sp
                    )
                }
                Switch(
                    checked = c.isDark,
                    onCheckedChange = { vm.toggleTheme() },
                    colors = SwitchDefaults.colors(checkedThumbColor = c.onAccent, checkedTrackColor = c.accent)
                )
            }
        }

        Button(
            onClick = vm::syncNow,
            enabled = !busy,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            Text("Sync Now", fontFamily = LumiFont, fontWeight = FontWeight.Bold)
        }

        if (session.isLoggedIn) {
            OutlinedButton(
                onClick = vm::logout,
                enabled = !busy,
                shape = CircleShape,
                border = BorderStroke(1.dp, errorColor),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Text("Sign Out", fontFamily = LumiFont, color = errorColor)
            }
        } else {
            OutlinedButton(
                onClick = vm::showAuth,
                shape = CircleShape,
                border = BorderStroke(1.5.dp, c.accent),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Text("Sign In / Create Account", fontFamily = LumiFont, color = c.accentText, fontWeight = FontWeight.Bold)
            }
        }
    }
}

