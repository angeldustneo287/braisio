package app.openstove.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import app.openstove.R
import app.openstove.tr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Export de l'historique en CSV (séparateur « ; », lisible par LibreOffice / Excel) : chaque relevé
 * (toutes les 4 à 15 min), le niveau estimé du réservoir, les pleins et les incidents. Sert à
 * vérifier la consommation réelle de son poêle et à affiner les estimations.
 */
object Export {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
    private val STATUS = listOf(R.string.sl_0, R.string.sl_1, R.string.sl_2, R.string.sl_3, R.string.sl_4,
        R.string.sl_5, R.string.sl_6, R.string.sl_7, R.string.sl_8, R.string.sl_9)

    private fun d(t: Long) = fmt.format(Instant.ofEpochMilli(t))
    private fun n(x: Double) = if (x.isNaN()) "" else "%.2f".format(x)   // virgule ou point selon la langue du téléphone

    fun csv(ctx: Context): String = buildString {
        val samples = History.load(ctx)
        val (tank, lo, hi) = History.profile
        val level = if (samples.isEmpty()) emptyList()
            else History.tankLevel(ctx, samples, samples.first().t, System.currentTimeMillis() + 1)
        fun levelAt(t: Long) = level.lastOrNull { it.first <= t }?.second
        appendLine("# Braisio — history exported ${d(System.currentTimeMillis())}")
        appendLine("# Settings: tank ${n(tank)} kg, consumption ${n(lo)} kg/h (P1) to ${n(hi)} kg/h (P4)")
        appendLine("datetime;status;status_label;power;room_c;target_c;flue_c;hour_counter;tank_estimate_kg;sensor_pellet_ok;sensor_reserve;sensor_empty;sensor_raw57")
        for (s in samples) {
            val label = STATUS.getOrNull(s.status)?.let { tr(it) } ?: s.status.toString()
            appendLine(listOf(d(s.t), s.status, label, s.power, n(s.room), s.setpoint, s.flue,
                if (s.hours >= 0) s.hours else "", levelAt(s.t)?.let(::n) ?: "",
                // Capteur de granulés du poêle : 1/0, vide si inconnu
                if (s.pelletOk >= 0) s.pelletOk else "",
                if (s.pelletFlags >= 0) (if (s.pelletFlags and 128 != 0) 1 else 0) else "",
                if (s.pelletFlags >= 0) (if (s.pelletFlags and 32 != 0) 1 else 0) else "",
                if (s.pelletFlags >= 0) s.pelletFlags else "").joinToString(";"))
        }
        appendLine()
        appendLine("# Fills")
        appendLine("datetime;type;kg")
        for (f in History.fills(ctx)) appendLine("${d(f.t)};${if (f.bag) "bag" else "full"};${n(f.kg)}")
        appendLine()
        appendLine("# Incidents (alarms seen)")
        appendLine("datetime;code;title;seen")
        for (i in Incidents.all(ctx)) {
            appendLine("${d(i.at)};${i.code};${Alarms.info(i.code)?.title ?: ""};${if (i.seen) "yes" else "no"}")
        }
    }

    /**
     * Enregistre dans Téléchargements (Android 10 et plus) et renvoie le nom du fichier ;
     * sur les versions plus anciennes, ouvre le partage et renvoie null.
     */
    fun save(ctx: Context): String? {
        val text = csv(ctx)
        val name = "braisio-historique-" +
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(ZoneId.systemDefault()).format(Instant.now()) + ".csv"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore")
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()) }
            return name
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, name)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(send, tr(R.string.export_history)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return null
    }
}
