package app.openstove.widget

import app.openstove.R
import app.openstove.tr

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.openstove.data.Pellets
import app.openstove.data.Power
import app.openstove.data.Program
import app.openstove.data.Stove
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ce que le widget affiche ; stocké en JSON dans l'état Glance de chaque widget. */
@Serializable
data class WidgetState(
    val roomTemp: Double? = null,
    /** Le poêle ne lit plus la température : [roomTemp] vient de la télécommande, ou est absent. */
    val probeLost: Boolean = false,
    val setpoint: Int? = null,
    val pending: Int? = null,
    val headline: String = tr(R.string.no_data),
    val heating: Boolean = false,
    val on: Boolean = false,
    val alarm: String? = null,
    val pelletsLow: Boolean = false,
    val next: String? = null,
    val updatedAt: Long = 0,
    val error: String? = null,
    val busy: Boolean = false,
) {
    companion object {
        val KEY = stringPreferencesKey("state")
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(p: Preferences): WidgetState =
            p[KEY]?.let { runCatching { json.decodeFromString<WidgetState>(it) }.getOrNull() } ?: WidgetState()

        fun from(s: Stove): WidgetState {
            val running = Program.running(s.programs)
            val next = Program.next(s.programs)
            return WidgetState(
                roomTemp = s.shownTemp,
                probeLost = s.probeLost,
                setpoint = s.setpoint,
                headline = s.headline.substringBefore(" ·"),
                heating = s.isHeating,
                on = s.powerState == Power.ON,
                alarm = if (s.hasAlarm) (s.alarmLabel ?: "?") else null,
                pelletsLow = s.pellets == Pellets.RESERVE || s.pellets == Pellets.EMPTY,
                next = when {
                    running != null -> tr(R.string.until, running.label, Program.time(running.stop))
                    next != null -> "${next.first.label} ${Program.DAY_SHORT[next.second.dayOfWeek.value - 1].lowercase()} ${Program.time(next.first.start)}"
                    else -> null
                },
                updatedAt = System.currentTimeMillis(),
            )
        }

        /** Modifie l'état de tous les widgets posés puis les redessine. */
        suspend fun update(ctx: Context, f: (WidgetState) -> WidgetState) {
            val ids = GlanceAppWidgetManager(ctx).getGlanceIds(PoeleWidget::class.java)
            for (id in ids) {
                updateAppWidgetState(ctx, PreferencesGlanceStateDefinition, id) { prefs ->
                    prefs.toMutablePreferences().apply { this[KEY] = json.encodeToString(f(decode(prefs))) }
                }
                PoeleWidget().update(ctx, id)
            }
        }

        /** Nouvelle lecture du poêle : remplace tout, sauf une consigne encore en attente d'envoi. */
        suspend fun push(ctx: Context, s: Stove) = run { PoeleTile.save(ctx, s); pushWidget(ctx, s) }

        private suspend fun pushWidget(ctx: Context, s: Stove) = update(ctx) { old ->
            from(s).copy(pending = old.pending?.takeIf { it != s.setpoint })
        }
    }
}
