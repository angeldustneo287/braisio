package app.openstove.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.openstove.PoeleApp
import app.openstove.R
import app.openstove.data.*
import app.openstove.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Écran « Essais » : chaque essai se lance à part et tous les résultats finissent dans un seul rapport. */
class TestsVM : ViewModel() {
    private val ctx = PoeleApp.ctx
    private val account = Trial.account(ctx)
    private val brand get() = account?.brand
    private val client = account?.let { AguaClient(it.brand, Session.appId, it.email, it.password) }
    /** Poêle affiché sur l'écran principal (s'il y en a plusieurs) ; null = le premier. */
    private var wanted: String? = null
    private var map: List<AguaRegister> = emptyList()
    private var product: String? = null
    private var job: Job? = null

    var results by mutableStateOf(Tests.results(ctx)); private set
    var running by mutableStateOf<TestId?>(null); private set
    var busy by mutableStateOf(false); private set
    /** L'essai en cours agit sur le poêle : on ne quitte pas l'écran avant la fin. */
    var acting by mutableStateOf(false); private set
    var allowed by mutableStateOf(Tests.allowed(ctx)); private set
    var undo by mutableStateOf(Tests.undo(ctx)); private set
    var undoError by mutableStateOf<String?>(null); private set
    /** Ordre à confirmer par l'utilisateur : l'essai et true = allumer. */
    var ask by mutableStateOf<Pair<TestId, Boolean>?>(null); private set

    fun open(idDevice: String?) { if (!busy) { wanted = idDevice; results = Tests.results(ctx); undo = Tests.undo(ctx); allowed = Tests.allowed(ctx) } }

    fun visible(id: TestId): Boolean = (!id.bt || Bluetooth.supported(ctx)) &&
        (!id.acts || brand == null || Trial.canControl(brand) && (!id.bt || BT_ORDERS_OTHER_BRANDS))

    fun allow(on: Boolean) { Tests.allow(ctx, on); allowed = on }

    private fun version() = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"

    private suspend fun tester(bt: Boolean, step: (String) -> Unit): Tester {
        val a = account
        if (bt) {
            val s = Bluetooth.stoves(ctx).filter { it.brand == a?.brand?.id && it.ready }.let { all -> all.firstOrNull { it.idDevice == wanted } ?: all.firstOrNull() }
                ?: throw BtException(BtException.Kind.NO_INFO, "no stove known")
            if (a == null) return Bluetooth.link(ctx, s, step) {}.let { PiazzettaTester(it, it.device) }
            map = s.map
            return AguaBtTester(s, AguaBtTester.Conn(s, Session.appId) { Bluetooth.open(ctx, s, step) })
        }
        if (a == null) {
            val all = Bridge.devices()
            return PiazzettaTester(Bridge, all.firstOrNull { it.idDevice == wanted } ?: all.firstOrNull() ?: throw BridgeException(tr(R.string.no_stove_account)))
        }
        val (d, m) = registers(client!!)
        return AguaNetTester(client, d, m)
    }

    private suspend fun registers(c: AguaClient): Pair<AguaDevice, Map<String, AguaRegister>> {
        val all = c.devices()
        val d = all.firstOrNull { it.idDevice == wanted } ?: all.firstOrNull() ?: throw BridgeException(tr(R.string.no_stove_account))
        val m = c.registers(d)
        map = m.values.toList(); product = d.product
        return d to m
    }

    fun run(id: TestId) = start(listOf(id))

    /** Les essais qui ne changent rien, l'un après l'autre. */
    fun runReads() = start(TestId.entries.filter { !it.acts && visible(it) })

    private fun start(ids: List<TestId>) {
        if (busy || ids.any { it.acts } && (!allowed || undo != null)) return
        busy = true
        job = viewModelScope.launch {
            try { ids.forEach { one(it) } } finally { busy = false; running = null; acting = false }
        }
    }

    /** L'utilisateur a confirmé l'allumage ou l'arrêt proposé. */
    fun confirmSwitch() {
        val (id, on) = ask ?: return
        ask = null
        if (busy || !allowed) return
        busy = true
        job = viewModelScope.launch {
            try { one(id, on) } finally { busy = false; running = null; acting = false }
        }
    }

    fun dismissSwitch() { ask = null }

    /** Écran quitté : une lecture s'arrête ; un essai qui agit va jusqu'au bout. */
    fun leave() { ask = null; if (!acting) job?.cancel() }

    private suspend fun one(id: TestId, on: Boolean? = null) {
        running = id
        // Demander l'état avant d'allumer ou d'éteindre ne change rien au poêle
        acting = id.acts && (id.kind != TestKind.SWITCH || on != null)
        val t0 = System.currentTimeMillis()
        val steps = mutableListOf<String>()
        if (id.kind == TestKind.SWITCH) results[id]?.let { steps += it.steps.takeLast(30) }
        val step: (String) -> Unit = { steps += "%.1f s: %s".format(java.util.Locale.ROOT, (System.currentTimeMillis() - t0) / 1000.0, it) }
        var t: Tester? = null
        var runner: TestRunner? = null
        var ok: Boolean? = true
        val text = try {
            t = tester(id.bt, step)
            val r = TestRunner(t, id.bt, step) { Tests.keep(ctx, it); undo = it }.also { runner = it }
            when (id.kind) {
                TestKind.READ -> tr(R.string.tests_ok_read, r.read().raw.size)
                TestKind.PLANS -> plans(r.read().plans)
                TestKind.TEMP -> { r.setting(Setting.TEMP); tr(R.string.tests_ok_set) }
                TestKind.POWER -> { r.setting(Setting.POWER); tr(R.string.tests_ok_set) }
                TestKind.SWITCH -> if (on == null) {
                    val s = r.read()
                    val can = s.switch.takeIf { s.usable } ?: throw TestException(TestException.Kind.BLOCKED, "state ${s.state}")
                    ask = id to can
                    return
                } else {
                    r.switch(on)
                    if (on && account != null) runCatching { Watch.arm(ctx, true) }
                    tr(if (on) R.string.tests_ok_on else R.string.tests_ok_off)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step("stopped: ${Tests.short(e)}")
            ok = if ((e as? TestException)?.kind == TestException.Kind.BLOCKED) null else false
            message(e, id.kind == TestKind.SWITCH)
        } finally {
            withContext(NonCancellable) { t?.close() }
        }
        val res = TestResult(ok, System.currentTimeMillis(), version(), text, steps, runner?.last?.raw.orEmpty())
        Tests.save(ctx, id, res)
        results = results + (id to res)
    }

    private fun plans(p: List<Program>) = if (p.isEmpty()) tr(R.string.tests_no_plans) else p.joinToString("\n") {
        "${if (it.enabled) "●" else "○"} ${it.label} · ${it.hoursLabel()} · ${it.daysLabel()}"
    }

    private fun message(e: Exception, switch: Boolean): String = when {
        e is TestException -> tr(when (e.kind) {
            TestException.Kind.BLOCKED -> R.string.tests_blocked
            TestException.Kind.NOT_CONFIRMED -> if (switch) R.string.ctl_pw_unconfirmed else R.string.ctl_not_confirmed
            TestException.Kind.NOT_RESTORED -> R.string.tests_not_restored
        })
        e is BtException -> btError(e)
        e is AguaException -> aguaError(e)
        e is BridgeException -> e.message ?: tr(R.string.no_connection)
        else -> tr(R.string.no_connection)
    }

    /** Remet le réglage qu'un essai interrompu a laissé changé. */
    fun restore() {
        val u = undo ?: return
        if (busy) return
        busy = true; acting = true; undoError = null
        job = viewModelScope.launch {
            var t: Tester? = null
            try {
                t = tester(u.bt) {}
                TestRunner(t, u.bt, {}) { Tests.keep(ctx, it); undo = it }.restore(u)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                undoError = message(e, false)
            } finally {
                withContext(NonCancellable) { t?.close() }
                busy = false; acting = false
            }
        }
    }

    fun share() {
        if (busy) return
        busy = true
        job = viewModelScope.launch {
            try {
                val m = if (account == null) RegisterMap.entries(ctx).map {
                    AguaRegister(it.key, it.offset, it.mask, it.formula, "", it.min.toString(), it.max.toString())
                } else {
                    // Le modèle et la carte aident à prendre un poêle en charge ; sans internet, on fait avec ce qu'on a
                    if (map.isEmpty() || product == null) try { registers(client!!) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                    map.ifEmpty { Bluetooth.stoves(ctx).firstOrNull { it.brand == brand?.id }?.map.orEmpty() }
                }
                Report.share(ctx, Tests.report(version(), brand?.let { "${it.label} (${it.id})" } ?: "MyPiazzetta", product, results, m))
            } finally { busy = false }
        }
    }

    companion object {
        /** Ordres en Bluetooth sur les autres marques : prêts et testés sur un poêle simulé, cachés tant qu'un propriétaire n'a pas accepté d'essayer. */
        const val BT_ORDERS_OTHER_BRANDS = false
    }
}
