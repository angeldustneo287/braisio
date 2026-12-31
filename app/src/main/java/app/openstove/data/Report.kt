package app.openstove.data

import app.openstove.R
import app.openstove.tr

import android.content.Context
import android.content.Intent

/** Partage d'un rapport : l'utilisateur le relit et choisit à qui l'envoyer (aucun envoi automatique). */
object Report {
    fun share(ctx: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Braisio — technical report")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(send, tr(R.string.share_report)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
