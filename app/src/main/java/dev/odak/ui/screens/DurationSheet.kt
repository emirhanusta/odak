package dev.odak.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.R
import dev.odak.core.Stats
import dev.odak.tr
import dev.odak.ui.PrimaryButton
import dev.odak.ui.theme.C
import kotlin.math.roundToInt

private const val STEP = 5
internal const val MIN_FOCUS = 5
internal const val MAX_FOCUS = 300

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DurationSheet(minutes: Int, strict: Boolean, onDismiss: () -> Unit, action: String? = null, max: Int = MAX_FOCUS, onStart: (Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        DurationEditor(minutes, strict, action, max, onStart)
    }
}

/** Picks a length from 5 minutes to [max]. With an [action] the length is only saved; without one a focus session starts now. */
@Composable
internal fun DurationEditor(initial: Int, strict: Boolean, action: String? = null, max: Int = MAX_FOCUS, onStart: (Int) -> Unit) {
    var minutes by rememberSaveable { mutableIntStateOf(initial.coerceIn(MIN_FOCUS, max)) }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(tr(R.string.custom_time), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Round(Icons.Outlined.Remove, tr(R.string.n_5_minutes_less), minutes > MIN_FOCUS) { minutes = (minutes - STEP).coerceAtLeast(MIN_FOCUS) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Stats.duration(minutes * 60_000L), fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (action == null) Text(tr(R.string.ends_at, dayAndClock(System.currentTimeMillis() + minutes * 60_000L)), fontSize = 13.sp, color = C.Muted)
            }
            Round(Icons.Outlined.Add, tr(R.string.n_5_minutes_more), minutes < max) { minutes = (minutes + STEP).coerceAtMost(max) }
        }
        Column {
            Slider(
                value = minutes.toFloat(),
                onValueChange = { minutes = ((it / STEP).roundToInt() * STEP).coerceIn(MIN_FOCUS, max) },
                valueRange = MIN_FOCUS.toFloat()..max.toFloat(),
                colors = SliderDefaults.colors(thumbColor = C.Mint, activeTrackColor = C.Mint, inactiveTrackColor = C.Border),
            )
            Row {
                Text(Stats.duration(MIN_FOCUS * 60_000L), fontSize = 12.sp, color = C.Muted, modifier = Modifier.weight(1f))
                Text(Stats.duration(max * 60_000L), fontSize = 12.sp, color = C.Muted, textAlign = TextAlign.End)
            }
        }
        if (strict) Text(tr(R.string.strict_mode_is_on_this_session), fontSize = 13.sp, color = C.Amber, lineHeight = 18.sp)
        PrimaryButton(action ?: tr(R.string.start_2), onClick = { onStart(minutes) })
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(if (enabled) C.Surface2 else Color.Transparent).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (enabled) C.Text else C.Muted) }
}
