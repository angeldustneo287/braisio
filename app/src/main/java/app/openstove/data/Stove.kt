package app.openstove.data

import app.openstove.R
import app.openstove.tr

/**
 * Offsets des registres du poêle (cartes Micronova).
 *
 * Valeurs par défaut : Piazzetta P122 T TOP (carte W005). Dès la première connexion, l'appli lit la
 * carte des registres que le serveur fournit pour CE poêle (deviceGetRegistersMap) et remplace chaque
 * offset par celui de la clé correspondante ([KEYS]). Une fonction absente de la carte passe à -1 :
 * elle n'est ni lue ni écrite, et l'écran correspondant est masqué.
 */
object Reg {
    var STATUS = 33            // état, voir Stove.statusLabel
    var ALARM = 51             // code d'alarme
    var ROOM_TEMP = 1          // ÷ 2
    var ROOM_TEMP_REMOTE = 143 // télécommande Palm, ÷ 2
    var FLUE_TEMP = 2          // + 30
    var SETPOINT = 32893       // consigne 7..30 (= gaine droite)
    var SETPOINT_LEFT = 33025  // gaine gauche 7..30
    var DUCT_LEFT_ENABLED = 33024 // bit 1 : sortie gauche installée
    var MULTICOMFORT = 33024   // Multicomfort (ventilation de l'air canalisé) : 0 = OFF, 1 = ON
    var MULTICOMFORT_ENABLED = 32965 // bit 1 : fonction présente sur ce poêle
    var POWER_SET = 32895      // puissance demandée 1..4
    var POWER_REAL = 52        // puissance réelle
    var ON_OFF = 232           // écrire 85 = allumer, 170 = éteindre
    var FLAGS_57 = 57          // bit 32 = granulés vides, bit 128 = réserve
    var PELLET_OK = 32966      // 1 = niveau OK
    var HOURS_TOTAL = 33002
    var HOURS_SERVICE = 32999
    var SERVICE_THRESHOLD = 33034 // (x × 10) + 250
    var CLOCK_WEEKDAY = 33016  // 1 = lundi … 7 = dimanche
    var CLOCK_HOUR = 33017     // heures, minutes, jour, mois, année-2000 : en BCD (0x21 = 21)
    var CLOCK_MINUTE = 33018
    var CLOCK_DAY = 33019
    var CLOCK_MONTH = 33020
    var CLOCK_YEAR = 33021
    var AUGER_STATE = 32998    // chargement vis : 255 = prêt / brasier vide, 1 = chargé, brasier à vider
    var AUGER_LEFT = 142       // temps restant du chargement (×4 s) ; écrire la durée pour lancer
    var AUGER_TIMER = 32796    // durée d'un chargement (×4 s), réglée par le poêle
    var ENERGY_STOP = 32912    // Energy saving stop : 0 = OFF, 1..3 = consigne +1..+3 °C
    var ENERGY_START = 32913   // Energy saving start : 0 = OFF, 1..3 = consigne −1..−3 °C

    const val ON = 85
    const val OFF = 170
    const val ABSENT = -1

    /** Clé de la carte Micronova → setter de l'offset ; `core` = gardé par défaut si la clé manque. */
    private class Key(val key: String, val core: Boolean, val set: (Int) -> Unit)

    private val KEYS = listOf(
        Key("status_get", true) { STATUS = it },
        Key("alarms_get", true) { ALARM = it },
        Key("temp_air_get", true) { ROOM_TEMP = it },
        Key("temp_air_palm_get", false) { ROOM_TEMP_REMOTE = it },
        Key("temp_gas_flue_get", true) { FLUE_TEMP = it },
        Key("temp_air_set", true) { SETPOINT = it },
        Key("canalization_sx_set", false) { SETPOINT_LEFT = it },
        Key("canalization_sx_enable", false) { DUCT_LEFT_ENABLED = it },
        Key("canalization_1_temp_air_set", false) { MULTICOMFORT = it },
        Key("canalization_1_temp_air_enable", false) { MULTICOMFORT_ENABLED = it },
        Key("power_set", true) { POWER_SET = it },
        Key("real_power_get", true) { POWER_REAL = it },
        Key("status_managed_get", true) { ON_OFF = it },
        Key("ris_pellet_empty_get", false) { FLAGS_57 = it },
        Key("ris_pellet_ok_get", false) { PELLET_OK = it },
        Key("ore_lavoro_tot_get", false) { HOURS_TOTAL = it },
        Key("ore_service_get", false) { HOURS_SERVICE = it },
        Key("ore_service_soglia_get", false) { SERVICE_THRESHOLD = it },
        Key("calendar_day_week_set", false) { CLOCK_WEEKDAY = it },
        Key("clock_hour_set", false) { CLOCK_HOUR = it },
        Key("clock_minute_set", false) { CLOCK_MINUTE = it },
        Key("calendar_day_set", false) { CLOCK_DAY = it },
        Key("calendar_month_set", false) { CLOCK_MONTH = it },
        Key("calendar_year_set", false) { CLOCK_YEAR = it },
        Key("coclea_load_get", false) { AUGER_STATE = it },
        Key("coclea_load_set", false) { AUGER_LEFT = it },
        Key("coclea_timer_get", false) { AUGER_TIMER = it },
        Key("es_air_stop_set", false) { ENERGY_STOP = it },
        Key("es_air_start_set", false) { ENERGY_START = it },
    ) + (0 until 6).map { i -> Key("chrono_p${i + 1}_enable_set", false) { Program.BASES[i] = it } }

    /** Applique une carte clé → offset (celle du serveur pour ce poêle). */
    fun apply(map: Map<String, Int>) {
        if (map.isEmpty()) return
        for (k in KEYS) map[k.key]?.let(k.set) ?: run { if (!k.core) k.set(ABSENT) }
    }

    /** Charge la carte enregistrée lors d'une connexion précédente. */
    fun load(ctx: android.content.Context) = apply(RegisterMap.offsets(ctx))
}

/**
 * Carte des registres fournie par le serveur, gardée sur le téléphone (clé → offset, masque, formule).
 * Rechargée à chaque connexion et au plus une fois par semaine ; sert aussi au rapport technique.
 */
object RegisterMap {
    @kotlinx.serialization.Serializable
    data class Entry(val key: String, val offset: Int, val mask: Int, val formula: String, val min: Int, val max: Int)

    private const val MAX_AGE_MS = 7 * 86_400_000L
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private fun prefs(ctx: android.content.Context) =
        ctx.getSharedPreferences("registers", android.content.Context.MODE_PRIVATE)

    fun entries(ctx: android.content.Context): List<Entry> =
        prefs(ctx).getString("map", null)?.let {
            runCatching { json.decodeFromString<List<Entry>>(it) }.getOrNull()
        }.orEmpty()

    /** Poêle auquel appartient la carte enregistrée. */
    fun device(ctx: android.content.Context): String? = prefs(ctx).getString("device", null)

    fun offsets(ctx: android.content.Context): Map<String, Int> = entries(ctx).associate { it.key to it.offset }

    /** Télécharge la carte de [dev] si elle manque ou date de plus d'une semaine. Échec silencieux : on garde l'ancienne. */
    suspend fun refresh(ctx: android.content.Context, dev: DeviceIdent, force: Boolean = false) {
        val p = prefs(ctx)
        val fresh = p.getString("device", null) == dev.idDevice &&
            System.currentTimeMillis() - p.getLong("at", 0L) < MAX_AGE_MS
        if (fresh && !force) return
        val list = runCatching { Bridge.registersMap(dev) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return
        p.edit().putString("map", json.encodeToString(list)).putString("device", dev.idDevice)
            .putLong("at", System.currentTimeMillis()).apply()
        Reg.apply(list.associate { it.key to it.offset })
    }

    fun clear(ctx: android.content.Context) = prefs(ctx).edit().clear().apply()
}

enum class Power { OFF, ON, BUSY }

/** Écritures pour régler l'horloge du poêle sur [t] (valeurs BCD, comme l'appli officielle). */
fun clockWrites(t: java.time.LocalDateTime): List<Triple<Int, Int, Int>> {
    if (Reg.CLOCK_HOUR < 0 || Reg.CLOCK_MINUTE < 0) return emptyList()
    fun bcd(n: Int) = (n / 10) * 16 + n % 10
    return listOf(
        Triple(Reg.CLOCK_HOUR, 255, bcd(t.hour)),
        Triple(Reg.CLOCK_MINUTE, 255, bcd(t.minute)),
        Triple(Reg.CLOCK_DAY, 255, bcd(t.dayOfMonth)),
        Triple(Reg.CLOCK_MONTH, 255, bcd(t.monthValue)),
        Triple(Reg.CLOCK_YEAR, 255, bcd(t.year - 2000)),
        Triple(Reg.CLOCK_WEEKDAY, 255, t.dayOfWeek.value),
    )
}

enum class Pellets { OK, RESERVE, EMPTY, UNKNOWN }

data class Stove(
    val status: Int,
    val roomTemp: Double,
    val setpoint: Int,
    val setpointLeft: Int?,
    val power: Int,
    val realPower: Int,
    val flueTemp: Int,
    val alarm: Int,
    val pellets: Pellets,
    val hoursTotal: Int?,
    val hoursService: Int?,
    val serviceThreshold: Int?,
    val energyStop: Int? = null,
    val augerState: Int? = null,
    val augerLeft: Int = 0,
    val augerTimer: Int = 0,
    val clock: java.time.LocalDateTime? = null,
    val energyStart: Int? = null,
    val programs: List<Program> = emptyList(),
    /** Température mesurée par la télécommande ; peut être ancienne si le poêle ne la capte plus. */
    val remoteTemp: Double? = null,
    /** Indicateurs bruts du capteur de granulés (-1 = absent sur ce modèle) : octet 57, registre « OK ». */
    val pelletFlags: Int = -1,
    val pelletOk: Int = -1,
    /** Multicomfort : ventilation activée ou non ; null = fonction absente de ce poêle. */
    val multicomfort: Boolean? = null,
) {
    /**
     * Le poêle ne lit plus la température de la pièce : il envoie 0 (télécommande hors de portée,
     * piles vides, sonde débranchée) ou 255. Aucune alarme n'est levée dans ce cas.
     */
    /** Le capteur dit clairement qu'il reste des granulés (bit 16) ; faux si on ne sait pas. */
    val hasPellets: Boolean get() = pelletFlags >= 0 && pelletFlags and 16 != 0 && pellets == Pellets.OK
    val probeLost: Boolean get() = !validRoom(roomTemp)

    /** Température à afficher : celle du poêle, sinon la dernière de la télécommande, sinon null. */
    val shownTemp: Double? get() = if (probeLost) remoteTemp else roomTemp

    /** [shownTemp] en texte court pour le widget et la tuile ; « ? » si la sonde est perdue. */
    val shownTempLabel: String
        get() = (shownTemp?.let { "%.1f°".format(java.util.Locale.getDefault(), it) } ?: "—") +
            if (probeLost && shownTemp != null) " ?" else ""

    val statusLabel: String get() = STATUS_KEYS[status]?.let { tr(it) } ?: tr(R.string.st_unknown, status)

    /** Phrase courte et humaine pour l'en-tête. */
    val headline: String
        get() = when (status) {
            0 -> tr(R.string.st_off)
            1 -> tr(R.string.st_check)
            2, 3 -> tr(R.string.st_igniting)
            4 -> tr(R.string.st_heating)
            5 -> tr(R.string.st_cleaning)
            6 -> tr(R.string.st_stopping)
            7 -> tr(R.string.st_standby)
            8, 9 -> tr(R.string.st_alarm, alarmLabel ?: "").trim()
            else -> statusLabel
        }

    val powerState: Power
        get() = when (status) {
            0 -> Power.OFF
            1, 2, 3, 4, 5, 7 -> Power.ON
            else -> Power.BUSY
        }

    val isHeating: Boolean get() = status in 2..5

    /** Chargement de la vis en cours (secondes restantes > 0). */
    val augerLoading: Boolean get() = augerLeft > 0

    /** Chargement terminé : il faut vider le brasier avant de rallumer. */
    val brazierToEmpty: Boolean get() = augerState == 1 && !augerLoading

    /** Chargement possible : poêle éteint, fonction présente. */
    val augerAvailable: Boolean get() = status == 0 && augerTimer > 0 && augerState != null

    val hasAlarm: Boolean get() = status == 8 || status == 9

    val alarmLabel: String? get() = if (alarm == 0) null else ALARMS[alarm] ?: tr(R.string.code, alarm)

    companion object {
        /** 0 et 127,5 (255 ÷ 2) ne sont pas des mesures : c'est ce qu'envoie une sonde absente. */
        fun validRoom(t: Double): Boolean = t > 0.0 && t < 127.5

        private val STATUS_KEYS = mapOf(
            0 to R.string.sl_0, 1 to R.string.sl_1, 2 to R.string.sl_2, 3 to R.string.sl_3, 4 to R.string.sl_4,
            5 to R.string.sl_5, 6 to R.string.sl_6, 7 to R.string.sl_7, 8 to R.string.sl_8, 9 to R.string.sl_9,
        )
        private val ALARMS = mapOf(
            1 to "E8", 2 to "E4", 4 to "E9", 8 to "E7", 16 to "E3", 32 to "E1", 48 to "E6",
            64 to "E2", 72 to "E14", 129 to "E12", 132 to "E19", 136 to "E13",
        )

        fun from(v: Map<Int, Int>): Stove {
            fun b(o: Int) = (v[o] ?: 0) and 0xFF
            val flags = b(Reg.FLAGS_57)
            val pellets = when {
                // D'abord le capteur : l'autre registre reste à 1 même réservoir vide (vérifié sur 3 pannes d'un P122)
                flags and 32 != 0 -> Pellets.EMPTY
                flags and 128 != 0 -> Pellets.RESERVE
                v[Reg.PELLET_OK] == 1 -> Pellets.OK
                v.containsKey(Reg.PELLET_OK) -> Pellets.RESERVE
                else -> Pellets.UNKNOWN
            }
            return Stove(
                status = b(Reg.STATUS),
                roomTemp = b(Reg.ROOM_TEMP) / 2.0,
                setpoint = b(Reg.SETPOINT),
                setpointLeft = v[Reg.SETPOINT_LEFT]?.and(0xFF)
                    ?.takeIf { (v[Reg.DUCT_LEFT_ENABLED] ?: 0) and 1 == 1 && it in 7..30 },
                power = b(Reg.POWER_SET),
                realPower = b(Reg.POWER_REAL),
                flueTemp = b(Reg.FLUE_TEMP) + 30,
                alarm = b(Reg.ALARM),
                pellets = pellets,
                hoursTotal = v[Reg.HOURS_TOTAL],
                hoursService = v[Reg.HOURS_SERVICE],
                serviceThreshold = v[Reg.SERVICE_THRESHOLD]?.let { (it and 0xFFFF) * 10 + 250 },
                programs = Program.parse(v),
                pelletFlags = v[Reg.FLAGS_57]?.and(0xFF) ?: -1,
                pelletOk = v[Reg.PELLET_OK] ?: -1,
                multicomfort = v[Reg.MULTICOMFORT]?.and(0xFF)?.takeIf { it in 0..1 && (v[Reg.MULTICOMFORT_ENABLED] ?: 0) and 1 == 1 }?.let { it == 1 },
                clock = runCatching {
                    fun bcd(o: Int) = (v[o] ?: -1).let { x -> if (x < 0) error("absent") else (x and 0xF0 shr 4) * 10 + (x and 0x0F) }
                    java.time.LocalDateTime.of(2000 + bcd(Reg.CLOCK_YEAR), bcd(Reg.CLOCK_MONTH), bcd(Reg.CLOCK_DAY),
                        bcd(Reg.CLOCK_HOUR), bcd(Reg.CLOCK_MINUTE))
                }.getOrNull(),
                augerState = v[Reg.AUGER_STATE]?.and(0xFF),
                augerLeft = (v[Reg.AUGER_LEFT] ?: 0) and 0xFF,
                augerTimer = (v[Reg.AUGER_TIMER] ?: 0) and 0xFF,
                energyStop = v[Reg.ENERGY_STOP]?.and(0xFF)?.takeIf { it in 0..3 },
                energyStart = v[Reg.ENERGY_START]?.and(0xFF)?.takeIf { it in 0..3 },
                remoteTemp = v[Reg.ROOM_TEMP_REMOTE]?.and(0xFF)?.div(2.0)?.takeIf(::validRoom),
            )
        }
    }
}
