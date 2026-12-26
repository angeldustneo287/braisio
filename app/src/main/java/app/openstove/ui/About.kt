package app.openstove.ui

import app.openstove.R
import app.openstove.tr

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

const val SOURCE_URL = "https://github.com/angeldustneo287/braisio"
private const val SPONSOR_URL = "https://github.com/sponsors/angeldustneo287"

/** Texte affiché au premier lancement et dans « À propos ». */
val DISCLAIMER: String get() = tr(R.string.disclaimer)

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Braisio ${version.orEmpty()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(DISCLAIMER, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                Text(tr(R.string.source_help), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SOURCE_URL, fontSize = 13.sp, color = FlameSky)
                Spacer(Modifier.height(12.dp))
                Text(tr(R.string.support_text), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { uri.openUri(SPONSOR_URL) }) { Text(tr(R.string.support_button)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = { TextButton(onClick = { uri.openUri(SOURCE_URL) }) { Text(tr(R.string.source_code)) } },
    )
}

/** Premier lancement : il faut accepter l'avertissement avant de se connecter. */
@Composable
fun DisclaimerDialog(onAccept: () -> Unit, onRefuse: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(tr(R.string.before_start)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(DISCLAIMER, fontSize = 14.sp) } },
        confirmButton = { TextButton(onClick = onAccept) { Text(tr(R.string.understood)) } },
        dismissButton = { TextButton(onClick = onRefuse) { Text(tr(R.string.quit)) } },
    )
}
