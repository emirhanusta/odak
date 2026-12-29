package dev.odak.ui

import dev.odak.R
import dev.odak.tr
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.ui.theme.C

/** Shared background of the cards: a fill and a thin border that separates it from the dark page. */
fun Modifier.panel(radius: Dp, color: Color = C.Surface): Modifier = RoundedCornerShape(radius).let {
    clip(it).background(color).border(1.dp, C.Line, it)
}

@Composable
fun OdakCard(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    radius: Dp = 20.dp,
    color: Color = C.Surface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .panel(radius, color)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun OdakSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = C.Bg,
            checkedTrackColor = C.Mint,
            checkedBorderColor = C.Mint,
            uncheckedThumbColor = C.Muted,
            uncheckedTrackColor = C.Border,
            uncheckedBorderColor = C.Border,
        ),
    )
}

@Composable
fun Segmented(options: List<String>, selected: Int, background: Color = C.Surface, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .padding(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (i == selected) C.Border else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 14.sp,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (i == selected) C.Text else C.Muted,
                )
            }
        }
    }
}

/** Switches between the sections of a page; drawn as underlined text so it is not confused with [Segmented]. */
@Composable
fun SectionTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        options.forEachIndexed { i, label ->
            Column(
                Modifier.width(IntrinsicSize.Max).clip(RoundedCornerShape(8.dp)).clickable { onSelect(i) }.padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(42.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 15.sp, maxLines = 1,
                        fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (i == selected) C.Text else C.Muted)
                }
                Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i == selected) C.Mint else Color.Transparent))
            }
        }
    }
}

@Composable
fun Pill(text: String, selected: Boolean = false, onClick: (() -> Unit)? = null, fg: Color? = null, bg: Color? = null) {
    Box(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg ?: if (selected) C.MintDark else Color.Transparent)
            .let { if (bg == null && !selected) it.border(1.dp, C.Border, RoundedCornerShape(16.dp)) else it }
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg ?: if (selected) C.Mint else C.Text2)
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp) {
    val bmp = remember(pkg) { OdakApp.instance.catalog.icon(pkg)?.asImageBitmap() }
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
    } else {
        val label = remember(pkg) { OdakApp.instance.catalog.label(pkg) }
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(C.Surface2),
            contentAlignment = Alignment.Center,
        ) { Text(label.take(1).uppercase(), color = C.Mint, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = C.Mint, contentColor = C.Bg,
            disabledContainerColor = C.Surface2, disabledContentColor = C.Muted),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, textAlign = TextAlign.Center, color = if (enabled) C.Bg else C.Muted)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, C.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = C.Text, disabledContentColor = C.Muted),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center) }
}

/** Section title; the dot has the colour that carries the section's meaning. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = C.Lilac, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Text2, letterSpacing = 0.3.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun Badge(text: String, fg: Color = C.Bg, bg: Color = C.Mint) {
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun ProgressLine(fraction: Float, color: Color, height: Dp = 6.dp) {
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(C.Border)) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).clip(RoundedCornerShape(height / 2))
                .background(barBrush(color)),
        )
    }
}

@Composable
fun ChangeText(change: Int?, fontSize: Int = 12) {
    if (change == null) return
    val up = change > 0
    Text(
        (if (up) "↑ " else "↓ ") + tr(R.string.percent, kotlin.math.abs(change)),
        fontSize = fontSize.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (up) C.Amber else C.Mint,
    )
}

fun Context.lockedToast(what: String = tr(R.string.this_change)) {
    Toast.makeText(this, tr(R.string.strict_mode_is_on_is_locked, what), Toast.LENGTH_SHORT).show()
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

/** Rounds an average count to a whole number; between 0 and 1 it is "<1". */
fun roundCount(v: Double): String = when {
    v <= 0.0 -> "0"
    v < 0.5 -> "<1"
    else -> kotlin.math.round(v).toLong().toString()
}

/** Title of a sub-page: back button and name. */
@Composable
fun SubHeader(title: String, onBack: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp).clip(CircleShape).background(C.Surface)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.back), tint = C.Text)
        }
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Groups the rows inside it in a single card. */
@Composable
fun ListCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().panel(18.dp), content = content)
}

@Composable
fun RowDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = C.Line)

/** List row: optional icon on the left, title and description in the middle, optional item on the right. */
@Composable
fun ListRow(
    title: String,
    text: String? = null,
    textColor: Color = C.Muted,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = { if (onClick != null) Text("›", fontSize = 20.sp, color = C.Muted) },
) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2)
            if (text != null) Text(text, fontSize = 12.sp, color = textColor, lineHeight = 16.sp)
        }
        trailing()
    }
}

@Composable
fun SwitchRow(title: String, text: String?, checked: Boolean, leading: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) =
    ListRow(title, text, leading = leading, trailing = { OdakSwitch(checked, onChange) })
