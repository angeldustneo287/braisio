package app.openstove.data

import android.content.Context
import app.openstove.R
import app.openstove.tr
import java.io.File

/** Une notification envoyée par Braisio (ou un incident), pour l'écran Alertes. */
data class JournalEntry(val at: Long, val code: String?, val title: String, val text: String)

/**
 * Journal des notifications : chaque notification est aussi notée ici, pour pouvoir la relire
 * après l'avoir effacée. 50 dernières, sur ce téléphone uniquement.
 */
object Journal {
    private const val KEEP = 50
    private val lock = Any()

    private fun file(ctx: Context) = File(ctx.filesDir, "journal.txt")
    private fun clean(s: String) = s.replace('\t', ' ').replace("\r", "").replace("\n", "\\n")

    fun add(ctx: Context, title: String, text: String, code: String? = null, at: Long = System.currentTimeMillis()) =
        synchronized(lock) {
            val keep = load(ctx).takeLast(KEEP - 1) + JournalEntry(at, code, title, text)
            write(ctx, keep)
        }

    private fun write(ctx: Context, list: List<JournalEntry>) = file(ctx).writeText(list.joinToString("") {
        "${it.at}\t${it.code ?: ""}\t${clean(it.title)}\t${clean(it.text)}\n"
    })

    private fun load(ctx: Context): List<JournalEntry> {
        val f = file(ctx)
        if (!f.exists()) return seed(ctx)
        return f.readLines().mapNotNull { l ->
            val c = l.split('\t')
            val t = c.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            JournalEntry(t, c.getOrNull(1)?.ifEmpty { null }, c.getOrNull(2) ?: "",
                (c.getOrNull(3) ?: "").replace("\\n", "\n"))
        }
    }

    /** Première ouverture : on reprend les incidents déjà enregistrés. */
    private fun seed(ctx: Context): List<JournalEntry> {
        val list = Incidents.all(ctx).map { i ->
            if (i.code == Incidents.OUT) JournalEntry(i.at, null, tr(R.string.out_t), tr(R.string.out_text))
            else {
                val info = Alarms.info(i.code)
                JournalEntry(i.at, i.code, tr(R.string.alarm_title, i.code, info?.title ?: tr(R.string.alarm_generic)),
                    info?.what ?: tr(R.string.alarm_text_generic))
            }
        }.sortedBy { it.at }
        write(ctx, list)
        return list
    }

    /** Du plus récent au plus ancien. */
    fun all(ctx: Context): List<JournalEntry> = synchronized(lock) { load(ctx).sortedByDescending { it.at } }

    fun clear(ctx: Context) = synchronized(lock) { write(ctx, emptyList()) }
}
