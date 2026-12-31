package app.openstove.data

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Un ordre au poêle : (registre, masque, valeur brute). */
typealias Order = Triple<Int, Int, Int>

/** Chemin vers le poêle : internet ([Bridge]) ou Bluetooth ([BtLink]). Les écrans sont les mêmes. */
interface StoveLink {
    suspend fun read(dev: DeviceIdent): Map<Int, Int>
    suspend fun writeMany(dev: DeviceIdent, all: List<Order>)
    suspend fun write(dev: DeviceIdent, offset: Int, value: Int) = writeMany(dev, listOf(Triple(offset, 255, value)))
}

interface BtSession : NavelLink {
    val connected: Boolean
    suspend fun close()
}

/**
 * Ce qui a le droit de partir en Bluetooth, vérifié sur une lecture du poêle juste avant l'envoi.
 * Tout ce qui n'est pas prévu ici est refusé : autre registre, valeur hors limites, alarme, état inconnu.
 */
object BtGuard {
    private val RUNNING = setOf(1, 2, 3, 4, 5, 7)

    /** Allumage, arrêt et chargement de la vis demandent une lecture toute fraîche. */
    fun sensitive(all: List<Order>) = all.any { it.first == Reg.ON_OFF || it.first == Reg.AUGER_LEFT || it.first == Reg.AUGER_STATE }

    /** null = permis ; sinon la raison, en anglais, pour le rapport. */
    fun problem(all: List<Order>, v: Map<Int, Int>): String? {
        val status = v[Reg.STATUS]?.and(0xFF)
        if (status == null || status !in 0..7) return "state $status"
        if (v[Reg.ALARM]?.and(0xFF) != 0) return "alarm"
        return all.firstOrNull { !allowed(it, status, v) }?.let { "order ${it.first} not allowed now" }
    }

    private fun allowed(o: Order, status: Int, v: Map<Int, Int>): Boolean {
        val (offset, mask, value) = o
        if (offset <= 0) return false
        val base = Program.BASES.firstOrNull { it > 0 && offset in it..it + 7 }
        if (base != null && offset == base + 7) return mask in DAYS && (value == 0 || value == mask)
        if (mask != 255) return false
        return when (offset) {
            Reg.SETPOINT, Reg.SETPOINT_LEFT -> value in 7..30
            Reg.POWER_SET -> value in 1..4
            Reg.MULTICOMFORT -> value in 0..1
            Reg.ENERGY_STOP, Reg.ENERGY_START -> value in 0..3
            Reg.ON_OFF -> when (value) {
                Reg.ON -> status == 0 && Stove.from(v).let { !it.augerLoading && !it.brazierToEmpty }
                Reg.OFF -> status in RUNNING
                else -> false
            }
            // Vis : lancer seulement poêle éteint et pour la durée réglée par le poêle ; arrêter, toujours
            Reg.AUGER_LEFT -> value == 0 || status == 0 && value == v[Reg.AUGER_TIMER]?.and(0xFF)
            Reg.AUGER_STATE -> value == 1 || value == 255 || value == v[offset]?.and(0xFF)
            Reg.CLOCK_HOUR -> bcd(value) in 0..23
            Reg.CLOCK_MINUTE -> bcd(value) in 0..59
            Reg.CLOCK_DAY -> bcd(value) in 1..31
            Reg.CLOCK_MONTH -> bcd(value) in 1..12
            Reg.CLOCK_YEAR -> bcd(value) in 24..99
            Reg.CLOCK_WEEKDAY -> value in 1..7
            else -> when (if (base == null) -1 else offset - base) {
                0 -> value in 0..1
                1, 2 -> value in 0..Program.EMPTY
                3 -> value in 7..30
                4 -> value in 1..4
                else -> false
            }
        }
    }

    private val DAYS = (0..6).map { 1 shl it }
    private fun bcd(x: Int) = if (x and 0x0F > 9 || x !in 0..0x99) -1 else (x shr 4) * 10 + (x and 0x0F)

    /** La lecture [v] montre-t-elle que l'ordre a été pris ? L'horloge avance toute seule : non vérifiée. */
    fun done(all: List<Order>, v: Map<Int, Int>): Boolean {
        val loading = all.any { it.first == Reg.AUGER_LEFT && it.third > 0 }
        return all.all { (offset, mask, value) ->
            val now = v[offset]?.and(mask)
            when (offset) {
                Reg.ON_OFF -> v[Reg.STATUS]?.and(0xFF)?.let { if (value == Reg.ON) it in RUNNING else it !in RUNNING } == true
                Reg.AUGER_LEFT -> if (value > 0) now != null && now > 0 else now == 0
                Reg.AUGER_STATE -> loading || now == value
                Reg.CLOCK_HOUR, Reg.CLOCK_MINUTE, Reg.CLOCK_DAY, Reg.CLOCK_MONTH, Reg.CLOCK_YEAR, Reg.CLOCK_WEEKDAY -> true
                else -> now == value
            }
        }
    }
}

/** Une connexion Bluetooth au module du poêle, ouverte au besoin et refaite si elle tombe. */
open class BtConn(
    protected val s: BtStove,
    private val appId: String,
    protected val pauseMs: Long,
    private val connecting: (Boolean) -> Unit,
    private val open: suspend () -> BtSession,
) {
    private var session: BtSession? = null
    private var navel: Navel? = null

    protected suspend fun talk(): Navel {
        navel?.let { if (session?.connected == true) return it }
        close()
        connecting(true)
        return try {
            val n = open().also { session = it }
            Navel(n, appId, s).also { it.identify(); navel = it }
        } catch (e: BtException) { close(); throw e } finally { connecting(false) }
    }

    suspend fun close() {
        navel = null
        session?.close(); session = null
    }

    open suspend fun values(): Map<Int, Int> = try {
        talk().values()
    } catch (e: kotlinx.coroutines.CancellationException) {
        // Lecture abandonnée au milieu d'une réponse : cette connexion ne doit plus servir
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { close() }
        throw e
    } catch (e: BtException) {
        // Une lecture ne change rien : on peut la refaire une fois avec une connexion neuve
        close()
        if (e.kind != BtException.Kind.LINK && e.kind != BtException.Kind.ANSWER) throw e
        delay(pauseMs)
        try { talk().values() } catch (e: BtException) { close(); throw e }
    }
}

/**
 * Le poêle piloté en Bluetooth, sans internet. La connexion reste ouverte tant que l'écran est affiché.
 * Les appels ne doivent pas se chevaucher (l'écran les met à la file).
 */
class BtLink(
    s: BtStove,
    appId: String,
    /** Poêle auquel appartient la carte des registres en mémoire. */
    private val mapOwner: () -> String?,
    pauseMs: Long = 1_500,
    private val onSwitchOff: () -> Unit = {},
    connecting: (Boolean) -> Unit = {},
    open: suspend () -> BtSession,
) : BtConn(s, appId, pauseMs, connecting, open), StoveLink {
    val device = DeviceIdent(s.idProduct, s.idDevice, s.serial, s.name)

    private var last: Map<Int, Int>? = null
    private var lastAt = 0L
    /** Lecture de contrôle faite après un ordre : sert à l'écran sans relire une fois de plus. */
    private var checked: Map<Int, Int>? = null

    override suspend fun values() = super.values().also { last = it; lastAt = System.currentTimeMillis() }

    override suspend fun read(dev: DeviceIdent): Map<Int, Int> {
        checked?.let { checked = null; if (System.currentTimeMillis() - lastAt < 5_000) return it }
        return values()
    }

    /** Vérifie, envoie UNE seule fois, puis relit jusqu'à voir le changement. Jamais renvoyé tout seul. */
    override suspend fun writeMany(dev: DeviceIdent, all: List<Order>) {
        val orders = all.filter { it.first >= 0 } // registres absents de ce modèle
        if (orders.isEmpty()) return
        checked = null
        if (dev.idDevice != s.idDevice || mapOwner() != s.idDevice) throw BtException(BtException.Kind.NOT_SENT, "register map of another stove")
        val fresh = last?.takeIf { !BtGuard.sensitive(orders) && System.currentTimeMillis() - lastAt < 45_000 }
        BtGuard.problem(orders, fresh ?: values())?.let { throw BtException(BtException.Kind.NOT_SENT, it) }
        val n = talk()
        val switch = orders.firstOrNull { it.first == Reg.ON_OFF }
        val doubt = if (switch == null) BtException.Kind.NOT_CONFIRMED else BtException.Kind.SWITCH_NOT_CONFIRMED
        if (switch?.third == Reg.OFF) onSwitchOff()
        last = null
        try {
            // Un message commencé part en entier, même si l'écran est quitté
            withContext(NonCancellable) { n.write(orders) }
            repeat(if (switch == null) 3 else 6) {
                val v = values()
                if (BtGuard.done(orders, v)) { checked = v; return }
                delay(pauseMs)
            }
        } catch (e: BtException) {
            close()
            throw BtException(doubt, "${e.kind} ${e.detail}")
        }
        throw BtException(doubt, "no change seen")
    }
}
