package app.openstove.data

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

data class Credentials(val email: String, val password: String, val appId: String)

/**
 * Identifiants du compte du fabricant (ex. MyPiazzetta), gardés dans le stockage privé de l'appli :
 * le relais n'a pas de jeton longue durée, il faut pouvoir se reconnecter seul.
 */
object Session {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    }

    /** Identifiant de cette installation, enregistré auprès du relais (appSignup). */
    val appId: String
        get() = prefs.getString("app_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("app_id", it).apply()
        }

    val credentials: Credentials?
        get() {
            val e = prefs.getString("email", null) ?: return null
            val p = prefs.getString("password", null) ?: return null
            return Credentials(e, p, appId)
        }

    fun save(email: String, password: String, appId: String) {
        prefs.edit().putString("email", email).putString("password", password)
            .putString("app_id", appId).apply()
    }

    /** Taille de l'affichage (appli + widget) : 1.0 normal, 1.15 grand, 1.3 très grand. */
    var uiScale: Float
        get() = prefs.getFloat("ui_scale", 1f)
        set(v) { prefs.edit().putFloat("ui_scale", v).apply() }

    /** Carte « Sortie d'air gauche » : masquable si le poêle la signale mais qu'elle n'est pas installée. */
    var showLeftDuct: Boolean
        get() = prefs.getBoolean("show_left_duct", true)
        set(v) { prefs.edit().putBoolean("show_left_duct", v).apply() }

    /** Thème : 0 = comme le téléphone, 1 = clair, 2 = sombre. */
    var theme: Int
        get() = prefs.getInt("theme", 0)
        set(v) { prefs.edit().putInt("theme", v).apply() }

    /** Carte « Économie d'énergie » dépliée sur l'écran principal (repliée par défaut). */
    var energyOpen: Boolean
        get() = prefs.getBoolean("energy_open", false)
        set(v) { prefs.edit().putBoolean("energy_open", v).apply() }

    /** Avertissement « appli non officielle » accepté au premier lancement. */
    var disclaimerAccepted: Boolean
        get() = prefs.getBoolean("disclaimer_ok", false)
        set(v) { prefs.edit().putBoolean("disclaimer_ok", v).apply() }

    fun logout() {
        prefs.edit().remove("email").remove("password").apply()
        Bridge.forget()
    }
}
