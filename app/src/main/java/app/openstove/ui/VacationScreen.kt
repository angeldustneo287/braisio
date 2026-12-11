package app.openstove.ui

import app.openstove.R
import app.openstove.tr

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openstove.data.Vacation
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Préparation du mode absent. */
@Composable
fun VacationScreen(vm: StoveVM, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val s = vm.stove
    val zone = ZoneId.systemDefault()
    var frost by remember { mutableStateOf(true) }
    var frostTemp by remember { mutableIntStateOf(10) }
    var returnAt by remember {
        mutableLongStateOf(LocalDate.now().plusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli())
    }
    var preheat by remember { mutableIntStateOf(2) }
    var relight by remember { mutableStateOf(s?.powerState == app.openstove.data.Power.ON) }
    val busy = vm.sending != null
    val activePlans = s?.programs?.count { it.enabled && !it.isEmpty } ?: 0

    fun pickReturn() {
        val cur = Instant.ofEpochMilli(returnAt).atZone(zone).toLocalDateTime()
        android.app.DatePickerDialog(ctx, android.R.style.Theme_Material_Dialog, { _, y, m, d ->
            android.app.TimePickerDialog(ctx, android.R.style.Theme_Material_Dialog, { _, h, min ->
                returnAt = LocalDateTime.of(y, m + 1, d, h, min - min % 10).atZone(zone).toInstant().toEpochMilli()
            }, cur.hour, cur.minute, true).show()
        }, cur.year, cur.monthValue - 1, cur.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis()
        }.show()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky) }
            Text(tr(R.string.vacation_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Block(tr(R.string.while_away)) {
                Segments(listOf(tr(R.string.frost), tr(R.string.st_off)), if (frost) 0 else 1, busy, { frost = it == 0 })
                Spacer(Modifier.height(10.dp))
                if (frost) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr(R.string.keep_at_least), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$frostTemp °C", fontSize = 24.sp, color = FlameSky, fontWeight = FontWeight.SemiBold)
                        }
                        SmallRound("−", frostTemp > 7) { frostTemp-- }
                        Spacer(Modifier.width(12.dp))
                        SmallRound("+", frostTemp < 16) { frostTemp++ }
                    }
                    Text(tr(R.string.frost_help),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(tr(R.string.off_help), fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Block(tr(R.string.return_t)) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(FlameBlue.copy(alpha = 0.12f)).clickable(onClick = ::pickReturn)
                    .padding(12.dp)) {
                    Text(Vacation.fmt(returnAt).replaceFirstChar { it.uppercase() }, fontSize = 18.sp, color = FlameSky)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.relight), Modifier.weight(1f), fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface)
                    Switch(relight, { relight = it }, colors = SwitchDefaults.colors(checkedTrackColor = FlameBlue))
                }
                Spacer(Modifier.height(8.dp))
                Text(tr(R.string.restart_when), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Segments(listOf(tr(R.string.on_arrival), tr(R.string.h_before, 1), tr(R.string.h_before, 2), tr(R.string.h_before, 3)), preheat, busy, { preheat = it })
            }
            val restoreAt = returnAt - preheat * 3_600_000L
            val ok = restoreAt > System.currentTimeMillis() + 10 * 60_000
            Text(buildString {
                val now = listOfNotNull(
                    if (activePlans > 0) tr(R.string.vac_plans_suspended, activePlans) else null,
                    if (frost) tr(R.string.vac_setpoint, frostTemp) else tr(R.string.vac_off),
                ).joinToString(", ")
                append(tr(R.string.vac_now, now))
                val later = listOfNotNull(
                    tr(R.string.vac_setpoint_back, s?.setpoint ?: "?"),
                    if (activePlans > 0) tr(R.string.vac_plans_back) else null,
                    if (relight) tr(R.string.vac_relit) else null,
                ).joinToString(", ")
                append("\n")
                append(tr(R.string.vac_later_line, Vacation.fmt(restoreAt).replaceFirstChar { it.uppercase() }, later))
            }, fontSize = 13.sp, color = FlamePale)
            if (!ok) Text(tr(R.string.vac_pick_later), fontSize = 13.sp, color = Ember)
            Button(
                onClick = { vm.startVacation(frost, frostTemp, returnAt, preheat, relight) { if (it) onBack() } },
                enabled = ok && !busy && s != null,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(tr(R.string.vac_activate), fontSize = 16.sp) }
            Text(tr(R.string.vac_note),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BatteryHint()
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun Block(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        .padding(14.dp)) {
        Text(title, fontSize = 15.sp, color = FlamePale)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SmallRound(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.width(44.dp).height(44.dp).clip(RoundedCornerShape(22.dp))
        .border(1.5.dp, if (enabled) FlameBlue else MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
        .clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, fontSize = 22.sp, color = if (enabled) FlameSky else MaterialTheme.colorScheme.outline)
    }
}

/** Bandeau sur l'écran principal pendant l'absence. */
@Composable
fun VacationBanner(state: Vacation.State, busy: Boolean, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
        .clip(RoundedCornerShape(16.dp)).background(FlameBlue.copy(alpha = 0.14f))
        .border(1.dp, FlameBlue, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("🧳 " + tr(R.string.vacation_title) + " · " + state.modeLabel, fontSize = 15.sp, color = FlameSky)
        Text(tr(R.string.vac_return_label, state.returnLabel) +
            (if (state.preheatH > 0 || state.relight) " · " + tr(R.string.vac_restore_label, state.restoreLabel) else ""),
            fontSize = 13.sp, color = FlamePale)
        Row {
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = onBack, enabled = !busy) { Text(tr(R.string.im_back)) }
        }
    }
}

/**
 * Le retour du mode absent est lancé par le téléphone : en économie de batterie, Android peut le
 * retarder. Propose de retirer la restriction de batterie (bouton masqué si c'est déjà fait).
 */
@Composable
internal fun BatteryHint() {
    val ctx = LocalContext.current
    val pm = ctx.getSystemService(android.os.PowerManager::class.java)
    var free by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }
    // Relu au retour des réglages d'Android
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        free = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        onPauseOrDispose { }
    }
    if (free) return
    Spacer(Modifier.height(8.dp))
    Text(tr(R.string.vac_battery), fontSize = 11.sp, color = Ember)
    androidx.compose.material3.TextButton(onClick = {
        val pkg = android.net.Uri.parse("package:" + ctx.packageName)
        val ask = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
        val details = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        runCatching { ctx.startActivity(ask) }.onFailure { runCatching { ctx.startActivity(details) } }
    }) { Text(tr(R.string.battery_allow), color = FlameSky) }
}
