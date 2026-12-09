package app.openstove.ui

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
fun StoveScreen(onLogout: () -> Unit, vm: StoveVM = viewModel()) {
    LifecycleResumeEffect(Unit) {
        vm.startAuto()
        onPauseOrDispose { vm.stopAuto() }
    }
    LaunchedEffect(vm.needLogin) { if (vm.needLogin) onLogout() }

    val stove = vm.stove
    var menu by remember { mutableStateOf(false) }
    var confirmPower by remember { mutableStateOf<Boolean?>(null) }
    var showCodes by remember { mutableStateOf(false) }
    var showPlans by remember { mutableStateOf(false) }
    var showScale by remember { mutableStateOf(false) }
    var showNotifs by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showVacation by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    NotificationPermission()
    val uiScale = LocalUiScale.current

    if (showPlans) {
        PlansScreen(vm, onBack = { showPlans = false })
        return
    }

    if (showVacation) {
        VacationScreen(vm, onBack = { showVacation = false })
        return
    }

    if (showHistory) {
        HistoryScreen(vm, onBack = { showHistory = false })
        return
    }

    if (showCodes) {
        AlarmsScreen(current = stove?.takeIf { it.hasAlarm }?.alarmLabel, onBack = { showCodes = false })
        return
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Barre du haut
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(vm.device?.name ?: "Poêle", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = FlameSky)
                UpdatedAgo(vm.lastUpdate)
            }
            IconButton(onClick = { vm.refresh() }) {
                Icon(Icons.Default.Refresh, "Actualiser", tint = FlameSky)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, "Menu", tint = FlameSky)
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Plannings") }, onClick = {
                        menu = false; showPlans = true
                    })
                    DropdownMenuItem(text = { Text("Mode absent / vacances") }, onClick = {
                        menu = false; showVacation = true
                    })
                    DropdownMenuItem(text = { Text("Historique & granulés") }, onClick = {
                        menu = false; showHistory = true
                    })
                    DropdownMenuItem(text = { Text("Notifications") }, onClick = {
                        menu = false; showNotifs = true
                    })
                    DropdownMenuItem(text = { Text("Mettre le poêle à l'heure") }, onClick = {
                        menu = false; vm.syncClockNow()
                    })
                    DropdownMenuItem(text = { Text("Taille de l'affichage") }, onClick = {
                        menu = false; showScale = true
                    })
                    DropdownMenuItem(text = { Text("Codes d'erreur") }, onClick = {
                        menu = false; showCodes = true
                    })
                    DropdownMenuItem(text = { Text("Rapport technique (nouveau modèle)") }, onClick = {
                        menu = false; vm.report { app.openstove.data.Report.share(ctx, it) }
                    })
                    DropdownMenuItem(text = { Text("À propos") }, onClick = {
                        menu = false; showAbout = true
                    })
                    DropdownMenuItem(text = { Text("Se déconnecter") }, onClick = {
                        menu = false; onLogout()
                    })
                }
            }
        }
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
                        Text("Je demande au poêle…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> Dashboard(stove, vm, onPower = { confirmPower = it }, onPlans = { showPlans = true },
                    onHistory = { showHistory = true })
            }
        }
    }

    if (showNotifs) NotificationsDialog { showNotifs = false }
    if (showAbout) AboutDialog { showAbout = false }

    if (showScale) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { showScale = false },
            title = { Text("Taille de l'affichage") },
            text = {
                Column {
                    listOf(
                        1f to "Normal", 1.15f to "Grand", 1.3f to "Très grand",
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
                    Text("S'applique aussi au widget.", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { showScale = false }) { Text("OK") } },
        )
    }

    confirmPower?.let { on ->
        AlertDialog(
            onDismissRequest = { confirmPower = null },
            title = { Text(if (on) "Allumer le poêle ?" else "Éteindre le poêle ?") },
            text = {
                Text(if (on) "L'allumage prend une dizaine de minutes."
                else "Le poêle va faire son cycle d'extinction et de nettoyage.")
            },
            confirmButton = {
                TextButton(onClick = { vm.setOn(on); confirmPower = null }) {
                    Text(if (on) "Allumer" else "Éteindre")
                }
            },
            dismissButton = { TextButton(onClick = { confirmPower = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun UpdatedAgo(at: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) { while (true) { now = System.currentTimeMillis(); delay(10_000) } }
    if (at == 0L) return
    val s = (now - at) / 1000
    val txt = when {
        s < 15 -> "à l'instant"
        s < 60 -> "il y a ${s} s"
        else -> "il y a ${s / 60} min"
    }
    Text("Mis à jour $txt", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Button(onClick = onRetry) { Text("Réessayer") }
    }
}

@Composable
private fun Dashboard(s: Stove, vm: StoveVM, onPower: (Boolean) -> Unit, onPlans: () -> Unit, onHistory: () -> Unit) {
    val busy = vm.sending != null
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        vm.error?.let {
            Surface(
                color = Danger.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { vm.clearError() },
            ) { Text(it, Modifier.padding(12.dp), color = Danger, fontSize = 14.sp) }
        }

        TempDial(s, vm.pendingSetpoint ?: s.setpoint)
        Text(s.headline, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            color = if (s.hasAlarm) Danger else FlamePale, textAlign = TextAlign.Center)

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
        if (s.energyStop != null && s.energyStart != null) {
            Spacer(Modifier.height(GAP))
            s.setpointLeft?.let { left ->
                Card(Modifier.padding(bottom = GAP)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Sortie d'air gauche", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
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
                Pellets.RESERVE -> "Réserve" to Ember
                Pellets.EMPTY -> "Vide" to Danger
                Pellets.UNKNOWN -> "?" to FlamePale
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val left = remember(vm.lastUpdate) {
                app.openstove.data.History.remaining(ctx, app.openstove.data.History.load(ctx, app.openstove.data.History.startOfDay(31)))
            }
            val tileTxt = if (left != null && s.pellets != Pellets.EMPTY) "≈ ${"%.0f".format(left)} kg" else pTxt
            val tileCol = if (left != null && left < 3 && s.pellets == Pellets.OK) Ember else pCol
            Tile("Granulés", tileTxt, tileCol, Modifier.weight(1f).clickable(onClick = onHistory))
            Tile("Fumées", "${s.flueTemp}°", FlamePale, Modifier.weight(1f))
            val svc = s.hoursService
            val thr = s.serviceThreshold
            Tile("Entretien", if (svc != null && thr != null) "${svc}/${thr} h" else "—",
                if (svc != null && thr != null && svc >= thr) Ember else FlamePale, Modifier.weight(1f))
        }
        Spacer(Modifier.height(GAP))
        Box(Modifier.clickable(onClick = onPlans)) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Plannings", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        NextLine(s.programs, fontSize = 13)
                    }
                    Text("›", fontSize = 24.sp, color = FlameSky, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        AugerCard(s, busy, vm)
        when (s.powerState) {
            Power.OFF -> if (s.augerLoading || s.brazierToEmpty) Unit
                else BigButton("Allumer", FlameBlue, busy) { onPower(true) }
            Power.ON -> BigButton("Éteindre", Color(0xFF1C2A44), busy) { onPower(false) }
            Power.BUSY -> Text(
                if (s.hasAlarm) "Le poêle est en alarme : vérifie-le avant de le relancer."
                else "Patiente, le poêle termine son cycle.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        TimerLine(s, busy)
        s.hoursTotal?.let {
            Spacer(Modifier.height(4.dp))
            val clock = s.clock?.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            Text("$it h de fonctionnement · ${s.statusLabel}" + (clock?.let { c -> " · horloge $c" } ?: ""),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        vm.clockInfo?.let {
            Text("$it ✓", fontSize = 12.sp, color = Ok, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** Écart standard entre les cartes de l'écran principal. */
private val GAP = 8.dp

/** Grand cadran : température de la pièce au centre, arc de la consigne, lueur selon l'état. */
@Composable
private fun TempDial(s: Stove, setpoint: Int) {
    val glow by animateColorAsState(
        when {
            s.hasAlarm -> Danger
            s.isHeating -> Ember
            s.powerState == Power.ON -> FlameBlue
            else -> Color(0xFF2A3A55)
        }, label = "glow",
    )
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "p",
    )
    val alpha = if (s.isHeating) pulse else 0.8f
    Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 11.dp.toPx()
            val r = size.minDimension / 2 - stroke
            drawCircle(
                Brush.radialGradient(listOf(glow.copy(alpha = 0.28f * alpha), Color.Transparent),
                    center, size.minDimension / 2),
            )
            val start = 135f
            val sweepAll = 270f
            val tl = Offset(center.x - r, center.y - r)
            val sz = androidx.compose.ui.geometry.Size(r * 2, r * 2)
            drawArc(Color(0xFF152036), start, sweepAll, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            val frac = ((s.roomTemp - 7) / (30 - 7)).toFloat().coerceIn(0f, 1f)
            drawArc(
                Brush.sweepGradient(listOf(FlameBlue, glow, FlameBlue), center),
                start, sweepAll * frac, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            // Repère de la consigne
            val a = Math.toRadians((start + sweepAll * ((setpoint - 7) / 23f)).toDouble())
            val p = Offset(center.x + r * Math.cos(a).toFloat(), center.y + r * Math.sin(a).toFloat())
            drawCircle(Color.White, stroke * 0.55f, p)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Pièce", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                String.format(java.util.Locale.getDefault(), "%.1f°", s.roomTemp),
                fontSize = 48.sp, fontWeight = FontWeight.Light, color = Color.White,
            )
            Text("consigne $setpoint°", fontSize = 12.sp, color = FlameSky)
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
                Text("Consigne", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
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
        stop == 0 -> "toujours allumé"
        start == 0 -> "arrêt ${setpoint + stop}°"
        else -> "arrêt ${setpoint + stop}° · rallumage ${setpoint - start}°"
    }
    Card(Modifier.animateContentSize()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable {
                    open = !open; app.openstove.data.Session.energyOpen = open
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Économie d'énergie", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(short, Modifier.weight(1f), fontSize = 13.sp, color = FlamePale, maxLines = 1,
                    textAlign = TextAlign.End)
                Text(if (open) "  ▴" else "  ▾", fontSize = 16.sp, color = FlameSky)
            }
            if (open) {
                Spacer(Modifier.height(6.dp))
                val summary = when {
                    stop == 0 -> "Le poêle ne s'éteint jamais seul : à $setpoint °C il passe en puissance 1 et garde une petite flamme."
                    start == 0 -> "Il s'éteint à ${setpoint + stop} °C et ne se rallume pas tout seul."
                    else -> "Il s'éteint à ${setpoint + stop} °C et se rallume à ${setpoint - start} °C."
                }
                Text(summary, fontSize = 14.sp, color = FlamePale)
                Text(if (help) "Masquer l'explication" else "Comment ça marche ?", fontSize = 12.sp, color = FlameSky,
                    modifier = Modifier.padding(top = 4.dp).clickable { help = !help })
                if (help) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "À la consigne, le poêle baisse en puissance 1. Si la pièce continue de chauffer jusqu'au seuil " +
                            "« Arrêt », il s'éteint et attend. Quand elle redescend au seuil « Rallumage », il se rallume " +
                            "à ta puissance. Piazzetta conseille de couper l'arrêt (OFF) si le poêle s'éteint et se " +
                            "rallume à moins de 90 minutes d'intervalle. Les plannings gardent la main sur les horaires.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Arrêt", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Segments(listOf("OFF", "+1°", "+2°", "+3°"), stop, busy, onStop)
                Spacer(Modifier.height(10.dp))
                Text("Rallumage", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Segments(listOf("OFF", "−1°", "−2°", "−3°"), start, busy, onStart, enabled = stop != 0)
                if (stop == 0) {
                    Text("Sans arrêt automatique, le rallumage ne sert pas.", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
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
                            sel -> Color(0xFF2A3A55)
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
                Text("Puissance", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp)
                if (s.isHeating && s.realPower != s.power) {
                    Text("réelle ${s.realPower}", fontSize = 12.sp, color = Ember)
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
private fun BigButton(label: String, color: Color, busy: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = !busy,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        border = BorderStroke(1.dp, FlameBlue),
    ) { Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}


/** Demande l'autorisation des notifications (Android 13+), une seule fois. */
@Composable
private fun NotificationPermission() {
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

@Composable
private fun NotificationsDialog(onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    with(app.openstove.data.Alerts) {
        var alarm by remember { mutableStateOf(ctx.alarmOn) }
        var pellets by remember { mutableStateOf(ctx.pelletsOn) }
        var offline by remember { mutableStateOf(ctx.offlineOn) }
        var service by remember { mutableStateOf(ctx.serviceOn) }
        val allowed = allowed(ctx)
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Notifications") },
            text = {
                Column {
                    Text("Le téléphone vérifie le poêle toutes les 15 minutes, même appli fermée.",
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    @Composable
                    fun line(label: String, value: Boolean, set: (Boolean) -> Unit) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f))
                            androidx.compose.material3.Switch(value, set,
                                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = FlameBlue))
                        }
                    }
                    line("Alarme du poêle", alarm) { alarm = it; ctx.alarmOn = it }
                    line("Granulés bas / réservoir estimé", pellets) { pellets = it; ctx.pelletsOn = it }
                    line("Entretien proche", service) { service = it; ctx.serviceOn = it }
                    line("Poêle injoignable (1 h)", offline) { offline = it; ctx.offlineOn = it }
                    if (!allowed) {
                        Spacer(Modifier.height(8.dp))
                        Text("Les notifications sont bloquées pour cette appli : autorise-les dans les réglages Android.",
                            fontSize = 13.sp, color = Ember)
                        TextButton(onClick = {
                            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }) { Text("Ouvrir les réglages") }
                    } else {
                        TextButton(onClick = { test(ctx) }) { Text("Envoyer une notification de test") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
        )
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
                Text("Chargement de la vis en cours…", fontSize = 15.sp, color = FlameSky)
                Text("Environ ${secs / 60} min ${"%02d".format(secs % 60)} s restantes", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.augerTimer > 0) {
                    LinearProgressIndicator(
                        progress = { 1f - s.augerLeft.toFloat() / s.augerTimer },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), color = FlameBlue,
                        drawStopIndicator = {},
                    )
                }
                TextButton(onClick = vm::stopAuger, enabled = !busy) { Text("Arrêter le chargement", color = Danger) }
            }
        }
        s.brazierToEmpty && s.status == 0 -> Card(Modifier.padding(bottom = GAP)) {
            Column {
                Text("Vis chargée ✓", fontSize = 15.sp, color = Ok)
                Text("Des granulés sont tombés dans le brasier : vide-le, puis confirme pour pouvoir rallumer.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Button(onClick = vm::brazierCleaned, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("J'ai vidé le brasier") }
            }
        }
        s.augerAvailable -> TextButton(onClick = { confirm = true }, enabled = !busy) {
            Text("Charger la vis à granulés (après réservoir vide)", fontSize = 13.sp, color = FlameSky)
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Charger la vis ?") },
            text = {
                Text("À faire quand le réservoir a été complètement vide, avant de rallumer : la vis se " +
                    "remplit de granulés (environ ${s.augerTimer * 4 / 60} min). Le poêle doit être éteint et froid. " +
                    "Il faudra ensuite vider le brasier.")
            },
            confirmButton = { TextButton(onClick = { confirm = false; vm.startAuger() }) { Text("Lancer") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Annuler") } },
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
                Text("Annuler", fontSize = 13.sp, color = Danger)
            }
        }
    } else if (s.powerState != Power.BUSY) {
        TextButton(onClick = { dialog = true }, enabled = !busy) {
            Text(if (s.powerState == Power.ON) "⏱ Éteindre plus tard…" else "⏱ Allumer plus tard…",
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
        title = { Text(if (on) "Allumer le poêle…" else "Éteindre le poêle…") },
        text = {
            Column {
                val choices = listOf(30 to "dans 30 min", 60 to "dans 1 h", 120 to "dans 2 h", 180 to "dans 3 h")
                choices.forEach { (m, label) ->
                    TextButton(onClick = { onSet(inMinutes(m)) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label, Modifier.fillMaxWidth(), fontSize = 16.sp)
                    }
                }
                TextButton(onClick = { pickTime() }, modifier = Modifier.fillMaxWidth()) {
                    Text("à une heure précise…", Modifier.fillMaxWidth(), fontSize = 16.sp)
                }
                Text("Une seule fois. C'est ton téléphone qui enverra l'ordre : il lui faut Internet à ce moment-là.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
