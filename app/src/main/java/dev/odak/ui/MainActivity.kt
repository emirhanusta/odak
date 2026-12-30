package dev.odak.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import dev.odak.R
import dev.odak.tr
import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odak.OdakApp
import dev.odak.core.Permissions
import dev.odak.service.DnsVpnService
import dev.odak.core.Period
import dev.odak.ui.screens.AppDetailScreen
import dev.odak.ui.screens.AppListScreen
import dev.odak.ui.screens.BlockScreenSettings
import dev.odak.ui.screens.BlocksScreen
import dev.odak.ui.screens.BreakAppsScreen
import dev.odak.ui.screens.BreaksScreen
import dev.odak.ui.screens.FocusListScreen
import dev.odak.ui.screens.FocusScreen
import dev.odak.ui.screens.MorningScreen
import dev.odak.ui.screens.SchedulesScreen
import dev.odak.ui.screens.SettingsScreen
import dev.odak.ui.screens.SetupScreen
import dev.odak.ui.screens.StatsScreen
import dev.odak.ui.screens.StrictScreen
import dev.odak.ui.screens.TodayScreen
import dev.odak.ui.theme.C
import dev.odak.ui.theme.OdakTheme

enum class Tab(private val text: () -> String, val icon: ImageVector) {
    TODAY({ tr(R.string.today) }, Icons.Outlined.Home),
    BLOCKS({ tr(R.string.blocks) }, Icons.Outlined.Shield),
    STATS({ tr(R.string.summary) }, Icons.Outlined.BarChart),
    SETTINGS({ tr(R.string.settings) }, Icons.Outlined.Settings);

    val label get() = text()
}

enum class Sub { FOCUS, STRICT, SETUP, APPS, SCHEDULES, BLOCK_SCREEN, BREAKS, BREAK_APPS, MORNING, MORNING_LIST, MORNING_APPS;

    /** The page the back button returns to; null for a tab. */
    val parent: Sub? get() = when (this) {
        BREAK_APPS -> BREAKS
        MORNING -> SCHEDULES
        MORNING_LIST -> MORNING
        MORNING_APPS -> MORNING_LIST
        else -> null
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OdakTheme { Root() } }
    }
}

/** A counter that goes up on every return to the screen, to read the permission states again. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

@Composable
internal fun Root() {
    val app = OdakApp.instance
    val context = LocalContext.current
    val state by app.store.state.collectAsStateWithLifecycle()
    val resume = rememberResumeTick()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    /** Which list was the app picker opened for? */
    var appsForFocus by rememberSaveable { mutableStateOf(false) }
    var sub by rememberSaveable { mutableStateOf<Sub?>(null) }
    var detail by rememberSaveable { mutableStateOf<Pair<String, Period>?>(null) }

    // Keep the tab as it was left (section, period) when coming back from a sub-page.
    val tabStates = rememberSaveableStateHolder()

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            app.store.update { it.copy(siteFilterEnabled = true) }
            DnsVpnService.start(context)
        }
    }
    val requestVpn: () -> Unit = {
        val intent = VpnService.prepare(context)
        if (intent != null) vpnLauncher.launch(intent) else {
            app.store.update { it.copy(siteFilterEnabled = true) }
            DnsVpnService.start(context)
        }
    }

    val needsSetup = remember(resume, state.onboardingDone) {
        !state.onboardingDone || !Permissions.accessibility(context) || !Permissions.usageAccess(context)
    }
    val showSetup = sub == Sub.SETUP || !state.onboardingDone

    BackHandler(enabled = detail != null || sub != null || tab != Tab.TODAY) {
        if (detail != null) detail = null else if (sub != null) sub = sub?.parent else tab = Tab.TODAY
    }

    Box(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding()) {
        when {
            showSetup -> SetupScreen(resume, requestVpn) {
                app.store.update { it.copy(onboardingDone = true) }
                sub = null
            }
            detail != null -> detail?.let { (pkg, p) -> AppDetailScreen(pkg, state, p) { detail = null } }
            sub == Sub.FOCUS -> FocusScreen(state, onBack = { sub = null }, onStrict = { sub = Sub.STRICT })
            sub == Sub.STRICT -> StrictScreen(state, onBack = { sub = null })
            sub == Sub.APPS -> AppListScreen(state, appsForFocus) { sub = null }
            sub == Sub.SCHEDULES -> SchedulesScreen(state, onMorning = { sub = Sub.MORNING }) { sub = null }
            sub == Sub.MORNING -> MorningScreen(state, onBack = { sub = Sub.SCHEDULES }, onList = {
                // There is nothing to look at on an empty list; go straight to the apps.
                sub = if (state.focusListEmpty) Sub.MORNING_APPS else Sub.MORNING_LIST
            })
            sub == Sub.MORNING_LIST -> FocusListScreen(state, requestVpn, onBack = { sub = Sub.MORNING }) { sub = Sub.MORNING_APPS }
            sub == Sub.MORNING_APPS -> AppListScreen(state, true) { sub = Sub.MORNING_LIST }
            sub == Sub.BLOCK_SCREEN -> BlockScreenSettings(state) { sub = null }
            sub == Sub.BREAKS -> BreaksScreen(state, onBack = { sub = null }, onAdd = { sub = Sub.BREAK_APPS })
            sub == Sub.BREAK_APPS -> BreakAppsScreen(state) { sub = Sub.BREAKS }
            else -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    tabStates.SaveableStateProvider(tab) {
                        when (tab) {
                            Tab.TODAY -> TodayScreen(
                                state = state,
                                needsSetup = needsSetup,
                                onFocus = { sub = Sub.FOCUS },
                                onStrict = { sub = Sub.STRICT },
                                onSetup = { sub = Sub.SETUP },
                                onStats = { tab = Tab.STATS },
                                onBlocks = { tab = Tab.BLOCKS },
                                onBreaks = { sub = Sub.BREAKS },
                                onSchedules = { sub = Sub.SCHEDULES },
                            )
                            Tab.BLOCKS -> BlocksScreen(state, requestVpn, onApps = { appsForFocus = it; sub = Sub.APPS }, onSchedules = { sub = Sub.SCHEDULES }, onBreaks = { sub = Sub.BREAKS })
                            Tab.STATS -> StatsScreen(state) { pkg, p -> detail = pkg to p }
                            Tab.SETTINGS -> SettingsScreen(
                                state, resume, needsSetup, requestVpn,
                                onStrict = { sub = Sub.STRICT },
                                onBlockScreen = { sub = Sub.BLOCK_SCREEN },
                                onSetup = { sub = Sub.SETUP },
                            )
                        }
                    }
                }
                BottomBar(tab) { tab = it }
            }
        }
    }
}

@Composable
internal fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.Nav)) {
        HorizontalDivider(color = C.Line)
        Row(Modifier.fillMaxWidth().height(68.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Tab.entries.forEach { t ->
                val color = if (t == selected) C.Mint else C.Muted
                Column(
                    Modifier.weight(1f).height(68.dp).clickable { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(width = 52.dp, height = 28.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (t == selected) C.Mint.copy(alpha = 0.16f) else Color.Transparent), contentAlignment = Alignment.Center) {
                        Icon(t.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                    }
                    Text(t.label, fontSize = 11.sp, color = color)
                }
            }
        }
    }
}
