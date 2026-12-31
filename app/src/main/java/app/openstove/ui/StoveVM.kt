package app.openstove.ui

import app.openstove.R
import app.openstove.tr

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openstove.data.Bridge
import app.openstove.data.BridgeException
import app.openstove.data.BtException
import app.openstove.data.BtLink
import app.openstove.data.StoveLink
import app.openstove.data.DeviceIdent
import app.openstove.data.Reg
import app.openstove.data.Stove
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class StoveVM : ViewModel() {
    var device by mutableStateOf<DeviceIdent?>(null); private set
    var stove by mutableStateOf<Stove?>(null); private set
    var loading by mutableStateOf(false); private set
    var sending by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var needLogin by mutableStateOf(false); private set
    var lastUpdate by mutableStateOf(0L); private set
    /** Dernière lecture échouée : affiché « Hors ligne » en haut de l'écran (pas de bandeau, pas de notification). */
    var offline by mutableStateOf(false); private set


    /** Mode Bluetooth : mêmes écrans et mêmes ordres, mais sans internet. null = par internet. */
    private var bt by mutableStateOf<BtLink?>(null)
    val btMode get() = bt != null
    /** Connexion Bluetooth en train de s'établir. */
    var btConnecting by mutableStateOf(false); private set
    private var refreshJob: Job? = null
    private val link: StoveLink get() = bt ?: Bridge

    /** Passe en Bluetooth ([on]) ou revient à internet. L'écran repart d'une lecture neuve. */
    fun useBluetooth(on: Boolean, resume: Boolean = true) {
        if (on == btMode) return
        val ctx = app.openstove.PoeleApp.ctx
        val next = if (on) app.openstove.data.Bluetooth.piazzetta(ctx) else null
        if (on && next == null) { error = tr(R.string.bt_no_info); return }
        setpointJob?.cancel(); pendingSetpoint = null
        needLogin = false
        autoJob?.cancel(); autoJob = null
        // Une simple lecture s'arrête tout de suite ; un ordre déjà parti, lui, va jusqu'au bout
        refreshJob?.cancel()
        sending = tr(if (on) R.string.bt_use else R.string.bt_leave)
        viewModelScope.launch {
            io.withLock {
                bt?.close()
                bt = next?.let { app.openstove.data.Bluetooth.link(ctx, it) { c -> btConnecting = c } }
                device = bt?.device
                stove = null; error = null; offline = false; lastUpdate = 0L
                sending = null; loading = false
            }
            if (visible && resume) runAuto()
        }
    }

    override fun onCleared() {
        val b = bt ?: return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { b.close() }
    }

    /** L'écran « connexion » a été demandé : ne pas le redemander après une nouvelle connexion. */
    fun loginAsked() { needLogin = false }

    fun bluetoothDenied() { error = tr(R.string.bt_permission) }

    /** Mode absent en cours (relu à chaque actualisation : il peut se terminer en arrière-plan). */
    var vacation by mutableStateOf(app.openstove.data.Vacation.current(app.openstove.PoeleApp.ctx))
        private set

    fun startVacation(frost: Boolean, temp: Int, returnAt: Long, preheatH: Int, relight: Boolean, onDone: (Boolean) -> Unit) {
        val d = device ?: return
        val s = stove ?: return
        val ctx = app.openstove.PoeleApp.ctx
        viewModelScope.launch {
            guarded(tr(R.string.vacation_title)) {
                app.openstove.data.Vacation.activate(ctx, d, s, frost, temp, returnAt, preheatH, relight, link)
                vacation = app.openstove.data.Vacation.current(ctx)
                show(Stove.from(link.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
            vacation = app.openstove.data.Vacation.current(ctx)
            onDone(error == null)
        }
    }

    fun endVacation() {
        val d = device ?: return
        val ctx = app.openstove.PoeleApp.ctx
        viewModelScope.launch {
            guarded(tr(R.string.vm_back)) {
                app.openstove.data.Vacation.restore(ctx, d, link)
                vacation = null
                show(Stove.from(link.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
        }
    }

    /** Message bref affiché après la mise à l'heure. */
    var clockInfo by mutableStateOf<String?>(null)

    private var clockChecked = false

    /** Consigne affichée pendant qu'on appuie sur +/− (envoyée après une courte pause). */
    var pendingSetpoint by mutableStateOf<Int?>(null); private set

    private val io = Mutex()
    private var setpointJob: Job? = null
    private var autoJob: Job? = null

    /** L'écran est affiché : on peut interroger le poêle. */
    private var visible = false

    /** [wait] : ne rien demander avant le passage en Bluetooth (écran ouvert sans compte). */
    fun startAuto(wait: Boolean = false) {
        visible = true
        if (!wait) runAuto()
    }

    private fun runAuto() {
        if (autoJob?.isActive == true) return
        autoJob = viewModelScope.launch {
            while (isActive) {
                refresh(silent = stove != null)
                // Suivi rapproché pendant un chargement de vis.
                // En Bluetooth une lecture occupe le poêle environ 7 s : moins souvent.
                delay(if (stove?.augerLoading == true) 5_000 else if (btMode) 60_000 else 30_000)
            }
        }
    }

    fun stopAuto() {
        visible = false
        autoJob?.cancel(); autoJob = null
        // Écran quitté : on libère le poêle, après l'ordre en cours s'il y en a un
        bt?.let { b -> viewModelScope.launch { io.withLock { if (autoJob == null) b.close() } } }
    }

    fun refresh(silent: Boolean = false) {
        if (io.isLocked) return
        refreshJob = viewModelScope.launch {
            guarded(if (silent) null else "") {
                val d = device ?: Bridge.devices().firstOrNull()?.also { device = it }
                    ?: throw BridgeException(tr(R.string.no_stove_account))
                show(Stove.from(link.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
            vacation = app.openstove.data.Vacation.current(app.openstove.PoeleApp.ctx)
            if (vacation != null && app.openstove.data.Vacation.due(app.openstove.PoeleApp.ctx)) endVacation()
            autoClock()
        }
    }

    /** Une fois par ouverture : si l'horloge du poêle dérive de 3 min ou plus, on la remet à l'heure. */
    private suspend fun autoClock() {
        val s = stove ?: return
        if (clockChecked) return
        clockChecked = true
        val c = s.clock ?: return
        val drift = kotlin.math.abs(java.time.Duration.between(c, java.time.LocalDateTime.now()).toMinutes())
        if (drift >= 3) syncClock(auto = true)
    }

    fun syncClockNow() {
        if (app.openstove.data.clockWrites(java.time.LocalDateTime.now()).isEmpty()) {
            clockInfo = tr(R.string.clock_unavailable)
            return
        }
        viewModelScope.launch { syncClock(auto = false) }
    }

    private suspend fun syncClock(auto: Boolean) {
        val d = device ?: return
        val before = stove?.clock
        guarded(tr(R.string.clock_sync)) {
            // Minute pleine suivante si on est en fin de minute : le poêle n'a pas de secondes.
            val now = java.time.LocalDateTime.now().let { if (it.second >= 45) it.plusMinutes(1) else it }
            link.writeMany(d, app.openstove.data.clockWrites(now))
            show(Stove.from(link.read(d)))
            lastUpdate = System.currentTimeMillis()
        }
        if (error == null) {
            val fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
            clockInfo = (if (auto) tr(R.string.clock_fixed) else tr(R.string.clock_set)) +
                (before?.let { " " + tr(R.string.clock_was, it.format(fmt)) } ?: "")
        }
    }

    fun bumpSetpoint(delta: Int) {
        val base = pendingSetpoint ?: stove?.setpoint ?: return
        val next = (base + delta).coerceIn(7, 30)
        pendingSetpoint = next
        setpointJob?.cancel()
        setpointJob = viewModelScope.launch {
            delay(1200)
            if (next != stove?.setpoint) write(tr(R.string.sending_setpoint, next), Reg.SETPOINT, next)
            pendingSetpoint = null
        }
    }

    /** Enregistre un programme ; [onDone] reçoit true si le poêle a confirmé. */
    fun saveProgram(p: app.openstove.data.Program, onDone: (Boolean) -> Unit = {}) {
        val d = device ?: return
        viewModelScope.launch {
            guarded(tr(R.string.saving_prog, p.label)) {
                link.writeMany(d, p.writes())
                show(Stove.from(link.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
            onDone(error == null)
        }
    }

    fun setMulticomfort(on: Boolean) =
        launchWrite(tr(if (on) R.string.mc_sending_on else R.string.mc_sending_off), Reg.MULTICOMFORT, if (on) 1 else 0)

    fun setLeftDuct(v: Int) = launchWrite(tr(R.string.left_duct), Reg.SETPOINT_LEFT, v.coerceIn(7, 30))

    fun setEnergyStop(v: Int) =
        launchWrite(if (v == 0) tr(R.string.estop_off) else tr(R.string.estop_on, v), Reg.ENERGY_STOP, v)

    fun setEnergyStart(v: Int) =
        launchWrite(if (v == 0) tr(R.string.estart_off) else tr(R.string.estart_on, v), Reg.ENERGY_START, v)

    /** Lance le chargement de la vis (comme l'appli officielle : état actuel + durée). */
    fun startAuger() = launchMany(tr(R.string.auger_start_s)) { s ->
        listOf(Triple(Reg.AUGER_STATE, 255, s.augerState ?: 255), Triple(Reg.AUGER_LEFT, 255, s.augerTimer))
    }

    fun stopAuger() = launchMany(tr(R.string.auger_stop_s)) {
        listOf(Triple(Reg.AUGER_STATE, 255, 1), Triple(Reg.AUGER_LEFT, 255, 0))
    }

    /** Brasier vidé après un chargement : le poêle peut redémarrer. */
    fun brazierCleaned() = launchMany(tr(R.string.brazier_s)) {
        listOf(Triple(Reg.AUGER_STATE, 255, 255), Triple(Reg.AUGER_LEFT, 255, 0))
    }

    private fun launchMany(label: String, items: (Stove) -> List<Triple<Int, Int, Int>>) {
        val d = device ?: return
        val s = stove ?: return
        viewModelScope.launch {
            guarded(label) {
                link.writeMany(d, items(s))
                show(Stove.from(link.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
        }
    }

    fun setPower(p: Int) = launchWrite(tr(R.string.sending_power, p), Reg.POWER_SET, p)

    fun setOn(on: Boolean) = launchWrite(
        if (on) tr(R.string.ignition) else tr(R.string.shutdown), Reg.ON_OFF, if (on) Reg.ON else Reg.OFF,
    )

    private fun launchWrite(label: String, offset: Int, value: Int) {
        viewModelScope.launch { write(label, offset, value) }
    }

    private suspend fun write(label: String, offset: Int, value: Int) {
        val d = device ?: return
        guarded(label) {
            link.write(d, offset, value)
            show(Stove.from(link.read(d)))
            lastUpdate = System.currentTimeMillis()
        }
    }

    /** [label] null : rafraîchissement discret ; "" : chargement ; sinon : envoi d'une commande. */
    private suspend fun guarded(label: String?, block: suspend () -> Unit) {
        // Affiché dès l'appui, même si une lecture est en cours : les boutons se bloquent et rien ne s'empile
        if (!label.isNullOrEmpty()) sending = label
        try { locked(label, block) } catch (e: kotlinx.coroutines.CancellationException) {
            // Annulé pendant l'attente : ne pas laisser les boutons bloqués
            if (!label.isNullOrEmpty()) sending = null
            throw e
        }
    }

    private suspend fun locked(label: String?, block: suspend () -> Unit) = io.withLock {
        if (label == "") loading = true
        // Une simple lecture qui échoue alors que l'écran a déjà des données : l'indicateur
        // « Hors ligne » suffit. Le bandeau reste pour les commandes et le premier chargement.
        val quiet = (label == null || label == "") && stove != null
        // Mode Bluetooth : vrai message aussi quand on actualise soi-même
        val btQuiet = label == null && stove != null
        try {
            block()
            error = null
            offline = false
        } catch (e: BridgeException) {
            if (e.auth) needLogin = true
            if (!e.auth && (label == null || label == "")) offline = true
            if (e.auth || !quiet) error = e.message
        } catch (e: BtException) {
            if (label.isNullOrEmpty()) offline = true
            if (!btQuiet) error = btError(e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            offline = true
            if (!quiet) error = tr(R.string.no_connection)
        } finally {
            if (label.isNullOrEmpty()) loading = false else sending = null
        }
    }

    /** Affiche une lecture et la transmet au widget. */
    private suspend fun show(s: Stove) {
        stove = s
        runCatching { app.openstove.widget.WidgetState.push(app.openstove.PoeleApp.ctx, s) }
        runCatching { app.openstove.data.History.record(app.openstove.PoeleApp.ctx, s) }
        runCatching {
            app.openstove.data.Incidents.record(app.openstove.PoeleApp.ctx, s)
            incident = app.openstove.data.Incidents.unseen(app.openstove.PoeleApp.ctx)
            stop = app.openstove.data.Stops.last(app.openstove.PoeleApp.ctx)
        }
        runCatching { app.openstove.data.Watch.arm(app.openstove.PoeleApp.ctx, s) }
    }

    /** Pourquoi le poêle s'est arrêté, tant qu'il n'est pas reparti. */
    var stop by mutableStateOf<app.openstove.data.Stop?>(null); private set

    /** Dernier incident (alarme) pas encore marqué « Vu ». */
    var incident by mutableStateOf(runCatching { app.openstove.data.Incidents.unseen(app.openstove.PoeleApp.ctx) }.getOrNull())
        private set

    /** « Oui, j'ai rempli » après un arrêt inattendu : recalibre puis note le plein. */
    fun incidentRefilled() {
        val ctx = app.openstove.PoeleApp.ctx
        val inc = incident ?: return
        val last = app.openstove.data.History.lastFill(ctx)?.first ?: 0L
        if (last < inc.at) {
            app.openstove.data.History.calibrateOnEmpty(ctx, inc.code, inc.at)
                ?.let { app.openstove.data.Alerts.calibrated(ctx, it) }
            val added = app.openstove.data.History.addPellets(ctx, app.openstove.data.History.TANK_KG, full = true)
            if (added != null) android.widget.Toast.makeText(ctx, tr(R.string.full_done,
                "%.1f".format(added), "%.0f".format(app.openstove.data.History.TANK_KG)), android.widget.Toast.LENGTH_LONG).show()
        }
        incidentSeen()
    }

    fun incidentSeen() {
        app.openstove.data.Incidents.markSeen(app.openstove.PoeleApp.ctx)
        incident = null
    }

    fun clearError() {
        error = null
    }
}
