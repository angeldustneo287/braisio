package app.openstove.ui

import app.openstove.R
import app.openstove.tr

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openstove.data.AlarmInfo
import app.openstove.data.Alarms

/** Carte affichée sur l'écran principal quand le poêle est en alarme. */
@Composable
fun AlarmCard(
    code: String?, memory: Boolean, info: AlarmInfo? = Alarms.info(code),
    note: String? = null, clear: String = Alarms.HOW_TO_CLEAR,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Danger.copy(alpha = 0.10f))
            .border(1.dp, Danger.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CodeBadge(code ?: "?", Danger)
            Spacer(Modifier.width(12.dp))
            Text(info?.title ?: tr(R.string.unknown_alarm), fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                color = Ink, modifier = Modifier.weight(1f))
        }
        if (memory) {
            Spacer(Modifier.height(6.dp))
            Text(tr(R.string.alarm_memory), fontSize = 13.sp, color = Danger)
        }
        note?.let { Text(it, Modifier.padding(top = 10.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface) }
        if (info != null) AlarmDetails(info)
        Spacer(Modifier.height(12.dp))
        Text(clear, fontSize = 13.sp, color = FlamePale)
    }
}

@Composable
private fun AlarmDetails(info: AlarmInfo) {
    Spacer(Modifier.height(10.dp))
    Text(info.what, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
    if (info.you.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Text(tr(R.string.you_check), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = FlameSky)
        info.you.forEach { Bullet(it, FlameSky) }
    }
    if (info.tech.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            if (info.you.isEmpty()) tr(R.string.tech_only) else tr(R.string.tech_else),
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ember,
        )
        info.tech.forEach { Bullet(it, MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Bullet(text: String, color: Color) {
    Row(Modifier.padding(top = 4.dp)) {
        Text("•", color = color, fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
    }
}

@Composable
private fun CodeBadge(code: String, color: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.18f))
            .border(1.dp, color, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) { Text(code, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

/** Liste de tous les codes, dépliables. */
@Composable
fun AlarmsScreen(
    current: String?, list: List<AlarmInfo> = Alarms.all, intro: String = Alarms.HOW_TO_CLEAR, onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky)
            }
            Text(tr(R.string.menu_codes), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(intro, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp))
            }
            items(list, key = { it.code }) { a ->
                var open by remember { mutableStateOf(a.code == current) }
                val accent = if (a.code == current) Danger else FlameBlue
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, if (a.code == current) Danger else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(16.dp))
                        .clickable { open = !open }
                        .padding(14.dp)
                        .animateContentSize(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CodeBadge(a.code, accent)
                        Spacer(Modifier.width(12.dp))
                        Text(a.title, color = Ink, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (!a.stops) Text(tr(R.string.no_stop), fontSize = 11.sp, color = Ok)
                    }
                    if (open) AlarmDetails(a)
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
