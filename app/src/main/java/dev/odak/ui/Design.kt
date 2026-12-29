package dev.odak.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.R
import dev.odak.tr
import dev.odak.ui.theme.C

/*
 * Sayfaların ortak görsel dili. Renklerin anlamı her yerde aynıdır: yeşil iyi ya da açık, turuncu dikkat,
 * mor bilgi. Vurgulu ([TintedCard] strong) kart sayfa başına bir tanedir; listeler [ListCard] ile sade kalır.
 */

/** Sol üstten hafifçe renklenen, ince çerçeveli kart. [color] null ise renksizdir. */
@Composable
fun TintedCard(
    color: Color?, strong: Boolean = false, radius: Dp = 20.dp, padding: Dp = 16.dp, spacing: Dp = 14.dp,
    onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val fill = color?.copy(alpha = if (strong) 0.26f else 0.10f) ?: Color.Transparent
    val edge = color?.copy(alpha = if (strong) 0.45f else 0.25f) ?: C.Line
    Column(
        Modifier.fillMaxWidth().clip(shape).background(C.Surface)
            .background(Brush.linearGradient(listOf(fill, Color.Transparent)))
            .border(1.dp, Brush.linearGradient(listOf(edge, C.Line)), shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Kart ve satır başlarındaki renkli zeminli simge. */
@Composable
fun IconTile(icon: ImageVector, color: Color, size: Dp = 42.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size(size * 0.52f))
    }
}

/** Artış turuncu, azalış yeşil; karşılaştırma yoksa mor. */
fun changeColor(change: Int?): Color = if (change == null) C.Lilac else if (change <= 0) C.Mint else C.Amber

/** Yatay çubukların dolgusu. */
fun barBrush(color: Color) = Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color))

/** Dikey çubukların dolgusu. */
fun columnBrush(color: Color) = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f)))

/** Sayfa açılırken grafiklerin 0'dan dolması için 0..1. */
@Composable
fun grow(): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    return a.value
}

/** Önceki dönem ile şimdiki, aynı ölçekte iki çubuk. */
@Composable
fun CompareBars(
    before: Long, now: Long, beforeText: String, nowText: String, color: Color,
    beforeLabel: String = tr(R.string.before), nowLabel: String = tr(R.string.now), labelWidth: Dp = 56.dp,
) {
    val max = maxOf(before, now, 1)
    val g = grow()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple(beforeLabel, before to beforeText, false), Triple(nowLabel, now to nowText, true)).forEach { (label, v, current) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, fontSize = 12.sp, color = C.Muted, maxLines = 1, softWrap = false, modifier = Modifier.width(labelWidth))
                Box(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth((v.first.toFloat() / max * g).coerceAtLeast(0.03f)).height(10.dp).clip(CircleShape).background(
                        if (current) barBrush(color) else barBrush(C.Muted.copy(alpha = 0.5f))))
                }
                Text(v.second, fontSize = 13.sp, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                    color = if (current) C.Text else C.Muted, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
            }
        }
    }
}

/** 24 saatin dağılımı; en yoğun saat tam renkte. */
@Composable
fun HourBars(values: List<Long>, peak: Int, color: Color, height: Dp = 52.dp) {
    val max = values.max().coerceAtLeast(1)
    val g = grow()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            values.forEachIndexed { h, v ->
                Box(Modifier.weight(1f).height((height * (v.toFloat() / max * g)).coerceAtLeast(3.dp)).clip(RoundedCornerShape(3.dp))
                    .background(if (h == peak && v > 0) color else color.copy(alpha = if (v > 0) 0.32f else 0.10f)))
            }
        }
        Row {
            listOf("00", "06", "12", "18").forEach { Text(it, fontSize = 11.sp, color = C.Muted, modifier = Modifier.weight(1f)) }
        }
    }
}

@Composable
fun PercentRing(percent: Int, color: Color) {
    val g = grow()
    Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(progress = { percent / 100f * g }, modifier = Modifier.size(54.dp), color = color, trackColor = C.Border,
            strokeWidth = 5.dp, strokeCap = StrokeCap.Round, gapSize = 0.dp)
        Text(tr(R.string.percent, percent), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
