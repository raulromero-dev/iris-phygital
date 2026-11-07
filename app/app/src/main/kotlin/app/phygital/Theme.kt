package app.phygital

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Light, lo-fi: white paper, charcoal ink, grey lines; colour only for alerts.
val Ink = Color(0xFF222222)
val Paper = Color.White
val Line = Color(0xFFE3E3E3)
val Faint = Color(0xFF8C8C8C)
val Soft = Color(0xFFCFCFCF)
val Mint = Color(0xFF8ED1B2)
val Alert = Color(0xFFFF5C7A)

// Android's "cursive" family is Dancing Script: a handwritten look with no font files.
private val Hand = FontFamily.Cursive

private val Type = Typography(
    displayLarge = TextStyle(fontFamily = Hand, fontSize = 44.sp, color = Ink),
    titleLarge = TextStyle(fontFamily = Hand, fontSize = 28.sp, color = Ink),
    titleMedium = TextStyle(fontFamily = Hand, fontSize = 22.sp, color = Ink),
    bodyMedium = TextStyle(fontSize = 15.sp, color = Ink),
    labelSmall = TextStyle(fontSize = 12.sp, color = Faint, fontWeight = FontWeight.Medium),
)

@Composable
fun PhygitalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Ink, secondary = Faint, tertiary = Mint, error = Alert,
            background = Paper, surface = Paper, onBackground = Ink, onSurface = Ink,
            onPrimary = Paper, outline = Line, surfaceVariant = Paper, onSurfaceVariant = Faint,
        ),
        typography = Type,
        content = content,
    )
}
