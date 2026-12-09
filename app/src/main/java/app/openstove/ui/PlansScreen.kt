package app.openstove.ui

import android.app.TimePickerDialog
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openstove.data.Program
import java.time.LocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlansScreen(vm: StoveVM, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val programs = vm.stove?.programs.orEmpty()
    var editing by remember { mutableStateOf<Program?>(null) }
    val busy = vm.sending != null

    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = FlameSky)
            }
            Text("Plannings", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        Box(Modifier.fillMaxWidth().height(22.dp).padding(horizontal = 20.dp)) {
            vm.sending?.let {
                Column {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = FlameBlue)
                    Text("$it…", fontSize = 12.sp, color = FlamePale)
                }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            vm.error?.let {
                Text(it, color = Danger, fontSize = 14.sp, modifier = Modifier.clickable { vm.clearError() })
            }
            NextLine(programs)
            WeekView(programs) { editing = it }
            Text("Programmes", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            programs.forEach { p ->
                ProgramRow(p, busy,
                    onToggle = { on -> vm.saveProgram(p.copy(enabled = on)) },
                    onClick = { editing = p })
            }
            Text(
                "Le poêle s'allume à l'heure de début et s'éteint à l'heure de fin, les jours choisis, " +
                    "avec la température et la puissance du programme. Tous les réglages se font par pas de 10 minutes.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }
    }

    editing?.let { p ->
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            ProgramEditor(p, busy,
                onSave = { np -> vm.saveProgram(np) { ok -> if (ok) editing = null } },
                onClear = { vm.saveProgram(p.cleared()) { ok -> if (ok) editing = null } },
                onCancel = { editing = null })
        }
    }
}

@Composable
fun NextLine(programs: List<Program>, fontSize: Int = 15) {
    val running = Program.running(programs)
    val next = Program.next(programs)
    val text = when {
        running != null -> "En cours : ${running.label} jusqu'à ${Program.time(running.stop)} (${running.temp} °C)"
        next != null -> {
            val (p, at) = next
            val today = LocalDateTime.now().toLocalDate()
            val day = when (at.toLocalDate()) {
                today -> "aujourd'hui"
                today.plusDays(1) -> "demain"
                else -> Program.dayName(at.dayOfWeek)
            }
            "Prochain allumage : $day à ${Program.time(p.start)} (${p.label}, ${p.temp} °C)"
        }
        programs.any { it.enabled && !it.isEmpty } -> "Aucun allumage prévu cette semaine"
        else -> "Aucun planning actif : le poêle ne s'allume que quand tu le décides."
    }
    Text(text, color = FlamePale, fontSize = fontSize.sp)
}

/** Semaine en un coup d'œil : une ligne par jour, les plages programmées en bleu. */
@Composable
private fun WeekView(programs: List<Program>, onTap: (Program) -> Unit) {
    val today = LocalDateTime.now().dayOfWeek.value - 1
    val outline = MaterialTheme.colorScheme.outlineVariant
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, outline, RoundedCornerShape(20.dp))
            .padding(14.dp),
    ) {
        Row {
            Spacer(Modifier.width(40.dp))
            listOf("0h", "6h", "12h", "18h", "24h").forEachIndexed { i, t ->
                Text(t, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = if (i == 4) TextAlign.End else TextAlign.Start)
            }
        }
        for (d in 0..6) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Program.DAY_SHORT[d], Modifier.width(40.dp), fontSize = 12.sp,
                    color = if (d == today) FlameSky else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal)
                val blocks = programs.filter { !it.isEmpty && it.hasDay(d) }
                Canvas(Modifier.weight(1f).height(18.dp)) {
                    val w = size.width
                    drawRoundRect(Color(0xFF111A2B), cornerRadius = CornerRadius(6f, 6f))
                    for (q in 1..3) drawLine(Color(0xFF1C2A44), Offset(w * q / 4, 0f), Offset(w * q / 4, size.height))
                    blocks.forEach { p ->
                        val x0 = w * p.start / 144f
                        val x1 = w * p.stop.coerceAtLeast(p.start + 1) / 144f
                        drawRoundRect(
                            if (p.enabled) FlameBlue else Color(0xFF2A3A55),
                            Offset(x0, 0f), Size(x1 - x0, size.height), CornerRadius(6f, 6f),
                        )
                    }
                    if (d == today) {
                        val now = LocalDateTime.now()
                        val x = w * (now.hour * 60 + now.minute) / 1440f
                        drawLine(Color.White, Offset(x, -2f), Offset(x, size.height + 2f), 3f)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramRow(p: Program, busy: Boolean, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, if (p.enabled && !p.isEmpty) FlameBlue.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(if (p.enabled && !p.isEmpty) FlameBlue else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) { Text(p.label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (p.isEmpty) {
                Text("Vide", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                Text("Touche pour le créer", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            } else {
                Text(p.hoursLabel(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text("${p.daysLabel()} · ${p.temp} °C · puissance ${p.power}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }
        if (!p.isEmpty) {
            Switch(
                checked = p.enabled, onCheckedChange = onToggle, enabled = !busy,
                colors = SwitchDefaults.colors(checkedTrackColor = FlameBlue),
            )
        }
    }
}

@Composable
private fun ProgramEditor(
    initial: Program,
    busy: Boolean,
    onSave: (Program) -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
) {
    val fresh = initial.isEmpty
    var p by remember {
        mutableStateOf(
            if (fresh) initial.copy(enabled = true, start = 39, stop = 51, temp = 20, power = 3,
                days = if (initial.days == 0) 0x1F else initial.days)
            else initial,
        )
    }
    val valid = p.days != 0 && p.stop > p.start
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text(if (fresh) "Nouveau programme ${p.label}" else "Programme ${p.label}",
            fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        Spacer(Modifier.height(18.dp))

        Label("Jours")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (d in 0..6) {
                val on = p.hasDay(d)
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) FlameBlue else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { p = p.copy(days = p.days xor (1 shl d)) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Program.DAY_LETTER[d], color = if (on) Color.White else FlameSky,
                        fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            QuickDays("Semaine") { p = p.copy(days = 0x1F) }
            QuickDays("Week-end") { p = p.copy(days = 0x60) }
            QuickDays("Tous") { p = p.copy(days = 0x7F) }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeField("Allumage", p.start, Modifier.weight(1f)) { p = p.copy(start = it) }
            TimeField("Extinction", p.stop, Modifier.weight(1f)) { p = p.copy(stop = it) }
        }
        if (p.stop <= p.start) {
            Text("L'extinction doit être après l'allumage. Pour passer minuit, fais deux programmes.",
                color = Ember, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }

        Spacer(Modifier.height(14.dp))
        Label("Température")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${p.temp} °C", fontSize = 28.sp, color = FlameSky, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f))
            Stepper("−", p.temp > 7) { p = p.copy(temp = p.temp - 1) }
            Spacer(Modifier.width(12.dp))
            Stepper("+", p.temp < 30) { p = p.copy(temp = p.temp + 1) }
        }

        Spacer(Modifier.height(14.dp))
        Label("Puissance")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (n in 1..4) {
                val sel = n == p.power
                Box(
                    Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (sel) FlameBlue else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { p = p.copy(power = n) },
                    contentAlignment = Alignment.Center,
                ) { Text("$n", color = if (sel) Color.White else FlameSky, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Programme actif", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
            Switch(p.enabled, { p = p.copy(enabled = it) },
                colors = SwitchDefaults.colors(checkedTrackColor = FlameBlue))
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { onSave(p) }, enabled = valid && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
        ) { Text(if (busy) "Envoi au poêle…" else "Enregistrer", fontSize = 16.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (!fresh) TextButton(onClick = onClear, enabled = !busy) { Text("Supprimer", color = Danger) }
            else Spacer(Modifier)
            TextButton(onClick = onCancel) { Text("Annuler") }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun QuickDays(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, fontSize = 13.sp) }
}

@Composable
private fun TimeField(label: String, slot: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    Column(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable {
                TimePickerDialog(ctx, android.R.style.Theme_Material_Dialog, { _, h, m ->
                    // Le poêle compte par pas de 10 min, jusqu'à 23:50.
                    onPick(((h * 60 + m + 5) / 10).coerceAtMost(143))
                }, slot * 10 / 60, slot * 10 % 60, true).show()
            }
            .padding(12.dp),
    ) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Program.time(slot), fontSize = 26.sp, color = Color.White, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Stepper(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .border(1.5.dp, if (enabled) FlameBlue else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 24.sp, color = if (enabled) FlameSky else MaterialTheme.colorScheme.outline) }
}
