package app.phygital

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Look v2 (2026-11-30, ported from the iPhone app's Theme.swift, Figma slide 2026-11-22):
// a grainy pink-to-bottle-green backdrop, dark frosted cards with white text, Heather Berry
// pink for anything that needs a look. Replaces the v1 navy look (Figma "UI Iteration ·
// Draft v1"). The weather decoy (Discreet.kt / Weather.kt) keeps its own colours on purpose:
// nothing on it may look like Iris.

// ---- palette slide (names as on the slide, same values as Theme.swift)
val CocoBlack = Color(0xFF1B1E18)
val BottleGreen = Color(0xFF343D37)
val SiberianGreen = Color(0xFF505E57)
val MummysTomb = Color(0xFF828E84)
val HeatherBerry = Color(0xFFE4557E)
val Wineberry = Color(0xFF7E1836)
val SilverFern = Color(0xFF889483)
val DeepPine = Color(0xFF404C36)
val VintageOrchid = Color(0xFFB65784)

// ---- roles. Text on the dark cards is white; text on the pink top of the page is Coco's Black.
val TextHi = Color.White
val TextMid = Color.White.copy(alpha = 0.72f)
val TextLo = Color.White.copy(alpha = 0.50f)
val HeadInk = CocoBlack                       // page titles and eyebrows (on the light pink top)
val HeadInkSoft = CocoBlack.copy(alpha = 0.72f)
val Accent = HeatherBerry                     // risk, the active step, rings
val AccentText = Color(0xFFFF8DAE)            // pink text on dark cards: Heather Berry is too dark for small text there
val Card = Color.Black.copy(alpha = 0.34f)    // dark frosted card
val CardEdge = Color.White.copy(alpha = 0.07f)
val Tile = Color.White.copy(alpha = 0.10f)    // icon circles, unselected pills
val Rule = Color.White.copy(alpha = 0.14f)
val Solid = Color(0xFF231D20)                 // "CALL 911", "EXPORT REPORT", header pill, dialogs
val Good = Color(0xFF4CC38A)                  // connected
val Warn = Color(0xFFE9B44C)                  // medium risk, searching
val TabBg = Color(0xFF060A08)
val LightPill = Color.White.copy(alpha = 0.92f)   // "Find device" / "Unpair" style buttons

// ---- the v1 names the screens were written with, pointed at their v2 roles, so every screen
// takes the new look without renaming hundreds of uses. Read Navy as "ink", Glass as "card".
val Navy = TextHi
val NavyDeep = Solid
val Ember = Accent
val Sky = AccentText
val Leaf = Good
val Amber = Warn
val Slate = TextMid
val Faint = TextLo
val Line = Rule
val Glass = Card
val GlassEdge = CardEdge
val Paper = Color.White                       // still white: text and icons on filled buttons
val Mist = TabBg
val Ink = Navy
val Alert = Ember
val Mint = Leaf
val Soft = Line

// Type scale, as in Theme.swift (sp ≈ pt): medium-weight titles, white on the cards.
// Letter spacing −3 % (Raul, 2026-12-01; −4 % looked cramped) on everything but the caps eyebrows, which keep their wide
// tracking from the frames. bodyLarge is what a Text without a style gets (MaterialTheme provides it);
// Material's default there is +0.5 sp, so it is set here too.
private val TIGHT = (-0.03).em
private val Type = Typography(
    displayLarge = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Medium, color = TextHi, letterSpacing = TIGHT),
    headlineMedium = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Medium, color = HeadInk, letterSpacing = TIGHT),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium, color = TextHi, letterSpacing = TIGHT),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium, color = TextHi, letterSpacing = TIGHT),
    bodyLarge = TextStyle(fontSize = 16.sp, letterSpacing = TIGHT),
    bodyMedium = TextStyle(fontSize = 15.sp, color = TextHi, letterSpacing = TIGHT),
    bodySmall = TextStyle(fontSize = 14.sp, color = TextMid, letterSpacing = TIGHT),
    labelSmall = TextStyle(fontSize = 12.sp, color = TextLo, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp),  // eyebrow (caps in Eyebrow())
    labelMedium = TextStyle(fontSize = 12.sp, color = TextLo, fontWeight = FontWeight.Medium, letterSpacing = TIGHT),
)

@Composable
fun PhygitalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        // dark scheme: dialogs, text fields and menus sit on Solid with white text, like the cards
        colorScheme = darkColorScheme(
            primary = HeatherBerry, onPrimary = TextHi, secondary = TextMid, tertiary = Good, error = HeatherBerry,
            background = TabBg, onBackground = TextHi, surface = Solid, onSurface = TextHi,
            surfaceVariant = Solid, onSurfaceVariant = TextMid, outline = Rule, surfaceContainerHigh = Solid,
        ),
        typography = Type,
        content = content,
    )
}

// Film grain over the backdrop: a fixed 160 px noise tile (same LCG and seed as Theme.swift,
// so both apps get the same grain), repeated and overlaid at 16 %.
private val grainBrush: ShaderBrush by lazy {
    val n = 160
    val px = IntArray(n * n)
    var seed = 0x9E3779B9.toInt()
    for (i in px.indices) {
        seed = seed * 1664525 + 1013904223
        val v = (seed ushr 24) and 0xFF
        px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val bmp = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// The page background: light pink at the top, a magenta glow on the left, mint on the right,
// falling to deep bottle green at the bottom, with grain. `alert` warms the magenta glow when
// something was found. Same stops and glows as Backdrop in Theme.swift.
@Composable
fun Backdrop(alert: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(TabBg)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            drawRect(Brush.verticalGradient(0f to Color(0xFFEBA9C7), 0.42f to Color(0xFF8C7880),
                0.68f to Color(0xFF2C5442), 1f to Color(0xFF0C2418)))
            fun glow(c: Color, x: Float, y: Float, r: Float) {
                val o = Offset(size.width * x, size.height * y)
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), o, r), r, o)
            }
            glow(Color(0xFFFFC9E0).copy(alpha = 0.95f), 0.35f, 0f, w * 0.95f)
            glow(Color(0xFFC8447F).copy(alpha = if (alert) 0.95f else 0.8f), 0f, 0.42f, w * 0.75f)
            glow(Color(0xFF86C6A4).copy(alpha = 0.75f), 1f, 0.45f, w * 0.7f)
            glow(Color(0xFF0E3523).copy(alpha = 0.9f), 0.3f, 1f, w * 1f)
            drawRect(grainBrush, alpha = 0.16f, blendMode = BlendMode.Overlay)
        }
        content()
    }
}
