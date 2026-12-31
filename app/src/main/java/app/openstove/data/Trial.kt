package app.openstove.data

import android.content.Context

/**
 * Compte d'une autre marque que Piazzetta (version d'essai).
 *
 * Rangé à part de [Session], exprès : pour le reste de l'appli (widget, minuteur, plannings, mode
 * absent, surveillance), personne n'est connecté. Aucun de ces écrans ne peut donc envoyer un ordre.
 */
object Trial {
    data class Account(val brand: Brand, val email: String, val password: String)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("trial", Context.MODE_PRIVATE)

    fun account(ctx: Context): Account? {
        val p = prefs(ctx)
        return Account(
            Brands.byId(p.getString("brand", null)) ?: return null,
            p.getString("email", null) ?: return null,
            p.getString("password", null) ?: return null,
        )
    }

    fun save(ctx: Context, a: Account) = prefs(ctx).edit()
        .putString("brand", a.brand.id).putString("email", a.email).putString("password", a.password).apply()

    /** Marques où l'on peut essayer les commandes. Les autres : lecture seule. */
    fun canControl(b: Brand?) = CadelAlarms.covers(b)

    /** Commandes activées par l'utilisateur, après avertissement. Non par défaut ; oublié à la déconnexion. */
    fun controls(ctx: Context) = prefs(ctx).getBoolean("controls", false) && canControl(account(ctx)?.brand)
    fun setControls(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("controls", on).apply()

    fun logout(ctx: Context) = prefs(ctx).edit().clear().apply()

    /** Code de langue de la carte Micronova pour la langue du téléphone. */
    val lang: String
        get() = when (java.util.Locale.getDefault().language) {
            "fr" -> "FRA"; "it" -> "ITA"; "es" -> "ESP"; "de" -> "DEU"; "pt" -> "POR"; else -> "ENG"
        }
}
