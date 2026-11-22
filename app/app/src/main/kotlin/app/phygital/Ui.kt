package app.phygital

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Building blocks shared by the screens, matching the Figma component sheet:
// frosted cards, eyebrow labels, pills, risk badges, list rows.

val CardShape = RoundedCornerShape(22.dp)
val Pill = RoundedCornerShape(999.dp)

@Composable
fun GlassCard(modifier: Modifier = Modifier, fill: Color = Glass, pad: Int = 16, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(fill, CardShape).border(1.dp, GlassEdge, CardShape).padding(pad.dp),
        content = content,
    )
}

@Composable
fun Eyebrow(text: String, color: Color = Slate) = Text(text, style = MaterialTheme.typography.labelSmall, color = color)

@Composable
fun Dot(color: Color, size: Int = 8) = Box(Modifier.size(size.dp).background(color, CircleShape))

// "● Connected" / "● Searching…": a status pill
@Composable
fun StatusChip(text: String, color: Color, onClick: (() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(
        Modifier.background(Glass, Pill).border(1.dp, GlassEdge, Pill)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Dot(color)
        Text(text, style = MaterialTheme.typography.bodySmall, color = Navy, fontWeight = FontWeight.Medium)
        trailing?.invoke(this)
    }
}

// A selectable pill: filled navy when chosen (the WI-FI/BLE · HEAT · IR GLINT chips)
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, icon: Ic? = null, enabled: Boolean = true) {
    val fg = if (selected) Paper else if (enabled) Navy else Faint
    Row(
        Modifier.background(if (selected) Navy else Glass, Pill).border(1.dp, if (selected) Navy else GlassEdge, Pill)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Ico(icon, fg, 16.dp)
        Text(text, style = MaterialTheme.typography.bodySmall, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

// 24 h · 7 days · 30 days · All
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Glass, Pill).border(1.dp, GlassEdge, Pill).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).background(if (on) Navy else Color.Transparent, Pill).clickable { onSelect(i) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(o, style = MaterialTheme.typography.bodySmall, color = if (on) Paper else Slate, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium) }
        }
    }
}

enum class Risk(val label: String, val fg: Color, val bg: Color) {
    HIGH("High", Ember, Color(0xFFFFE0D9)), MEDIUM("Medium", Amber, Color(0xFFFFF0CC)), LOW("Low", Slate, Color(0xFFE6EDF7))
}

// Rule weight → badge. 70+ is a known camera or a tracker away from its owner,
// 50–69 a camera/tracker maker, 30–49 a weaker lead (placeholder addresses, tags of unknown state).
// Below 30 nothing is shown outside debug (same threshold as VENDOR_ALERT_PCT on the board).
fun riskOf(weight: Int) = when { weight >= 70 -> Risk.HIGH; weight >= 50 -> Risk.MEDIUM; else -> Risk.LOW }

@Composable
fun RiskBadge(r: Risk) = Text(r.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = r.fg, letterSpacing = 0.2.sp,
    modifier = Modifier.background(r.bg, Pill).padding(horizontal = 9.dp, vertical = 4.dp))

@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true, color: Color = NavyDeep,
               icon: Ic? = null, trailing: Ic? = null, enabled: Boolean = true) {
    val fg = if (filled) Paper else color
    Row(
        modifier.height(52.dp).background(if (filled) color else Glass, Pill).border(1.dp, if (filled) color else GlassEdge, Pill)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Ico(icon, fg, 18.dp); Spacer(Modifier.width(10.dp)) }
        Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.2.sp)
        if (trailing != null) { Spacer(Modifier.weight(1f)); Ico(trailing, fg, 18.dp) }
    }
}

// Icon tile: a circle on log rows, a rounded square on settings rows and tool cards (component sheet)
@Composable
fun IconCircle(ic: Ic, bg: Color = Color(0xFFE6EDF7), tint: Color = Navy, size: Int = 40, square: Boolean = false) {
    Box(Modifier.size(size.dp).background(bg, if (square) RoundedCornerShape((size * 0.3).dp) else CircleShape), contentAlignment = Alignment.Center) {
        Ico(ic, tint, (size * 0.5).dp)
    }
}

// Log / contact / settings row: icon · title + subtitle · something on the right
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun RowItem(ic: Ic, title: String, subtitle: String, onClick: (() -> Unit)? = null, titleColor: Color = Navy,
            iconBg: Color = Color(0xFFE6EDF7), iconTint: Color = Navy, square: Boolean = false,
            onLongClick: (() -> Unit)? = null,   // e.g. "this is mine" on the Sweep list
            trailing: @Composable RowScope.() -> Unit = {}) {
    val tap = when {
        onLongClick != null -> Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }
    Row(
        Modifier.fillMaxWidth().then(tap).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconCircle(ic, iconBg, iconTint, square = square)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = titleColor, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) = Switch(
    checked = on, onCheckedChange = onChange, enabled = enabled,
    colors = SwitchDefaults.colors(checkedTrackColor = Navy, checkedThumbColor = Paper, uncheckedTrackColor = Line,
        uncheckedThumbColor = Paper, uncheckedBorderColor = Line),
)

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Line))

@Composable
fun Chevron() = Ico(Ic.CHEVRON, Faint, 16.dp)

fun rssiPct(r: Int) = ((r + 90) / 60f).coerceIn(0f, 1f)   // -90 empty .. -30 full, as on the board

fun ago(ms: Long): String {
    if (ms <= 0) return "never"
    val s = (System.currentTimeMillis() - ms) / 1000
    return when { s < 3 -> "just now"; s < 60 -> "$s s ago"; s < 3600 -> "${s / 60} min ago"; else -> "${s / 3600} h ago" }
}
