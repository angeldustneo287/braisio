package app.openstove.data

import android.content.Context
import android.os.Build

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

    /**
     * Rapport technique anonyme : carte des registres et valeurs. Ni e-mail, ni nom du poêle,
     * ni numéro de série. L'utilisateur le relit et le partage lui-même.
     */
    fun report(version: String, brand: Brand, product: String?, r: AguaReading): String = buildString {
        appendLine("Braisio $version — technical report (trial)")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Official app: ${brand.label} (${brand.id})")
        appendLine("Product: ${product ?: "?"}")
        appendLine("Stove model: (please fill in)")
        appendLine()
        appendLine("# Register map (${r.map.size} entries): key;offset;mask;formula;min..max;raw value;type;inverse;hex;enabled when;texts")
        r.map.values.sortedBy { it.key }.forEach { e ->
            val texts = e.texts.filter { it.second == "ENG" }.joinToString(",") { "${it.first.toInt()}=${it.third}" }
            appendLine("${e.key};${e.offset};${e.mask};${e.formula};${e.min}..${e.max};${r.raw[e.offset] ?: ""};${e.type};${e.inverse ?: ""};${if (e.hex) 1 else 0};${e.enabledWhen.joinToString(",") { it.toInt().toString() }};$texts")
        }
        val known = r.map.values.map { it.offset }.toSet()
        val others = r.raw.filterKeys { it !in known }.toSortedMap()
        if (others.isNotEmpty()) {
            appendLine()
            appendLine("# Other registers read: offset;raw value")
            others.forEach { (o, v) -> appendLine("$o;$v") }
        }
    }
}
