package app.openstove.data

import app.openstove.R
import app.openstove.tr

import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * Programme horaire du poêle (P1 à P6). Registres consécutifs à partir de [base] :
 * +0 actif, +1 début, +2 fin, +3 température, +4 puissance, +5 multifuoco, +6 sweet air,
 * +7 jours (bit 0 = lundi … bit 6 = dimanche). Heures en pas de 10 min (0..143), 144 = vide.
 */
data class Program(
    val index: Int,
    val enabled: Boolean,
    val start: Int,
    val stop: Int,
    val temp: Int,
    val power: Int,
    val days: Int,
) {
    val base: Int get() = BASES[index]
    val isEmpty: Boolean get() = start == EMPTY || stop == EMPTY || days == 0
    val label: String get() = "P${index + 1}"

    fun hasDay(d: Int) = days and (1 shl d) != 0

    fun hoursLabel() = if (start == EMPTY || stop == EMPTY) "—" else "${time(start)} – ${time(stop)}"

    fun daysLabel(): String = when (days and 0x7F) {
        0 -> tr(R.string.no_days)
        0x7F -> tr(R.string.every_day)
        0x1F -> tr(R.string.weekdays)
        0x60 -> tr(R.string.weekend_l)
        else -> (0..6).filter { hasDay(it) }.joinToString(" ") { DAY_SHORT[it] }
    }

    /** Écritures pour enregistrer ce programme (offset, masque, valeur brute). */
    fun writes(): List<Triple<Int, Int, Int>> = buildList {
        add(Triple(base, 255, if (enabled) 1 else 0))
        add(Triple(base + 1, 255, start))
        add(Triple(base + 2, 255, stop))
        add(Triple(base + 3, 255, temp))
        add(Triple(base + 4, 255, power))
        for (d in 0..6) add(Triple(base + 7, 1 shl d, if (hasDay(d)) 1 shl d else 0))
    }

    fun cleared() = copy(enabled = false, start = EMPTY, stop = EMPTY, days = 0, temp = 20, power = 3)

    companion object {
        const val EMPTY = 144
        /** Offset du registre « actif » de chaque programme ; -1 = programme absent sur ce poêle. */
        val BASES = intArrayOf(32828, 32848, 32856, 32864, 32872, 32880)
        /** Noms des jours dans la langue du téléphone (lundi = 0). */
        val DAY_SHORT: List<String> get() = DayOfWeek.entries.map {
            it.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()).trimEnd('.')
                .replaceFirstChar { c -> c.uppercase() }
        }
        val DAY_LETTER: List<String> get() = DayOfWeek.entries.map {
            it.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()).uppercase()
        }

        fun time(slot: Int): String = "%d:%02d".format(slot * 10 / 60, slot * 10 % 60)

        fun parse(v: Map<Int, Int>): List<Program> = BASES.withIndex().filter { it.value >= 0 }.map { (i, b) ->
            fun r(o: Int, def: Int) = v[b + o]?.and(0xFF) ?: def
            Program(
                index = i,
                enabled = r(0, 0) == 1,
                start = r(1, EMPTY),
                stop = r(2, EMPTY),
                temp = r(3, 20).coerceIn(7, 30),
                power = r(4, 3).coerceIn(1, 4),
                days = r(7, 0) and 0x7F,
            )
        }

        /** Prochain allumage programmé : (programme, moment). */
        fun next(programs: List<Program>, now: LocalDateTime = LocalDateTime.now()): Pair<Program, LocalDateTime>? {
            val nowSlot = (now.hour * 60 + now.minute) / 10
            var best: Pair<Program, LocalDateTime>? = null
            for (p in programs) {
                if (!p.enabled || p.isEmpty) continue
                for (offset in 0..7) {
                    val date = now.toLocalDate().plusDays(offset.toLong())
                    val d = date.dayOfWeek.value - 1 // lundi = 0
                    if (!p.hasDay(d)) continue
                    if (offset == 0 && p.start <= nowSlot) continue
                    val at = date.atTime(p.start * 10 / 60, p.start * 10 % 60)
                    if (best == null || at < best.second) best = p to at
                    break
                }
            }
            return best
        }

        /** Programme en cours en ce moment, s'il y en a un. */
        fun running(programs: List<Program>, now: LocalDateTime = LocalDateTime.now()): Program? {
            val slot = (now.hour * 60 + now.minute) / 10
            val d = now.dayOfWeek.value - 1
            return programs.firstOrNull { it.enabled && !it.isEmpty && it.hasDay(d) && slot in it.start until it.stop }
        }

        fun dayName(d: DayOfWeek): String =
            d.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
    }
}
