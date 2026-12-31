package app.openstove.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Les deux réglages que les essais savent changer, puis remettre. */
enum class Setting { TEMP, POWER }

enum class TestKind { READ, PLANS, TEMP, POWER, SWITCH }

/** Les essais proposés, dans l'ordre de l'écran. */
enum class TestId(val kind: TestKind, val bt: Boolean) {
    NET_READ(TestKind.READ, false), BT_READ(TestKind.READ, true), PLANS(TestKind.PLANS, false),
    NET_TEMP(TestKind.TEMP, false), NET_POWER(TestKind.POWER, false),
    BT_TEMP(TestKind.TEMP, true), BT_POWER(TestKind.POWER, true),
    NET_SWITCH(TestKind.SWITCH, false), BT_SWITCH(TestKind.SWITCH, true);

    /** Cet essai agit sur le poêle : jamais lancé sans l'accord de l'utilisateur. */
    val acts get() = kind != TestKind.READ && kind != TestKind.PLANS
}

/** Une lecture du poêle, dite de la même façon pour toutes les marques. */
class Snap(
    val raw: Map<Int, Int>,
    /** État en anglais, pour le rapport. */
    val state: String,
    /** État connu et pas d'alarme : les ordres sont possibles. */
    val usable: Boolean,
    val heating: Boolean,
    /** Éteint ou en veille : monter la température pourrait l'allumer. */
    val resting: Boolean,
    val running: Boolean,
    val settings: Map<Setting, Pair<Int, IntRange>>,
    /** Ordre permis en ce moment : true = allumer, false = éteindre, null = aucun. */
    val switch: Boolean?,
    val plans: List<Program>,
)

/** Le poêle vu par les essais, par internet ou en Bluetooth. */
interface Tester {
    suspend fun read(): Snap
    /** Envoie UNE fois. L'essai relit ensuite le poêle : seule la relecture fait foi. */
    suspend fun set(s: Setting, value: Int)
    suspend fun switch(on: Boolean)
    suspend fun close() {}
}

/** Réglage changé par un essai et pas encore remis : gardé sur le téléphone jusqu'à ce qu'il le soit. */
@Serializable
data class Undo(val bt: Boolean, val setting: Setting, val original: Int, val changed: Int)

class TestException(val kind: Kind, detail: String) : Exception(detail) {
    enum class Kind {
        /** Pas possible dans l'état actuel du poêle : rien n'a été envoyé. */
        BLOCKED,
        /** Envoyé, mais le poêle ne montre pas le changement. */
        NOT_CONFIRMED,
        /** Le réglage d'origine n'a pas pu être remis. */
        NOT_RESTORED,
    }
}

class TestRunner(
    private val t: Tester, private val bt: Boolean, private val step: (String) -> Unit,
    private val pauseMs: Long = 2_000, private val keep: (Undo?) -> Unit,
) {
    /** Dernière lecture réussie, pour le rapport. */
    var last: Snap? = null; private set

    suspend fun read(): Snap = t.read().also { last = it; step("${it.raw.size} values, state ${it.state}") }

    private suspend fun now(s: Setting): Int? = try { read().settings[s]?.first } catch (e: CancellationException) { throw e } catch (e: Exception) {
        step("reading failed: ${Tests.short(e)}"); null
    }

    /** true = vu sur le poêle ; false = le poêle montre autre chose ; null = on ne sait pas. */
    private suspend fun send(s: Setting, value: Int): Boolean? {
        try { t.set(s, value); step("sent $s $value") } catch (e: CancellationException) { throw e } catch (e: Exception) { step("sending $s $value: ${Tests.short(e)}") }
        var seen: Int? = null
        repeat(3) {
            seen = now(s) ?: seen
            if (seen == value) return true
            delay(pauseMs)
        }
        return if (seen == null) null else false
    }

    /** Change un réglage d'un cran, vérifie, puis remet la valeur d'avant et vérifie encore. */
    suspend fun setting(s: Setting) {
        val b = read()
        fun blocked(why: String): Nothing = throw TestException(TestException.Kind.BLOCKED, why)
        if (!b.usable) blocked("alarm or unknown state")
        // En plein cycle (allumage, nettoyage, extinction), on ne touche à rien
        if (!b.heating && !b.resting) blocked("state ${b.state}")
        val (now, range) = b.settings[s] ?: blocked("$s not available")
        val to = when {
            s == Setting.POWER -> if (now < range.last) now + 1 else now - 1
            // Le sens qui ne déclenche rien : ni allumage quand il se repose, ni mise en veille quand il chauffe
            b.heating -> now + 1
            else -> now - 1
        }
        if (to !in range) blocked("$s at its limit")
        val undo = Undo(bt, s, now, to)
        keep(undo) // avant l'envoi : même si l'appli se ferme, on saura quoi remettre
        when (send(s, to)) {
            true -> restore(undo)
            false -> {
                // L'ordre peut arriver en retard : on regarde encore une fois avant de conclure
                delay(pauseMs * 3); restore(undo)
                throw TestException(TestException.Kind.NOT_CONFIRMED, "$s not changed")
            }
            null -> throw TestException(TestException.Kind.NOT_RESTORED, "stove lost after sending")
        }
    }

    /** Remet la valeur d'avant l'essai, sauf si quelqu'un a choisi autre chose entre-temps. */
    suspend fun restore(u: Undo) {
        when (now(u.setting)) {
            null -> throw TestException(TestException.Kind.NOT_RESTORED, "stove not readable")
            u.original -> keep(null)
            u.changed -> {
                if (send(u.setting, u.original) != true) throw TestException(TestException.Kind.NOT_RESTORED, "${u.setting} still changed")
                step("restored ${u.setting} ${u.original}"); keep(null)
            }
            else -> { step("${u.setting} changed by someone else, left as is"); keep(null) }
        }
    }

    suspend fun switch(on: Boolean) {
        val b = read()
        if (!b.usable || b.switch != on) throw TestException(TestException.Kind.BLOCKED, "state ${b.state}")
        try { t.switch(on); step("sent ${if (on) "ON" else "OFF"}") } catch (e: CancellationException) { throw e } catch (e: Exception) { step("sending: ${Tests.short(e)}") }
        repeat(8) {
            val s = try { read() } catch (e: CancellationException) { throw e } catch (e: Exception) { step("reading failed: ${Tests.short(e)}"); null }
            if (s != null && s.running == on) return
            delay(pauseMs)
        }
        throw TestException(TestException.Kind.NOT_CONFIRMED, "state unchanged")
    }
}

/** Piazzetta, par internet ([Bridge]) ou en Bluetooth ([BtLink]). */
class PiazzettaTester(private val link: StoveLink, private val dev: DeviceIdent) : Tester {
    override suspend fun read(): Snap = snap(link.read(dev))
    override suspend fun set(s: Setting, value: Int) = link.write(dev, if (s == Setting.TEMP) Reg.SETPOINT else Reg.POWER_SET, value)
    override suspend fun switch(on: Boolean) = link.write(dev, Reg.ON_OFF, if (on) Reg.ON else Reg.OFF)
    override suspend fun close() { (link as? BtLink)?.close() }

    companion object {
        fun snap(v: Map<Int, Int>): Snap {
            val p = Stove.from(v)
            fun can(o: Int) = BtGuard.problem(listOf(Triple(Reg.ON_OFF, 255, o)), v) == null
            return Snap(v, "${p.status}${if (p.alarm != 0) " alarm ${p.alarm}" else ""}",
                usable = BtGuard.problem(emptyList(), v) == null, heating = p.status == 4, resting = p.status == 0 || p.status == 7,
                running = p.powerState == Power.ON,
                settings = mapOf(Setting.TEMP to (p.setpoint to 7..30), Setting.POWER to (p.power to 1..4)).filterValues { (n, r) -> n in r },
                switch = if (can(Reg.ON)) true else if (can(Reg.OFF)) false else null,
                plans = p.programs.filter { !it.isEmpty })
        }
    }
}

/** Autres marques : tout vient de la carte des registres de ce poêle. */
abstract class AguaTester(private val map: Map<String, AguaRegister>) : Tester {
    protected abstract suspend fun raw(): Map<Int, Int>
    protected abstract suspend fun send(c: AguaControl, value: Int)
    protected abstract suspend fun send(s: AguaSwitch)
    private var last: AguaReading? = null

    override suspend fun read(): Snap = AguaReading(map, raw()).also { last = it }.let(::snap)
    override suspend fun set(s: Setting, value: Int) {
        val c = last?.control(key(s))?.takeIf { value in it.range } ?: throw TestException(TestException.Kind.BLOCKED, "$s refused")
        send(c, value)
    }
    override suspend fun switch(on: Boolean) =
        send(last?.switch()?.takeIf { it.on == on } ?: throw TestException(TestException.Kind.BLOCKED, "switch refused"))

    companion object {
        fun key(s: Setting) = if (s == Setting.TEMP) AguaControl.TEMP else AguaControl.POWER

        fun snap(r: AguaReading): Snap {
            val st = r.status
            val alarm = r.alarm("ENG")
            return Snap(r.raw, "${st ?: "?"}${alarm?.let { " alarm ${it.code ?: "?"}" }.orEmpty()}",
                usable = st != null && alarm == null, heating = st == "ON" || st == "WORK", resting = st == "OFF" || st == "STAND-BY",
                running = st in AguaSwitch.RUNNING,
                settings = Setting.entries.mapNotNull { s -> r.control(key(s))?.let { s to (it.now to it.range) } }.toMap(),
                switch = r.switch()?.on, plans = plans(r))
        }

        private val DAYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

        /** Horaires du poêle, en lecture seule (pas de 10 minutes, un registre par jour). Rien si un morceau manque. */
        fun plans(r: AguaReading): List<Program> = (1..6).mapNotNull { n ->
            fun v(k: String) = r.map["chrono_p${n}_$k"]?.takeIf { it.formula.trim() == "#" }?.let { r.raw[it.offset]?.and(it.mask) }
            val start = v("start_set") ?: return@mapNotNull null
            val stop = v("stop_set") ?: return@mapNotNull null
            val on = v("enable_set") ?: return@mapNotNull null
            val days = DAYS.mapIndexed { i, d -> (v("day_${d}_set") ?: return@mapNotNull null) shl i }.sum()
            if (start !in 0..144 || stop !in 0..144 || start == stop) null
            else Program(n - 1, on == 1, start, stop, temp = 0, power = 0, days = days)
        }
    }
}

class AguaNetTester(private val client: AguaClient, private val dev: AguaDevice, map: Map<String, AguaRegister>) : AguaTester(map) {
    override suspend fun raw() = client.read(dev)
    override suspend fun send(c: AguaControl, value: Int) = client.set(dev, c, value)
    override suspend fun send(s: AguaSwitch) = client.switch(dev, s)
}

class AguaBtTester(s: BtStove, private val conn: Conn) : AguaTester(s.map.associateBy { it.key }) {
    /** Un ordre part en entier, une seule fois. */
    class Conn(s: BtStove, appId: String, pauseMs: Long = 1_500, open: suspend () -> BtSession) : BtConn(s, appId, pauseMs, {}, open) {
        suspend fun order(o: Order) {
            val n = talk()
            try { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { n.write(listOf(o)) } } catch (e: BtException) { close(); throw e }
        }
    }
    override suspend fun raw() = conn.values()
    override suspend fun send(c: AguaControl, value: Int) = conn.order(Triple(c.register.offset, 255, value))
    override suspend fun send(s: AguaSwitch) = conn.order(Triple(s.register.offset, 255, s.value))
    override suspend fun close() = conn.close()
}

@Serializable
data class TestResult(
    /** true = réussi, false = raté, null = impossible à ce moment-là. */
    val ok: Boolean?,
    val at: Long, val version: String,
    /** Message affiché, dans la langue du téléphone. */
    val text: String,
    /** Détails en anglais pour le rapport, sans donnée personnelle. */
    val steps: List<String>,
    val raw: Map<Int, Int> = emptyMap(),
)

/** Résultats des essais, gardés sur le téléphone et effacés à la déconnexion. */
object Tests {
    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("tests", Context.MODE_PRIVATE)

    fun allowed(ctx: Context) = prefs(ctx).getBoolean("allowed", false)
    fun allow(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("allowed", on).apply()

    fun results(ctx: Context): Map<TestId, TestResult> = TestId.entries.mapNotNull { id ->
        prefs(ctx).getString(id.name, null)?.let { runCatching { json.decodeFromString<TestResult>(it) }.getOrNull() }?.let { id to it }
    }.toMap()
    fun save(ctx: Context, id: TestId, r: TestResult) = prefs(ctx).edit().putString(id.name, json.encodeToString(r)).apply()

    fun undo(ctx: Context): Undo? = prefs(ctx).getString("undo", null)?.let { runCatching { json.decodeFromString<Undo>(it) }.getOrNull() }
    /** Écrit tout de suite : doit survivre à une fermeture brutale. */
    fun keep(ctx: Context, u: Undo?) { prefs(ctx).edit().apply { if (u == null) remove("undo") else putString("undo", json.encodeToString(u)) }.commit() }

    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()

    /** Erreur en quelques mots, sans texte venu du serveur. */
    fun short(e: Throwable): String = when (e) {
        is BtException -> "${e.kind} ${e.detail}"
        is AguaException -> "${e.kind}"
        is TestException -> "${e.kind} ${e.message}"
        else -> e.javaClass.simpleName
    }

    /** Un seul rapport pour tout : essais, puis carte des registres et dernières valeurs. */
    fun report(version: String, app: String, product: String?, all: Map<TestId, TestResult>, map: List<AguaRegister>): String = buildString {
        appendLine("Braisio $version — test report")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Official app: $app")
        product?.let { appendLine("Product: $it") }
        appendLine("Stove model: (please fill in)")
        appendLine("Power level → measured consumption (kg/h), if known: (please fill in)")
        TestId.entries.forEach { id ->
            appendLine()
            val r = all[id]
            appendLine("## $id: " + when { r == null -> "not done"; r.ok == true -> "OK"; r.ok == false -> "FAILED"; else -> "not possible at that time" } +
                (r?.let { " (Braisio ${it.version})" } ?: ""))
            r?.steps?.forEach(::appendLine)
        }
        val net = all[TestId.NET_READ]?.raw.orEmpty(); val bt = all[TestId.BT_READ]?.raw.orEmpty()
        val latest = all.values.filter { it.raw.isNotEmpty() }.maxByOrNull { it.at }?.raw.orEmpty()
        appendLine()
        appendLine("# Register map (${map.size}): key;offset;mask;formula;min..max;latest;internet;bluetooth;type;inverse;hex;enabled when;texts")
        map.sortedBy { it.key }.forEach { e ->
            val texts = e.texts.filter { it.second == "ENG" }.joinToString(",") { "${it.first.toInt()}=${it.third}" }
            appendLine("${e.key};${e.offset};${e.mask};${e.formula};${e.min}..${e.max};${latest[e.offset] ?: ""};${net[e.offset] ?: ""};${bt[e.offset] ?: ""};${e.type};${e.inverse ?: ""};${if (e.hex) 1 else 0};${e.enabledWhen.joinToString(",") { it.toInt().toString() }};$texts")
        }
        val others = (latest.keys + net.keys + bt.keys - map.map { it.offset }.toSet()).sorted()
        if (others.isNotEmpty()) {
            appendLine()
            appendLine("# Other registers read: offset;latest;internet;bluetooth")
            others.forEach { appendLine("$it;${latest[it] ?: ""};${net[it] ?: ""};${bt[it] ?: ""}") }
        }
    }
}
