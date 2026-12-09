package app.openstove.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openstove.R
import app.openstove.tr

private const val MYPIAZZETTA = "it.piazzetta.mypiazzetta"

/**
 * Première installation : la création du compte et l'appairage du poêle (Bluetooth puis Wi-Fi)
 * se font une seule fois dans l'appli officielle, que le fabricant explique mal.
 */
@Composable
fun SetupGuide(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky) }
            Text(tr(R.string.guide_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(tr(R.string.guide_intro), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            Section(tr(R.string.guide_before))
            listOf(R.string.guide_b1, R.string.guide_b2, R.string.guide_b3).forEach { Item("•", tr(it)) }
            Section(tr(R.string.guide_steps))
            listOf(R.string.guide_s1, R.string.guide_s2, R.string.guide_s3, R.string.guide_s4, R.string.guide_s5,
                R.string.guide_s6).forEachIndexed { i, id -> Item("${i + 1}.", tr(id)) }
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                // Play Store directement s'il est là ; sinon tout magasin, sinon le navigateur.
                val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$MYPIAZZETTA"))
                val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$MYPIAZZETTA"))
                listOf(Intent(market).setPackage("com.android.vending"), market, web).firstOrNull { intent ->
                    try { ctx.startActivity(intent); true } catch (_: ActivityNotFoundException) { false }
                }
            }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(tr(R.string.guide_store), fontSize = 16.sp) }
            Section(tr(R.string.guide_tips))
            listOf(R.string.guide_t1, R.string.guide_t4, R.string.guide_t2, R.string.guide_t3).forEach { Item("•", tr(it)) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(18.dp))
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = FlameSky)
}

@Composable
private fun Item(mark: String, text: String) {
    Row(Modifier.padding(top = 8.dp)) {
        Text(mark, Modifier.width(22.dp), fontSize = 14.sp, color = FlamePale)
        Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}
