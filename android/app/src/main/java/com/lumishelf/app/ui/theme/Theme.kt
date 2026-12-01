package com.lumishelf.app.ui.theme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
private val Gold=Color(0xFFFFB703);private val Ink=Color(0xFF101426);private val Panel=Color(0xFF191F35);private val Ivory=Color(0xFFF5F2E9)
private val Scheme=darkColorScheme(primary=Gold,onPrimary=Color(0xFF171717),secondary=Color(0xFFE7B94E),background=Ink,onBackground=Ivory,surface=Panel,onSurface=Ivory,surfaceVariant=Color(0xFF292F46),onSurfaceVariant=Color(0xFFD1D4DE),error=Color(0xFFFF6B6B))
@Composable fun LumiShelfTheme(content: @Composable () -> Unit){MaterialTheme(colorScheme=Scheme,typography=Typography(),content=content)}
