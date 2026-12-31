package app.openstove.data

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Un relevé du poêle, enregistré sur le téléphone (le poêle ne garde aucun historique). */
data class Sample(
    val t: Long,
    val room: Double,
    val setpoint: Int,
    val status: Int,
    val power: Int,
    val flue: Int,
    val hours: Int,
    /** Capteur de granulés au moment du relevé (-1 = inconnu : modèle sans capteur ou relevé ancien). */
    val pelletFlags: Int = -1,
    val pelletOk: Int = -1,
) {
    /** En combustion (pas en veille, allumage ou nettoyage). */
    val burning: Boolean get() = status == 4

    /** Température connue (NaN quand le poêle avait perdu sa sonde). */
    val hasRoom: Boolean get() = !room.isNaN()
}

/**
 * Historique local : un relevé au plus toutes les 4 min (appli ouverte : toutes les 30 s ;
 * appli fermée : surveillance toutes les 15 min). 90 jours conservés.
 *
 * Consommation : réglable dans l'appli (fiche technique du poêle), kg/h à la puissance mini (P1)
 * et maxi (P4), interpolée entre les deux. Valeurs par défaut : Piazzetta P122 T TOP,
 * 0,77 à 1,89 kg/h, réservoir 15,5 kg.
 */
object History {
    private const val MIN_GAP_MS = 4 * 60_000L
    private const val KEEP_DAYS = 90L
    const val DEFAULT_TANK = 15.5f
    const val DEFAULT_MIN = 0.77f
    const val DEFAULT_MAX = 1.89f
    /** Granulés brûlés par un allumage (charge initiale + phases I/II), mesuré sur un P122 T TOP. */
    const val DEFAULT_IGNITE = 0.6f

    /** Capacité du réservoir (kg) et consommation (kg/h) à P1 et P4 : relus au démarrage. */
    var TANK_KG = DEFAULT_TANK.toDouble(); private set
    private var kgMin = DEFAULT_MIN.toDouble()
    private var kgMax = DEFAULT_MAX.toDouble()
    var IGNITE_KG = DEFAULT_IGNITE.toDouble(); private set

    fun init(ctx: Context) {
        val p = prefs(ctx)
        TANK_KG = p.getFloat("tank_kg", DEFAULT_TANK).toDouble()
        kgMin = p.getFloat("rate_min", DEFAULT_MIN).toDouble()
        kgMax = p.getFloat("rate_max", DEFAULT_MAX).toDouble()
        IGNITE_KG = p.getFloat("ignite_kg", DEFAULT_IGNITE).toDouble()
        // Avant la 0.4.0, de fausses pannes de granulés pouvaient recalibrer plusieurs fois de suite jusqu'à une
        // valeur impossible (aucun poêle de salon ne brûle 2 kg/h au minimum) : on revient aux valeurs de départ
        if (p.getLong("calib_at", 0L) > 0 && !p.contains("base_min") && kgMin > 2.0) {
            saveProfile(ctx, TANK_KG.toFloat(), DEFAULT_MIN, DEFAULT_MAX, DEFAULT_IGNITE)
            p.edit().remove("calib_at").remove("calib_factor").apply()
        }
    }

    /** Réglage choisi par l'utilisateur : sert aussi de base aux recalibrations automatiques. */
    fun saveProfile(ctx: Context, tank: Float, min: Float, max: Float, ignite: Float = IGNITE_KG.toFloat()) {
        prefs(ctx).edit().putFloat("base_min", min).apply()
        store(ctx, tank, min, max, ignite)
    }

    private fun store(ctx: Context, tank: Float, min: Float, max: Float, ignite: Float) {
        prefs(ctx).edit().putFloat("tank_kg", tank).putFloat("rate_min", min).putFloat("rate_max", max)
            .putFloat("ignite_kg", ignite).apply()
        init(ctx)
    }

    val profile: Triple<Double, Double, Double> get() = Triple(TANK_KG, kgMin, kgMax)

    /** Alarmes qui signalent presque toujours un réservoir vide (flamme éteinte, échec d'allumage). */
    private val EMPTY_CODES = setOf("E7", "E9", "E14", Incidents.OUT)

    /**
     * Recalibration automatique : le poêle vient de s'arrêter faute de granulés après un plein noté.
     * Tout ce qui était dans le réservoir a donc brûlé : on compare à l'estimation et on corrige la
     * consommation (P1 et P4 du même facteur). Ignoré si l'écart est invraisemblable (plein oublié,
     * alarme sans rapport) ou si on a brûlé moins de la moitié du réservoir depuis le plein.
     * Renvoie le facteur appliqué, ou null.
     */
    fun calibrateOnEmpty(ctx: Context, code: String, at: Long): Double? = synchronized(lock) {
        if (code !in EMPTY_CODES) return null
        val (fillAt, fillKg) = lastFill(ctx) ?: return null
        if (fillKg < 3.0 || at <= fillAt) return null
        val estimated = burned(load(ctx, fillAt - 3_600_000), fillAt, at).second
        if (estimated < fillKg * 0.5) return null
        val factor = fillKg / estimated
        val p = prefs(ctx)
        // La base ne bouge pas : plusieurs recalibrations de suite ne peuvent pas s'additionner sans fin
        val base = p.getFloat("base_min", kgMin.toFloat())
        if (!plausible(factor, kgMin, base.toDouble())) return null
        p.edit().putFloat("base_min", base).apply()
        store(ctx, TANK_KG.toFloat(), (kgMin * factor).toFloat(), (kgMax * factor).toFloat(),
            (IGNITE_KG * factor).toFloat())
        // Réservoir vide maintenant ; on garde la trace de la recalibration
        p.edit().putLong("fill_at", at).putFloat("fill_kg", 0f)
            .putLong("calib_at", at).putFloat("calib_factor", factor.toFloat()).apply()
        return factor
    }

    /** Un facteur raisonnable, et un résultat qui reste proche de la base. */
    internal fun plausible(factor: Double, min: Double, base: Double) =
        factor in 0.6..1.6 && min * factor in base * 0.6..base * 1.6

    /** Dernière recalibration automatique : (instant, facteur), ou null. */
    fun lastCalibration(ctx: Context): Pair<Long, Double>? {
        val p = prefs(ctx)
        val t = p.getLong("calib_at", 0L).takeIf { it > 0 } ?: return null
        return t to p.getFloat("calib_factor", 1f).toDouble()
    }

    fun rate(power: Int): Double = kgMin + (kgMax - kgMin) * (power.coerceIn(1, 4) - 1) / 3.0

    private fun file(ctx: Context) = File(ctx.filesDir, "history.csv")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("pellets", Context.MODE_PRIVATE)
    private val lock = Any()

    fun record(ctx: Context, s: Stove, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val p = prefs(ctx)
        if (now - p.getLong("last_sample", 0L) < MIN_GAP_MS) return
        p.edit().putLong("last_sample", now).apply()
        val power = if (s.realPower in 1..5) s.realPower else s.power
        // Sonde perdue : pas de température plutôt qu'un faux 0 °C dans le graphique
        val room = if (s.probeLost) Double.NaN else s.roomTemp
        file(ctx).appendText("$now;$room;${s.setpoint};${s.status};$power;${s.flueTemp};${s.hoursTotal ?: -1};${s.pelletFlags};${s.pelletOk}\n")
        // Nettoyage une fois par jour environ.
        val today = LocalDate.now().toEpochDay()
        if (p.getLong("pruned", 0L) != today) {
            p.edit().putLong("pruned", today).apply()
            val limit = now - KEEP_DAYS * 86_400_000L
            val kept = load(ctx).filter { it.t >= limit }
            file(ctx).writeText(kept.joinToString("") { x ->
                "${x.t};${x.room};${x.setpoint};${x.status};${x.power};${x.flue};${x.hours};${x.pelletFlags};${x.pelletOk}\n"
            })
        }
    }

    fun load(ctx: Context, since: Long = 0L): List<Sample> = synchronized(lock) {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        f.readLines().mapNotNull { line ->
            val c = line.split(';')
            if (c.size < 7) return@mapNotNull null
            runCatching {
                // Avant la 0.3.7, une sonde perdue était enregistrée comme 0 °C
                val room = c[1].toDouble().let { if (Stove.validRoom(it)) it else Double.NaN }
                Sample(c[0].toLong(), room, c[2].toInt(), c[3].toInt(), c[4].toInt(), c[5].toInt(), c[6].toInt(),
                    c.getOrNull(7)?.toIntOrNull() ?: -1, c.getOrNull(8)?.toIntOrNull() ?: -1)
            }.getOrNull()
        }.filter { it.t >= since }
    }

    /**
     * Heures de combustion et kg brûlés entre [from] et [to].
     * Écart court entre deux relevés (≤ 20 min) : l'état du premier vaut pour tout l'écart.
     * Écart long (téléphone en veille profonde) : on se fie au compteur d'heures du poêle.
     */
    fun burned(samples: List<Sample>, from: Long, to: Long = Long.MAX_VALUE): Pair<Double, Double> {
        var hours = 0.0
        var kg = 0.0
        forEachSpan(samples, from, to) { _, h, k -> hours += h; kg += k }
        return hours to kg
    }

    /** Granulés consommés cumulés depuis [from] : (instant, kg) à chaque relevé, pour le graphique. */
    fun cumulative(samples: List<Sample>, from: Long, to: Long): List<Pair<Long, Double>> {
        val out = ArrayList<Pair<Long, Double>>()
        var kg = 0.0
        out.add(from to 0.0)
        forEachSpan(samples, from, to) { end, _, k -> kg += k; out.add(end to kg) }
        return out
    }

    /** Chaque écart entre deux relevés, rogné à [from, to] : (fin, heures de chauffe, kg). */
    private inline fun forEachSpan(samples: List<Sample>, from: Long, to: Long, f: (Long, Double, Double) -> Unit) {
        for (i in 0 until samples.size - 1) {
            val a = samples[i]
            val b = samples[i + 1]
            val start = maxOf(a.t, from)
            val end = minOf(b.t, to)
            if (end <= start) continue
            val gap = (b.t - a.t).toDouble()
            val share = (end - start) / gap
            val h = if (gap <= 20 * 60_000) {
                if (a.burning) gap / 3_600_000.0 else 0.0
            } else if (a.hours >= 0 && b.hours >= a.hours) {
                minOf((b.hours - a.hours).toDouble(), gap / 3_600_000.0)
            } else 0.0
            val power = if (a.burning) a.power else if (b.burning) b.power else a.power
            f(end, h * share, h * share * rate(power))
            // Allumage (depuis veille, arrêt ou alarme) : charge de granulés non comptée par la durée
            if (a.status !in 1..5 && b.status in 1..4 && b.t in from..to) f(b.t, 0.0, IGNITE_KG)
        }
    }

    fun startOfDay(daysAgo: Long = 0): Long =
        LocalDate.now().minusDays(daysAgo).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun dayOf(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

    // --- Remplissages ---

    var Context.bagKg: Int
        get() = prefs(this).getInt("bag_kg", 15)
        set(v) { prefs(this).edit().putInt("bag_kg", v).apply() }

    var Context.bagPrice: Float
        get() = prefs(this).getFloat("bag_price", 0f)
        set(v) { prefs(this).edit().putFloat("bag_price", v).apply() }

    /** Dernier remplissage : (instant, kg dans le réservoir juste après). */
    fun lastFill(ctx: Context): Pair<Long, Double>? {
        val p = prefs(ctx)
        val t = p.getLong("fill_at", 0L).takeIf { it > 0 } ?: return null
        return t to p.getFloat("fill_kg", TANK_KG.toFloat()).toDouble()
    }

    /**
     * Ajoute [kg] au réservoir (plafonné à sa capacité). Le journal garde l'état d'avant
     * (« t:kg:ancienInstant:ancienKg:type », type b = sac, f = plein) pour pouvoir annuler.
     */
    fun addPellets(ctx: Context, kg: Double, now: Long = System.currentTimeMillis(), full: Boolean = false): Double? {
        // Double appui : un plein déjà noté il y a moins de 2 min n'est pas compté deux fois
        if (full && lastFill(ctx)?.let { now - it.first in 0 until 2 * 60_000L } == true) return null
        val current = remaining(ctx, load(ctx)) ?: 0.0
        val added = (minOf(TANK_KG, current + kg) - current).coerceAtLeast(0.0)
        val before = lastFill(ctx)
        val entry = "$now:$kg:${before?.first ?: 0}:${before?.second ?: 0.0}:${if (full) "f" else "b"}"
        prefs(ctx).edit()
            .putLong("fill_at", now)
            .putFloat("fill_kg", minOf(TANK_KG, current + kg).toFloat())
            .putInt("bags_total", prefs(ctx).getInt("bags_total", 0) + 1)
            .putString("bag_log", (prefs(ctx).getString("bag_log", "") ?: "") + "$entry,")
            .putFloat("last_added", added.toFloat())
            .apply()
        return added
    }

    /** Granulés ajoutés au dernier plein (kg), d'après l'estimation d'avant le plein. */
    fun lastAdded(ctx: Context): Double? =
        prefs(ctx).getFloat("last_added", -1f).takeIf { it >= 0 }?.toDouble()

    internal class Fill(val t: Long, val kg: Double, val prevAt: Long?, val prevKg: Double?, val bag: Boolean)

    internal fun fills(ctx: Context): List<Fill> =
        (prefs(ctx).getString("bag_log", "") ?: "").split(',').mapNotNull { e ->
            val f = e.split(':')
            val t = f.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val kg = f.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
            Fill(t, kg, f.getOrNull(2)?.toLongOrNull(), f.getOrNull(3)?.toDoubleOrNull(), f.getOrNull(4) != "f")
        }

    /**
     * Niveau estimé du réservoir entre [from] et [to] : (instant, kg). Il baisse avec la
     * consommation et remonte à chaque sac / plein noté. Vide avant le premier remplissage noté.
     */
    fun tankLevel(ctx: Context, samples: List<Sample>, from: Long, to: Long): List<Pair<Long, Double>> {
        val fs = fills(ctx).filter { it.t < to }.sortedBy { it.t }
        if (fs.isEmpty()) return emptyList()
        val cum = cumulative(samples, fs.first().t, to)
        fun used(t: Long): Double = cum.lastOrNull { it.first <= t }?.second ?: 0.0
        val out = ArrayList<Pair<Long, Double>>()
        var level = 0.0
        var at = fs.first().t
        fun levelAt(t: Long) = (level - (used(t) - used(at))).coerceAtLeast(0.0)
        var fi = 0
        for ((t, _) in cum) {
            while (fi < fs.size && fs[fi].t <= t) {
                val f = fs[fi]
                val before = if (fi == 0) 0.0 else levelAt(f.t)
                level = if (!f.bag) TANK_KG else minOf(TANK_KG, before + f.kg)
                at = f.t
                if (f.t >= from) { if (fi > 0) out.add(f.t to before); out.add(f.t to level) }
                fi++
            }
            if (t in from..to && fi > 0) out.add(t to levelAt(t))
        }
        return out.sortedBy { it.first }
    }

    /** Sacs versés depuis [since] (journal des remplissages). */
    fun bagsSince(ctx: Context, since: Long): Double =
        fills(ctx).filter { it.t >= since }.sumOf { it.kg } / ctx.bagKg

    /** Granulés restants estimés, ou null tant qu'aucun remplissage n'a été noté. */
    fun remaining(ctx: Context, samples: List<Sample>): Double? {
        val (t, kg) = lastFill(ctx) ?: return null
        return (kg - burned(samples, t).second).coerceAtLeast(0.0)
    }
}
