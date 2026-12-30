package app.openstove.data

import app.openstove.R
import app.openstove.tr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class BridgeException(message: String, val auth: Boolean = false) : IOException(message)

/** Identifiants d'un poêle tels que le relais les attend. */
data class DeviceIdent(val idProduct: String, val idDevice: String?, val serial: String?, val name: String)

/**
 * Client du relais cloud Agua IOT (Micronova) utilisé par l'appli MyPiazzetta.
 * Protocole observé pour l'interopérabilité ; projet non officiel, sans lien avec Piazzetta ni Micronova.
 * Toutes les requêtes partent vers la même adresse ; l'action est passée dans l'en-tête « url ».
 */
object Bridge {
    private const val HOST = "https://piazzetta-iot.app2cloud.it/api/bridge/endpoint/"
    private const val CUSTOMER_CODE = "458632"
    private const val BRAND_ID = "1"
    /** Le relais refuse (INVALID_APP_ERROR) une version qu'il ne connaît pas : suivre l'appli officielle. */
    private const val APP_VERSION = "1.9.91"
    private const val POLL_MS = 300L

    private val json = Json { ignoreUnknownKeys = true }
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private var token: String? = null
    private val loginLock = Mutex()

    private suspend fun call(
        action: String,
        payload: JsonObject? = null,
        get: Boolean = false,
        local: Boolean = false,
    ): JsonObject = withContext(Dispatchers.IO) {
        val creds = Session.credentials ?: throw BridgeException(tr(R.string.not_logged), auth = true)
        val method = if (get) "GET" else "POST"
        val body = if (get) null else buildJsonObject {
            payload?.forEach { (k, v) -> put(k, v) }
            put("language", java.util.Locale.getDefault().language.takeIf { it in setOf("fr", "it", "es", "de", "pt") } ?: "en")
        }.toString().toRequestBody(JSON_TYPE)
        val req = Request.Builder().url(HOST)
            .header("CustomerCode", CUSTOMER_CODE)
            .header("IdBrand", BRAND_ID)
            .header("ApplicationVersion", APP_VERSION)
            .header("authorization", if (local) creds.appId else token.orEmpty())
            .header("local", local.toString())
            .header("brand", "piazzetta")
            .header("aguaid", "null")
            .header("userid", "null")
            .header("method", method)
            .header("url", action)
            .method(method, body)
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: throw BridgeException(tr(R.string.bad_response, resp.code))
            if (resp.code == 401 || resp.code == 403) {
                throw BridgeException(obj.err() ?: tr(R.string.session_expired), auth = true)
            }
            if (!resp.isSuccessful) throw BridgeException(obj.err() ?: tr(R.string.http_error, resp.code))
            obj
        }
    }

    private fun JsonObject.err(): String? =
        (this["Text"] ?: this["Error"])?.jsonPrimitive?.contentOrNull

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    /** Connexion : l'app s'enregistre, puis se connecte en mode « local » avec son identifiant. */
    suspend fun login(email: String, password: String, appId: String) {
        Session.save(email, password, appId)
        call("appSignup", buildJsonObject {
            put("id_app", appId); put("phone_id", appId)
            put("phone_type", "android"); put("phone_version", "1.0")
            put("push_notification_token", ""); put("push_notification_active", false)
        })
        val r = call("userLogin", buildJsonObject {
            put("email", email); put("password", password)
        }, local = true)
        token = r.str("token") ?: run {
            Session.logout()
            throw BridgeException(loginError(r.err()), auth = true)
        }
    }

    private fun loginError(code: String?) = when (code) {
        null -> tr(R.string.login_refused)
        "INVALID_APP_ERROR" -> tr(R.string.need_newer_app)
        else -> if ("PASSWORD" in code || "CREDENTIAL" in code || "USER" in code)
            tr(R.string.bad_credentials) else tr(R.string.login_refused_code, code)
    }

    /** Exécute [block] avec un jeton valide ; se reconnecte une fois si la session a expiré. */
    private suspend fun <T> authed(block: suspend () -> T): T {
        loginLock.withLock {
            if (token == null) relogin()
        }
        return try {
            block()
        } catch (e: BridgeException) {
            if (!e.auth) throw e
            loginLock.withLock { relogin() }
            block()
        }
    }

    private suspend fun relogin() {
        val c = Session.credentials ?: throw BridgeException(tr(R.string.not_logged), auth = true)
        login(c.email, c.password, c.appId)
    }

    suspend fun devices(): List<DeviceIdent> = authed {
        val r = call("deviceList")
        val all = (r["device"] as? JsonArray).orEmpty().map { it.jsonObject }
        // Pour pouvoir lire le poêle en Bluetooth plus tard, sans le serveur
        all.firstOrNull()?.let { d -> runCatching {
            Bluetooth.save(app.openstove.PoeleApp.ctx, BtStove(null, d.str("id_device")!!, d.str("id_product")!!,
                d.str("product_serial"), d.str("name") ?: d.str("name_product").orEmpty(), d.str("mac"), d.str("security_code")))
        } }
        all.map { d ->
            DeviceIdent(
                idProduct = d.str("id_product").orEmpty(),
                idDevice = d.str("id_device"),
                serial = d.str("product_serial"),
                name = d.str("name") ?: d.str("name_product") ?: tr(R.string.stove),
            )
        }
    }

    private fun DeviceIdent.payload(extra: Map<String, JsonElement> = emptyMap()) = buildJsonObject {
        put("id_product", idProduct)
        idDevice?.let { put("id_device", it) }
        put("registration_number", serial)
        extra.forEach { (k, v) -> put(k, v) }
    }

    /** Attend que le poêle ait répondu à la demande [idRequest]. */
    private suspend fun waitJob(idRequest: String): JsonObject {
        val deadline = System.currentTimeMillis() + 45_000
        while (System.currentTimeMillis() < deadline) {
            val r = call("deviceJobStatus/$idRequest", get = true)
            when (r.str("jobAnswerStatus")?.lowercase()) {
                "completed" -> return r
                "waiting", "missing job answer" -> delay(POLL_MS)
                else -> throw BridgeException(tr(R.string.no_answer))
            }
        }
        throw BridgeException(tr(R.string.timeout))
    }

    /** Lit tous les registres : offset → valeur brute. Réessaie une fois si le poêle ne répond pas. */
    suspend fun read(dev: DeviceIdent): Map<Int, Int> = try {
        RegisterMap.refresh(app.openstove.PoeleApp.ctx, dev)
        readOnce(dev)
    } catch (e: BridgeException) {
        if (e.auth) throw e
        delay(1500)
        readOnce(dev)
    }

    private suspend fun readOnce(dev: DeviceIdent): Map<Int, Int> = authed {
        val r = call("deviceGetBufferReading", dev.payload(mapOf("BufferId" to JsonPrimitive(1))))
        val id = r.str("idRequest") ?: throw BridgeException(r.err() ?: tr(R.string.read_refused))
        val data = waitJob(id)["jobAnswerData"]?.jsonObject
            ?: throw BridgeException(tr(R.string.read_empty))
        val items = data["Items"]!!.jsonArray.map { it.jsonPrimitive.intOrNull ?: 0 }
        val values = data["Values"]!!.jsonArray.map { it.jsonPrimitive.intOrNull ?: 0 }
        items.zip(values).toMap()
    }

    /** Carte des registres de ce poêle : nom standard Micronova → offset, masque, formule. */
    suspend fun registersMap(dev: DeviceIdent): List<RegisterMap.Entry> = authed {
        val r = call("deviceGetRegistersMap", dev.payload(mapOf("last_update" to kotlinx.serialization.json.JsonNull)))
        val maps = r["device_registers_map"]?.jsonObject?.get("registers_map") as? JsonArray
        val regs = maps?.firstOrNull()?.jsonObject?.get("registers") as? JsonArray
        regs.orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            RegisterMap.Entry(
                key = o.str("reg_key") ?: return@mapNotNull null,
                offset = o.str("offset")?.toIntOrNull() ?: return@mapNotNull null,
                mask = o.str("mask")?.toIntOrNull() ?: 255,
                formula = o.str("formula") ?: "#",
                min = o.str("set_min")?.toIntOrNull() ?: 0,
                max = o.str("set_max")?.toIntOrNull() ?: 255,
            )
        }
    }

    /** Écrit une valeur brute (8 bits) dans un registre et attend la confirmation du poêle. */
    suspend fun write(dev: DeviceIdent, offset: Int, value: Int, mask: Int = 255) =
        writeMany(dev, listOf(Triple(offset, mask, value)))

    /** Écrit plusieurs registres (offset, masque, valeur brute) en une seule commande. */
    suspend fun writeMany(dev: DeviceIdent, all: List<Triple<Int, Int, Int>>) = authed {
        // Registres absents de ce modèle (offset -1) : ignorés.
        val items = all.filter { it.first >= 0 }
        if (items.isEmpty()) return@authed
        if (items.any { it.first == Reg.ON_OFF && it.third == Reg.OFF })
            runCatching { Incidents.commandedOff(app.openstove.PoeleApp.ctx) }
        fun arr(f: (Triple<Int, Int, Int>) -> JsonElement) = JsonArray(items.map(f))
        val r = call("deviceRequestWriting", dev.payload(mapOf(
            "Protocol" to JsonPrimitive("RWMSmaster"),
            "Items" to arr { JsonPrimitive(it.first) },
            "Masks" to arr { JsonPrimitive(it.second) },
            "Values" to arr { JsonPrimitive(it.third) },
            "Endianess" to arr { JsonPrimitive("L") },
            "BitData" to arr { JsonPrimitive(8) },
        )))
        val id = r.str("idRequest") ?: throw BridgeException(r.err() ?: tr(R.string.cmd_refused))
        waitJob(id)
        Unit
    }

    fun forget() {
        token = null
    }
}
