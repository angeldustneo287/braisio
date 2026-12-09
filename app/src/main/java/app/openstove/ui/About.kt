package app.openstove.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val SOURCE_URL = "https://github.com/angeldustneo287/openstove"

/** Texte affiché au premier lancement et dans « À propos ». */
const val DISCLAIMER =
    "OpenStove est une application libre et non officielle. Elle n'est ni développée, ni approuvée, " +
    "ni soutenue par Piazzetta, Micronova ou un autre fabricant ; les marques citées appartiennent " +
    "à leurs propriétaires et servent seulement à indiquer la compatibilité.\n\n" +
    "Elle utilise le même service en ligne que l'application officielle. Le fabricant peut le modifier " +
    "ou en bloquer l'accès à tout moment.\n\n" +
    "Tes identifiants et ton historique restent sur ce téléphone : ils ne sont envoyés qu'au serveur " +
    "du fabricant, comme avec l'appli officielle. OpenStove ne collecte aucune donnée.\n\n" +
    "Fournie sans aucune garantie (licence GPL-3.0). Respecte toujours la notice de ton poêle : " +
    "ne rallume jamais un brasier plein ou chaud, et fais entretenir l'appareil."

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("OpenStove ${version.orEmpty()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(DISCLAIMER, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                Text("Code source, aide et nouveaux modèles :", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SOURCE_URL, fontSize = 13.sp, color = FlameSky)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = { TextButton(onClick = { uri.openUri(SOURCE_URL) }) { Text("Code source") } },
    )
}

/** Premier lancement : il faut accepter l'avertissement avant de se connecter. */
@Composable
fun DisclaimerDialog(onAccept: () -> Unit, onRefuse: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Avant de commencer") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(DISCLAIMER, fontSize = 14.sp) } },
        confirmButton = { TextButton(onClick = onAccept) { Text("J'ai compris") } },
        dismissButton = { TextButton(onClick = onRefuse) { Text("Quitter") } },
    )
}
