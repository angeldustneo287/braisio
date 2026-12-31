package app.openstove.ui

import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBar
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.automirrored.filled.List
import app.openstove.R
import app.openstove.tr

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.openstove.data.Pellets
import app.openstove.data.Power
import app.openstove.data.Stove
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoveScreen(onLogout: () -> Unit, btOnly: Boolean = false, vm: StoveVM = viewModel()) {
    // [btOnly] : ouvert depuis l'écran de connexion, sans compte ; il n'y a que le Bluetooth
    val startBt = rememberBluetooth({ if (btOnly) onLogout() else vm.bluetoothDenied() }) { vm.useBluetooth(true) }
    LaunchedEffect(btOnly) { if (btOnly) startBt() }
    val stopBt = { vm.useBluetooth(false, resume = !btOnly); if (btOnly) onLogout() }
    if (btOnly) androidx.activity.compose.BackHandler { stopBt() }
    // Pendant les essais, l'écran principal laisse le poêle tranquille
    var showTests by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(showTests) {
        if (!showTests) vm.startAuto(wait = btOnly && !vm.btMode)
        onPauseOrDispose { vm.stopAuto() }
    }
    LaunchedEffect(vm.needLogin) { if (vm.needLogin) { vm.loginAsked(); onLogout() } }

    val stove = vm.stove
    var menu by remember { mutableStateOf(false) }
    var confirmPower by remember { mutableStateOf<Boolean?>(null) }
    var showCodes by remember { mutableStateOf(false) }
    var codesFor by remember { mutableStateOf<String?>(null) }
    var showPlans by remember { mutableStateOf(false) }
    var showScale by remember { mutableStateOf(false) }
    var showNotifs by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showVacation by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showDuct by remember { mutableStateOf(app.openstove.data.Session.showLeftDuct) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    NotificationPermission()
    val uiScale = LocalUiScale.current

    // Onglet courant de la barre du bas (0 = poêle) et changement d'onglet
    val tab = when { showHistory -> 1; showPlans -> 2; showVacation -> 3; showNotifs -> 4; else -> 0 }
    val go: (Int) -> Unit = { t ->
        showHistory = t == 1; showPlans = t == 2; showVacation = t == 3; showNotifs = t == 4
        showCodes = false; codesFor = null
    }

    if (showTests) {
        TestsScreen(vm.device?.idDevice, onBack = { showTests = false })
        return
    }

    if (showPlans) {
        WithBar(tab, go) { PlansScreen(vm, onBack = { showPlans = false }) }
        return
    }

    if (showVacation) {
        WithBar(tab, go) { VacationScreen(vm, onBack = { showVacation = false }) }
        return
    }

    if (showHistory) {
        WithBar(tab, go) { HistoryScreen(vm, onBack = { showHistory = false }) }
        return
    }

    if (showCodes) {
        WithBar(tab, go) {
            AlarmsScreen(current = stove?.takeIf { it.hasAlarm }?.alarmLabel ?: codesFor,
                onBack = { showCodes = false; codesFor = null })
        }
        return
    }

    if (showNotifs) {
        WithBar(tab, go) { AlertsScreen(onBack = { showNotifs = false }, onCode = { codesFor = it; showCodes = true }) }
        return
    }

    WithBar(tab, go) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Barre du haut
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(vm.device?.name ?: tr(R.string.stove), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = FlameSky)
                if (vm.btConnecting && stove != null) Text(tr(R.string.bt_connecting), fontSize = 12.sp, color = FlamePale)
                else UpdatedAgo(vm.lastUpdate, vm.offline, vm.btMode)
            }
            IconButton(onClick = { vm.refresh() }) {
                Icon(Icons.Default.Refresh, tr(R.string.refresh), tint = FlameSky)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, tr(R.string.menu), tint = FlameSky)
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(tr(R.string.menu_clock)) }, onClick = {
                        menu = false; vm.syncClockNow()
                    })
                    DropdownMenuItem(text = { Text(tr(R.string.menu_display)) }, onClick = {
                        menu = false; showScale = true
                    })
                    DropdownMenuItem(text = { Text(tr(R.string.menu_codes)) }, onClick = {
                        menu = false; showCodes = true
                    })
                    if (vm.btMode || app.openstove.data.Bluetooth.supported(ctx))
                        DropdownMenuItem(text = { Text(tr(if (vm.btMode) R.string.bt_leave else R.string.bt_use)) }, onClick = {
                            menu = false; if (vm.btMode) stopBt() else startBt()
                        })
                    DropdownMenuItem(text = { Text(tr(R.string.menu_report)) }, enabled = vm.sending == null && vm.pendingSetpoint == null, onClick = {
                        menu = false; showTests = true
                    })
                    DropdownMenuItem(text = { Text(tr(R.string.menu_about)) }, onClick = {
                        menu = false; showAbout = true
                    })
                    DropdownMenuItem(text = { Text(tr(R.string.menu_logout)) }, onClick = {
                        menu = false; vm.useBluetooth(false, resume = false); app.openstove.data.Bluetooth.clear(ctx); app.openstove.data.Tests.clear(ctx); onLogout()
                    })
                }
            }
        }
        // Le serveur ne répond plus : le poêle reste utilisable de près
        if (vm.offline && !vm.btMode && app.openstove.data.Bluetooth.supported(ctx))
            TextButton(onClick = startBt, modifier = Modifier.padding(horizontal = 12.dp)) { Text(tr(R.string.bt_use), color = FlameSky) }
        vm.vacation?.let { VacationBanner(it, vm.sending != null) { vm.endVacation() } }
        // Commande en cours
        Box(Modifier.fillMaxWidth().height(22.dp).padding(horizontal = 20.dp)) {
            vm.sending?.let {
                Column {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = FlameBlue)
                    Text("$it…", fontSize = 12.sp, color = FlamePale)
                }
            }
        }

        vm.incident?.let { inc ->
            IncidentCard(inc, onDetails = { codesFor = inc.code; showCodes = true }, onSeen = { vm.incidentSeen() },
                onRefilled = { vm.incidentRefilled() })
        }

        PullToRefreshBox(
            isRefreshing = vm.loading && stove != null,
            onRefresh = { vm.refresh() },
            modifier = Modifier.weight(1f),
        ) {
            when {
                stove == null && vm.error != null -> Message(vm.error!!) { vm.refresh() }
                stove == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = FlameBlue)
                        Spacer(Modifier.height(12.dp))
                        Text(tr(if (vm.btMode) R.string.bt_wait else R.string.asking), Modifier.padding(horizontal = 32.dp),
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> Dashboard(stove, vm, onPower = { confirmPower = it }, onPlans = { showPlans = true },
                    onHistory = { showHistory = true }, showDuct = showDuct)
            }
        }
    }

    }

    if (showAbout) AboutDialog { showAbout = false }

    if (showScale) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { showScale = false },
            title = { Text(tr(R.string.menu_display)) },
            text = {
                Column {
                    val themeChoice = app.openstove.ui.LocalThemeChoice.current
                    Text(tr(R.string.theme_title), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    listOf(0 to tr(R.string.theme_auto), 1 to tr(R.string.theme_light), 2 to tr(R.string.theme_dark)).forEach { (v, name) ->
                        val sel = themeChoice.value == v
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable { themeChoice.set(v) }
                                .background(if (sel) FlameBlue.copy(alpha = 0.18f) else Color.Transparent)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, Modifier.weight(1f), color = if (sel) FlameSky else MaterialTheme.colorScheme.onSurface)
                            if (sel) Text("✓", color = FlameSky)
                        }
                    }
                    if (stove?.setpointLeft != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(R.string.show_left_duct), Modifier.weight(1f))
                            androidx.compose.material3.Switch(showDuct, {
                                showDuct = it; app.openstove.data.Session.showLeftDuct = it
                            }, colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = FlameBlue))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(tr(R.string.size_title), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    listOf(
                        1f to tr(R.string.scale_normal), 1.15f to tr(R.string.scale_large), 1.3f to tr(R.string.scale_xlarge),
                    ).forEach { (v, name) ->
                        val sel = kotlin.math.abs(uiScale.value - v) < 0.01f
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    uiScale.set(v)
                                    scope.launch { app.openstove.widget.WidgetState.update(ctx) { it } }
                                }
                                .background(if (sel) FlameBlue.copy(alpha = 0.18f) else Color.Transparent)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, Modifier.weight(1f), color = if (sel) FlameSky else MaterialTheme.colorScheme.onSurface)
                            if (sel) Text("✓", color = FlameSky)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr(R.string.scale_widget), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { showScale = false }) { Text("OK") } },
        )
    }

    confirmPower?.let { on ->
        AlertDialog(
            onDismissRequest = { confirmPower = null },
            title = { Text(if (on) tr(R.string.confirm_on_title) else tr(R.string.confirm_off_title)) },
            text = {
                Text(if (on) tr(R.string.confirm_on_text) else tr(R.string.confirm_off_text))
            },
            confirmButton = {
                TextButton(onClick = { vm.setOn(on); confirmPower = null }) {
                    Text(if (on) tr(R.string.turn_on) else tr(R.string.turn_off))
                }
            },
            dismissButton = { TextButton(onClick = { confirmPower = null }) { Text(tr(R.string.cancel)) } },
        )
    }
}

@Composable
private fun UpdatedAgo(at: Long, offline: Boolean, bt: Boolean) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) { while (true) { now = System.currentTimeMillis(); delay(10_000) } }
    if (at == 0L && !offline) return
    val s = (now - at) / 1000
    val ago = when {
        at == 0L -> null
        s < 15 -> tr(R.string.updated_now)
        s < 60 -> tr(R.string.updated_s, s)
        else -> tr(R.string.updated_min, s / 60)
    }
    // « ● En ligne · mis à jour à l'instant » / « ○ Hors ligne · mis à jour il y a 12 min »
    val dot = if (offline) Ember else Ok
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape)
            .then(if (offline) Modifier.border(1.5.dp, dot, CircleShape) else Modifier.background(dot)))
        Spacer(Modifier.width(6.dp))
        Text(
            buildString {
                append(if (offline) tr(R.string.offline_short) else tr(if (bt) R.string.bt_status else R.string.status_online))
                if (ago != null) append(" · ").append(ago.replaceFirstChar { it.lowercase() })
            },
            fontSize = 12.sp,
            color = if (offline) Ember else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Message(text: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text(tr(R.string.retry)) }
    }
}

@Composable
private fun Dashboard(s: Stove, vm: StoveVM, onPower: (Boolean) -> Unit, onPlans: () -> Unit, onHistory: () -> Unit,
                      showDuct: Boolean = true) {
    val busy = vm.sending != null
    // Le cadran prend la place qui reste, pour que tout tienne à l'écran sans défiler (si possible)
    var aboveH by remember { mutableIntStateOf(0) }
    var belowH by remember { mutableIntStateOf(0) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val dial = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight - (aboveH + belowH).toDp() }
        .coerceIn(DIAL_MIN, DIAL_MAX)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth().onSizeChanged { aboveH = it.height }) {
        vm.error?.let {
            Surface(
                color = Danger.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { vm.clearError() },
            ) { Text(it, Modifier.padding(12.dp), color = Danger, fontSize = 14.sp) }
        }

        }
        TempDial(s, vm.pendingSetpoint ?: s.setpoint, dial)
        Column(Modifier.fillMaxWidth().onSizeChanged { belowH = it.height }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(s.headline, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            color = if (s.hasAlarm) Danger else FlamePale, textAlign = TextAlign.Center)
        // Le poêle vient de s'arrêter : dire pourquoi (la panne de granulés a déjà sa carte)
        vm.stop?.takeIf { !s.hasAlarm && s.status in setOf(0, 6, 7) && it.why != app.openstove.data.Why.MAYBE_EMPTY && vm.incident == null }?.let {
            Text(it.text(), Modifier.padding(top = 4.dp), fontSize = 13.sp, textAlign = TextAlign.Center,
                color = if (it.why == app.openstove.data.Why.EMPTY) Ember else MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (s.probeLost) {
            Spacer(Modifier.height(12.dp))
            Surface(color = Ember.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(tr(R.string.probe_lost_t), color = Ember, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(tr(R.string.probe_lost_text), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    if (s.remoteTemp != null) Text(tr(R.string.probe_remote), fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        if (s.hasAlarm) {
            Spacer(Modifier.height(12.dp))
            AlarmCard(s.alarmLabel, memory = s.status == 9)
        }
        Spacer(Modifier.height(12.dp))
        SetpointCard(vm.pendingSetpoint ?: s.setpoint, vm.pendingSetpoint != null, busy) {
            vm.bumpSetpoint(it)
        }
        Spacer(Modifier.height(GAP))
        PowerCard(s, busy) { vm.setPower(it) }
        s.multicomfort?.let { on ->
            Spacer(Modifier.height(GAP))
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Multicomfort", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    Text(tr(if (on) R.string.mc_on else R.string.mc_off), Modifier.weight(1f).padding(horizontal = 8.dp),
                        fontSize = 13.sp, color = FlameSky, textAlign = TextAlign.End, maxLines = 1)
                    androidx.compose.material3.Switch(on, { vm.setMulticomfort(it) }, Modifier.height(32.dp), enabled = !busy,
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = FlameBlue))
                }
            }
        }
        if (s.energyStop != null && s.energyStart != null) {
            Spacer(Modifier.height(GAP))
            s.setpointLeft?.takeIf { showDuct }?.let { left ->
                Card(Modifier.padding(bottom = GAP)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr(R.string.left_duct), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            Text("$left °C", fontSize = 20.sp, color = FlameSky)
                        }
                        RoundButton("−", enabled = !busy && left > 7) { vm.setLeftDuct(left - 1) }
                        Spacer(Modifier.width(14.dp))
                        RoundButton("+", enabled = !busy && left < 30) { vm.setLeftDuct(left + 1) }
                    }
                }
            }
            EnergyCard(s, vm.pendingSetpoint ?: s.setpoint, busy, vm::setEnergyStop, vm::setEnergyStart)
        }
        Spacer(Modifier.height(GAP))
        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
            val (pTxt, pCol) = when (s.pellets) {
                Pellets.OK -> "OK" to Ok
                Pellets.RESERVE -> tr(R.string.pellets_reserve) to Ember
                Pellets.EMPTY -> tr(R.string.pellets_empty) to Danger
                Pellets.UNKNOWN -> "?" to FlamePale
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val left = remember(vm.lastUpdate) {
                app.openstove.data.History.remaining(ctx, app.openstove.data.History.load(ctx, app.openstove.data.History.startOfDay(31)))
            }
            val tileTxt = if (left != null && s.pellets != Pellets.EMPTY && s.pellets != Pellets.RESERVE) "≈ ${"%.0f".format(left)} kg" else pTxt
            val tileCol = if (left != null && left < 3 && s.pellets == Pellets.OK) Ember else pCol
            Tile(tr(R.string.pellets), tileTxt, tileCol, Modifier.weight(1f).clickable(onClick = onHistory))
            Tile(tr(R.string.flue), "${s.flueTemp}°", FlamePale, Modifier.weight(1f))
            val svc = s.hoursService
            val thr = s.serviceThreshold
            Tile(tr(R.string.service), if (svc != null && thr != null) "${svc}/${thr} h" else "—",
                if (svc != null && thr != null && svc >= thr) Ember else FlamePale, Modifier.weight(1f))
        }
        // Carte des plannings seulement s'il y en a un d'actif (sinon : icône Plannings en bas)
        if (s.programs.any { it.enabled && !it.isEmpty }) {
        Spacer(Modifier.height(GAP))
        Box(Modifier.clickable(onClick = onPlans)) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr(R.string.menu_plans), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        NextLine(s.programs, fontSize = 13)
                    }
                    Text("›", fontSize = 24.sp, color = FlameSky, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        }
        Spacer(Modifier.height(14.dp))

        AugerCard(s, busy, vm)
        when (s.powerState) {
            Power.OFF -> if (s.augerLoading || s.brazierToEmpty) Unit
                else BigButton(tr(R.string.turn_on), FlameBlue, busy) { onPower(true) }
            Power.ON -> BigButton(tr(R.string.turn_off), LocalPalette.current.offButton, busy, LocalPalette.current.onOffButton) { onPower(false) }
            Power.BUSY -> Text(
                if (s.hasAlarm) tr(R.string.busy_alarm) else tr(R.string.busy_wait),
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        TimerLine(s, busy)
        s.hoursTotal?.let {
            Spacer(Modifier.height(4.dp))
            val clock = s.clock?.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            Text(tr(R.string.footer_hours, it, s.statusLabel) + (clock?.let { c -> " · " + tr(R.string.footer_clock, c) } ?: ""),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        vm.clockInfo?.let {
            Text("$it ✓", fontSize = 12.sp, color = Ok, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        }
    }
    }
}

private val DIAL_MIN = 120.dp
private val DIAL_MAX = 190.dp

/** Écart standard entre les cartes de l'écran principal. */
private val GAP = 8.dp

/** Grand cadran : température de la pièce au centre, arc de la consigne, lueur selon l'état. */
@Composable
private fun TempDial(s: Stove, setpoint: Int, side: androidx.compose.ui.unit.Dp) {
    val glow by animateColorAsState(
        when {
            s.hasAlarm -> Danger
            s.isHeating -> Ember
            s.powerState == Power.ON -> FlameBlue
            else -> LocalPalette.current.muted
        }, label = "glow",
    )
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "p",
    )
    val alpha = if (s.isHeating) pulse else 0.8f
    val pal = LocalPalette.current
    val blue = pal.blue
    val k = side / DIAL_MAX
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 11.dp.toPx() * k
            val r = size.minDimension / 2 - stroke
            drawCircle(
                Brush.radialGradient(listOf(glow.copy(alpha = 0.28f * alpha), Color.Transparent),
                    center, size.minDimension / 2),
            )
            val start = 135f
            val sweepAll = 270f
            val tl = Offset(center.x - r, center.y - r)
            val sz = androidx.compose.ui.geometry.Size(r * 2, r * 2)
            drawArc(pal.track, start, sweepAll, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            val frac = (((s.shownTemp ?: 7.0) - 7) / (30 - 7)).toFloat().coerceIn(0f, 1f)
            drawArc(
                Brush.sweepGradient(listOf(blue, glow, blue), center),
                start, sweepAll * frac, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            // Repère de la consigne
            val a = Math.toRadians((start + sweepAll * ((setpoint - 7) / 23f)).toDouble())
            val p = Offset(center.x + r * Math.cos(a).toFloat(), center.y + r * Math.sin(a).toFloat())
            drawCircle(pal.marker, stroke * 0.55f, p)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(if (s.probeLost) R.string.probe_lost else R.string.room), fontSize = 12.sp,
                color = if (s.probeLost) Ember else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                s.shownTemp?.let { String.format(java.util.Locale.getDefault(), "%.1f°", it) } ?: "—",
                fontSize = 48.sp * k, lineHeight = 54.sp * k, fontWeight = FontWeight.Light,
                color = if (s.probeLost) MaterialTheme.colorScheme.onSurfaceVariant else Ink,
            )
            Text(tr(R.string.setpoint_short, setpoint), fontSize = 12.sp, color = FlameSky)
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
private fun SetpointCard(value: Int, pending: Boolean, busy: Boolean, onBump: (Int) -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.setpoint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Text("$value °C", fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                    color = if (pending) FlamePale else FlameSky)
            }
            RoundButton("−", enabled = !busy && value > 7) { onBump(-1) }
            Spacer(Modifier.width(14.dp))
            RoundButton("+", enabled = !busy && value < 30) { onBump(+1) }
        }
    }
}

@Composable
private fun RoundButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape)
            .background(if (enabled) FlameBlue.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.5.dp, if (enabled) FlameBlue else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 24.sp, color = if (enabled) FlameSky else MaterialTheme.colorScheme.outline)
    }
}

/** Energy saving : arrêt au-dessus de la consigne, rallumage en dessous (notice §15). Repliable. */
@Composable
private fun EnergyCard(
    s: Stove, setpoint: Int, busy: Boolean,
    onStop: (Int) -> Unit, onStart: (Int) -> Unit,
) {
    val stop = s.energyStop ?: 0
    val start = s.energyStart ?: 0
    var open by remember { mutableStateOf(app.openstove.data.Session.energyOpen) }
    var help by remember { mutableStateOf(false) }
    val short = when {
        stop == 0 -> tr(R.string.energy_disabled)
        start == 0 -> tr(R.string.energy_stop_short, setpoint + stop)
        else -> tr(R.string.energy_both_short, setpoint + stop, setpoint - start)
    }
    Card(Modifier.animateContentSize()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable {
                    open = !open; app.openstove.data.Session.energyOpen = open
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(R.string.energy_title), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(short, Modifier.weight(1f), fontSize = 13.sp, color = FlamePale, maxLines = 1,
                    textAlign = TextAlign.End)
                Text(if (open) "  ▴" else "  ▾", fontSize = 16.sp, color = FlameSky)
            }
            if (open) {
                Spacer(Modifier.height(6.dp))
                val summary = when {
                    stop == 0 && s.status == 7 -> tr(R.string.energy_sum_standby)
                    stop == 0 -> tr(R.string.energy_sum_never, setpoint)
                    start == 0 -> tr(R.string.energy_sum_stop, setpoint + stop)
                    else -> tr(R.string.energy_sum_both, setpoint + stop, setpoint - start)
                }
                Text(summary, fontSize = 14.sp, color = FlamePale)
                Text(if (help) tr(R.string.hide_help) else tr(R.string.how_works), fontSize = 12.sp, color = FlameSky,
                    modifier = Modifier.padding(top = 4.dp).clickable { help = !help })
                if (help) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr(R.string.energy_help),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                EnergyRow(tr(R.string.energy_off_label)) { Segments(listOf("OFF", "+1°", "+2°", "+3°"), stop, busy, onStop) }
                // Sans arrêt automatique, le rallumage ne sert pas
                if (stop != 0) {
                    Spacer(Modifier.height(8.dp))
                    EnergyRow(tr(R.string.energy_on_label)) { Segments(listOf("OFF", "−1°", "−2°", "−3°"), start, busy, onStart) }
                }
            }
        }
    }
}

@Composable
private fun EnergyRow(label: String, content: @Composable () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.width(92.dp).padding(end = 6.dp), fontSize = 12.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.weight(1f)) { content() }
}

@Composable
internal fun Segments(labels: List<String>, selected: Int, busy: Boolean, onSet: (Int) -> Unit, enabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            sel && enabled -> FlameBlue
                            sel -> LocalPalette.current.muted
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    )
                    .clickable(enabled = enabled && !busy && !sel) { onSet(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = when {
                        sel && enabled -> Color.White
                        enabled -> FlameSky
                        else -> MaterialTheme.colorScheme.outline
                    })
            }
        }
    }
}

@Composable
private fun PowerCard(s: Stove, busy: Boolean, onSet: (Int) -> Unit) {
    Card {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(tr(R.string.power), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp)
                if (s.isHeating && s.realPower != s.power) {
                    Text(tr(R.string.power_real, s.realPower), fontSize = 12.sp, color = Ember)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (p in 1..4) {
                    val sel = p == s.power
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (sel) FlameBlue else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(enabled = !busy && !sel) { onSet(p) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$p", fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                            color = if (sel) Color.White else FlameSky)
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(title: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

@Composable
private fun BigButton(label: String, color: Color, busy: Boolean, content: Color = Color.White, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = !busy,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = content),
        border = BorderStroke(1.dp, FlameBlue),
    ) { Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}


/** Demande l'autorisation des notifications (Android 13+), une seule fois. */
@Composable
internal fun NotificationPermission() {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        val prefs = ctx.getSharedPreferences("alerts", android.content.Context.MODE_PRIVATE)
        if (!app.openstove.data.Alerts.allowed(ctx) && !prefs.getBoolean("asked", false)) {
            prefs.edit().putBoolean("asked", true).apply()
            launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}



/** Chargement de la vis à granulés (poêle éteint et froid) : lancement, compte à rebours, brasier à vider. */
@Composable
private fun AugerCard(s: Stove, busy: Boolean, vm: StoveVM) {
    var confirm by remember { mutableStateOf(false) }
    when {
        s.augerLoading -> Card(Modifier.padding(bottom = GAP)) {
            Column {
                val secs = s.augerLeft * 4
                Text(tr(R.string.auger_loading), fontSize = 15.sp, color = FlameSky)
                Text(tr(R.string.auger_left, secs / 60, "%02d".format(secs % 60)), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.augerTimer > 0) {
                    LinearProgressIndicator(
                        progress = { 1f - s.augerLeft.toFloat() / s.augerTimer },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), color = FlameBlue,
                        drawStopIndicator = {},
                    )
                }
                TextButton(onClick = vm::stopAuger, enabled = !busy) { Text(tr(R.string.auger_stop), color = Danger) }
            }
        }
        s.brazierToEmpty && s.status == 0 -> Card(Modifier.padding(bottom = GAP)) {
            Column {
                Text(tr(R.string.auger_done), fontSize = 15.sp, color = Ok)
                Text(tr(R.string.auger_empty_brazier),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Button(onClick = vm::brazierCleaned, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(tr(R.string.auger_cleaned)) }
            }
        }
        s.augerAvailable -> TextButton(onClick = { confirm = true }, enabled = !busy) {
            Text(tr(R.string.auger_start_link), fontSize = 13.sp, color = FlameSky)
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(tr(R.string.auger_confirm_title)) },
            text = {
                Text(tr(R.string.auger_confirm_text, s.augerTimer * 4 / 60))
            },
            confirmButton = { TextButton(onClick = { confirm = false; vm.startAuger() }) { Text(tr(R.string.start)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr(R.string.cancel)) } },
        )
    }
}


/** Minuteur ponctuel sous le bouton marche/arrêt. */
@Composable
private fun TimerLine(s: Stove, busy: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pending by remember { mutableStateOf(app.openstove.widget.PowerTimer.current(ctx)) }
    var dialog by remember { mutableStateOf(false) }
    LaunchedEffect(s) { pending = app.openstove.widget.PowerTimer.current(ctx) }
    val p = pending
    if (p != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⏱ ${p.label}", fontSize = 13.sp, color = FlameSky)
            TextButton(onClick = { app.openstove.widget.PowerTimer.cancel(ctx); pending = null }) {
                Text(tr(R.string.cancel), fontSize = 13.sp, color = Danger)
            }
        }
    } else if (s.powerState != Power.BUSY) {
        TextButton(onClick = { dialog = true }, enabled = !busy) {
            Text(if (s.powerState == Power.ON) tr(R.string.timer_off_later) else tr(R.string.timer_on_later),
                fontSize = 13.sp, color = FlameSky)
        }
    }
    if (dialog) {
        val on = s.powerState == Power.OFF
        TimerDialog(on, onDismiss = { dialog = false }) { at ->
            app.openstove.widget.PowerTimer.set(ctx, at, on)
            pending = app.openstove.widget.PowerTimer.current(ctx)
            dialog = false
        }
    }
}

@Composable
private fun TimerDialog(on: Boolean, onDismiss: () -> Unit, onSet: (Long) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun inMinutes(m: Int) = System.currentTimeMillis() + m * 60_000L
    fun pickTime() {
        val now = java.time.LocalTime.now()
        android.app.TimePickerDialog(ctx, android.R.style.Theme_Material_Dialog, { _, h, m ->
            var at = java.time.LocalDate.now().atTime(h, m)
            if (!at.isAfter(java.time.LocalDateTime.now())) at = at.plusDays(1)
            onSet(at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
        }, (now.hour + 1) % 24, 0, true).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (on) tr(R.string.timer_on_title) else tr(R.string.timer_off_title)) },
        text = {
            Column {
                val choices = listOf(30 to tr(R.string.in_30), 60 to tr(R.string.in_1h), 120 to tr(R.string.in_2h), 180 to tr(R.string.in_3h))
                choices.forEach { (m, label) ->
                    TextButton(onClick = { onSet(inMinutes(m)) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label, Modifier.fillMaxWidth(), fontSize = 16.sp)
                    }
                }
                TextButton(onClick = { pickTime() }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr(R.string.at_time), Modifier.fillMaxWidth(), fontSize = 16.sp)
                }
                Text(tr(R.string.timer_note),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

/** Dernière alarme, gardée même si le poêle a été relancé, jusqu'à « Vu ». */
@Composable
private fun IncidentCard(inc: app.openstove.data.Incident, onDetails: () -> Unit, onSeen: () -> Unit,
                         onRefilled: () -> Unit) {
    val out = inc.code == app.openstove.data.Incidents.OUT
    val info = app.openstove.data.Alarms.info(inc.code)
    val z = java.time.Instant.ofEpochMilli(inc.at).atZone(java.time.ZoneId.systemDefault())
    val time = z.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
    val day = z.toLocalDate()
    val now = java.time.LocalDate.now()
    val whenTxt = when (day) {
        now -> tr(R.string.today_c)
        now.minusDays(1) -> tr(R.string.yesterday)
        else -> day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
    } + " " + tr(R.string.at_clock, time)
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(shape)
        .background(Danger.copy(alpha = 0.12f)).border(1.dp, Danger.copy(alpha = 0.5f), shape)
        .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Text("⚠ " + if (out) tr(R.string.out_t) else tr(R.string.incident_title, inc.code, info?.title ?: tr(R.string.alarm_generic)),
            color = Danger, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(whenTxt, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (out) Text(tr(R.string.out_question), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 6.dp))
        info?.what?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 6.dp)) }
        info?.you?.firstOrNull()?.let { Text("→ $it", fontSize = 13.sp, color = FlamePale,
            modifier = Modifier.padding(top = 4.dp)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (out) {
                TextButton(onClick = onSeen) { Text(tr(R.string.out_no)) }
                TextButton(onClick = onRefilled) { Text(tr(R.string.out_yes), fontWeight = FontWeight.SemiBold) }
            } else {
                TextButton(onClick = onDetails) { Text(tr(R.string.incident_details)) }
                TextButton(onClick = onSeen) { Text(tr(R.string.incident_seen), fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Écran avec la barre de raccourcis du bas, toujours visible ; [tab] = onglet en cours (0 = poêle). */
@Composable
private fun WithBar(tab: Int, go: (Int) -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.weight(1f).fillMaxWidth()
            .consumeWindowInsets(androidx.compose.foundation.layout.WindowInsets.navigationBars)) { content() }
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            @Composable
            fun RowScope.Item(i: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
                val sel = tab == i
                NavigationBarItem(selected = sel, onClick = { go(if (sel && i != 0) 0 else i) },
                    icon = { Icon(icon, null) },
                    label = { Text(label, fontSize = 11.sp, maxLines = 1,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                    colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                        selectedIconColor = FlameSky, selectedTextColor = FlameSky,
                        indicatorColor = FlameBlue.copy(alpha = 0.22f),
                        unselectedIconColor = FlamePale.copy(alpha = 0.75f), unselectedTextColor = FlamePale.copy(alpha = 0.75f)))
            }
            Item(0, Icons.Default.Home, tr(R.string.nav_home))
            Item(1, Icons.AutoMirrored.Filled.List, tr(R.string.nav_history))
            Item(2, Icons.Default.DateRange, tr(R.string.nav_plans))
            Item(3, Icons.AutoMirrored.Filled.ExitToApp, tr(R.string.nav_away))
            Item(4, Icons.Default.Notifications, tr(R.string.nav_notifs))
        }
    }
}
