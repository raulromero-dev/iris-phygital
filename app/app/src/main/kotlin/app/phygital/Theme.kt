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

// Light, lo-fi, a little girly: cream paper, rose ink, lilac accents, thin lines.
val Rose = Color(0xFFE27C9C)
val Lilac = Color(0xFFB497D6)
val Cream = Color(0xFFFFF7F9)
val Ink = Color(0xFF3A2E39)
val Mint = Color(0xFF8ED1B2)
val Alert = Color(0xFFFF5C7A)
val Line = Color(0xFFEAD3DC)
val Faint = Color(0xFF9B8A95)

// Android's "cursive" family is Dancing Script: a handwritten look with no font files.
private val Hand = FontFamily.Cursive

private val Type = Typography(
    displayLarge = TextStyle(fontFamily = Hand, fontSize = 44.sp, color = Rose),
    titleLarge = TextStyle(fontFamily = Hand, fontSize = 28.sp, color = Ink),
    titleMedium = TextStyle(fontFamily = Hand, fontSize = 22.sp, color = Ink),
    bodyMedium = TextStyle(fontSize = 15.sp, color = Ink),
    labelSmall = TextStyle(fontSize = 12.sp, color = Faint, fontWeight = FontWeight.Medium),
)

@Composable
fun PhygitalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Rose, secondary = Lilac, tertiary = Mint, error = Alert,
            background = Cream, surface = Color.White, onBackground = Ink, onSurface = Ink,
            onPrimary = Color.White, outline = Line, surfaceVariant = Cream, onSurfaceVariant = Faint,
        ),
        typography = Type,
        content = content,
    )
}
