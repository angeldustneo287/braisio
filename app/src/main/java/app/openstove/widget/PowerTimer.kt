package app.openstove.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.openstove.data.Alerts
import app.openstove.data.Bridge
import app.openstove.data.BridgeException
import app.openstove.data.Power
import app.openstove.data.Reg
import app.openstove.data.Stove
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Minuteur ponctuel : allumer ou éteindre le poêle une fois, à une heure donnée.
 * C'est le téléphone qui déclenche (AlarmManager), pas le poêle : il faut qu'il ait Internet à ce moment-là.
 */
object PowerTimer {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("timer", Context.MODE_PRIVATE)

    data class Pending(val at: Long, val on: Boolean) {
        val time: String get() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))
        val label: String get() = (if (on) "Allumage" else "Extinction") + " prévu à $time"
    }

    fun current(ctx: Context): Pending? {
        val p = prefs(ctx)
        val at = p.getLong("at", 0L).takeIf { it > 0 } ?: return null
        return Pending(at, p.getBoolean("on", false))
    }

    fun set(ctx: Context, at: Long, on: Boolean) {
        prefs(ctx).edit().putLong("at", at).putBoolean("on", on).apply()
        arm(ctx)
    }

    fun cancel(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(intent(ctx))
    }

    private fun intent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, TimerReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** (Re)programme l'alarme : à la minute près si Android le permet, sinon à quelques minutes près. */
    fun arm(ctx: Context) {
        val t = current(ctx) ?: return
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, intent(ctx))
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, intent(ctx))
        }
    }

    internal fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()
}

/** L'alarme sonne : on confie l'envoi à WorkManager (réseau, nouvelles tentatives). */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val t = PowerTimer.current(context)
                if (t != null && t.at > System.currentTimeMillis() - 30 * 60_000) PowerTimer.arm(context)
                else PowerTimer.clear(context)
                app.openstove.data.Vacation.arm(context)
                return
            }
        }
        val req = OneTimeWorkRequestBuilder<TimerWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("power-timer", ExistingWorkPolicy.REPLACE, req)
    }
}

class TimerWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo() = Alerts.workingInfo(applicationContext)

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val t = PowerTimer.current(ctx) ?: return Result.success()
        return try {
            val dev = Bridge.devices().firstOrNull() ?: throw BridgeException("Aucun poêle")
            val before = Stove.from(Bridge.read(dev))
            val msg = when {
                t.on && before.powerState == Power.OFF -> {
                    Bridge.write(dev, Reg.ON_OFF, Reg.ON); "Le poêle s'allume (minuteur de ${t.time})."
                }
                !t.on && before.powerState == Power.ON -> {
                    Bridge.write(dev, Reg.ON_OFF, Reg.OFF); "Le poêle s'éteint (minuteur de ${t.time})."
                }
                t.on -> "Minuteur de ${t.time} : le poêle était déjà allumé ou occupé, rien à faire."
                else -> "Minuteur de ${t.time} : le poêle était déjà éteint, rien à faire."
            }
            PowerTimer.clear(ctx)
            runCatching { WidgetState.push(ctx, Stove.from(Bridge.read(dev))) }
            Alerts.timerDone(ctx, msg)
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 4) Result.retry() else {
                PowerTimer.clear(ctx)
                Alerts.timerDone(ctx, "Le minuteur de ${t.time} n'a pas pu joindre le poêle.")
                Result.success()
            }
        }
    }
}
