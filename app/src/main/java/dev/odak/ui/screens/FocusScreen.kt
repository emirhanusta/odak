package dev.odak.ui.screens

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.CheckCircle
import dev.odak.ui.panel
import dev.odak.ui.TintedCard
import dev.odak.ui.IconTile
import dev.odak.core.Stats
import dev.odak.R
import dev.odak.tr
import dev.odak.trn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Rules
import dev.odak.data.OdakState
import dev.odak.ui.PrimaryButton
import dev.odak.ui.SecondaryButton
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

@Composable
fun FocusScreen(state: OdakState, onBack: () -> Unit, onStrict: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(500); value = System.currentTimeMillis(); app.actions.settleFocus() }
    }
    val f = state.focus
    val last = state.focusHistory.lastOrNull()
    val locked = Rules.strictLocked(state, now) && state.strict.lockSession

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp).clip(CircleShape).background(C.Surface)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.back), tint = C.Text)
            }
            Spacer(Modifier.weight(1f))
            if (state.strict.enabled) {
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(C.MintDark).clickable(onClick = onStrict)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.Lock, null, tint = C.Mint, modifier = Modifier.size(14.dp))
                    Text(tr(R.string.strict_mode_on), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = C.Mint)
                }
            }
        }

        if (f == null) {
            // The session is over
            val done = last?.completed == true
            TintedCard(if (done) C.Mint else C.Lilac, strong = true, radius = 24.dp, padding = 20.dp) {
                IconTile(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.Schedule, if (done) C.Mint else C.Lilac, 52.dp)
                Text(if (done) tr(R.string.session_complete) else tr(R.string.session_ended), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                last?.let {
                    Text(trn(R.plurals.you_focused_for_minutes, (it.endedAt - it.startAt) / 60_000), color = C.Text2, fontSize = 15.sp)
                }
            }
            PrimaryButton(tr(R.string.go_to_home_screen), onClick = onBack)
            return@Column
        }

        val total = (f.endAt - f.startAt).coerceAtLeast(1)
        val left = (f.endAt - now).coerceAtLeast(0)
        val progress = 1f - left.toFloat() / total
        val endClock = Instant.ofEpochMilli(f.endAt).atZone(ZoneId.systemDefault()).toLocalTime()

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(R.string.focus_session), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 14.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(C.Surface2, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                    // Soft light spreading outwards from inside the ring.
                    drawCircle(Brush.radialGradient(listOf(C.Mint.copy(alpha = 0.16f), Color.Transparent)))
                    rotate(-90f) {
                        drawArc(Brush.sweepGradient(0f to C.Mint.copy(alpha = 0.55f), 0.94f to C.Mint, 1f to C.Mint.copy(alpha = 0.55f)), 0f, 360f * (1f - progress), false,
                            Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Stats.countdown(left), fontSize = if (left >= 3_600_000) 46.sp else 56.sp, fontWeight = FontWeight.Bold)
                    Text(tr(R.string.left_of_min_ends_at, total / 60_000, Stats.clock(endClock.hour * 60 + endClock.minute)),
                        fontSize = 13.sp, color = C.Muted)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val attemptsToday = state.attempts[dev.odak.data.Store.dayKey(now)]?.values?.sum() ?: 0
            Stat(Modifier.weight(1f), "${state.blockedApps.size}", tr(R.string.apps_2))
            Stat(Modifier.weight(1f), "${state.blockedSites.size + state.keywords.size}", tr(R.string.sites_words))
            Stat(Modifier.weight(1f), "$attemptsToday", tr(R.string.attempts_today), amber = true)
        }

        SecondaryButton(
            if (locked) tr(R.string.end_session_unlocks_in_min, left / 60_000 + 1) else tr(R.string.end_session),
            enabled = !locked,
            onClick = { if (!app.actions.endFocus()) context.lockedToast(tr(R.string.ending_the_session)) },
        )
    }
}

@Composable
private fun Stat(modifier: Modifier, value: String, label: String, amber: Boolean = false) {
    Column(
        modifier.panel(16.dp).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (amber) C.Amber else C.Text)
        Text(label, fontSize = 12.sp, color = C.Muted, textAlign = TextAlign.Center)
    }
}
