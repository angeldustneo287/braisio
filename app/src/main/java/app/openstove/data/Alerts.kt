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
 * alarme, granulés bas, entretien, sonde de température perdue. Chaque événement n'est notifié qu'une fois,
 * jusqu'à ce que la situation redevienne normale.
 *
 * Pas de notification « poêle injoignable » : en arrière-plan, Android coupe souvent Internet
 * aux applis pour économiser la batterie, ce qui donnait de fausses alertes. L'appli et le
 * widget affichent « hors ligne » quand le poêle ne répond pas.
 */
object Alerts {
    private const val CHANNEL = "alertes"
    private const val ID_ALARM = 1
    private const val ID_PELLETS = 2
    /** Ancienne notification « poêle injoignable » (supprimée en 0.2.1), à effacer si elle traîne. */
    private const val ID_OFFLINE_OLD = 3
    private const val ID_PROBE = 9
    /** Autres marques (version d'essai) : une notification par poêle, à partir de ce numéro. */
    private const val ID_TRIAL = 200
    private const val ID_TRIAL_LOGIN = 10
    /** Une seule lecture à 0 ne suffit pas : la sonde doit rester perdue ce temps-là. */
    private const val PROBE_DELAY_MS = 10 * 60_000L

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

    var Context.probeOn: Boolean
        get() = prefs(this).getBoolean("on_probe", true)
        set(v) { prefs(this).edit().putBoolean("on_probe", v).apply() }

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, tr(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH)
            .apply { description = tr(R.string.channel_desc) }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    fun allowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(ctx: Context, id: Int, title: String, text: String, code: String? = null) {
        // Gardé dans le journal (écran Alertes), même si Android bloque les notifications
        if (id != 99) runCatching { Journal.add(ctx, title, text, code) }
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
    fun workingInfo(ctx: Context, title: String = tr(R.string.timer_running)) = androidx.work.ForegroundInfo(
        6, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title).setPriority(NotificationCompat.PRIORITY_LOW).build(),
    )

    /** Le poêle s'est éteint tout seul (réservoir vide le plus souvent). */
    fun stoppedAlone(ctx: Context) {
        if (ctx.pelletsOn) post(ctx, ID_PELLETS, tr(R.string.out_t), tr(R.string.out_text))
    }

    /** Arrêt sans alarme alors qu'il reste des granulés. */
    fun stoppedUnknown(ctx: Context, text: String) {
        if (ctx.pelletsOn) post(ctx, ID_PELLETS, tr(R.string.stop_unknown_t), text)
    }

    /** Après une recalibration automatique de la consommation. */
    fun calibrated(ctx: Context, factor: Double) {
        val (_, lo, hi) = History.profile
        val pct = Math.round((factor - 1) * 100).toInt()
        post(ctx, 8, tr(R.string.calib_t), tr(R.string.calib_text, (if (pct >= 0) "+" else "") + pct,
            "%.2f".format(lo), "%.2f".format(hi)))
    }

    /** Alarme d'un poêle d'une autre marque ; [n] = rang du poêle dans le compte. */
    fun trialAlarm(ctx: Context, n: Int, title: String, text: String, code: String?) =
        post(ctx, ID_TRIAL + n, title, text, code)

    /** Compte refusé plusieurs fois : la surveillance s'arrête, il faut le dire. */
    fun trialLogin(ctx: Context) =
        post(ctx, ID_TRIAL_LOGIN, tr(R.string.trial_stopped_t), tr(R.string.trial_stopped_text))

    fun clearTrial(ctx: Context) {
        cancel(ctx, ID_TRIAL_LOGIN)
        for (n in 0 until 10) cancel(ctx, ID_TRIAL + n)
    }

    fun test(ctx: Context) = post(ctx, 99, tr(R.string.test_title), tr(R.string.test_text))

    /** Après une lecture réussie. */
    fun onReading(ctx: Context, s: Stove) {
        val p = prefs(ctx)
        // Nettoyage de l'ancienne alerte « injoignable »
        if (p.contains("fail_since") || p.contains("offline_sent") || p.contains("on_offline")) {
            p.edit().remove("fail_since").remove("offline_sent").remove("on_offline").apply()
            cancel(ctx, ID_OFFLINE_OLD)
        }
        // Alarme
        val alarm = if (s.hasAlarm) s.alarmLabel ?: "?" else null
        val sentAlarm = p.getString("alarm_sent", null)
        if (alarm == null) {
            if (sentAlarm != null) p.edit().remove("alarm_sent").apply()
        } else if (alarm != sentAlarm && ctx.alarmOn) {
            val info = Alarms.info(alarm)
            val tip = info?.you?.firstOrNull()?.let { "\n→ $it" } ?: ""
            post(ctx, ID_ALARM, tr(R.string.alarm_title, alarm, info?.title ?: tr(R.string.alarm_generic)), (info?.what ?: tr(R.string.alarm_text_generic)) + tip, alarm)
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
        runCatching { probe(ctx, s) }
        runCatching { reminders(ctx, s) }
    }

    /** Sonde de température perdue depuis au moins [PROBE_DELAY_MS] : une notification par perte. */
    private fun probe(ctx: Context, s: Stove, now: Long = System.currentTimeMillis()) {
        val p = prefs(ctx)
        if (!s.probeLost) {
            if (p.contains("probe_since")) {
                p.edit().remove("probe_since").remove("probe_sent").apply()
                cancel(ctx, ID_PROBE)
            }
            return
        }
        val since = p.getLong("probe_since", 0L)
        if (since == 0L) { p.edit().putLong("probe_since", now).apply(); return }
        if (now - since < PROBE_DELAY_MS || p.getBoolean("probe_sent", false) || !ctx.probeOn) return
        post(ctx, ID_PROBE, tr(R.string.probe_lost_t), tr(R.string.probe_lost_text))
        p.edit().putBoolean("probe_sent", true).apply()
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
}
