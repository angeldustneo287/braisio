package app.openstove.data

import android.content.Context
import app.openstove.R
import app.openstove.data.Alerts.alarmOn
import app.openstove.tr
import app.openstove.widget.WidgetJobs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Alarme lue sur un poêle d'une autre marque. */
data class TrialAlarm(
    /** Code tel qu'affiché par le poêle (« A05 »), seulement si le fabricant le donne en toutes lettres. */
    val code: String?,
    /** Valeur technique du registre : ce n'est PAS le code affiché (Cadel : 64 = A05). */
    val number: Int?,
    val text: String?,
    val memory: Boolean,
) {
    val key: String get() = code ?: number?.toString() ?: UNKNOWN

    companion object {
        const val UNKNOWN = "?"

        /** Une notification par alarme ; perdre le détail d'une alarme déjà signalée n'en refait pas une. */
        fun isNew(sent: String?, now: TrialAlarm) = sent == null || (now.key != sent && now.key != UNKNOWN)
    }
}

private val CODE = Regex("^A\\d{2}\\b")

/** Alarme en cours, ou null. Le numéro d'état change selon la marque : on se fie à son texte. */
fun AguaReading.alarm(lang: String): TrialAlarm? {
    val number = value("alarms_get")?.toInt()?.takeIf { it != 0 }
    val status = text("status_get", "ENG")?.uppercase()
    val memory = status == "MEM-ALARM" || status == "MEM. ALARM"
    if (number == null && !memory && status != "ALARM") return null
    val text = if (number == null) null else text("alarms_get", lang)
    val code = if (number == null) null
        else (CODE.find(text.orEmpty()) ?: CODE.find(text("alarms_get", "ENG").orEmpty()))?.value
    return TrialAlarm(code, number, text, memory)
}

/** Poêle en marche (ou en alarme) : seul « éteint » arrête la surveillance rapprochée. */
val AguaReading.running: Boolean
    get() = value("status_get")?.let { it != 0.0 && text("status_get", "ENG")?.uppercase() != "OFF" } ?: false

/**
 * Surveillance en arrière-plan des autres marques : lit le poêle et prévient en cas d'alarme.
 * Lecture seule, comme [AguaClient].
 */
object TrialMonitor {
    private const val AUTH_MAX = 3
    /** Les deux surveillances peuvent partir en même temps : une à la fois, sinon double notification. */
    private val lock = Mutex()
    private var client: Pair<Trial.Account, AguaClient>? = null
    private val maps = mutableMapOf<String, Map<String, AguaRegister>>()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("trial", Context.MODE_PRIVATE)

    /** false = échec passager, à réessayer. */
    suspend fun check(ctx: Context): Boolean = lock.withLock { checkOnce(ctx) }

    private suspend fun checkOnce(ctx: Context): Boolean {
        val account = Trial.account(ctx) ?: return true
        val p = prefs(ctx)
        // Mot de passe changé : on n'insiste pas, le fabricant pourrait bloquer le compte
        if (p.getInt("auth_failed", 0) >= AUTH_MAX) return true
        val c = client?.takeIf { it.first == account }?.second
            ?: AguaClient(account.brand, Session.appId, account.email, account.password)
                .also { client = account to it; maps.clear() }
        var ok = true
        var running = false
        try {
            c.devices().forEachIndexed { n, d ->
                try {
                    val map = maps[d.idDevice] ?: c.registers(d).also { maps[d.idDevice] = it }
                    val r = AguaReading(map, c.read(d))
                    // Déconnecté ou autre compte pendant la lecture : on ne signale plus rien
                    if (Trial.account(ctx) != account) return true
                    running = running || r.running
                    onReading(ctx, account.brand, n, d, r)
                } catch (e: AguaException) {
                    if (e.kind == AguaException.Kind.AUTH) throw e
                    // Un poêle qui ne répond pas ne doit pas cacher l'alarme d'un autre
                    if (e.kind != AguaException.Kind.NO_MAP) ok = false
                }
            }
            loginOk(ctx)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AguaException) {
            if (e.kind != AguaException.Kind.AUTH) return false
            if (Trial.account(ctx) != account) return true
            val n = p.getInt("auth_failed", 0) + 1
            p.edit().putInt("auth_failed", n).apply()
            if (n == AUTH_MAX) Alerts.trialLogin(ctx)
            return true
        } catch (e: Exception) {
            return false
        }
        // Poêle qui n'a pas répondu : on garde la surveillance rapprochée déjà programmée
        if (ok || running) Watch.arm(ctx, running)
        return ok
    }

    fun loginOk(ctx: Context) {
        if (prefs(ctx).contains("auth_failed")) prefs(ctx).edit().remove("auth_failed").apply()
    }

    private fun onReading(ctx: Context, brand: Brand, n: Int, d: AguaDevice, r: AguaReading) {
        val p = prefs(ctx)
        val k = "alarm_sent_" + d.idDevice
        val sent = p.getString(k, null)
        val a = r.alarm(Trial.lang)
        if (a == null) {
            // Valeur illisible : on ne sait pas, donc on n'oublie pas l'alarme déjà signalée
            if (sent != null && (r.value("alarms_get") != null || r.value("status_get") != null)) p.edit().remove(k).apply()
            return
        }
        if (!ctx.alarmOn || !TrialAlarm.isNew(sent, a)) return
        val info = CadelAlarms.info(brand, a.code)
        val title = if (a.code != null) tr(R.string.alarm_title, a.code, info?.title ?: tr(R.string.alarm_generic))
            else tr(R.string.trial_alarm_t)
        val text = if (info != null) info.what + (info.you.firstOrNull()?.let { "\n→ $it" } ?: "") else unknownText(a)
        Alerts.trialAlarm(ctx, n, title, text, a.code)
        p.edit().putString(k, a.key).apply()
    }

    /** Alarme sans explication : le texte du fabricant s'il existe, sinon où trouver le code. */
    fun unknownText(a: TrialAlarm): String =
        a.text ?: tr(R.string.trial_alarm_unknown, a.number?.toString() ?: TrialAlarm.UNKNOWN)

    fun stop(ctx: Context) {
        Trial.logout(ctx)
        client = null; maps.clear()
        WidgetJobs.stopMonitor(ctx)
        Watch.arm(ctx, false)
        Alerts.clearTrial(ctx)
    }
}
