package app.openstove.data

import android.content.Context
import app.openstove.R
import app.openstove.tr

/** Un incident vu sur le poêle (alarme), affiché dans l'appli jusqu'à ce qu'on le marque « Vu ». */
data class Incident(val at: Long, val code: String, val seen: Boolean)

/**
 * Journal des incidents : chaque alarme lue (appli ouverte ou surveillance en arrière-plan) est
 * gardée, même si le poêle a été relancé depuis. L'appli montre le dernier tant qu'il n'est pas vu.
 */
object Incidents {
    private const val KEEP = 20
    /** Pseudo-code : le poêle s'est éteint tout seul (souvent : plus de granulés, sans alarme). */
    const val OUT = "OUT"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("incidents", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Incident> =
        (prefs(ctx).getString("log", "") ?: "").split(',').mapNotNull { e ->
            val f = e.split('|')
            val t = f.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            Incident(t, f.getOrNull(1) ?: return@mapNotNull null, f.getOrNull(2) == "1")
        }

    private fun save(ctx: Context, list: List<Incident>) = prefs(ctx).edit()
        .putString("log", list.takeLast(KEEP).joinToString(",") { "${it.at}|${it.code}|${if (it.seen) 1 else 0}" })
        .apply()

    /** Après chaque lecture : note une nouvelle alarme (une seule fois tant qu'elle dure). */
    @Synchronized
    fun record(ctx: Context, s: Stove, now: Long = System.currentTimeMillis()) {
        val p = prefs(ctx)
        // Arrêt : de l'allumage / travail vers « Nettoyage final », « Éteint » ou la veille. Le poêle n'en donne
        // pas la raison, et certains s'arrêtent sans alarme quand le réservoir est vide.
        val prev = p.getInt("last_status", -1)
        val prevAt = p.getLong("last_at", 0L)
        val (before, prevRoom) = Stops.follow(ctx, s, now)
        p.edit().putInt("last_status", s.status).putLong("last_at", now).apply()
        if (s.status in 1..5) Stops.save(ctx, null)
        // Variante : passage direct en veille, fumées froides, pièce sous l'objectif (flamme morte)
        val coldStandby = prev == 4 && s.status == 7 && s.flueTemp <= 40 && !s.probeLost && s.roomTemp < s.setpoint
        if (prev in 2..5 && s.status in setOf(0, 6, 7) && now - prevAt < 2 * 3_600_000L) {
            val stop = Stop.of(s, now, prevRoom, before, ordered = p.getLong("cmd_off_at", 0L) >= prevAt - 10 * 60_000L,
                planEnded = scheduleEnded(s.programs, prevAt, now), coldStandby = coldStandby)
            Stops.save(ctx, stop)
            // Seule une panne de granulés, sûre ou probable, est un incident ; le reste est expliqué, sans alerter à tort
            when (stop?.why) {
                Why.EMPTY, Why.MAYBE_EMPTY -> { save(ctx, all(ctx) + Incident(now, OUT, false)); runCatching { Alerts.stoppedAlone(ctx) } }
                Why.UNKNOWN -> runCatching { Alerts.stoppedUnknown(ctx, stop.text()) }
                Why.ENERGY -> if (s.status != 7) runCatching { Journal.add(ctx, tr(R.string.stop_normal_t), stop.text()) }
                else -> {}
            }
        }
        if (!s.hasAlarm) {
            if (p.contains("active")) p.edit().remove("active").apply()
            return
        }
        val code = (s.alarmLabel ?: "?").replace('|', ' ').replace(',', ' ')
        if (p.getString("active", null) == code) return
        p.edit().putString("active", code).apply()
        save(ctx, all(ctx) + Incident(now, code, false))
        // Panne de granulés après un plein noté : on recale l'estimation de consommation
        // Brasier sale, bougie… : une alarme avec des granulés dans le réservoir ne dit rien de la consommation
        if (s.hasPellets) return
        runCatching { History.calibrateOnEmpty(ctx, code, now) }.getOrNull()?.let { f -> Alerts.calibrated(ctx, f) }
    }

    /** Braisio vient d'envoyer un ordre d'arrêt (pour ne pas le prendre pour un arrêt inattendu). */
    fun commandedOff(ctx: Context) = prefs(ctx).edit().putLong("cmd_off_at", System.currentTimeMillis()).apply()

    /** Un planning actif se terminait-il entre [from] et [to] (± 10 min) ? */
    private fun scheduleEnded(programs: List<Program>, from: Long, to: Long): Boolean {
        val zone = java.time.ZoneId.systemDefault()
        val a = java.time.Instant.ofEpochMilli(from - 10 * 60_000L).atZone(zone).toLocalDateTime()
        val b = java.time.Instant.ofEpochMilli(to + 10 * 60_000L).atZone(zone).toLocalDateTime()
        return programs.any { p ->
            p.enabled && !p.isEmpty && (0L..1L).any { back ->
                val date = b.toLocalDate().minusDays(back)
                val end = date.atTime(p.stop * 10 / 60 % 24, p.stop * 10 % 60)
                p.hasDay(date.dayOfWeek.value - 1) && !end.isBefore(a) && !end.isAfter(b)
            }
        }
    }

    /** Dernier incident pas encore vu, ou null. */
    fun unseen(ctx: Context): Incident? = all(ctx).lastOrNull()?.takeIf { !it.seen }

    fun markSeen(ctx: Context) = save(ctx, all(ctx).map { it.copy(seen = true) })
}
