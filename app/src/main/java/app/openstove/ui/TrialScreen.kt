package app.openstove.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.openstove.PoeleApp
import app.openstove.R
import app.openstove.data.AguaClient
import app.openstove.data.AguaDevice
import app.openstove.data.AguaException
import app.openstove.data.AguaReading
import app.openstove.data.AguaRegister
import app.openstove.data.Brand
import app.openstove.data.Brands
import app.openstove.data.CadelAlarms
import app.openstove.data.Report
import app.openstove.data.Session
import app.openstove.data.Trial
import app.openstove.data.TrialMonitor
import app.openstove.data.alarm
import app.openstove.tr
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Message clair pour une erreur du service Agua IOT. */
fun aguaError(e: Throwable): String = when ((e as? AguaException)?.kind) {
    AguaException.Kind.AUTH -> e.detail.orEmpty().let { d ->
        if (listOf("USER", "PASSWORD", "CREDENTIAL", "401", "404").any { it in d }) tr(R.string.trial_bad_login)
        else tr(R.string.login_refused_code, d)
    }
    AguaException.Kind.SERVER -> tr(R.string.trial_server_error, e.detail.orEmpty())
    AguaException.Kind.NO_ANSWER -> tr(R.string.no_answer)
    AguaException.Kind.NO_MAP -> tr(R.string.trial_no_map)
    null -> tr(R.string.no_connection)
}

/** Lecture périodique d'un poêle d'une autre marque. Aucune commande : [AguaClient] n'en a pas. */
class TrialVM : ViewModel() {
    val account = Trial.account(PoeleApp.ctx)
    private val client = account?.let { AguaClient(it.brand, Session.appId, it.email, it.password) }
    private val maps = mutableMapOf<String, Map<String, AguaRegister>>()
    private var auto: Job? = null
    private var once: Job? = null

    var devices by mutableStateOf<List<AguaDevice>>(emptyList()); private set
    var device by mutableStateOf<AguaDevice?>(null); private set
    var reading by mutableStateOf<AguaReading?>(null); private set
    var at by mutableStateOf(0L); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    fun start() {
        if (auto?.isActive == true) return
        auto = viewModelScope.launch { while (isActive) { load(); delay(60_000) } }
    }

    fun stop() { auto?.cancel(); auto = null }

    fun refresh() {
        if (once?.isActive != true) once = viewModelScope.launch { load() }
    }

    fun select(d: AguaDevice) {
        if (d == device) return
        device = d; reading = null; at = 0L
        stop(); once?.cancel(); loading = false; start()
    }

    private suspend fun load() {
        val c = client ?: return
        if (loading) return
        loading = true
        try {
            if (devices.isEmpty()) devices = c.devices()
            val d = device ?: devices.firstOrNull()?.also { device = it }
            if (d == null) { error = tr(R.string.no_stove_account); return }
            val map = maps[d.idDevice] ?: c.registers(d).also { maps[d.idDevice] = it }
            val raw = c.read(d)
            if (d == device) { reading = AguaReading(map, raw); at = System.currentTimeMillis() }
            error = null
            app.openstove.data.TrialMonitor.loginOk(PoeleApp.ctx)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = aguaError(e)
        } finally {
            loading = false
        }
    }
}

private fun num(v: Double) = String.format(java.util.Locale.getDefault(), if (v % 1.0 == 0.0) "%.0f" else "%.1f", v)

/**
 * Beaucoup de cartes ne donnent les états qu'en anglais : on traduit les textes standard Micronova.
 * On se fie au texte, jamais au numéro, qui change d'une marque à l'autre. Sinon : texte d'origine.
 */
private fun statusText(t: String): String = when (t.uppercase()) {
    "OFF" -> R.string.sl_0
    "CONTROL" -> R.string.sl_1
    "START PHASE I" -> R.string.sl_2
    "START PHASE II" -> R.string.sl_3
    "WORK" -> R.string.sl_4
    "CLEANING GRATE" -> R.string.sl_5
    "FINAL CLEAN" -> R.string.sl_6
    "STAND-BY" -> R.string.sl_7
    "ALARM" -> R.string.sl_8
    "MEM-ALARM", "MEM. ALARM" -> R.string.sl_9
    // Cadel (Easy Connect Plus)
    "ON" -> R.string.trial_on
    "IGNITION" -> R.string.trial_ignition
    "AWAITING FLAME" -> R.string.trial_flame
    "STARTING" -> R.string.trial_starting
    "CLEANING" -> R.string.sl_5
    "SHUT OFF" -> R.string.trial_shutoff
    else -> null
}?.let { tr(it) } ?: t

/** Écran des autres marques : ce que le poêle indique, et le rapport technique à partager. */
@Composable
fun TrialScreen(onLogout: () -> Unit, vm: TrialVM = viewModel()) {
    LifecycleResumeEffect(Unit) { vm.start(); onPauseOrDispose { vm.stop() } }
    val ctx = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val brand = vm.account?.brand
    var about by remember { mutableStateOf(false) }
    if (about) AboutDialog { about = false }
    NotificationPermission()
    var codes by remember { mutableStateOf(false) }
    if (codes) {
        AlarmsScreen(vm.reading?.alarm(Trial.lang)?.code, CadelAlarms.all,
            tr(R.string.ca_intro) + "\n\n" + CadelAlarms.HOW_TO_CLEAR) { codes = false }
        return
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(vm.device?.name?.ifBlank { null } ?: tr(R.string.stove), fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, color = FlameSky)
                Text(brand?.label.orEmpty(), fontSize = 12.sp, color = muted)
            }
            if (vm.loading) CircularProgressIndicator(Modifier.padding(12.dp).height(20.dp), strokeWidth = 2.dp)
            else IconButton(onClick = vm::refresh) { Icon(Icons.Default.Refresh, tr(R.string.refresh), tint = FlameSky) }
        }
        TrialNotice()
        if (vm.devices.size > 1) Box1 {
            vm.devices.forEach { d ->
                Text((if (d == vm.device) "● " else "○ ") + d.name.ifBlank { d.product ?: d.idProduct },
                    Modifier.fillMaxWidth().clickable { vm.select(d) }.padding(vertical = 8.dp), color = FlameSky)
            }
        }
        vm.error?.let { Text(it, color = Danger, fontSize = 14.sp) }

        val r = vm.reading
        if (r == null) {
            if (vm.error == null) Text(tr(R.string.asking), color = muted)
        } else {
            val lang = Trial.lang
            val alarm = r.alarm(lang)
            Box1 {
                Text(tr(R.string.room), fontSize = 13.sp, color = muted)
                Text(r.room?.let { num(it) + " °C" } ?: "—", fontSize = 44.sp, fontWeight = FontWeight.Light, color = Ink)
                val status = r.text("status_get", lang)?.let(::statusText) ?: r.value("status_get")?.let { tr(R.string.st_unknown, num(it)) }
                Text(status ?: "—", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = FlamePale)
            }
            if (alarm != null) {
                val info = CadelAlarms.info(brand, alarm.code)
                AlarmCard(alarm.code ?: "!", alarm.memory, info,
                    note = if (info != null) null else TrialMonitor.unknownText(alarm),
                    clear = if (CadelAlarms.covers(brand)) CadelAlarms.HOW_TO_CLEAR else tr(R.string.trial_alarm_hint))
            }
            Box1 {
                // Seulement ce que ce poêle fournit vraiment
                fun deg(k: String) = r.value(k)?.let { num(it) + " °C" }
                listOf(
                    R.string.setpoint to deg("temp_air_set"),
                    R.string.trial_power_set to r.value("power_set")?.let(::num),
                    R.string.trial_power_real to r.value("real_power_get")?.let(::num),
                    R.string.flue to deg("temp_gas_flue_get"),
                    R.string.trial_water to deg("temp_water_get"),
                    R.string.trial_water_set to deg("temp_water_set"),
                    R.string.trial_hours to r.value("ore_lavoro_tot_get")?.let { num(it) + " h" },
                ).forEach { (id, v) -> if (v != null) Line(tr(id), v) }
                Text("⟳ " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(vm.at)),
                    fontSize = 12.sp, color = muted)
            }
            Box1 { NotificationSettings(alarmOnly = true) }
            Box1 {
                Text(tr(R.string.trial_report_text), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Button(onClick = {
                    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
                    brand?.let { Report.share(ctx, Trial.report(version, it, vm.device?.product, r)) }
                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(tr(R.string.share_report)) }
            }
        }
        if (CadelAlarms.covers(brand)) TextButton(onClick = { codes = true }) { Text(tr(R.string.menu_codes)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { about = true }) { Text(tr(R.string.menu_about)) }
            TextButton(onClick = { vm.stop(); onLogout() }) { Text(tr(R.string.menu_logout)) }
        }
    }
}

@Composable
fun TrialNotice() = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ember.copy(alpha = 0.12f)).padding(12.dp),
) {
    Text(tr(R.string.trial_title), color = Ember, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Text(tr(R.string.trial_text), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun Line(name: String, value: String, color: androidx.compose.ui.graphics.Color = FlameSky) =
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, color = color, fontWeight = FontWeight.SemiBold)
    }

@Composable
private fun Box1(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(16.dp),
    content = content,
)

/** Choix de l'appli officielle du poêle ; null = MyPiazzetta. */
@Composable
fun BrandDialog(current: Brand?, onPick: (Brand?) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val names = listOf<Brand?>(null) + Brands.all
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.brand_title)) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr(R.string.brand_search)) })
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(names.filter { q.isBlank() || (it?.label ?: PIAZZETTA).contains(q.trim(), ignoreCase = true) }) { b ->
                        Text((b?.label ?: PIAZZETTA) + if (b == current) "  ✓" else "",
                            Modifier.fillMaxWidth().clickable { onPick(b) }.padding(vertical = 12.dp),
                            color = if (b == current) FlameSky else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text(tr(R.string.brand_missing), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

const val PIAZZETTA = "MyPiazzetta (Piazzetta)"
