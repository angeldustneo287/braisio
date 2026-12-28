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
    internal fun lines(id: Int) = tr(id).split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    internal fun info(code: String, title: Int, what: Int, stops: Boolean, you: Int, tech: Int) =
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

/**
 * Codes A01 à A09 de Cadel, d'après ses notices officielles (tableau « Alarm alerts » de la notice
 * Sweet3 / Perla3 / Cristal3 7 ; A06 : notices Grace et Spark). Valables pour Cadel seulement : le même
 * code peut avoir un autre sens ailleurs. D'autres poêles Cadel affichent « AL 1 », « AL 2 »… avec une
 * AUTRE numérotation (AL 5 = échec d'allumage) : on ne convertit jamais l'une dans l'autre.
 */
object CadelAlarms {
    private const val CUSTOMER = "746318"
    fun covers(b: Brand?) = b?.customerCode == CUSTOMER

    val all: List<AlarmInfo>
        get() = listOf(
            Alarms.info("A01", R.string.alarm_e9_title, R.string.ca_a01_what, true, R.string.ca_a01_you, R.string.ca_a01_tech),
            Alarms.info("A02", R.string.ca_a02_title, R.string.ca_a02_what, true, R.string.ca_a02_you, R.string.ca_persist),
            Alarms.info("A03", R.string.ca_a03_title, R.string.ca_a03_what, true, R.string.ca_a03_you, R.string.ca_a03_tech),
            Alarms.info("A04", R.string.alarm_e4_title, R.string.ca_a04_what, true, R.string.ca_a04_you, R.string.ca_persist),
            Alarms.info("A05", R.string.alarm_e1_title, R.string.ca_a05_what, true, R.string.ca_a05_you, R.string.ca_a05_tech),
            Alarms.info("A06", R.string.ca_a06_title, R.string.ca_a06_what, true, R.string.ca_a06_you, R.string.ca_persist),
            Alarms.info("A08", R.string.alarm_e12_title, R.string.ca_a08_what, true, R.string.ca_none, R.string.ca_persist),
            Alarms.info("A09", R.string.alarm_e8_title, R.string.ca_a09_what, true, R.string.ca_none, R.string.ca_persist),
        )

    fun info(b: Brand?, code: String?): AlarmInfo? =
        if (code == null || !covers(b)) null else all.firstOrNull { it.code == code }

    val HOW_TO_CLEAR: String get() = tr(R.string.ca_clear)
}
