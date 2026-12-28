package app.openstove.ui

import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import app.openstove.R
import app.openstove.tr
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openstove.data.History
import app.openstove.data.History.bagKg
import app.openstove.data.History.bagPrice
import app.openstove.data.Pellets
import app.openstove.data.Sample

/** Écran Alertes : journal des notifications envoyées, puis réglages des notifications. */
@Composable
fun AlertsScreen(onBack: () -> Unit, onCode: (String) -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val entries = remember(version) { app.openstove.data.Journal.all(ctx) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky) }
            Text(tr(R.string.alerts_title), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
            if (entries.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text(tr(R.string.journal_clear)) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            AlertSection {
                Column {
                    Text(tr(R.string.journal_title), fontSize = 15.sp, color = FlamePale)
                    Spacer(Modifier.height(6.dp))
                    if (entries.isEmpty()) {
                        Text(tr(R.string.journal_empty), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    entries.forEachIndexed { i, e ->
                        if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant))
                        JournalLine(e, onCode)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            AlertSection { NotificationSettings() }
            Spacer(Modifier.height(20.dp))
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        text = { Text(tr(R.string.journal_clear_q)) },
        confirmButton = { TextButton(onClick = {
            app.openstove.data.Journal.clear(ctx); version++; confirmClear = false
        }) { Text(tr(R.string.journal_clear)) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun AlertSection(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        .padding(14.dp)) { content() }
}

@Composable
private fun JournalLine(e: app.openstove.data.JournalEntry, onCode: (String) -> Unit) {
    val z = java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault())
    val time = z.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
    val day = z.toLocalDate()
    val now = java.time.LocalDate.now()
    val whenTxt = when (day) {
        now -> tr(R.string.today_c)
        now.minusDays(1) -> tr(R.string.yesterday)
        else -> day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
    } + " · " + time
    Column(Modifier.fillMaxWidth()) {
        Text(whenTxt, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(e.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (e.code != null) Danger else MaterialTheme.colorScheme.onSurface)
        Text(e.text, fontSize = 13.sp, color = FlamePale)
        if (e.code != null && app.openstove.data.Alarms.info(e.code) != null) {
            TextButton(onClick = { onCode(e.code) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text(tr(R.string.incident_details))
            }
        }
    }
}

/** Interrupteurs des notifications (anciennement dans une fenêtre). */
@Composable
internal fun NotificationSettings(alarmOnly: Boolean = false) {
    val ctx = LocalContext.current
    with(app.openstove.data.Alerts) {
        var alarm by remember { mutableStateOf(ctx.alarmOn) }
        var pellets by remember { mutableStateOf(ctx.pelletsOn) }
        var service by remember { mutableStateOf(ctx.serviceOn) }
        var probe by remember { mutableStateOf(ctx.probeOn) }
        val allowed = allowed(ctx)
        Column {
            Text(tr(R.string.menu_notifs), fontSize = 15.sp, color = FlamePale)
            Spacer(Modifier.height(4.dp))
            Text(tr(R.string.notif_info), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            @Composable
            fun line(label: String, value: Boolean, set: (Boolean) -> Unit) {
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                    androidx.compose.material3.Switch(value, set,
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = FlameBlue))
                }
            }
            line(tr(R.string.notif_alarm), alarm) { alarm = it; ctx.alarmOn = it }
            if (!alarmOnly) {
                line(tr(R.string.notif_pellets), pellets) { pellets = it; ctx.pelletsOn = it }
                line(tr(R.string.notif_service), service) { service = it; ctx.serviceOn = it }
                line(tr(R.string.notif_probe), probe) { probe = it; ctx.probeOn = it }
            }
            if (!allowed) {
                Spacer(Modifier.height(8.dp))
                Text(tr(R.string.notif_blocked), fontSize = 13.sp, color = Ember)
                TextButton(onClick = {
                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }) { Text(tr(R.string.open_settings)) }
            } else {
                TextButton(onClick = { test(ctx) }) { Text(tr(R.string.notif_test_btn)) }
            }
        }
    }
}
