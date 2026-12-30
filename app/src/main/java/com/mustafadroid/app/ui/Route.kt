package com.mustafadroid.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mustafadroid.app.core.Item
import com.mustafadroid.app.core.Kind
import com.mustafadroid.app.core.Macro

/** Hattaki durak. Tür yalnız renkle değil biçimle de ayrılır: tetikleyici daire, kısıt içi boş daire, eylem köşeli. */
@Composable
fun Station(kind: Kind, glyph: Glyph, size: Dp = 40.dp, on: Boolean = true) {
    val c = if (on) kind.color else palette.off
    val shape = if (kind == Kind.ACTION || kind == Kind.ELEMENT) RoundedCornerShape(size * 0.3f) else CircleShape
    val hollow = kind == Kind.CONSTRAINT
    Box(Modifier.size(size).background(if (hollow) palette.surface else c, shape).then(if (hollow) Modifier.border(size * 0.085f, c, shape) else Modifier), Alignment.Center) {
        Icon(glyph.vector, null, Modifier.size(size * if (hollow) 0.52f else 0.58f), tint = if (hollow) c else if (on) palette.onKind else palette.surface)
    }
}

private val GAP = 12.dp

/** Makronun küçük hattı: tetikleyiciler, kısıtlar, eylemler. Sığmayanlar sayıyla yazılır. */
@Composable
fun RouteStrip(m: Macro, on: Boolean = true, running: Boolean = false, station: Dp = 32.dp) {
    val p = palette
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val room = ((maxWidth - 36.dp + GAP) / (station + GAP)).toInt().coerceAtLeast(3)
        val stops = remember(m, room) {
            val triggers = m.triggers.shown(); val constraints = m.constraints.shown()
            // Blok sonları durak değildir.
            val actions = m.actions.shown().filterNot { it.type in ends }
            val t = triggers.take(if (triggers.size > 2) 2 else triggers.size)
            val c = constraints.take(if (constraints.size > 2) 1 else constraints.size)
            val a = actions.take((room - t.size - c.size).coerceAtLeast(1))
            (t.map { Kind.TRIGGER to it } + c.map { Kind.CONSTRAINT to it } + a.map { Kind.ACTION to it }) to (triggers.size + constraints.size + actions.size - t.size - c.size - a.size)
        }
        val (list, more) = stops
        val colors = list.map { (k, _) -> if (on) k.color else p.off }
        val train = if (running) rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing))) else null
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.CenterStart) {
                Canvas(Modifier.matchParentSize()) {
                    val s = station.toPx(); val g = GAP.toPx(); val y = size.height / 2
                    for (i in 0 until list.lastIndex) {
                        val x = i * (s + g) + s / 2
                        drawLine(Brush.horizontalGradient(listOf(colors[i], colors[i + 1]), x + s / 2, x + s / 2 + g), Offset(x, y), Offset(x + s + g, y), 5.dp.toPx())
                    }
                    if (train != null) { val x = train.value * size.width; drawLine(p.lamp, Offset((x - 14.dp.toPx()).coerceAtLeast(0f), y), Offset(x, y), 7.dp.toPx(), StrokeCap.Round) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) { list.forEach { (k, i) -> Station(k, glyph(k, i.type), station, on && i.enabled) } }
            }
            if (more > 0) Text("+$more", Modifier.padding(start = 8.dp), color = p.muted, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val ends = setOf("endif", "endloop", "endgroup", "else")
private fun List<Item>.shown() = filterNot { it.type == "note" }

private val RAIL = 6.dp
private val AXIS = 36.dp
private val STEP = 20.dp

/**
 * Düzenleyicideki dikey hattın bir satırı. [depth] iç içe blok derinliği; [opens] ve [closes] yan hattın ayrıldığı ve birleştiği duraklardır.
 * [above] veya [below] boşsa hat bu durakta başlar veya biter.
 */
@Composable
fun RailRow(
    color: Color, modifier: Modifier = Modifier, depth: Int = 0, opens: Boolean = false, closes: Boolean = false, above: Color? = color, below: Color? = color,
    station: (@Composable () -> Unit)? = null, content: @Composable () -> Unit,
) {
    val d = depth.coerceAtMost(4)
    val faint = lerp(color, palette.ground, 0.62f)
    Box(modifier.fillMaxWidth().drawBehind {
        fun x(level: Int) = AXIS.toPx() + STEP.toPx() * level
        val w = RAIL.toPx(); val mid = size.height / 2
        fun DrawScope.rail(c: Color, level: Int, from: Float, to: Float) = drawLine(c, Offset(x(level), from), Offset(x(level), to), w)
        for (level in 0 until d) rail(faint, level, 0f, size.height)
        if (above != null) {
            if (station == null && above != color) drawLine(Brush.verticalGradient(listOf(above, color), 0f, mid), Offset(x(d), 0f), Offset(x(d), mid), w)
            else rail(if (closes) faint else above, d, 0f, mid)
        }
        if (below != null) rail(if (opens) faint else below, d, mid - 1, size.height)
        fun curve(from: Offset, to: Offset) = drawPath(Path().apply { moveTo(from.x, from.y); cubicTo(from.x, (from.y + to.y) / 2, to.x, (from.y + to.y) / 2, to.x, to.y) }, color, style = Stroke(w))
        if (opens && depth < 4) curve(Offset(x(d), mid), Offset(x(d + 1), size.height))
        if (closes && depth < 4) curve(Offset(x(d + 1), 0f), Offset(x(d), mid))
    }, Alignment.CenterStart) {
        if (station != null) Box(Modifier.padding(start = AXIS - 20.dp + STEP * d).size(40.dp), Alignment.Center) { station() }
        Box(Modifier.padding(start = AXIS + 32.dp + STEP * d, end = 16.dp)) { content() }
    }
}
