package dev.odak.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import dev.odak.R
import dev.odak.data.maskName
import dev.odak.data.BlockKind
import dev.odak.tr
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Breaks
import dev.odak.core.Rules
import dev.odak.core.Stats
import dev.odak.ui.theme.C
import dev.odak.ui.theme.OdakTheme
import kotlinx.coroutines.delay

/** The full screen shown when a blocked app or site is opened. */
class BlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(intent)
    }

    private fun render(i: Intent) {
        val pkg = i.getStringExtra(EXTRA_PKG) ?: ""
        val key = i.getStringExtra(EXTRA_KEY) ?: pkg
        val site = i.getStringExtra(EXTRA_SITE)
        val title = i.getStringExtra(EXTRA_TITLE) ?: ""
        val until = i.getLongExtra(EXTRA_UNTIL, 0L)
        val onBreak = if (i.getStringExtra(EXTRA_KIND) == BlockKind.BREAK.name) Breaks.active(OdakApp.instance.store.current, pkg, System.currentTimeMillis()) else null
        val morning = i.getStringExtra(EXTRA_KIND) == BlockKind.MORNING.name
        setContent {
            OdakTheme {
                if (onBreak != null) BreakScreen(onBreak, onHome = ::goHome, onAllowed = ::finish, onOpen = ::openApp)
                else if (morning) MorningBlockScreen(pkg, until, onHome = ::goHome, onAllowed = ::finish, onOpen = ::openApp)
                else BlockScreen(pkg, key, site, title, until, onHome = ::goHome, onAllowed = ::finish, onOpen = ::openApp)
            }
        }
    }

    /** Opens the suggested app and closes the block screen. */
    private fun openApp(target: String) {
        val launch = packageManager.getLaunchIntentForPackage(target) ?: return
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        window.decorView.postDelayed({ finish() }, 400)
    }

    private fun goHome() {
        if (!dev.odak.service.BlockerAccessibilityService.pressHome()) {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        // Let the home screen come forward first, then close; closing at once brought back the blocked app below.
        window.decorView.postDelayed({ finish() }, 400)
    }

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_KEY = "key"
        const val EXTRA_SITE = "site"
        const val EXTRA_TITLE = "title"
        const val EXTRA_UNTIL = "until"
        const val EXTRA_KIND = "kind"
    }
}

@Composable
internal fun BlockScreen(
    pkg: String, key: String, site: String?, title: String, until: Long,
    onHome: () -> Unit, onAllowed: () -> Unit, onOpen: (String) -> Unit,
) {
    val app = OdakApp.instance
    val state = app.store.current
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val attempts = remember { app.store.attemptsToday(key) }
    val label = remember(pkg) { if (site != null) site else app.catalog.label(pkg) }
    var waitLeft by remember { mutableIntStateOf(-1) }
    val canAsk = site == null && pkg.isNotEmpty() && !Rules.strictLocked(state, now)

    BackHandler { onHome() }

    if (waitLeft > 0) {
        androidx.compose.runtime.LaunchedEffect(waitLeft) {
            delay(1000)
            waitLeft -= 1
            if (waitLeft == 0) {
                app.actions.grantAllowance(pkg)
                onAllowed()
            }
        }
    }

    BlockBackdrop {
        Spacer(Modifier.size(24.dp))
        Box {
            if (site == null) AppIcon(pkg, 96.dp)
            else Box(Modifier.size(96.dp).clip(RoundedCornerShape(26.dp)).background(C.Surface), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Language, null, tint = C.Muted, modifier = Modifier.size(44.dp))
            }
            Box(
                Modifier.align(Alignment.BottomEnd).offset(10.dp, 10.dp).size(40.dp).clip(CircleShape)
                    .background(Color(0xFF0B0D12)).padding(4.dp).clip(CircleShape).background(C.Amber),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Lock, null, tint = Color(0xFF0B0D12), modifier = Modifier.size(18.dp)) }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // The name of the site can be a trigger: hide it with stars.
            val shown = if (site != null && state.hideSiteNames) maskName(label) else label
            Text(tr(R.string.is_blocked_right_now_2, shown), fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 32.sp)
            val untilText = if (until > now) {
                val t = java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault())
                tr(R.string.until, Stats.clock(t.hour * 60 + t.minute))
            } else ""
            Text(title + untilText, fontSize = 15.sp, color = C.Muted, textAlign = TextAlign.Center)
        }
        TintedCard(C.Lilac, padding = 18.dp) {
            Text(state.messageText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).panel(16.dp).padding(14.dp)) {
                Text("$attempts", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.Amber)
                Text(tr(R.string.attempts_today), fontSize = 12.sp, color = C.Muted)
            }
            Column(Modifier.weight(1f).panel(16.dp).padding(14.dp)) {
                Text(if (until > now) Stats.duration(until - now) else "–", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(tr(R.string.until_the_block_ends), fontSize = 12.sp, color = C.Muted)
            }
        }
        Suggestions(pkg, onOpen)
        Spacer(Modifier.weight(1f))
        PrimaryButton(tr(R.string.go_to_home_screen), onClick = onHome)
        if (canAsk) {
            SecondaryButton(
                if (waitLeft > 0) tr(R.string.wait_s, waitLeft) else tr(R.string.ask_for_5_minutes_30_s),
                enabled = waitLeft <= 0,
                onClick = { waitLeft = 30 },
            )
            Text(tr(R.string.the_block_returns_by_itself_when), fontSize = 12.sp, color = C.Muted)
        } else if (site == null) {
            Text(tr(R.string.you_cannot_ask_for_time_while), fontSize = 12.sp, color = C.Muted)
        }
    }
}

/** Dark page with a soft orange light behind the icon; shared by the block and break screens. */
@Composable
internal fun BlockBackdrop(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B0D12))
            // Soft orange light spreading from behind the icon.
            .drawBehind {
                val center = Offset(size.width / 2, size.height * 0.16f)
                drawCircle(Brush.radialGradient(listOf(C.Amber.copy(alpha = 0.22f), Color.Transparent), center, size.width * 0.75f), size.width * 0.75f, center)
            }
            .safeDrawingPadding().padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp),
        content = content,
    )
}

/** The apps the user would rather open instead. */
@Composable
internal fun Suggestions(pkg: String, onOpen: (String) -> Unit) {
    val app = OdakApp.instance
    val chosen = app.store.current.suggestedApps
    val suggestions = remember(chosen) {
        chosen.filter { it != pkg && app.catalog.isInstalled(it) }
    }
    if (suggestions.isNotEmpty()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.instead), fontSize = 13.sp, color = C.Muted)
            suggestions.forEach { p ->
                TintedCard(C.Mint, strong = true, padding = 14.dp, onClick = { onOpen(p) }) { Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIcon(p, 40.dp)
                    Text(tr(R.string.open, app.catalog.label(p)), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = C.Mint,
                        modifier = Modifier.weight(1f))
                    Text("›", fontSize = 22.sp, color = C.Mint)
                } }
            }
        }
    }
}
