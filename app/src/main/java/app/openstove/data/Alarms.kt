package app.openstove.data

import app.openstove.R
import app.openstove.tr

/**
 * Avertissements de sécurité, d'après la notice Piazzetta « Instructions de fonctionnement »
 * (§11). `you` = ce que l'utilisateur peut vérifier lui-même ; `tech` = réservé au technicien.
 * Textes traduits dans res/values-xx/strings.xml (listes : un élément par ligne).
 */
data class AlarmInfo(
    val code: String,
    val title: String,
    val what: String,
    val stops: Boolean,
    val you: List<String>,
    val tech: List<String>,
)

object Alarms {
    private fun lines(id: Int) = tr(id).split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun info(code: String, title: Int, what: Int, stops: Boolean, you: Int, tech: Int) =
        AlarmInfo(code, tr(title), tr(what), stops, lines(you), lines(tech))

    /** Relu à chaque appel : suit la langue du téléphone. */
    val all: List<AlarmInfo>
        get() = listOf(
        info("E1", R.string.alarm_e1_title, R.string.alarm_e1_what, true, R.string.alarm_e1_you, R.string.alarm_e1_tech),
        info("E2", R.string.alarm_e2_title, R.string.alarm_e2_what, true, R.string.alarm_e2_you, R.string.alarm_e2_tech),
        info("E3", R.string.alarm_e3_title, R.string.alarm_e3_what, true, R.string.alarm_e3_you, R.string.alarm_e3_tech),
        info("E4", R.string.alarm_e4_title, R.string.alarm_e4_what, true, R.string.alarm_e4_you, R.string.alarm_e4_tech),
        info("E6", R.string.alarm_e6_title, R.string.alarm_e6_what, true, R.string.alarm_e6_you, R.string.alarm_e6_tech),
        info("E7", R.string.alarm_e7_title, R.string.alarm_e7_what, true, R.string.alarm_e7_you, R.string.alarm_e7_tech),
        info("E8", R.string.alarm_e8_title, R.string.alarm_e8_what, true, R.string.alarm_e8_you, R.string.alarm_e8_tech),
        info("E9", R.string.alarm_e9_title, R.string.alarm_e9_what, true, R.string.alarm_e9_you, R.string.alarm_e9_tech),
        info("E10", R.string.alarm_e10_title, R.string.alarm_e10_what, false, R.string.alarm_e10_you, R.string.alarm_e10_tech),
        info("E12", R.string.alarm_e12_title, R.string.alarm_e12_what, true, R.string.alarm_e12_you, R.string.alarm_e12_tech),
        info("E13", R.string.alarm_e13_title, R.string.alarm_e13_what, true, R.string.alarm_e13_you, R.string.alarm_e13_tech),
        info("E14", R.string.alarm_e14_title, R.string.alarm_e14_what, true, R.string.alarm_e14_you, R.string.alarm_e14_tech),
        info("E19", R.string.alarm_e19_title, R.string.alarm_e19_what, true, R.string.alarm_e19_you, R.string.alarm_e19_tech),
        )

    fun info(code: String?): AlarmInfo? = code?.let { c -> all.firstOrNull { it.code == c } }

    /** Pour arrêter le bip : appuyer sur ON/OFF sur le poêle, une fois la cause identifiée. */
    val HOW_TO_CLEAR: String get() = tr(R.string.how_to_clear)
}
