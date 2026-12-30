package dev.odak.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.R
import dev.odak.core.Stats
import dev.odak.tr
import dev.odak.ui.screens.dayAndClock
import dev.odak.ui.theme.C
import kotlinx.coroutines.delay

/** The block screen of the morning focus: calmer than the usual one, and it says when the app opens. */
@Composable
internal fun MorningBlockScreen(pkg: String, until: Long, onHome: () -> Unit, onAllowed: () -> Unit, onOpen: (String) -> Unit) {
    val app = OdakApp.instance
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val label = remember(pkg) { app.catalog.label(pkg) }
    val over = now >= until
    var waitLeft by remember { mutableIntStateOf(0) }

    BackHandler { onHome() }

    if (waitLeft > 0) LaunchedEffect(waitLeft) {
        delay(1000)
        waitLeft -= 1
        if (waitLeft == 0 && app.actions.endMorning()) onAllowed()
    }

    BlockBackdrop {
        Spacer(Modifier.size(24.dp))
        Box(Modifier.size(96.dp).clip(CircleShape).background(C.Amber.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.WbTwilight, null, tint = C.Amber, modifier = Modifier.size(48.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(R.string.good_morning), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(if (over) tr(R.string.the_morning_focus_is_over) else tr(R.string.app_opens_at, label, dayAndClock(until)),
                fontSize = 15.sp, color = C.Muted, textAlign = TextAlign.Center)
            if (!over) Text(Stats.countdown(until - now), fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, color = C.Amber)
        }
        TintedCard(C.Lilac, padding = 18.dp) {
            Text(tr(R.string.start_the_day_without_a_screen), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp)
        }
        Suggestions(pkg, onOpen)
        Spacer(Modifier.weight(1f))
        PrimaryButton(tr(R.string.go_to_home_screen), onClick = onHome)
        when {
            over -> SecondaryButton(tr(R.string.open, label), onClick = onAllowed)
            app.actions.lockedSession() -> Text(tr(R.string.strict_mode_is_on_the_morning), fontSize = 12.sp, color = C.Muted, textAlign = TextAlign.Center)
            else -> SecondaryButton(if (waitLeft > 0) tr(R.string.wait_s, waitLeft) else tr(R.string.end_it_for_this_morning),
                enabled = waitLeft <= 0, onClick = { waitLeft = 30 })
        }
    }
}
