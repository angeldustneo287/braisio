package app.openstove.widget

import app.openstove.tr

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.openstove.MainActivity
import app.openstove.R
import app.openstove.data.Stove
import java.util.Locale

/** Tuile des réglages rapides : température et état du poêle ; un appui ouvre l'appli. */
class PoeleTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val p = getSharedPreferences("tile", MODE_PRIVATE)
        val temp = p.getString("temp", null)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notif)
        tile.label = temp?.let { tr(R.string.tile_label, it) } ?: getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = p.getString("sub", tr(R.string.tap_open))
        tile.state = if (p.getBoolean("heating", false)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
        // Rafraîchit en arrière-plan si la dernière lecture date de plus de 10 min.
        if (System.currentTimeMillis() - p.getLong("at", 0L) > 10 * 60_000) WidgetJobs.refreshNow(this)
    }

    override fun onClick() {
        super.onClick()
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }

    companion object {
        /** Appelé à chaque lecture (appli, widget, surveillance). */
        fun save(ctx: Context, s: Stove) {
            ctx.getSharedPreferences("tile", Context.MODE_PRIVATE).edit()
                .putString("temp", "%.1f°".format(Locale.getDefault(), s.roomTemp))
                .putString("sub", if (s.hasAlarm) tr(R.string.st_alarm, s.alarmLabel ?: "") else tr(R.string.tile_sub, s.statusLabel, s.setpoint))
                .putBoolean("heating", s.isHeating)
                .putLong("at", System.currentTimeMillis())
                .apply()
            runCatching { requestListeningState(ctx, ComponentName(ctx, PoeleTile::class.java)) }
        }
    }
}
