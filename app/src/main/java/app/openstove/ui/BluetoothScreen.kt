package app.openstove.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openstove.R
import app.openstove.data.AguaReading
import app.openstove.data.Bluetooth
import app.openstove.data.BtException
import app.openstove.data.BtReading
import app.openstove.data.BtStove
import app.openstove.data.Report
import app.openstove.data.Stove
import app.openstove.data.Trial
import app.openstove.data.alarm
import app.openstove.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun btError(e: Exception): String = tr(when ((e as? BtException)?.kind) {
    BtException.Kind.OFF -> R.string.bt_off
    BtException.Kind.NOT_FOUND -> R.string.bt_not_found
    BtException.Kind.REFUSED, BtException.Kind.ANSWER -> R.string.bt_refused
    BtException.Kind.NO_INFO -> R.string.bt_no_info
    BtException.Kind.NOT_SENT -> R.string.ctl_pw_changed
    BtException.Kind.NOT_CONFIRMED -> R.string.ctl_not_confirmed
    BtException.Kind.SWITCH_NOT_CONFIRMED -> R.string.ctl_pw_unconfirmed
    BtException.Kind.LINK, null -> R.string.bt_link
})

/** Autorise le Bluetooth si besoin, puis appelle [onOk]. */
@Composable
internal fun rememberBluetooth(onDenied: () -> Unit, onOk: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) onOk() else onDenied()
    }
    return {
        if (Build.VERSION.SDK_INT >= 31) {
            val need = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            if (need.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) onOk() else ask.launch(need)
        }
    }
}

/** Autres marques : lecture du poêle en Bluetooth, sans internet ni serveur. Aucun ordre n'est possible ici. */
@Composable
fun BluetoothScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    // Quitter l'écran arrête la lecture et libère le poêle
    val scope = rememberCoroutineScope()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val stoves = remember { Bluetooth.stoves(ctx) }
    var stove by remember { mutableStateOf(stoves.firstOrNull()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<BtReading?>(null) }
    var at by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf<List<String>>(emptyList()) }

    fun read() {
        val s = stove ?: return
        if (busy) return
        busy = true; error = null; reading = null; steps = emptyList()
        val t0 = System.currentTimeMillis()
        val step: (String) -> Unit = { steps = steps + "%.1f s: %s".format(java.util.Locale.ROOT, (System.currentTimeMillis() - t0) / 1000.0, it) }
        scope.launch {
            try {
                reading = Bluetooth.read(ctx, s, step).also { step("${it.raw.size} values") }
                at = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                step("stopped: " + ((e as? BtException)?.let { "${it.kind} ${it.detail}" } ?: e.javaClass.simpleName))
                error = btError(e)
            } finally {
                busy = false
            }
        }
    }

    val start = rememberBluetooth({ error = tr(R.string.bt_permission) }, ::read)

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky) }
            Text(tr(R.string.bt_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.bt_text), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
            if (stove?.brand != null) Text(tr(R.string.bt_untested), fontSize = 13.sp, color = Ember)
            if (stoves.size > 1) Box1 {
                stoves.forEach { s ->
                    Text((if (s == stove) "● " else "○ ") + s.name.ifBlank { tr(R.string.stove) },
                        Modifier.fillMaxWidth().clickable(enabled = !busy) {
                            stove = s; reading = null; error = null; steps = emptyList()
                        }.padding(vertical = 8.dp), color = FlameSky)
                }
            }
            if (stove == null) Text(tr(R.string.bt_no_info), fontSize = 14.sp, color = Ember)
            Button(onClick = start, enabled = stove != null && !busy, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.bt_read)) }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = FlameBlue)
                Text(tr(R.string.bt_busy), fontSize = 13.sp, color = muted)
            }
            error?.let { Text(it, fontSize = 14.sp, color = Danger) }
            val s = stove
            reading?.let { r -> if (s != null) Values(s, r, at) }
            if (s != null && !busy && steps.isNotEmpty()) TextButton(onClick = {
                val v = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
                Report.share(ctx, Bluetooth.report(v, s, steps, reading))
            }) { Text(tr(R.string.share_report)) }
        }
    }
}

@Composable
private fun Values(s: BtStove, r: BtReading, at: String) = Box1 {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val room: Double?; val state: String?; val alarm: String?
    val lines: List<Pair<Int, String?>>
    if (s.brand == null) {
        val p = Stove.from(r.raw)
        room = p.shownTemp; state = p.statusLabel; alarm = p.alarmLabel.takeIf { p.hasAlarm }
        lines = listOf(R.string.setpoint to "${p.setpoint} °C", R.string.trial_power_set to "${p.power}", R.string.flue to "${p.flueTemp} °C")
    } else {
        val a = AguaReading(s.map.associateBy { it.key }, r.raw)
        room = a.room; state = a.text("status_get", Trial.lang)?.let(::statusText)
        alarm = a.alarm(Trial.lang)?.let { it.code ?: "!" }
        lines = listOf(R.string.setpoint to a.value("temp_air_set")?.let { num(it) + " °C" },
            R.string.trial_power_set to a.value("power_set")?.let(::num),
            R.string.flue to a.value("temp_gas_flue_get")?.let { num(it) + " °C" })
    }
    Text(tr(R.string.room), fontSize = 13.sp, color = muted)
    Text(room?.let { num(it) + " °C" } ?: "—", fontSize = 44.sp, fontWeight = FontWeight.Light, color = Ink)
    Text(state ?: "—", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = FlamePale)
    alarm?.let { Text(tr(R.string.st_alarm, it), color = Danger, fontWeight = FontWeight.SemiBold) }
    lines.forEach { (id, v) -> if (v != null) Line(tr(id), v) }
    Text(tr(R.string.bt_done, r.raw.size, at), fontSize = 12.sp, color = Ok)
}
