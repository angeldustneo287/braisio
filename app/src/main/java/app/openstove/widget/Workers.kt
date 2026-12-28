package app.openstove.widget

import app.openstove.R
import app.openstove.tr

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.openstove.data.Bridge
import app.openstove.data.BridgeException
import app.openstove.data.Reg
import app.openstove.data.Session
import app.openstove.data.Stove
import java.util.concurrent.TimeUnit

/** Lit le poêle et met les widgets à jour. */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo() = app.openstove.data.Alerts.workingInfo(applicationContext, tr(R.string.asking))

    override suspend fun doWork(): Result {
        if (Session.credentials == null) {
            WidgetState.update(applicationContext) { WidgetState(headline = tr(R.string.open_to_login)) }
            // Autre marque : lecture seule, pour les notifications d'alarme
            val ok = app.openstove.data.TrialMonitor.check(applicationContext)
            return if (!ok && runAttemptCount < 2) Result.retry() else Result.success()
        }
        return try {
            val dev = Bridge.devices().firstOrNull() ?: throw BridgeException(tr(R.string.no_stove))
            val stove = Stove.from(Bridge.read(dev))
            WidgetState.push(applicationContext, stove)
            runCatching { app.openstove.data.History.record(applicationContext, stove) }
            runCatching { app.openstove.data.Incidents.record(applicationContext, stove) }
            app.openstove.data.Alerts.onReading(applicationContext, stove)
            runCatching { app.openstove.data.Watch.arm(applicationContext, stove) }
            // Alarme de fin d'absence manquée (redémarrage, appli arrêtée) : on rattrape.
            if (app.openstove.data.Vacation.due(applicationContext)) app.openstove.data.Vacation.enqueueRestore(applicationContext)
            Result.success()
        } catch (e: Exception) {
            if (e is BridgeException && e.auth) return Result.success()
            WidgetState.update(applicationContext) { it.copy(busy = false, error = tr(R.string.offline_short)) }
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }
}

/** Envoie la consigne choisie sur le widget (après une courte pause, pour regrouper les appuis). */
class SetpointWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val target = inputData.getInt("target", -1)
        if (target !in 7..30) return Result.success()
        return try {
            val dev = Bridge.devices().firstOrNull() ?: throw BridgeException(tr(R.string.no_stove))
            WidgetState.update(applicationContext) { it.copy(busy = true, error = null) }
            Bridge.write(dev, Reg.SETPOINT, target)
            val s = Stove.from(Bridge.read(dev))
            WidgetState.update(applicationContext) { WidgetState.from(s) }
            Result.success()
        } catch (e: Exception) {
            WidgetState.update(applicationContext) { it.copy(busy = false, pending = null, error = tr(R.string.send_failed)) }
            Result.success()
        }
    }
}

object WidgetJobs {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Surveillance toutes les 15 min : widget + notifications. Lancée au démarrage de l'appli. */
    fun schedulePeriodic(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.cancelUniqueWork("widget-refresh") // ancien nom (0.4.x)
        val req = PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork("monitor", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Déconnexion d'une autre marque : plus rien à surveiller. */
    fun stopMonitor(ctx: Context) = WorkManager.getInstance(ctx).run {
        cancelUniqueWork("monitor"); cancelUniqueWork("watch"); Unit
    }

    fun refreshNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(net).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("widget-refresh-now", ExistingWorkPolicy.REPLACE, req)
    }

    fun sendSetpoint(ctx: Context, target: Int) {
        val req = OneTimeWorkRequestBuilder<SetpointWorker>()
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setConstraints(net)
            .setInputData(workDataOf("target" to target))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("widget-setpoint", ExistingWorkPolicy.REPLACE, req)
    }
}
