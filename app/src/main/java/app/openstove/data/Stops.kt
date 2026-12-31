package app.openstove.data

import android.content.Context
import app.openstove.R
import app.openstove.tr
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Pourquoi le poêle s'est arrêté. Le poêle ne le dit pas : on le déduit des lectures avant et après. */
enum class Why {
    /** Ordre envoyé par Braisio. */ ORDER,
    /** Fin d'un planning. */ PLAN,
    /** Le capteur du poêle dit que le réservoir est vide. */ EMPTY,
    /** Température atteinte : l'économie d'énergie a coupé. */ ENERGY,
    /** Le capteur dit qu'il reste des granulés : autre appli, télécommande, bouton du poêle… */ UNKNOWN,
    /** Pas de capteur, ou capteur sur la réserve : sans doute plus de granulés. */ MAYBE_EMPTY,
}

@Serializable
data class Stop(
    val at: Long, val why: Why, val room: Double, val target: Int,
    /** Température où l'économie d'énergie coupe, et où elle rallume (null = pas de rallumage). */
    val stopAt: Int = 0, val restartAt: Int? = null,
    /** Objectif d'avant, si c'est de l'avoir baissé qui a provoqué l'arrêt. */
    val loweredFrom: Int? = null,
) {
    fun text(): String = when (why) {
        Why.ORDER -> tr(R.string.stop_order)
        Why.PLAN -> tr(R.string.stop_plan)
        Why.EMPTY -> tr(R.string.stop_empty)
        Why.MAYBE_EMPTY -> tr(R.string.out_text)
        Why.UNKNOWN -> tr(R.string.stop_unknown)
        Why.ENERGY -> (loweredFrom?.let { tr(R.string.stop_lowered, it, target) + " " }.orEmpty()) +
            tr(R.string.stop_energy, "%.1f".format(room), stopAt) + " " +
            (restartAt?.let { tr(R.string.stop_restart, it) } ?: tr(R.string.stop_no_restart))
    }

    companion object {
        /** La pièce est mesurée au demi-degré et lue toutes les 15 minutes : on accepte un demi-degré d'écart. */
        private const val MARGIN = 0.5

        /**
         * [prevRoom] : température à la lecture d'avant. [before] : objectif avant une baisse récente, sinon null.
         * null = simple veille, rien à expliquer.
         */
        fun of(s: Stove, now: Long, prevRoom: Double?, before: Int?, ordered: Boolean, planEnded: Boolean, coldStandby: Boolean): Stop? {
            val room = listOfNotNull(prevRoom, s.roomTemp.takeIf { !s.probeLost }).maxOrNull() ?: Double.NaN
            val delta = s.energyStop ?: 0
            val warm = delta > 0 && room >= s.setpoint + delta - MARGIN
            val why = when {
                ordered -> Why.ORDER
                s.pellets == Pellets.EMPTY -> Why.EMPTY
                planEnded -> Why.PLAN
                warm && !coldStandby -> Why.ENERGY
                s.status == 7 && !coldStandby -> return null
                s.hasPellets -> Why.UNKNOWN
                else -> Why.MAYBE_EMPTY
            }
            if (why != Why.ENERGY) return Stop(now, why, if (room.isNaN()) 0.0 else room, s.setpoint)
            return Stop(now, why, room, s.setpoint, s.setpoint + delta,
                s.energyStart?.takeIf { it > 0 }?.let { s.setpoint - it },
                before?.takeIf { it > s.setpoint && room < it + delta })
        }
    }
}

/** Dernier arrêt, gardé jusqu'à ce que le poêle reparte. */
object Stops {
    private val json = Json { ignoreUnknownKeys = true }
    private const val LOWERED_MS = 2 * 3_600_000L
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("incidents", Context.MODE_PRIVATE)

    fun last(ctx: Context): Stop? = prefs(ctx).getString("stop", null)?.let { runCatching { json.decodeFromString<Stop>(it) }.getOrNull() }
    fun save(ctx: Context, s: Stop?) = prefs(ctx).edit().apply { if (s == null) remove("stop") else putString("stop", json.encodeToString(s)) }.apply()

    /** Après chaque lecture : objectif d'avant s'il vient d'être baissé, et température de la lecture d'avant. */
    fun follow(ctx: Context, s: Stove, now: Long): Pair<Int?, Double?> {
        val p = prefs(ctx)
        val old = p.getInt("sp", s.setpoint)
        val room = p.getFloat("room", Float.NaN).toDouble().takeIf { !it.isNaN() && now - p.getLong("last_at", 0L) < LOWERED_MS }
        val e = p.edit().putInt("sp", s.setpoint).putFloat("room", if (s.probeLost) Float.NaN else s.roomTemp.toFloat())
        val recent = now - p.getLong("sp_at", 0L) < LOWERED_MS
        // Plusieurs appuis de suite : on garde le premier objectif
        if (s.setpoint < old && !recent) e.putInt("sp_from", old).putLong("sp_at", now)
        else if (s.setpoint < old) e.putInt("sp_from", maxOf(old, p.getInt("sp_from", old))).putLong("sp_at", now)
        else if (s.setpoint > old) e.remove("sp_from").remove("sp_at")
        e.commit()
        val from = p.getInt("sp_from", 0).takeIf { it > 0 && now - p.getLong("sp_at", 0L) < LOWERED_MS }
        return from to room
    }
}
