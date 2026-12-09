package app.openstove

import androidx.annotation.StringRes

/**
 * Texte traduit (res/values-xx/strings.xml) dans la langue de l'appli.
 * Utilisable partout, y compris hors de Compose (notifications, widget, workers).
 */
fun tr(@StringRes id: Int, vararg args: Any): String =
    if (args.isEmpty()) PoeleApp.ctx.getString(id) else PoeleApp.ctx.getString(id, *args)
