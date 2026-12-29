package dev.odak.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.R
import dev.odak.core.Breaks
import dev.odak.core.Stats
import dev.odak.data.BreakRecord
import dev.odak.tr
import dev.odak.ui.theme.C
import kotlinx.coroutines.delay

/** The block screen of a smart break: how long it lasts and why it started. */
@Composable
internal fun BreakScreen(record: BreakRecord, onHome: () -> Unit, onAllowed: () -> Unit, onOpen: (String) -> Unit) {
    val app = OdakApp.instance
    val state = app.store.current
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val label = remember(record.pkg) { app.catalog.label(record.pkg) }
    val over = now >= record.endAt

    BackHandler { onHome() }

    BlockBackdrop {
        Spacer(Modifier.size(24.dp))
        AppIcon(record.pkg, 96.dp)
        Text(tr(if (over) R.string.the_break_is_over else R.string.time_for_a_break), fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (!over) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Stats.countdown(record.endAt - now), fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, color = C.Amber)
            Text(tr(R.string.until_opens_again, label), fontSize = 15.sp, color = C.Muted, textAlign = TextAlign.Center)
        }
        if (record.usualMin in 1 until record.ranMin) TintedCard(C.Amber, padding = 18.dp) {
            Text(tr(R.string.you_stayed_longer_than_usual), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            CompareBars(record.usualMin.toLong(), record.ranMin.toLong(), tr(R.string.min, record.usualMin), tr(R.string.min, record.ranMin), C.Amber,
                tr(R.string.usually), tr(R.string.this_time), labelWidth = 64.dp)
        }
        Suggestions(record.pkg, onOpen)
        Spacer(Modifier.weight(1f))
        PrimaryButton(tr(R.string.go_to_home_screen), onClick = onHome)
        when {
            over -> SecondaryButton(tr(R.string.open, label), onClick = onAllowed)
            Breaks.canTakeExtra(state, record.pkg, now) -> {
                SecondaryButton(tr(R.string.n_5_more_minutes), onClick = { if (app.actions.takeExtra(record.pkg)) onAllowed() })
                Text(tr(R.string.once_a_day_for_each_app), fontSize = 12.sp, color = C.Muted)
            }
        }
    }
}
