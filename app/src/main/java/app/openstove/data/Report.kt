package app.openstove.data

import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Rapport technique anonyme, pour ajouter la prise en charge d'un nouveau modèle.
 * Contient la carte des registres et les valeurs lues, rien d'autre :
 * ni e-mail, ni nom du poêle, ni numéro de série, ni adresse MAC, ni position.
 * L'utilisateur le relit et le partage lui-même (aucun envoi automatique).
 */
object Report {
    fun build(ctx: Context, values: Map<Int, Int>): String = buildString {
        val version = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        }.getOrNull() ?: "?"
        appendLine("OpenStove $version — rapport technique")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Modèle du poêle : (à compléter)")
        appendLine("Puissance réelle → consommation constatée (kg/h), si connue : (à compléter)")
        appendLine()
        val map = RegisterMap.entries(ctx)
        appendLine("# Carte des registres (${map.size} entrées) : clé ; offset ; masque ; formule ; min..max ; valeur brute")
        map.sortedBy { it.key }.forEach { e ->
            appendLine("${e.key};${e.offset};${e.mask};${e.formula};${e.min}..${e.max};${values[e.offset] ?: ""}")
        }
        val known = map.map { it.offset }.toSet()
        val others = values.filterKeys { it !in known }.toSortedMap()
        if (others.isNotEmpty()) {
            appendLine()
            appendLine("# Autres registres lus : offset ; valeur brute")
            others.forEach { (o, v) -> appendLine("$o;$v") }
        }
    }

    fun share(ctx: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "OpenStove — rapport technique")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(send, "Partager le rapport").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
