package app.phygital

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Palette from the Figma "UI Iteration · Draft v1" screens (2026-11-19): navy ink on a
// warm-to-cool gradient (ember top-left, pale sky bottom-right), frosted white cards,
// ember for anything alarming, leaf green for "connected".
val Navy = Color(0xFF0E2A5A)
val NavyDeep = Color(0xFF0B2250)
val Ember = Color(0xFFE8431F)
val Peach = Color(0xFFF6A77B)
val Cream = Color(0xFFFDF3EA)
val Mist = Color(0xFFF2F7FD)
val SkyPale = Color(0xFFDCEBFB)
val Sky = Color(0xFF2E7BE6)
val Leaf = Color(0xFF2DA66B)
val Amber = Color(0xFFC98A1C)
val Slate = Color(0xFF5B6B85)
val Faint = Color(0xFF8A97AD)
val Line = Color(0xFFD9E2EF)
val Glass = Color(0xD9FFFFFF)      // card fill: white at 85 %
val GlassEdge = Color(0xB3FFFFFF)
val Paper = Color.White

// Names the older screens used; kept so nothing else has to change.
val Ink = Navy
val Alert = Ember
val Mint = Leaf
val Soft = Line

private val Type = Typography(
    displayLarge = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = Navy, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Navy, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Navy),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Navy),
    bodyMedium = TextStyle(fontSize = 15.sp, color = Navy),
    bodySmall = TextStyle(fontSize = 13.sp, color = Slate),
    labelSmall = TextStyle(fontSize = 12.sp, color = Slate, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),  // eyebrow, sentence case
    labelMedium = TextStyle(fontSize = 12.sp, color = Faint, fontWeight = FontWeight.Medium),
)

@Composable
fun PhygitalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Navy, secondary = Slate, tertiary = Leaf, error = Ember,
            background = Mist, surface = Paper, onBackground = Navy, onSurface = Navy,
            onPrimary = Paper, outline = Line, surfaceVariant = Paper, onSurfaceVariant = Slate,
        ),
        typography = Type,
        content = content,
    )
}

// The gradient page background: an ember glow top-left (stronger when something was
// found), a sky glow bottom-right, mist in between.
@Composable
fun Backdrop(alert: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Mist)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(0f to Cream, 0.5f to Mist, 1f to SkyPale))
            val warm = Offset(size.width * 0.1f, size.height * 0.02f)
            val r1 = size.width * 1.05f
            drawCircle(Brush.radialGradient(listOf(Ember.copy(alpha = if (alert) 0.9f else 0.6f), Peach.copy(alpha = 0.45f), Color.Transparent),
                center = warm, radius = r1), radius = r1, center = warm)
            val cool = Offset(size.width * 0.95f, size.height * 1.02f)
            val r2 = size.width * 0.9f
            drawCircle(Brush.radialGradient(listOf(Sky.copy(alpha = 0.35f), Color.Transparent), center = cool, radius = r2), radius = r2, center = cool)
        }
        content()
    }
}
