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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import app.openstove.data.AguaControl
import app.openstove.data.AguaDevice
import app.openstove.data.AguaException
import app.openstove.data.AguaBtLink
import app.openstove.data.AguaLink
import app.openstove.data.AguaNetLink
import app.openstove.data.AguaReading
import app.openstove.data.AguaRegister
import app.openstove.data.AguaSwitch
import app.openstove.data.Bluetooth
import app.openstove.data.Brand
import app.openstove.data.Brands
import app.openstove.data.BtStove
import app.openstove.data.CadelAlarms
import app.openstove.data.Session
import app.openstove.data.Trial
import app.openstove.data.TrialMonitor
import app.openstove.data.Watch
import app.openstove.data.alarm
import app.openstove.data.running
import app.openstove.tr
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Message clair pour une erreur du service Agua IOT. */
fun aguaError(e: Throwable): String = if (e is app.openstove.data.BtException) btError(e) else when ((e as? AguaException)?.kind) {
    AguaException.Kind.AUTH -> e.detail.orEmpty().let { d ->
        if (listOf("USER", "PASSWORD", "CREDENTIAL", "401", "404").any { it in d }) tr(R.string.trial_bad_login)
        else tr(R.string.login_refused_code, d)
    }
    AguaException.Kind.SERVER -> tr(R.string.trial_server_error, e.detail.orEmpty())
    AguaException.Kind.NO_ANSWER -> tr(R.string.no_answer)
    AguaException.Kind.NO_MAP -> tr(R.string.trial_no_map)
    AguaException.Kind.NOT_CONFIRMED -> tr(R.string.ctl_not_confirmed)
    null -> tr(R.string.no_connection)
}

/** Lecture périodique d'un poêle d'une autre marque, et réglages si l'utilisateur les a activés. */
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

    var controls by mutableStateOf(Trial.controls(PoeleApp.ctx)); private set
    /** Réglages choisis, pas encore confirmés par le poêle. */
    var pending by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var sending by mutableStateOf(false); private set
    var setError by mutableStateOf<String?>(null); private set
    private var setJob: Job? = null
    private val io = Mutex()

    /** Mode Bluetooth : même écran et mêmes ordres, sans internet. null = par internet. */
    private var bt by mutableStateOf<AguaBtLink?>(null)
    val btMode get() = bt != null
    var btConnecting by mutableStateOf(false); private set
    private var visible = false
    private fun link(cl: AguaClient, d: AguaDevice): AguaLink = bt ?: AguaNetLink(cl, d)

    /** Passe en Bluetooth ([on]) ou revient à internet. L'écran repart d'une lecture neuve. */
    fun useBluetooth(on: Boolean) {
        if (on == btMode || sending || pending.isNotEmpty()) return
        val ctx = PoeleApp.ctx
        val known = Bluetooth.stoves(ctx).filter { it.brand == account?.brand?.id && it.ready && it.map.isNotEmpty() }
        val s = if (on) device?.let { d -> known.firstOrNull { it.idDevice == d.idDevice } } ?: known.firstOrNull().takeIf { device == null } else null
        if (on && s == null) { error = tr(R.string.bt_no_info); return }
        auto?.cancel(); auto = null; once?.cancel()
        reading = null; error = null; setError = null
        viewModelScope.launch {
            io.withLock {
                bt?.close()
                bt = s?.let { Bluetooth.agua(ctx, it) { c -> btConnecting = c } }
                val b = bt
                if (b != null) { maps[b.device.idDevice] = b.map; if (device == null) device = b.device }
                else if (devices.isEmpty()) device = null
                reading = null; at = 0L; loading = false
            }
            if (visible) start()
        }
    }

    fun bluetoothDenied() { error = tr(R.string.bt_permission) }

    override fun onCleared() {
        val b = bt ?: return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { b.close() }
    }

    fun enableControls(on: Boolean) {
        if (!on && !sending) { setJob?.cancel(); pending = emptyMap() }
        setError = null
        Trial.setControls(PoeleApp.ctx, on); controls = Trial.controls(PoeleApp.ctx)
    }

    /**
     * Les appuis rapides sont regroupés en un seul envoi : le poêle garde ces réglages dans une mémoire
     * qui s'use à chaque écriture.
     */
    fun change(key: String, delta: Int) {
        val d = device ?: return
        val c = reading?.control(key) ?: return
        if (!controls || sending || reading?.alarm("ENG") != null) return
        setError = null
        pending = pending + (key to ((pending[key] ?: c.now) + delta).coerceIn(c.range))
        setJob?.cancel()
        setJob = viewModelScope.launch { delay(2_000); send(d) }
    }

    private suspend fun send(d: AguaDevice) {
        val cl = client ?: return
        sending = true
        try {
            io.withLock {
                val map = maps[d.idDevice] ?: return
                val l = link(cl, d)
                for ((key, v) in pending) {
                    // Relu juste avant : alarme survenue ou réglage déjà changé ailleurs
                    val r = AguaReading(map, l.read())
                    show(d, r)
                    if (!controls || r.alarm("ENG") != null) return
                    val c = r.control(key) ?: throw AguaException(AguaException.Kind.NOT_CONFIRMED)
                    if (c.now == v) continue
                    l.set(c, v)
                    // C'est la valeur relue sur le poêle qui fait foi, pas l'accusé de réception
                    var after = AguaReading(map, l.read())
                    if (after.control(key)?.now != v) { delay(3_000); after = AguaReading(map, l.read()) }
                    show(d, after)
                    if (after.control(key)?.now != v) throw AguaException(AguaException.Kind.NOT_CONFIRMED)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Envoi interrompu : on ne sait pas si le poêle l'a reçu, donc on demande de vérifier
            setError = tr(R.string.ctl_not_confirmed)
        } finally {
            pending = emptyMap(); sending = false
        }
    }

    /** Allume ou éteint, après confirmation à l'écran. [on] = ce que l'utilisateur a confirmé. */
    fun switch(on: Boolean) {
        val d = device ?: return
        val cl = client ?: return
        if (!controls || sending || pending.isNotEmpty()) return
        setError = null; sending = true
        setJob = viewModelScope.launch {
            try {
                io.withLock {
                    val map = maps[d.idDevice] ?: return@withLock
                    val l = link(cl, d)
                    // Relu juste avant : si l'état a changé depuis la confirmation, on n'envoie rien
                    val before = AguaReading(map, l.read())
                    show(d, before)
                    val s = before.switch()
                    if (!controls || s == null || s.on != on) { setError = tr(R.string.ctl_pw_changed); return@withLock }
                    l.switch(s)
                    // Seul le changement d'état du poêle fait foi (30 s environ), jamais d'autre envoi
                    repeat(6) {
                        delay(4_000)
                        val r = AguaReading(map, l.read())
                        show(d, r)
                        val st = r.status
                        val done = if (on) st in AguaSwitch.RUNNING else st != null && st !in AguaSwitch.RUNNING
                        if (done) {
                            if (on) Watch.arm(PoeleApp.ctx, true)
                            return@withLock
                        }
                    }
                    setError = tr(R.string.ctl_pw_unconfirmed)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setError = tr(R.string.ctl_pw_unconfirmed)
            } finally {
                sending = false
            }
        }
    }

    private fun show(d: AguaDevice, r: AguaReading) {
        if (d == device) { reading = r; at = System.currentTimeMillis() }
    }

    fun start() {
        visible = true
        if (auto?.isActive == true) return
        auto = viewModelScope.launch { while (isActive) { load(); delay(60_000) } }
    }

    fun stop() {
        visible = false; auto?.cancel(); auto = null
        // Écran quitté : on libère le poêle, après l'ordre en cours s'il y en a un
        bt?.let { b -> viewModelScope.launch { io.withLock { if (!visible) b.close() } } }
    }

    fun refresh() {
        if (once?.isActive != true) once = viewModelScope.launch { load() }
    }

    fun select(d: AguaDevice) {
        if (d == device || sending || btMode) return
        setJob?.cancel(); pending = emptyMap(); setError = null
        device = d; reading = null; at = 0L
        stop(); once?.cancel(); loading = false; start()
    }

    private suspend fun load() {
        val c = client ?: return
        if (loading) return
        loading = true
        try { io.withLock {
            bt?.let { b ->
                val d = device ?: return
                show(d, AguaReading(b.map, b.read())); error = null
                return
            }
            if (devices.isEmpty()) devices = c.devices()
            val d = device ?: devices.firstOrNull()?.also { device = it }
            if (d == null) { error = tr(R.string.no_stove_account); return }
            val map = maps[d.idDevice] ?: c.registers(d).also { m ->
                maps[d.idDevice] = m
                if (CadelAlarms.covers(account?.brand)) runCatching {
                    Bluetooth.save(PoeleApp.ctx, BtStove(account?.brand?.id, d.idDevice, d.idProduct, null, d.name, d.mac, d.code, m.values.toList()))
                }
            }
            val raw = c.read(d)
            show(d, AguaReading(map, raw))
            error = null
            TrialMonitor.loginOk(PoeleApp.ctx)
        } } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = aguaError(e)
        } finally {
            loading = false
        }
    }
}

internal fun num(v: Double) = String.format(java.util.Locale.getDefault(), if (v % 1.0 == 0.0) "%.0f" else "%.1f", v)

/**
 * Beaucoup de cartes ne donnent les états qu'en anglais : on traduit les textes standard Micronova.
 * On se fie au texte, jamais au numéro, qui change d'une marque à l'autre. Sinon : texte d'origine.
 */
internal fun statusText(t: String): String = when (t.uppercase()) {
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
    val startBt = rememberBluetooth(vm::bluetoothDenied) { vm.useBluetooth(true) }
    var tests by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Un seul lien à la fois avec le module du poêle
    LifecycleResumeEffect(tests) { if (!tests) vm.start(); onPauseOrDispose { vm.stop() } }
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

    if (tests) {
        TestsScreen(vm.device?.idDevice, onBack = { tests = false })
        return
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(vm.device?.name?.ifBlank { null } ?: tr(R.string.stove), fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, color = FlameSky)
                Text(brand?.label.orEmpty() + if (!vm.btMode) "" else " · " + tr(if (vm.btConnecting) R.string.bt_connecting else R.string.bt_status),
                    fontSize = 12.sp, color = if (vm.btMode) FlamePale else muted)
            }
            if (vm.loading) CircularProgressIndicator(Modifier.padding(12.dp).height(20.dp), strokeWidth = 2.dp)
            else IconButton(onClick = vm::refresh) { Icon(Icons.Default.Refresh, tr(R.string.refresh), tint = FlameSky) }
        }
        TrialNotice(brand)
        if (vm.devices.size > 1 && !vm.btMode) Box1 {
            vm.devices.forEach { d ->
                Text((if (d == vm.device) "● " else "○ ") + d.name.ifBlank { d.product ?: d.idProduct },
                    Modifier.fillMaxWidth().clickable { vm.select(d) }.padding(vertical = 8.dp), color = FlameSky)
            }
        }
        vm.error?.let { Text(it, color = Danger, fontSize = 14.sp) }
        // En haut : c'est quand le serveur ne répond plus qu'on en a besoin
        if (CadelAlarms.covers(brand) && Bluetooth.supported(ctx))
            TextButton(onClick = { if (vm.btMode) vm.useBluetooth(false) else startBt() }, enabled = !vm.sending && vm.pending.isEmpty()) {
                Text(tr(if (vm.btMode) R.string.bt_leave else R.string.bt_use))
            }

        val r = vm.reading
        if (r == null) {
            if (vm.error == null) Text(tr(if (vm.btMode) R.string.bt_wait else R.string.asking), color = muted)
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
                    R.string.setpoint to deg("temp_air_set").takeIf { !vm.controls || r.control(AguaControl.TEMP) == null },
                    R.string.trial_power_set to r.value("power_set")?.let(::num)
                        .takeIf { !vm.controls || r.control(AguaControl.POWER) == null },
                    // Poêle éteint : la formule du fabricant donne quand même 1
                    R.string.trial_power_real to r.value("real_power_get")?.let(::num).takeIf { r.running },
                    R.string.flue to deg("temp_gas_flue_get"),
                    R.string.trial_water to deg("temp_water_get"),
                    R.string.trial_water_set to deg("temp_water_set"),
                    R.string.trial_hours to r.value("ore_lavoro_tot_get")?.let { num(it) + " h" },
                ).forEach { (id, v) -> if (v != null) Line(tr(id), v) }
                Text("⟳ " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(vm.at)),
                    fontSize = 12.sp, color = muted)
            }
            if (Trial.canControl(brand)) Controls(vm, r, alarm != null)
            Box1 { NotificationSettings(alarmOnly = true) }
        }
        // Aussi quand la lecture échoue : c'est là que le rapport sert le plus
        Box1 {
            Text(tr(R.string.trial_report_text), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Button(onClick = { tests = true }, enabled = !vm.sending && vm.pending.isEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(tr(R.string.menu_report)) }
        }
        if (CadelAlarms.covers(brand)) TextButton(onClick = { codes = true }) { Text(tr(R.string.menu_codes)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { about = true }) { Text(tr(R.string.menu_about)) }
            TextButton(onClick = { vm.stop(); Bluetooth.clear(ctx); app.openstove.data.Tests.clear(ctx); onLogout() }) { Text(tr(R.string.menu_logout)) }
        }
    }
}

/** Commandes d'une autre marque : à activer soi-même, avec un avertissement. */
@Composable
private fun Controls(vm: TrialVM, r: AguaReading, alarm: Boolean) {
    val temp = r.control(AguaControl.TEMP)
    val power = r.control(AguaControl.POWER)
    if (temp == null && power == null) return
    var confirm by remember { mutableStateOf(false) }
    var powerTo by remember { mutableStateOf<Boolean?>(null) }
    Box1 {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.ctl_title), Modifier.weight(1f), fontSize = 15.sp, color = FlamePale)
            Switch(vm.controls, { if (it) confirm = true else vm.enableControls(false) }, enabled = !vm.sending,
                colors = SwitchDefaults.colors(checkedTrackColor = FlameBlue))
        }
        if (!vm.controls) Text(tr(R.string.ctl_text), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            temp?.let { Stepper(tr(R.string.setpoint), vm, AguaControl.TEMP, it, " °C", !alarm) }
            power?.let { Stepper(tr(R.string.trial_power_set), vm, AguaControl.POWER, it, "", !alarm) }
            if (!alarm) {
                val s = r.switch()
                if (s == null) Text(tr(if (r.status in AguaSwitch.BUSY) R.string.busy_wait else R.string.ctl_pw_unavailable), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Button(onClick = { powerTo = s.on }, enabled = !vm.sending && vm.pending.isEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(tr(if (s.on) R.string.turn_on else R.string.turn_off))
                }
            }
            if (vm.btMode) Text(tr(R.string.bt_orders_new), fontSize = 13.sp, color = Ember)
            if (alarm) Text(tr(R.string.ctl_alarm), fontSize = 13.sp, color = Ember)
            else if (vm.sending || vm.pending.isNotEmpty())
                Text(tr(R.string.sending_stove), fontSize = 13.sp, color = FlameSky)
        }
        vm.setError?.let { Text(it, fontSize = 13.sp, color = Danger) }
    }
    powerTo?.let { on -> PowerDialog(on, { powerTo = null; vm.switch(on) }) { powerTo = null } }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.ctl_confirm_title)) },
        text = { Text(tr(R.string.ctl_confirm_text), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { confirm = false; vm.enableControls(true) }) { Text(tr(R.string.ctl_enable)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr(R.string.cancel)) } },
    )
}

/** Confirmation à chaque fois ; pour allumer, il faut aussi cocher la vérification du brasier. */
@Composable
internal fun PowerDialog(on: Boolean, onOk: () -> Unit, onDismiss: () -> Unit) {
    var checked by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(if (on) R.string.confirm_on_title else R.string.confirm_off_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr(if (on) R.string.ctl_on_text else R.string.ctl_off_text))
                if (on) Row(Modifier.fillMaxWidth().clickable { checked = !checked }.padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, { checked = it })
                    Text(tr(R.string.ctl_on_check))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOk, enabled = !on || checked) { Text(tr(if (on) R.string.turn_on else R.string.turn_off)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun Stepper(name: String, vm: TrialVM, key: String, c: AguaControl, unit: String, on: Boolean) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val v = vm.pending[key] ?: c.now
        val ok = on && !vm.sending
        Text(name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { vm.change(key, -1) }, enabled = ok && v > c.range.first) { Text("−", fontSize = 24.sp) }
        Text("$v$unit", color = if (key in vm.pending) FlamePale else FlameSky, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { vm.change(key, 1) }, enabled = ok && v < c.range.last) { Text("+", fontSize = 24.sp) }
    }

@Composable
fun TrialNotice(brand: Brand?) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ember.copy(alpha = 0.12f)).padding(12.dp),
) {
    val control = Trial.canControl(brand)
    Text(tr(if (control) R.string.trial_title_ctl else R.string.trial_title), color = Ember, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Text(tr(if (control) R.string.trial_text_ctl else R.string.trial_text), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
internal fun Line(name: String, value: String, color: androidx.compose.ui.graphics.Color = FlameSky) =
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, color = color, fontWeight = FontWeight.SemiBold)
    }

@Composable
internal fun Box1(content: @Composable ColumnScope.() -> Unit) = Column(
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
