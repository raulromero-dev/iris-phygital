package app.phygital

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Line icons drawn on a 24-unit grid (Lucide-style, like the Figma component sheet),
// so the app needs no icon font or extended icon library.
enum class Ic { SWEEP, LOG, HELP, PROFILE, WIFI, BT, THERMO, CAMERA, PHONE, DEVICE, ARROW, BACK, LOCATE, ALERT,
    CHECK, DOWNLOAD, LOCK, INFO, X, VIBRATE, SHIELD, SOUND, EDIT, LINK, CALENDAR, PIN, HEAT, CHEVRON, LOGOUT, USERS, SCAN,
    // Draft 3 (2026-12-01)
    BACK_CHEV, GLINT, SHARE, FLAG, MESSAGE, EXTERNAL, BELL, PLUS, FLIP, DOC, TARGET,
    // Draft 4 (2026-12-06): Display's disguise tiles
    CALCULATOR, SUN }

@Composable
fun Ico(ic: Ic, tint: Color = Navy, size: Dp = 22.dp, stroke: Float = 1.8f) {
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val s = Stroke(width = stroke * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun o(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, o(x1, y1), o(x2, y2), s.width, StrokeCap.Round)
        fun poly(vararg p: Float, close: Boolean = false) {
            val path = Path(); path.moveTo(p[0] * u, p[1] * u)
            for (i in 2 until p.size step 2) path.lineTo(p[i] * u, p[i + 1] * u)
            if (close) path.close()
            drawPath(path, tint, style = s)
        }
        fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) =
            if (fill) drawCircle(tint, r * u, o(cx, cy)) else drawCircle(tint, r * u, o(cx, cy), style = s)
        fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float) =
            drawRoundRect(tint, o(x, y), Size(w * u, h * u), androidx.compose.ui.geometry.CornerRadius(r * u), style = s)
        fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float) =
            drawArc(tint, start, sweep, false, Offset((cx - r) * u, (cy - r) * u), Size(2 * r * u, 2 * r * u), style = s)
        when (ic) {
            Ic.SWEEP -> { circle(12f, 12f, 9f); circle(12f, 12f, 4.5f); line(12f, 12f, 18.3f, 5.7f); circle(12f, 12f, 1.2f, true) }
            Ic.LOG -> { poly(14f, 3f, 6f, 3f, 6f, 21f, 18f, 21f, 18f, 7f, 14f, 3f, close = true); line(14f, 3f, 14f, 7f); line(18f, 7f, 14f, 7f)
                line(9f, 12f, 15f, 12f); line(9f, 16f, 15f, 16f) }
            Ic.HELP -> { circle(12f, 12f, 9f); circle(12f, 12f, 4f); line(5.6f, 5.6f, 9.2f, 9.2f); line(14.8f, 14.8f, 18.4f, 18.4f)
                line(18.4f, 5.6f, 14.8f, 9.2f); line(9.2f, 14.8f, 5.6f, 18.4f) }
            Ic.PROFILE -> { circle(12f, 8f, 4f); arc(12f, 22f, 8f, 200f, 140f) }
            Ic.WIFI -> { arc(12f, 16f, 10f, 220f, 100f); arc(12f, 16f, 6f, 220f, 100f); circle(12f, 17f, 1.2f, true) }
            Ic.BT -> poly(6f, 7f, 18f, 17f, 12f, 22f, 12f, 2f, 18f, 7f, 6f, 17f)
            Ic.THERMO -> { rrect(9.5f, 2f, 5f, 13f, 2.5f); circle(12f, 18f, 3.5f); circle(12f, 18f, 1.2f, true); line(12f, 10f, 12f, 15f) }
            Ic.CAMERA -> { poly(3f, 8f, 8f, 8f, 10f, 5f, 14f, 5f, 16f, 8f, 21f, 8f, 21f, 19f, 3f, 19f, close = true); circle(12f, 13f, 3.5f) }
            Ic.PHONE -> poly(5f, 4f, 8.5f, 4f, 10f, 8.5f, 8f, 10.5f, 13.5f, 16f, 15.5f, 14f, 20f, 15.5f, 20f, 19f, 17.5f, 20.5f, 10f, 17.5f, 5.5f, 11f, 3.5f, 6.5f, close = true)
            Ic.DEVICE -> { rrect(5f, 2f, 14f, 20f, 3f); circle(12f, 11f, 3.2f); circle(12f, 11f, 1f, true); line(10f, 18.5f, 14f, 18.5f) }
            Ic.ARROW -> { line(5f, 12f, 19f, 12f); poly(13f, 6f, 19f, 12f, 13f, 18f) }
            Ic.BACK -> { line(19f, 12f, 5f, 12f); poly(11f, 6f, 5f, 12f, 11f, 18f) }
            Ic.LOCATE -> { circle(12f, 12f, 7f); line(12f, 2f, 12f, 6f); line(12f, 18f, 12f, 22f); line(2f, 12f, 6f, 12f); line(18f, 12f, 22f, 12f); circle(12f, 12f, 1.3f, true) }
            Ic.ALERT -> { poly(12f, 3f, 21f, 20f, 3f, 20f, close = true); line(12f, 9.5f, 12f, 14f); circle(12f, 17f, 0.9f, true) }
            Ic.CHECK -> poly(5f, 12.5f, 10f, 17.5f, 19f, 7f)
            Ic.DOWNLOAD -> { line(12f, 3f, 12f, 15f); poly(7f, 10.5f, 12f, 15.5f, 17f, 10.5f); poly(4f, 16f, 4f, 20f, 20f, 20f, 20f, 16f) }
            Ic.LOCK -> { rrect(5f, 11f, 14f, 10f, 2f); arc(12f, 11f, 4f, 180f, 180f); circle(12f, 16f, 1f, true) }
            Ic.INFO -> { circle(12f, 12f, 9f); line(12f, 11f, 12f, 16.5f); circle(12f, 8f, 0.9f, true) }
            Ic.X -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            Ic.VIBRATE -> { rrect(8f, 3f, 8f, 18f, 2f); line(4f, 8f, 4f, 16f); line(20f, 8f, 20f, 16f); line(1.5f, 10f, 1.5f, 14f); line(22.5f, 10f, 22.5f, 14f) }
            Ic.SHIELD -> { poly(12f, 2.5f, 5f, 5.5f, 5f, 12f, 12f, 21.5f, 19f, 12f, 19f, 5.5f, close = true); poly(9f, 12f, 11.5f, 14.5f, 15.5f, 9.5f) }
            Ic.SOUND -> { poly(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f, close = true); arc(13f, 12f, 5f, -45f, 90f); arc(13f, 12f, 8.5f, -45f, 90f) }
            Ic.EDIT -> { poly(4f, 20f, 4f, 16f, 16f, 4f, 20f, 8f, 8f, 20f, close = true); line(13.5f, 6.5f, 17.5f, 10.5f) }
            Ic.LINK -> { arc(9f, 12f, 4.5f, 60f, 240f); arc(15f, 12f, 4.5f, 240f, 240f); line(9f, 12f, 15f, 12f) }
            Ic.CALENDAR -> { rrect(4f, 5f, 16f, 16f, 2f); line(4f, 10f, 20f, 10f); line(8f, 3f, 8f, 7f); line(16f, 3f, 16f, 7f) }
            Ic.PIN -> { arc(12f, 9.5f, 6.5f, 150f, 240f); line(6.4f, 12.8f, 12f, 22f); line(17.6f, 12.8f, 12f, 22f); circle(12f, 9.5f, 2.2f) }
            Ic.HEAT -> { poly(12f, 2.5f, 7f, 9f, 7f, 15f, 12f, 21.5f, 17f, 15f, 17f, 9f, close = true); poly(12f, 10f, 10f, 13.5f, 12f, 17f, 14f, 13.5f, close = true) }
            Ic.CHEVRON -> poly(9f, 6f, 15f, 12f, 9f, 18f)
            Ic.LOGOUT -> { poly(9f, 4f, 4f, 4f, 4f, 20f, 9f, 20f); line(10f, 12f, 21f, 12f); poly(16f, 7f, 21f, 12f, 16f, 17f) }
            Ic.USERS -> { circle(9f, 8f, 3.5f); arc(9f, 20f, 6.5f, 200f, 140f); arc(16f, 8f, 3.5f, -80f, 200f); arc(17f, 20f, 5f, 260f, 90f) }
            Ic.SCAN -> { arc(7f, 7f, 4f, 180f, 90f); arc(17f, 7f, 4f, 270f, 90f); arc(17f, 17f, 4f, 0f, 90f); arc(7f, 17f, 4f, 90f, 90f); circle(12f, 12f, 3f) }
            Ic.BACK_CHEV -> poly(15f, 5f, 8f, 12f, 15f, 19f)
            // an eye inside scan corners: the IR glint tool
            Ic.GLINT -> { poly(3f, 7f, 3f, 3f, 7f, 3f); poly(17f, 3f, 21f, 3f, 21f, 7f); poly(21f, 17f, 21f, 21f, 17f, 21f); poly(7f, 21f, 3f, 21f, 3f, 17f)
                arc(12f, 16f, 7f, 225f, 90f); arc(12f, 8f, 7f, 45f, 90f); circle(12f, 12f, 2f) }
            Ic.SHARE -> { line(12f, 3f, 12f, 15f); poly(7f, 8f, 12f, 3f, 17f, 8f); poly(5f, 12f, 5f, 21f, 19f, 21f, 19f, 12f) }
            Ic.FLAG -> { line(6f, 3f, 6f, 21f); poly(6f, 4f, 18f, 4f, 15f, 8.5f, 18f, 13f, 6f, 13f) }
            Ic.MESSAGE -> { arc(12f, 11f, 8f, 120f, 330f); poly(7.5f, 17.8f, 4f, 21f, 4.6f, 15.6f) }
            Ic.EXTERNAL -> { poly(11f, 5f, 5f, 5f, 5f, 19f, 19f, 19f, 19f, 13f); line(12f, 12f, 20f, 4f); poly(14f, 4f, 20f, 4f, 20f, 10f) }
            Ic.BELL -> { poly(6f, 17f, 6f, 11f); arc(12f, 11f, 6f, 180f, 180f); poly(18f, 11f, 18f, 17f); line(4f, 17f, 20f, 17f); arc(12f, 19f, 2f, 0f, 180f) }
            Ic.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            Ic.FLIP -> { rrect(3f, 6f, 18f, 14f, 3f); line(9f, 6f, 10.5f, 3.5f); line(15f, 6f, 13.5f, 3.5f); arc(12f, 13f, 3.5f, 200f, 250f); poly(15.3f, 9.6f, 15.5f, 12f, 13.3f, 11.6f) }
            Ic.DOC -> { poly(14f, 3f, 6f, 3f, 6f, 21f, 18f, 21f, 18f, 7f, 14f, 3f, close = true); line(9f, 13f, 15f, 13f); line(9f, 17f, 13f, 17f) }
            Ic.TARGET -> { circle(12f, 12f, 8.5f); circle(12f, 12f, 4f); circle(12f, 12f, 1.3f, true) }
            Ic.CALCULATOR -> { rrect(5f, 3f, 14f, 18f, 2f); rrect(8f, 6f, 8f, 4f, 1f)
                listOf(9f to 13f, 12f to 13f, 15f to 13f, 9f to 17f, 12f to 17f, 15f to 17f).forEach { (x, y) -> circle(x, y, 0.9f, true) } }
            Ic.SUN -> { circle(12f, 12f, 4f)
                line(12f, 2.5f, 12f, 5f); line(12f, 19f, 12f, 21.5f); line(2.5f, 12f, 5f, 12f); line(19f, 12f, 21.5f, 12f)
                line(5.3f, 5.3f, 7f, 7f); line(17f, 17f, 18.7f, 18.7f); line(5.3f, 18.7f, 7f, 17f); line(17f, 7f, 18.7f, 5.3f) }
        }
    }
}
