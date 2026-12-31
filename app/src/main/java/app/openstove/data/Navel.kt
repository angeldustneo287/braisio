package app.openstove.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Le lien Bluetooth vu par le protocole : écrire ou lire un petit bloc d'octets. */
interface NavelLink {
    suspend fun write(bytes: ByteArray)
    suspend fun read(): ByteArray
}

/** Échec en Bluetooth ; [detail] = texte technique en anglais, sans donnée personnelle, pour le rapport. */
class BtException(val kind: Kind, val detail: String) : IOException("$kind $detail") {
    enum class Kind { OFF, NOT_FOUND, LINK, REFUSED, ANSWER, NO_INFO,
        /** Ordre impossible dans l'état actuel du poêle : rien n'a été envoyé. */
        NOT_SENT,
        /** Ordre envoyé (réglage, ou allumage/arrêt), mais rien ne prouve que le poêle l'a pris. */
        NOT_CONFIRMED, SWITCH_NOT_CONFIRMED }
}

data class BtReading(val raw: Map<Int, Int>, val module: String, val buffers: List<Int>)

/**
 * Module Wi-Fi/Bluetooth Micronova (« Navel »), parlé comme le fait l'appli officielle en mode Bluetooth.
 * Les seules demandes possibles sont celles de [Ask]. Rien ici ne sait changer la configuration du module.
 * Les ordres ([write]) passent toujours par [BtLink], qui vérifie ce qui est permis avant et après.
 */
class Navel(private val link: NavelLink, private val appId: String, private val s: BtStove) {
    private enum class Ask(val cmd: String) { IDENTITY("Identity"), BUFFERS("GetBufferId"), READ("GetBufferReading"),
        WRITE("RequestWriting") }

    suspend fun readAll(step: (String) -> Unit = {}): BtReading {
        val (module, buffers) = identify(step)
        return BtReading(values(), module, buffers)
    }

    /** À faire une fois par connexion. Donne le modèle du module et ses listes de valeurs. */
    suspend fun identify(step: (String) -> Unit = {}): Pair<String, List<Int>> {
        val who = ask(Ask.IDENTITY, buildJsonObject { put("Id", s.mac); put("Security", s.code) })
        val module = (who["Devices"] as? JsonArray)?.filterIsInstance<JsonObject>()
            ?.joinToString { "${it.text("Type")} rev ${it.text("Revision")}" }.orEmpty()
        step("identified ($module)")
        val buffers = ask(Ask.BUFFERS, JsonObject(emptyMap())).ints("Indexes")
        step("buffers $buffers")
        // L'appli officielle créerait la liste ; nous, on n'écrit rien dans le module.
        if (BUFFER !in buffers) throw BtException(BtException.Kind.ANSWER, "buffer $BUFFER missing")
        return module to buffers
    }

    suspend fun values(): Map<Int, Int> {
        val r = ask(Ask.READ, buildJsonObject {
            put("id_product", s.idProduct); put("id_device", s.idDevice)
            put("BufferId", BUFFER)
            s.serial?.let { put("registration_number", it) }
        })
        val items = r.ints("Items"); val values = r.ints("Values")
        if (items.isEmpty() || items.size != values.size) throw BtException(BtException.Kind.ANSWER, "items ${items.size}, values ${values.size}")
        return items.zip(values).toMap()
    }

    /** Envoie des ordres en un seul message, le même que par internet. Voir [BtLink.writeMany]. */
    internal suspend fun write(all: List<Order>) {
        fun arr(f: (Order) -> Any) = JsonArray(all.map { o -> f(o).let { if (it is Int) JsonPrimitive(it) else JsonPrimitive("$it") } })
        ask(Ask.WRITE, buildJsonObject {
            put("id_product", s.idProduct); put("id_device", s.idDevice)
            put("Protocol", "RWMSmaster")
            put("BitData", arr { 8 }); put("Endianess", arr { "L" })
            put("Items", arr { it.first }); put("Masks", arr { it.second }); put("Values", arr { it.third })
            s.serial?.let { put("registration_number", it) }
        })
    }

    private suspend fun ask(what: Ask, payload: JsonObject): JsonObject {
        val msg = buildJsonObject {
            put("mt", "Q")
            put("s", buildJsonObject { put("ss", "Apk"); put("sj", appId) })
            put("r", buildJsonObject { put("rj", "Navel") })
            put("pl", JsonObject(mapOf("Cmd" to JsonPrimitive(what.cmd)) + payload))
        }.toString().toByteArray()
        val answer = withTimeoutOrNull(TIMEOUT_MS) {
            link.write(header(msg.size))
            for (i in msg.indices step CHUNK) link.write(msg.copyOfRange(i, minOf(i + CHUNK, msg.size)))
            receive()
        } ?: throw BtException(BtException.Kind.ANSWER, "${what.cmd}: no answer")
        val o = runCatching { Json.parseToJsonElement(answer) as JsonObject }.getOrNull()
            ?: throw BtException(BtException.Kind.ANSWER, "${what.cmd}: unreadable (${answer.length} characters)")
        val pl = o["pl"] as? JsonObject ?: throw BtException(BtException.Kind.ANSWER, "${what.cmd}: no content")
        // Pour un ordre, l'appli officielle accepte toute réponse sauf « N » (refus)
        val ok = o.text("mt").let { it == "R" || what == Ask.WRITE && it.isNotEmpty() && it != "N" }
        if (!ok) throw BtException(BtException.Kind.REFUSED, "${what.cmd}: refused, code ${pl.text("NackErrCode")}")
        return pl
    }

    /** Le module donne sa réponse par petits blocs, puis « Navel » quand il n'a plus rien à dire. */
    private suspend fun receive(): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = link.read()
            if (String(b).trim { it.isWhitespace() || it == '\u0000' } == "Navel") {
                if (out.size() > 0) return out.toString("UTF-8")
                delay(300)
            } else {
                out.write(b)
                if (out.size() > MAX_ANSWER) throw BtException(BtException.Kind.ANSWER, "answer too long")
            }
        }
    }

    companion object {
        const val CHUNK = 20
        const val BUFFER = 1
        const val TIMEOUT_MS = 25_000L
        private const val MAX_ANSWER = 200_000

        fun header(size: Int) = "JSON".toByteArray() +
            byteArrayOf(size.toByte(), (size shr 8).toByte(), CHUNK.toByte(), (CHUNK shr 8).toByte())

        private fun hex(mac: String) = mac.filter { it.isLetterOrDigit() }.uppercase()

        /** Adresse Bluetooth du module = adresse Wi-Fi + 2. */
        fun bluetoothAddress(mac: String): String? = hex(mac).takeIf { it.length == 12 }?.toLongOrNull(16)
            ?.let { "%012X".format(it + 2).chunked(2).joinToString(":") }

        /** Le bon poêle et aucun autre appareil : son nom finit par la fin de son adresse Wi-Fi. */
        fun isMine(mac: String, name: String?, address: String): Boolean {
            val h = hex(mac)
            if (h.length != 12) return false
            return name?.uppercase()?.startsWith("T009_") == true && name.uppercase().endsWith(h.takeLast(6)) ||
                address.uppercase() == bluetoothAddress(mac)
        }

        private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
        private fun JsonObject.ints(k: String) =
            (this[k] as? JsonArray)?.map { (it as? JsonPrimitive)?.intOrNull ?: return emptyList<Int>() }.orEmpty()
    }
}
