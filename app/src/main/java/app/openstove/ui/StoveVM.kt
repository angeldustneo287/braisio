package app.openstove.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openstove.data.Bridge
import app.openstove.data.BridgeException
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


    /** Mode absent en cours (relu à chaque actualisation : il peut se terminer en arrière-plan). */
    var vacation by mutableStateOf(app.openstove.data.Vacation.current(app.openstove.PoeleApp.ctx))
        private set

    fun startVacation(frost: Boolean, temp: Int, returnAt: Long, preheatH: Int, relight: Boolean, onDone: (Boolean) -> Unit) {
        val d = device ?: return
        val s = stove ?: return
        val ctx = app.openstove.PoeleApp.ctx
        viewModelScope.launch {
            guarded("Mode absent") {
                app.openstove.data.Vacation.activate(ctx, d, s, frost, temp, returnAt, preheatH, relight)
                vacation = app.openstove.data.Vacation.current(ctx)
                show(Stove.from(Bridge.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
            onDone(error == null)
        }
    }

    fun endVacation() {
        val d = device ?: return
        val ctx = app.openstove.PoeleApp.ctx
        viewModelScope.launch {
            guarded("Retour de vacances") {
                app.openstove.data.Vacation.restore(ctx, d)
                vacation = null
                show(Stove.from(Bridge.read(d)))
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

    fun startAuto() {
        if (autoJob?.isActive == true) return
        autoJob = viewModelScope.launch {
            while (isActive) {
                refresh(silent = stove != null)
                // Suivi rapproché pendant un chargement de vis.
                delay(if (stove?.augerLoading == true) 5_000 else 30_000)
            }
        }
    }

    fun stopAuto() {
        autoJob?.cancel(); autoJob = null
    }

    fun refresh(silent: Boolean = false) {
        if (io.isLocked) return
        viewModelScope.launch {
            guarded(if (silent) null else "") {
                val d = device ?: Bridge.devices().firstOrNull()?.also { device = it }
                    ?: throw BridgeException("Aucun poêle sur ce compte")
                show(Stove.from(Bridge.read(d)))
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
            clockInfo = "Ce poêle ne permet pas le réglage de l'heure à distance"
            return
        }
        viewModelScope.launch { syncClock(auto = false) }
    }

    /** Rapport technique anonyme : relit la carte des registres et toutes les valeurs. */
    fun report(onReady: (String) -> Unit) {
        val d = device ?: return
        val ctx = app.openstove.PoeleApp.ctx
        viewModelScope.launch {
            var text: String? = null
            guarded("Préparation du rapport") {
                app.openstove.data.RegisterMap.refresh(ctx, d, force = true)
                text = app.openstove.data.Report.build(ctx, Bridge.read(d))
            }
            text?.let(onReady)
        }
    }

    private suspend fun syncClock(auto: Boolean) {
        val d = device ?: return
        val before = stove?.clock
        guarded("Mise à l'heure du poêle") {
            // Minute pleine suivante si on est en fin de minute : le poêle n'a pas de secondes.
            val now = java.time.LocalDateTime.now().let { if (it.second >= 45) it.plusMinutes(1) else it }
            Bridge.writeMany(d, app.openstove.data.clockWrites(now))
            show(Stove.from(Bridge.read(d)))
            lastUpdate = System.currentTimeMillis()
        }
        if (error == null) {
            val fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
            clockInfo = (if (auto) "Horloge du poêle corrigée" else "Poêle mis à l'heure") +
                (before?.let { " (il indiquait ${it.format(fmt)})" } ?: "")
        }
    }

    fun bumpSetpoint(delta: Int) {
        val base = pendingSetpoint ?: stove?.setpoint ?: return
        val next = (base + delta).coerceIn(7, 30)
        pendingSetpoint = next
        setpointJob?.cancel()
        setpointJob = viewModelScope.launch {
            delay(1200)
            if (next != stove?.setpoint) write("Consigne $next °C", Reg.SETPOINT, next)
            pendingSetpoint = null
        }
    }

    /** Enregistre un programme ; [onDone] reçoit true si le poêle a confirmé. */
    fun saveProgram(p: app.openstove.data.Program, onDone: (Boolean) -> Unit = {}) {
        val d = device ?: return
        viewModelScope.launch {
            guarded("Enregistrement ${p.label}") {
                Bridge.writeMany(d, p.writes())
                show(Stove.from(Bridge.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
            onDone(error == null)
        }
    }

    fun setLeftDuct(v: Int) = launchWrite("Sortie d'air gauche", Reg.SETPOINT_LEFT, v.coerceIn(7, 30))

    fun setEnergyStop(v: Int) =
        launchWrite(if (v == 0) "Arrêt auto désactivé" else "Arrêt à +$v °C", Reg.ENERGY_STOP, v)

    fun setEnergyStart(v: Int) =
        launchWrite(if (v == 0) "Rallumage auto désactivé" else "Rallumage à −$v °C", Reg.ENERGY_START, v)

    /** Lance le chargement de la vis (comme l'appli officielle : état actuel + durée). */
    fun startAuger() = launchMany("Chargement de la vis") { s ->
        listOf(Triple(Reg.AUGER_STATE, 255, s.augerState ?: 255), Triple(Reg.AUGER_LEFT, 255, s.augerTimer))
    }

    fun stopAuger() = launchMany("Arrêt du chargement") {
        listOf(Triple(Reg.AUGER_STATE, 255, 1), Triple(Reg.AUGER_LEFT, 255, 0))
    }

    /** Brasier vidé après un chargement : le poêle peut redémarrer. */
    fun brazierCleaned() = launchMany("Brasier vidé") {
        listOf(Triple(Reg.AUGER_STATE, 255, 255), Triple(Reg.AUGER_LEFT, 255, 0))
    }

    private fun launchMany(label: String, items: (Stove) -> List<Triple<Int, Int, Int>>) {
        val d = device ?: return
        val s = stove ?: return
        viewModelScope.launch {
            guarded(label) {
                Bridge.writeMany(d, items(s))
                show(Stove.from(Bridge.read(d)))
                lastUpdate = System.currentTimeMillis()
            }
        }
    }

    fun setPower(p: Int) = launchWrite("Puissance $p", Reg.POWER_SET, p)

    fun setOn(on: Boolean) = launchWrite(
        if (on) "Allumage" else "Extinction", Reg.ON_OFF, if (on) Reg.ON else Reg.OFF,
    )

    private fun launchWrite(label: String, offset: Int, value: Int) {
        viewModelScope.launch { write(label, offset, value) }
    }

    private suspend fun write(label: String, offset: Int, value: Int) {
        val d = device ?: return
        guarded(label) {
            Bridge.write(d, offset, value)
            show(Stove.from(Bridge.read(d)))
            lastUpdate = System.currentTimeMillis()
        }
    }

    /** [label] null : rafraîchissement discret ; "" : chargement ; sinon : envoi d'une commande. */
    private suspend fun guarded(label: String?, block: suspend () -> Unit) = io.withLock {
        when (label) {
            null -> Unit
            "" -> loading = true
            else -> sending = label
        }
        try {
            block()
            error = null
        } catch (e: BridgeException) {
            if (e.auth) needLogin = true
            error = e.message
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Pas de connexion au serveur"
        } finally {
            loading = false; sending = null
        }
    }

    /** Affiche une lecture et la transmet au widget. */
    private suspend fun show(s: Stove) {
        stove = s
        runCatching { app.openstove.widget.WidgetState.push(app.openstove.PoeleApp.ctx, s) }
        runCatching { app.openstove.data.History.record(app.openstove.PoeleApp.ctx, s) }
    }

    fun clearError() {
        error = null
    }
}
