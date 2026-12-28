package app.openstove.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Erreur du service Agua IOT ; [detail] = code renvoyé par le serveur, s'il y en a un. */
class AguaException(val kind: Kind, val detail: String? = null) : IOException("$kind ${detail.orEmpty()}") {
    enum class Kind { AUTH, SERVER, NO_ANSWER, NO_MAP }
}

data class AguaDevice(val idDevice: String, val idProduct: String, val name: String, val product: String?)

/** Un registre de la carte fournie par le serveur pour CE poêle. */
data class AguaRegister(
    val key: String,
    val offset: Int,
    val mask: Int,
    val formula: String,
    val type: String,
    val min: String,
    val max: String,
    /** (valeur, langue, texte), ex. (4, « ENG », « WORK »). */
    val texts: List<Triple<Double, String, String>> = emptyList(),
    /** Valeurs qui veulent dire « activé » (registres ENABLE). */
    val enabledWhen: List<Double> = emptyList(),
)

/** Une lecture du poêle : la carte des registres et les valeurs brutes (offset → valeur). */
class AguaReading(val map: Map<String, AguaRegister>, val raw: Map<Int, Int>) {
    /** Valeur brute, ou null si elle n'a pas été lue (0x8000 = échec de lecture du module Wi-Fi). */
    private fun rawOf(r: AguaRegister): Int? = raw[r.offset]?.takeIf { it != READ_ERROR }?.and(r.mask)

    private fun value(r: AguaRegister): Double? = rawOf(r)?.let { Formula.eval(r.formula, it) }

    /** Une fonction peut être décrite mais absente de ce poêle : un registre « _enable » le dit. */
    private fun enabled(key: String): Boolean {
        val e = key.substringBeforeLast('_') + "_enable"
        val r = map[e] ?: map[canonical(e)] ?: return true
        if (r.type != "ENABLE") return true
        val v = value(r) ?: return false
        return if (r.enabledWhen.isEmpty()) v == 1.0 else v in r.enabledWhen
    }

    /** Registre à utiliser pour [key] : le nom exact d'abord, puis ses variantes (temp_air2_get…). */
    private fun find(key: String): AguaRegister? {
        val c = canonical(key)
        return map.keys.filter { canonical(it) == c }
            .sortedWith(compareBy({ it != key }, { it != c }, { it }))
            .firstOrNull { enabled(it) && value(map.getValue(it)) != null }?.let(map::get)
    }

    fun value(key: String): Double? = find(key)?.let(::value)

    /** Texte donné par le fabricant pour la valeur actuelle, dans [lang] (« FRA ») sinon en anglais. */
    fun text(key: String, lang: String): String? {
        val r = find(key) ?: return null
        val v = value(r) ?: return null
        val same = r.texts.filter { it.first == v && it.third.isNotBlank() }
        return (same.firstOrNull { it.second == lang } ?: same.firstOrNull { it.second == "ENG" } ?: same.firstOrNull())
            ?.third?.trim()
    }

    /** Température d'air plausible, sinon null (sonde absente : 0, 127,5…). */
    val room: Double? get() = value("temp_air_get")?.takeIf { it > 0.0 && it < 100.0 }

    companion object {
        const val READ_ERROR = 0x8000
        private val TRAILING = Regex("^([a-z]+)[2-9]$")
        private val LEADING = Regex("^[2-9]([a-z]+)$")

        /** Les fabricants ajoutent parfois un chiffre à un mot : temp_air2_get = temp_air_get. */
        fun canonical(key: String): String {
            val s = key.lowercase().split('_')
            return s.mapIndexed { i, w ->
                if (i == 0 || i == s.lastIndex) w
                else (TRAILING.find(w) ?: LEADING.find(w))?.groupValues?.get(1) ?: w
            }.joinToString("_")
        }
    }
}

/**
 * Client du service Agua IOT (Micronova) pour les autres marques que Piazzetta.
 *
 * LECTURE SEULE, volontairement : aucune fonction ici n'envoie d'ordre au poêle. Les adresses et le
 * sens des registres changent d'une marque à l'autre ; écrire sans l'avoir vérifié sur un vrai poêle
 * serait dangereux.
 */
class AguaClient(
    private val brand: Brand,
    private val appId: String,
    private val email: String,
    private val password: String,
    private val http: OkHttpClient = HTTP,
    private var token: String? = null,
    private val pollMs: Long = 1000L,
) {
    private suspend fun send(action: String, body: JsonObject?, auth: String?): Pair<Int, JsonObject?> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url("${brand.url}/$action")
                .header("Accept", "application/json, text/javascript, */*; q=0.01")
                .header("Origin", "file://")
                .header("id_brand", brand.brandId)
                .header("customer_code", brand.customerCode)
            brand.brand?.let { req.header("brand", it) }
            if (auth != null) req.header("Authorization", auth).header("local", (action == "userLogin").toString())
            if (body == null) req.get() else req.post(body.toString().toByteArray().toRequestBody(JSON_TYPE))
            http.newCall(req.build()).execute().use { r ->
                r.code to runCatching { json.parseToJsonElement(r.body?.string().orEmpty()) as JsonObject }.getOrNull()
            }
        }

    /** Enregistre cette installation puis ouvre une session. Rien n'est écrit sur le poêle. */
    suspend fun login() {
        val (c, s) = send("appSignup", buildJsonObject {
            put("phone_type", "Android"); put("phone_id", appId); put("phone_version", "1.0")
            put("language", "en"); put("id_app", appId)
            put("push_notification_token", appId); put("push_notification_active", false)
        }, null)
        if (c !in 200..299) throw AguaException(AguaException.Kind.SERVER, s?.str("Text") ?: "$c")
        val (code, r) = send("userLogin", buildJsonObject { put("email", email); put("password", password) }, appId)
        if (code >= 500) throw AguaException(AguaException.Kind.SERVER, "$code")
        token = r?.str("token") ?: throw AguaException(AguaException.Kind.AUTH, r?.str("Text") ?: r?.str("Error") ?: "$code")
    }

    /** Appel avec la session ; se reconnecte une seule fois si elle a expiré. */
    private suspend fun call(action: String, body: JsonObject?): JsonObject {
        if (token == null) login()
        var (code, r) = send(action, body, token)
        if (code == 401) {
            login()
            send(action, body, token).let { code = it.first; r = it.second }
        }
        if (code == 401) throw AguaException(AguaException.Kind.AUTH, r?.str("Text"))
        if (code !in 200..299) throw AguaException(AguaException.Kind.SERVER, r?.str("Text") ?: "$code")
        return r ?: throw AguaException(AguaException.Kind.SERVER, "$code")
    }

    suspend fun devices(): List<AguaDevice> =
        call("deviceList", buildJsonObject { }).list("device").mapNotNull { d ->
            AguaDevice(
                idDevice = d.str("id_device") ?: return@mapNotNull null,
                idProduct = d.str("id_product") ?: return@mapNotNull null,
                name = d.str("name").orEmpty(),
                product = d.str("name_product"),
            )
        }

    private fun AguaDevice.ids(more: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) =
        buildJsonObject { put("id_device", idDevice); put("id_product", idProduct); more() }

    /** Carte des registres de ce poêle. Le serveur peut en renvoyer plusieurs : on prend la sienne. */
    suspend fun registers(dev: AguaDevice): Map<String, AguaRegister> {
        val mapId = call("deviceGetInfo", dev.ids()).list("device_info").firstOrNull()?.str("id_registers_map")
        val maps = (call("deviceGetRegistersMap", dev.ids { put("last_update", "2018-06-03T08:59:54.043") })
            ["device_registers_map"] as? JsonObject)?.list("registers_map").orEmpty()
        // Jamais la carte d'un autre modèle : mieux vaut ne rien afficher que des valeurs fausses.
        val mine = maps.firstOrNull { mapId != null && it.str("id") == mapId }
            ?: throw AguaException(AguaException.Kind.NO_MAP)
        return mine.list("registers").mapNotNull { o ->
            AguaRegister(
                key = o.str("reg_key")?.lowercase() ?: return@mapNotNull null,
                offset = o.str("offset")?.toIntOrNull() ?: return@mapNotNull null,
                mask = o.str("mask")?.toIntOrNull() ?: 0xFFFF,
                formula = o.str("formula") ?: "#",
                type = o.str("reg_type").orEmpty(),
                min = o.str("set_min").orEmpty(),
                max = o.str("set_max").orEmpty(),
                texts = o.list("enc_val").mapNotNull { e ->
                    Triple(e.str("value")?.toDoubleOrNull() ?: return@mapNotNull null,
                        e.str("lang").orEmpty(), e.str("description").orEmpty())
                },
                enabledWhen = o.list("enable_val").mapNotNull { it.str("value")?.toDoubleOrNull() },
            )
        }.associateBy { it.key }.ifEmpty { throw AguaException(AguaException.Kind.NO_MAP) }
    }

    /** Demande au poêle ses valeurs et attend la réponse (45 s au plus). */
    suspend fun read(dev: AguaDevice): Map<Int, Int> {
        val id = call("deviceGetBufferReading", dev.ids { put("BufferId", 1) }).str("idRequest")
            ?: throw AguaException(AguaException.Kind.NO_ANSWER)
        repeat((45_000 / pollMs.coerceAtLeast(1000L)).toInt()) {
            delay(pollMs)
            val r = call("deviceJobStatus/$id", null)
            when (r.str("jobAnswerStatus")?.lowercase()) {
                "waiting", "missing job answer" -> Unit
                "completed" -> {
                    val data = r["jobAnswerData"] as? JsonObject
                    val items = data?.ints("Items").orEmpty()
                    val values = data?.ints("Values").orEmpty()
                    if (items.isEmpty() || items.size != values.size) throw AguaException(AguaException.Kind.NO_ANSWER)
                    return items.zip(values).mapNotNull { (o, v) -> if (o != null && v != null) o to v else null }.toMap()
                }
                else -> throw AguaException(AguaException.Kind.NO_ANSWER)
            }
        }
        throw AguaException(AguaException.Kind.NO_ANSWER)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val JSON_TYPE = "application/json".toMediaType()
        private val HTTP by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                // Le mot de passe et le jeton ne doivent jamais suivre une redirection vers un autre serveur
                .followRedirects(false).followSslRedirects(false).build()
        }

        private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.list(k: String): List<JsonObject> =
            (this[k] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        private fun JsonObject.ints(k: String): List<Int?> =
            (this[k] as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() }.orEmpty()
    }
}

/**
 * Formules de la carte Micronova : « # » = valeur brute. Ex. `#/2`, `(# * 10)+250`, `IF(#>127,#-256,#)`.
 * Une formule inconnue donne null (valeur non affichée), jamais une valeur au hasard.
 */
object Formula {
    fun eval(formula: String, raw: Int): Double? = runCatching {
        // Espaces autour de la valeur : « 5+# » et « #Mod2 » restent lisibles
        val p = Parser(formula.replace("#", " $raw ").replace(Regex("mod", RegexOption.IGNORE_CASE), "%"))
        p.compare().also { p.end() }.takeIf { it.isFinite() }
    }.getOrNull()

    private class Parser(private val s: String) {
        private var i = 0
        private fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun eat(t: String): Boolean {
            skip()
            return s.startsWith(t, i, ignoreCase = true).also { if (it) i += t.length }
        }
        private fun need(t: String) = check(eat(t)) { "attendu $t" }
        fun end() { skip(); check(i == s.length) { "reste ${s.substring(i)}" } }

        fun compare(): Double {
            val a = sum()
            fun b(x: Boolean) = if (x) 1.0 else 0.0
            return when {
                eat(">=") -> b(a >= sum())
                eat("<=") -> b(a <= sum())
                eat("<>") || eat("!=") -> b(a != sum())
                eat("==") || eat("=") -> b(a == sum())
                eat(">") -> b(a > sum())
                eat("<") -> b(a < sum())
                else -> a
            }
        }

        private fun sum(): Double {
            var v = product()
            while (true) v = when { eat("+") -> v + product(); eat("-") -> v - product(); else -> return v }
        }

        private fun product(): Double {
            var v = atom()
            while (true) v = when {
                eat("*") -> v * atom()
                eat("/") -> v / atom()
                eat("%") -> v.mod(atom())
                else -> return v
            }
        }

        private fun atom(): Double {
            if (eat("-")) return -atom()
            if (eat("IF")) {
                need("("); val c = compare(); need(","); val a = compare(); need(","); val b = compare(); need(")")
                return if (c != 0.0) a else b
            }
            if (eat("int")) { need("("); return kotlin.math.truncate(compare()).also { need(")") } }
            if (eat("(")) return compare().also { need(")") }
            skip()
            val from = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(from, i).toDouble()
        }
    }
}
