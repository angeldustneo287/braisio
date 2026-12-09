package app.openstove.data

import app.openstove.tr

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.openstove.MainActivity
import app.openstove.R

/**
 * Notifications envoyées par la surveillance en arrière-plan (toutes les 15 min) :
 * alarme, granulés bas, poêle injoignable. Chaque événement n'est notifié qu'une fois,
 * jusqu'à ce que la situation redevienne normale.
 */
object Alerts {
    private const val CHANNEL = "alertes"
    private const val ID_ALARM = 1
    private const val ID_PELLETS = 2
    private const val ID_OFFLINE = 3
    private const val OFFLINE_AFTER_MS = 60 * 60 * 1000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    var Context.alarmOn: Boolean
        get() = prefs(this).getBoolean("on_alarm", true)
        set(v) { prefs(this).edit().putBoolean("on_alarm", v).apply() }
    var Context.pelletsOn: Boolean
        get() = prefs(this).getBoolean("on_pellets", true)
        set(v) { prefs(this).edit().putBoolean("on_pellets", v).apply() }
    var Context.serviceOn: Boolean
        get() = prefs(this).getBoolean("on_service", true)
        set(v) { prefs(this).edit().putBoolean("on_service", v).apply() }
    var Context.offlineOn: Boolean
        get() = prefs(this).getBoolean("on_offline", true)
        set(v) { prefs(this).edit().putBoolean("on_offline", v).apply() }

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, tr(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH)
            .apply { description = tr(R.string.channel_desc) }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun allowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(ctx: Context, id: Int, title: String, text: String) {
        if (!allowed(ctx)) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFF3B82F6.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(ctx).notify(id, n)
    }

    private fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    fun timerDone(ctx: Context, text: String) = post(ctx, 5, tr(R.string.timer), text)

    /** Notification discrète exigée par Android < 12 pendant l'envoi du minuteur. */
    fun workingInfo(ctx: Context) = androidx.work.ForegroundInfo(
        6, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(tr(R.string.timer_running)).setPriority(NotificationCompat.PRIORITY_LOW).build(),
    )

    fun test(ctx: Context) = post(ctx, 99, tr(R.string.test_title), tr(R.string.test_text))

    /** Après une lecture réussie. */
    fun onReading(ctx: Context, s: Stove) {
        val p = prefs(ctx)
        // Retour en ligne
        p.edit().remove("fail_since").apply()
        if (p.getBoolean("offline_sent", false)) {
            p.edit().putBoolean("offline_sent", false).apply(); cancel(ctx, ID_OFFLINE)
        }
        // Alarme
        val alarm = if (s.hasAlarm) s.alarmLabel ?: "?" else null
        val sentAlarm = p.getString("alarm_sent", null)
        if (alarm == null) {
            if (sentAlarm != null) p.edit().remove("alarm_sent").apply()
        } else if (alarm != sentAlarm && ctx.alarmOn) {
            val info = Alarms.info(alarm)
            val tip = info?.you?.firstOrNull()?.let { "\n→ $it" } ?: ""
            post(ctx, ID_ALARM, tr(R.string.alarm_title, alarm, info?.title ?: tr(R.string.alarm_generic)), (info?.what ?: tr(R.string.alarm_text_generic)) + tip)
            p.edit().putString("alarm_sent", alarm).apply()
        }
        // Granulés
        val low = when (s.pellets) {
            Pellets.EMPTY -> "vide"
            Pellets.RESERVE -> "reserve"
            else -> null
        }
        val sentLow = p.getString("pellets_sent", null)
        if (low == null) {
            if (sentLow != null) { p.edit().remove("pellets_sent").apply(); cancel(ctx, ID_PELLETS) }
        } else if (low != sentLow && ctx.pelletsOn) {
            if (low == "vide") post(ctx, ID_PELLETS, tr(R.string.no_pellets_t), tr(R.string.no_pellets))
            else post(ctx, ID_PELLETS, tr(R.string.reserve_t), tr(R.string.reserve))
            p.edit().putString("pellets_sent", low).apply()
        }
        runCatching { reminders(ctx, s) }
    }

    /** Réservoir estimé bas et entretien proche (après un relevé enregistré). */
    private fun reminders(ctx: Context, s: Stove) {
        val p = prefs(ctx)
        // Réservoir : une fois par remplissage noté
        val fill = History.lastFill(ctx)
        if (fill != null && ctx.pelletsOn && s.pellets == Pellets.OK) {
            val rem = History.remaining(ctx, History.load(ctx, fill.first - 3_600_000))
            if (rem != null && rem < 3.0 && p.getLong("tank_sent", 0L) != fill.first) {
                post(ctx, 4, tr(R.string.tank_low_t),
                    tr(R.string.tank_low, "%.1f".format(java.util.Locale.getDefault(), rem)))
                p.edit().putLong("tank_sent", fill.first).apply()
            }
        }
        // Entretien : à 20 h du seuil
        val svc = s.hoursService
        val thr = s.serviceThreshold
        if (svc != null && thr != null && thr > 0) {
            if (svc >= thr - 20) {
                if (p.getInt("service_sent", -1) != thr && ctx.serviceOn) {
                    post(ctx, 7, tr(R.string.service_t),
                        if (svc >= thr) tr(R.string.service_due, svc, thr)
                        else tr(R.string.service_soon, thr - svc, svc, thr))
                    p.edit().putInt("service_sent", thr).apply()
                }
            } else if (p.contains("service_sent")) p.edit().remove("service_sent").apply()
        }
    }

    /** Après un échec de lecture (réseau, serveur, poêle). */
    fun onFailure(ctx: Context) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val since = p.getLong("fail_since", 0L).takeIf { it > 0 } ?: now.also { p.edit().putLong("fail_since", it).apply() }
        if (now - since >= OFFLINE_AFTER_MS && !p.getBoolean("offline_sent", false) && ctx.offlineOn) {
            post(ctx, ID_OFFLINE, tr(R.string.offline_t), tr(R.string.offline))
            p.edit().putBoolean("offline_sent", true).apply()
        }
    }
}
