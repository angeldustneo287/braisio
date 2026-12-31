package app.openstove.data

import app.openstove.R
import app.openstove.tr

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Mode absent / vacances.
 * Départ : plannings suspendus, poêle éteint ou en hors-gel (consigne basse + économie d'énergie).
 * Retour (ou quelques heures avant) : réglages d'avant remis, poêle rallumé si demandé.
 */
object Vacation {
    @Serializable
    data class State(
        val frost: Boolean,             // true = hors-gel, false = éteint
        val frostTemp: Int,
        val returnAt: Long,
        val preheatH: Int,
        val relight: Boolean,
        // Réglages d'avant le départ
        val setpoint: Int,
        val energyStop: Int?,
        val energyStart: Int?,
        val programs: List<Int>,
        val since: Long = System.currentTimeMillis(),
    ) {
        val restoreAt: Long get() = returnAt - preheatH * 3_600_000L
        val returnLabel: String get() = fmt(returnAt)
        val restoreLabel: String get() = fmt(restoreAt)
        val modeLabel: String get() = if (frost) tr(R.string.vac_frost_label, frostTemp) else tr(R.string.vac_off)
    }

    fun fmt(t: Long): String = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(tr(R.string.vac_date_fmt), Locale.getDefault()))

    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("vacation", Context.MODE_PRIVATE)

    fun current(ctx: Context): State? =
        prefs(ctx).getString("state", null)?.let { runCatching { json.decodeFromString<State>(it) }.getOrNull() }

    /** Départ : écrit tout sur le poêle puis programme le retour. */
    suspend fun activate(
        ctx: Context, dev: DeviceIdent, s: Stove,
        frost: Boolean, frostTemp: Int, returnAt: Long, preheatH: Int, relight: Boolean, link: StoveLink = Bridge,
    ) {
        // Déjà en mode absent : les réglages à remettre au retour sont ceux d'avant le PREMIER départ
        val old = current(ctx)
        val state = State(
            frost, frostTemp, returnAt, preheatH, relight,
            setpoint = old?.setpoint ?: s.setpoint,
            energyStop = if (old != null) old.energyStop else s.energyStop,
            energyStart = if (old != null) old.energyStart else s.energyStart,
            programs = old?.programs ?: s.programs.filter { it.enabled && !it.isEmpty }.map { it.index },
        )
        val writes = buildList {
            state.programs.forEach { add(Triple(Program.BASES[it], 255, 0)) }
            if (frost) {
                add(Triple(Reg.SETPOINT, 255, frostTemp))
                // Sans économie d'énergie, le poêle brûlerait en continu au lieu de se mettre en veille.
                if ((s.energyStop ?: 0) == 0) add(Triple(Reg.ENERGY_STOP, 255, 1))
                if ((s.energyStart ?: 0) == 0) add(Triple(Reg.ENERGY_START, 255, 1))
            }
        }
        fun keep() { prefs(ctx).edit().putString("state", json.encodeToString(state)).apply(); arm(ctx) }
        try {
            if (writes.isNotEmpty()) link.writeMany(dev, writes)
        } catch (e: BtException) {
            // Peut-être pris par le poêle : ne pas perdre les réglages d'avant
            if (e.kind == BtException.Kind.NOT_CONFIRMED) keep()
            throw e
        }
        // Gardé avant l'allumage ou l'arrêt : si celui-ci échoue, « Je suis rentré » remet quand même tout
        keep()
        when {
            frost && s.powerState == Power.OFF -> link.write(dev, Reg.ON_OFF, Reg.ON)
            !frost && s.powerState == Power.ON -> link.write(dev, Reg.ON_OFF, Reg.OFF)
        }
    }

    /** Retour : remet les réglages d'avant. */
    suspend fun restore(ctx: Context, dev: DeviceIdent, link: StoveLink = Bridge) {
        val st = current(ctx) ?: return
        val writes = buildList {
            st.programs.forEach { add(Triple(Program.BASES[it], 255, 1)) }
            add(Triple(Reg.SETPOINT, 255, st.setpoint))
            st.energyStop?.let { add(Triple(Reg.ENERGY_STOP, 255, it)) }
            st.energyStart?.let { add(Triple(Reg.ENERGY_START, 255, it)) }
        }
        link.writeMany(dev, writes)
        val now = Stove.from(link.read(dev))
        when {
            st.relight && now.powerState == Power.OFF -> link.write(dev, Reg.ON_OFF, Reg.ON)
            // Hors-gel sans « rallumer pour mon retour » : on laisse le poêle éteint.
            !st.relight && st.frost && now.powerState == Power.ON -> link.write(dev, Reg.ON_OFF, Reg.OFF)
        }
        cancel(ctx)
    }

    fun cancel(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(intent(ctx))
    }

    private fun intent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 8, Intent(ctx, VacationReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun arm(ctx: Context) {
        val st = current(ctx) ?: return
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, st.restoreAt, intent(ctx))
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, st.restoreAt, intent(ctx))
        }
    }

    /** Lance le retour en arrière-plan (alarme, ou surveillance si l'alarme a été manquée). */
    fun enqueueRestore(ctx: Context) {
        // Tâche « urgente » : Android la lance tout de suite, même en économie de batterie / Doze.
        val req = OneTimeWorkRequestBuilder<VacationWorker>()
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("vacation-restore", ExistingWorkPolicy.KEEP, req)
    }

    fun due(ctx: Context): Boolean = current(ctx)?.let { System.currentTimeMillis() >= it.restoreAt } ?: false
}

class VacationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Vacation.enqueueRestore(context)
}

class VacationWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo() = Alerts.workingInfo(applicationContext)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val st = Vacation.current(ctx) ?: return Result.success()
        return try {
            val dev = Bridge.devices().firstOrNull() ?: throw BridgeException(tr(R.string.no_stove))
            Vacation.restore(ctx, dev)
            runCatching { app.openstove.widget.WidgetState.push(ctx, Stove.from(Bridge.read(dev))) }
            Alerts.timerDone(ctx, if (st.relight) tr(R.string.vac_done_relit) else tr(R.string.vac_done))
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 8) Result.retry() else {
                Alerts.timerDone(ctx, tr(R.string.vac_failed))
                Result.success()
            }
        }
    }
}
