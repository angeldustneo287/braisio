package app.openstove.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import app.openstove.widget.RefreshWorker

/**
 * Surveillance rapprochée tant que le poêle est en marche : une lecture toutes les 15 min, même
 * téléphone en veille. La surveillance normale (WorkManager) peut être espacée d'une heure ou plus
 * par Android ; une alarme (ex. E7, plus de granulés) pouvait alors être effacée par un redémarrage
 * avant d'avoir été vue. Poêle éteint : rien n'est programmé.
 */
object Watch {
    private const val EVERY_MS = 15 * 60_000L

    private fun intent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, WatchReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Après chaque lecture : reprogramme si le poêle tourne (ou est en alarme), sinon annule. */
    fun arm(ctx: Context, s: Stove) = arm(ctx, s.status != 0)

    fun arm(ctx: Context, running: Boolean) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (!running) { am.cancel(intent(ctx)); return }
        val at = System.currentTimeMillis() + EVERY_MS
        if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(ctx))
    }

    fun check(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("watch", ExistingWorkPolicy.KEEP, req)
    }
}

class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Watch.check(context)
}
