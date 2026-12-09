package app.openstove.data

/**
 * Avertissements de sécurité, d'après la notice Piazzetta « Instructions de fonctionnement »
 * (DT2004540_H072436FR0_02, §11). « Toi » = ce que l'utilisateur peut vérifier lui-même ;
 * « Technicien » = opérations réservées au centre d'assistance (C.A.T.).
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
    private const val BRASERO = "Nettoie le brasier : il ne doit pas être bouché par des granulés ou des résidus"
    private const val TANK = "Vérifie le réservoir : s'il est vide, remplis-le"
    private const val PELLETS = "Vérifie tes granulés : type, taille et qualité conformes"
    private const val BOARD = "Carte électronique défectueuse"

    val all = listOf(
        AlarmInfo(
            "E1", "Pressostat déclenché",
            "Le poêle détecte un manque de tirage (dépression insuffisante dans le foyer). " +
                "Il coupe l'arrivée de granulés et s'éteint.",
            true,
            listOf(BRASERO, "Vérifie que la porte du foyer et le tiroir à cendres sont bien fermés"),
            listOf("Conduit de fumée bouché ou trop long", "Joints de porte ou du conduit abîmés",
                "Tuyau du capteur de dépression bouché ou cassé", "Extracteur de fumées défectueux",
                "Moteur de la vis à granulés en panne", BOARD),
        ),
        AlarmInfo(
            "E2", "Anomalie du pressostat à l'allumage",
            "Le capteur de dépression a donné une valeur anormale au moment de l'allumage. " +
                "Le poêle s'éteint.",
            true,
            listOf("Peut arriver par grand vent ou tirage de cheminée excessif : réessaie plus tard"),
            listOf("Pressostat défectueux", "Tirage du conduit à contrôler",
                "Moteur de la vis à granulés en panne"),
        ),
        AlarmInfo(
            "E3", "Surchauffe du réservoir à granulés",
            "La température du réservoir a dépassé le seuil de sécurité : le thermostat a coupé " +
                "l'arrivée de granulés et le poêle s'éteint.",
            true,
            listOf(PELLETS,
                "Si le poêle a un thermostat à réarmement manuel, il faut le réarmer (voir la notice, " +
                    "« Dispositifs de sécurité »)"),
            listOf("Conduit de fumée bouché", "Mauvaise ventilation autour du poêle (distances, aération)",
                "Thermostat défectueux ou mal branché", BOARD),
        ),
        AlarmInfo(
            "E4", "Fumées trop chaudes",
            "La sonde des fumées a dépassé la limite de sécurité. Le poêle coupe les granulés et s'éteint.",
            true,
            listOf(PELLETS),
            listOf("Conduit de fumée bouché", "Mauvaise ventilation ou évacuation trop longue",
                "Sonde des fumées défectueuse ou mal branchée", "Paramétrage erroné", BOARD),
        ),
        AlarmInfo(
            "E6", "Problème de vis à granulés",
            "Une anomalie de la vis sans fin (cochlée) a été détectée pendant le chargement continu " +
                "des granulés. Le poêle s'éteint.",
            true,
            emptyList(),
            listOf("Vis de chargement à contrôler", "Paramétrage erroné", BOARD),
        ),
        AlarmInfo(
            "E7", "Flamme éteinte (fumées trop froides)",
            "La température des fumées est descendue sous le minimum de fonctionnement : " +
                "le feu s'est éteint en cours de route. C'est presque toujours un manque de granulés.",
            true,
            listOf(TANK, PELLETS, BRASERO),
            listOf(BOARD),
        ),
        AlarmInfo(
            "E8", "Sonde des fumées en défaut",
            "La sonde qui mesure la température des fumées ne répond plus correctement.",
            true,
            emptyList(),
            listOf("Sonde des fumées défectueuse, débranchée ou mal branchée", BOARD),
        ),
        AlarmInfo(
            "E9", "Échec d'allumage",
            "Pendant l'allumage, le poêle n'a pas atteint la température voulue dans le temps prévu.",
            true,
            listOf(TANK, PELLETS,
                "Si le réservoir était vide, la vis ne s'est peut-être pas remplie entièrement : " +
                    "lance un « chargement vis » depuis le poêle",
                BRASERO),
            listOf("Bougie d'allumage défectueuse ou débranchée", BOARD),
        ),
        AlarmInfo(
            "E10", "Sonde de température ambiante en défaut",
            "La température de la pièce n'est plus lue. Le poêle ne s'arrête pas : il continue à " +
                "la puissance choisie, mais ne tient plus compte de ta consigne.",
            false,
            listOf("Vérifie que la sonde d'ambiance est bien branchée à l'arrière du poêle"),
            listOf("Sonde d'ambiance défectueuse", BOARD),
        ),
        AlarmInfo(
            "E12", "Extracteur de fumées en défaut",
            "Un dysfonctionnement de l'extracteur des fumées a été détecté. Le poêle s'éteint.",
            true,
            emptyList(),
            listOf("Capteur de vitesse (encodeur) défectueux ou débranché", "Fusibles de protection", BOARD),
        ),
        AlarmInfo(
            "E13", "Couvercle du réservoir resté ouvert",
            "Le couvercle du réservoir est resté ouvert plus d'une minute pendant le fonctionnement " +
                "ou le remplissage. Le poêle s'éteint.",
            true,
            listOf("Remplis le réservoir si besoin, puis referme bien le couvercle"),
            listOf("Capteur du couvercle défectueux ou mal branché", BOARD),
        ),
        AlarmInfo(
            "E14", "Température d'allumage non atteinte",
            "Le poêle n'a pas atteint la température d'allumage dans le temps prévu.",
            true,
            listOf(TANK, PELLETS, BRASERO),
            listOf(BOARD),
        ),
        AlarmInfo(
            "E19", "Sécurité externe déclenchée",
            "Une sécurité externe branchée sur le contact N.PEL / PELLET s'est déclenchée. " +
                "Le poêle s'éteint.",
            true,
            emptyList(),
            listOf("Intervention du technicien nécessaire"),
        ),
    )

    private val byCode = all.associateBy { it.code }

    fun info(code: String?): AlarmInfo? = code?.let { byCode[it] }

    /** Pour arrêter le bip : appuyer sur ON/OFF sur le poêle, une fois la cause identifiée. */
    const val HOW_TO_CLEAR =
        "Une fois la cause trouvée et corrigée, appuie sur ON/OFF sur le poêle : " +
            "le bip s'arrête et l'alarme est acquittée. Tu pourras ensuite le rallumer."
}
