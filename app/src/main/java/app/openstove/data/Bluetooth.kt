package app.openstove.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Ce qu'il faut pour parler à un poêle en Bluetooth sans le serveur du fabricant : donné par le serveur à la
 * connexion, gardé dans le stockage privé de l'appli, effacé quand l'utilisateur se déconnecte.
 */
@Serializable
data class BtStove(
    /** null = Piazzetta ; sinon [Brand.id]. */
    val brand: String?,
    val idDevice: String, val idProduct: String, val serial: String?, val name: String,
    val mac: String?, val code: String?,
    /** Carte des registres (autres marques ; Piazzetta garde la sienne dans [RegisterMap]). */
    val map: List<AguaRegister> = emptyList(),
) {
    val ready get() = !mac.isNullOrBlank() && !code.isNullOrBlank()
}

object Bluetooth {
    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("bluetooth", Context.MODE_PRIVATE)

    /** Android 12 et plus : avant, il faudrait demander la position du téléphone. */
    fun supported(ctx: Context) = Build.VERSION.SDK_INT >= 31 &&
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    fun stoves(ctx: Context): List<BtStove> = prefs(ctx).getString("stoves", null)
        ?.let { runCatching { json.decodeFromString<List<BtStove>>(it) }.getOrNull() }.orEmpty()

    /** Une réponse incomplète du serveur n'efface jamais des informations qui marchent. */
    fun merge(old: List<BtStove>, s: BtStove): List<BtStove> {
        val before = old.firstOrNull { it.idDevice == s.idDevice && it.brand == s.brand }
        val kept = if (before == null) s else s.copy(
            mac = s.mac?.ifBlank { null } ?: before.mac, code = s.code?.ifBlank { null } ?: before.code,
            map = s.map.ifEmpty { before.map })
        return old.filter { it.brand == s.brand && it.idDevice != s.idDevice } + kept
    }

    @Synchronized
    fun save(ctx: Context, s: BtStove) =
        prefs(ctx).edit().putString("stoves", json.encodeToString(merge(stoves(ctx), s))).apply()

    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()

    /** Le Piazzetta connu de ce téléphone, s'il peut être piloté en Bluetooth. */
    fun piazzetta(ctx: Context): BtStove? =
        if (supported(ctx)) stoves(ctx).firstOrNull { it.brand == null && it.ready } else null

    /** Pilotage complet d'un Piazzetta en Bluetooth (mêmes ordres que par internet). */
    fun link(ctx: Context, s: BtStove, step: (String) -> Unit = {}, connecting: (Boolean) -> Unit): BtLink {
        val app = ctx.applicationContext
        return BtLink(s, Session.appId, { RegisterMap.device(app) }, onSwitchOff = { runCatching { Incidents.commandedOff(app) } }, connecting = connecting) { open(app, s, step) }
    }

    /** Poêle d'une autre marque en Bluetooth : mêmes ordres que par internet. */
    fun agua(ctx: Context, s: BtStove, step: (String) -> Unit = {}, connecting: (Boolean) -> Unit): AguaBtLink {
        val app = ctx.applicationContext
        return AguaBtLink(s, Session.appId, connecting = connecting) { open(app, s, step) }
    }

    /** Cherche le poêle de l'utilisateur et s'y connecte. */
    suspend fun open(ctx: Context, s: BtStove, step: (String) -> Unit = {}): BtSession {
        val mac = s.mac ?: throw BtException(BtException.Kind.NO_INFO, "no address")
        val ble = Ble(ctx.applicationContext)
        if (!ble.enabled) throw BtException(BtException.Kind.OFF, "bluetooth off")
        try { ble.connect(ble.find(mac, step), step); return ble } catch (e: Exception) { ble.close(); throw e }
    }

    /** Lit toutes les valeurs du poêle, sans rien changer. */
    suspend fun read(ctx: Context, s: BtStove, step: (String) -> Unit): BtReading {
        val mac = s.mac
        if (!s.ready || mac == null) throw BtException(BtException.Kind.NO_INFO, "address ${s.mac != null}, code ${s.code != null}")
        val ble = Ble(ctx.applicationContext)
        if (!ble.enabled) throw BtException(BtException.Kind.OFF, "bluetooth off")
        try {
            ble.connect(ble.find(mac, step), step)
            return Navel(ble, Session.appId, s).readAll(step)
        } finally {
            ble.close()
        }
    }

    /** Rapport à partager : étapes et valeurs brutes, sans nom, adresse, code ni numéro de série. */
    fun report(version: String, s: BtStove, steps: List<String>, r: BtReading?): String = buildString {
        appendLine("Braisio $version — Bluetooth report")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Official app: ${s.brand?.let { Brands.byId(it)?.label ?: it } ?: "MyPiazzetta"}")
        appendLine()
        steps.forEach(::appendLine)
        r?.let {
            appendLine()
            appendLine("# Values read (${it.raw.size}): offset;raw value")
            it.raw.toSortedMap().forEach { (o, v) -> appendLine("$o;$v") }
        }
    }
}
