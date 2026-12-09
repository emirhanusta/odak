package dev.odak.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object C {
    val Bg = Color(0xFF0E1116)
    val Nav = Color(0xFF12161D)
    val Surface = Color(0xFF171C24)
    val Surface2 = Color(0xFF1F2530)
    val Border = Color(0xFF2A3140)
    val Line = Color(0xFF222935)
    val Text = Color(0xFFE8ECF2)
    val Text2 = Color(0xFFC3CAD4)
    val Muted = Color(0xFF9AA4B2)
    val Mint = Color(0xFF5BD6A6)
    val MintDark = Color(0xFF1E3A31)
    val Amber = Color(0xFFF2A65A)
    val AmberDark = Color(0xFF2D2216)
    val Pink = Color(0xFFE07A9B)
    val Blue = Color(0xFF6FA8F5)
    val Lilac = Color(0xFF9FA8F7)
    val LilacDark = Color(0xFF262B45)
    val Heat = listOf(Color(0xFF1F2530), Color(0xFF1E3A31), Color(0xFF2A6B53), Color(0xFF3FA37D), Color(0xFF5BD6A6))
    val Palette = listOf(Pink, Amber, Lilac, Mint, Blue, Color(0xFFB98CF0), Color(0xFF7FD3E0))
}

private val scheme = darkColorScheme(
    primary = C.Mint,
    onPrimary = C.Bg,
    background = C.Bg,
    onBackground = C.Text,
    surface = C.Surface,
    onSurface = C.Text,
    surfaceVariant = C.Surface2,
    onSurfaceVariant = C.Muted,
    surfaceContainerHigh = C.Surface,
    surfaceContainerHighest = C.Surface2,
    outline = C.Border,
    secondary = C.Amber,
)

private val type = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = C.Text),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = C.Text),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text),
    bodyLarge = TextStyle(fontSize = 15.sp, color = C.Text),
    bodyMedium = TextStyle(fontSize = 14.sp, color = C.Text),
    bodySmall = TextStyle(fontSize = 12.sp, color = C.Muted),
    labelSmall = TextStyle(fontSize = 11.sp, color = C.Muted),
)

@Composable
fun OdakTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
