package app.openstove.data

import android.content.Context

/** Un incident vu sur le poêle (alarme), affiché dans l'appli jusqu'à ce qu'on le marque « Vu ». */
data class Incident(val at: Long, val code: String, val seen: Boolean)

/**
 * Journal des incidents : chaque alarme lue (appli ouverte ou surveillance en arrière-plan) est
 * gardée, même si le poêle a été relancé depuis. L'appli montre le dernier tant qu'il n'est pas vu.
 */
object Incidents {
    private const val KEEP = 20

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
        if (!s.hasAlarm) {
            if (p.contains("active")) p.edit().remove("active").apply()
            return
        }
        val code = (s.alarmLabel ?: "?").replace('|', ' ').replace(',', ' ')
        if (p.getString("active", null) == code) return
        p.edit().putString("active", code).apply()
        save(ctx, all(ctx) + Incident(now, code, false))
        // Panne de granulés après un plein noté : on recale l'estimation de consommation
        runCatching { History.calibrateOnEmpty(ctx, code, now) }.getOrNull()?.let { f -> Alerts.calibrated(ctx, f) }
    }

    /** Dernier incident pas encore vu, ou null. */
    fun unseen(ctx: Context): Incident? = all(ctx).lastOrNull()?.takeIf { !it.seen }

    fun markSeen(ctx: Context) = save(ctx, all(ctx).map { it.copy(seen = true) })
}
