package app.openstove.ui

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
import androidx.compose.ui.graphics.PathEffect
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
import java.time.format.TextStyle
import java.util.Locale

private fun kg(x: Double) = "%.2f".format(x).trimEnd('0').trimEnd('.', ',')
private fun num(s: String) = s.replace(',', '.').toFloatOrNull()

@Composable
fun HistoryScreen(vm: StoveVM, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }       // force le recalcul après un remplissage
    var days by remember { mutableIntStateOf(1) }
    val samples = remember(version, vm.lastUpdate) { History.load(ctx, History.startOfDay(31)) }
    var settings by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = FlameSky) }
            Text("Historique & granulés", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            TankCard(vm, samples, onChanged = { version++ }, onSettings = { settings = true })
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .padding(14.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Température", Modifier.weight(1f), fontSize = 15.sp, color = FlamePale)
                        Choice("24 h", days == 1) { days = 1 }
                        Spacer(Modifier.width(6.dp))
                        Choice("7 j", days == 7) { days = 7 }
                    }
                    Spacer(Modifier.height(10.dp))
                    val from = System.currentTimeMillis() - days * 86_400_000L
                    val shown = samples.filter { it.t >= from }
                    if (shown.size < 2) {
                        Text("Pas encore assez de relevés : l'historique se remplit tout seul " +
                            "(toutes les 15 min, même appli fermée).",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        TempChart(shown, from, days)
                        Legend()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ConsumptionCard(samples)
            Spacer(Modifier.height(8.dp))
            val (tank, lo, hi) = History.profile
            Text("Estimations : ${kg(lo)} kg/h (P1) à ${kg(hi)} kg/h (P4), réservoir ${kg(tank)} kg " +
                "(réglables avec ⚙). Relevés enregistrés sur ce téléphone uniquement.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 20.dp))
        }
    }
    if (settings) BagSettings { settings = false; version++ }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) FlameBlue else FlameBlue.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp),
    ) { Text(label, fontSize = 13.sp, color = if (selected) Color.White else FlameSky) }
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        .padding(14.dp)) { content() }
}

@Composable
private fun TankCard(vm: StoveVM, samples: List<Sample>, onChanged: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val s = vm.stove
    val rem = History.remaining(ctx, samples)?.let { if (s?.pellets == Pellets.EMPTY) 0.0 else it }
    Section {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Réservoir", Modifier.weight(1f), fontSize = 15.sp, color = FlamePale)
                TextButton(onClick = onSettings) { Text("⚙ Réglages", fontSize = 13.sp) }
            }
            if (rem == null) {
                Text("Indique quand tu remplis le réservoir : l'appli estimera ce qu'il reste.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("≈ ${kg(rem)} kg restants", fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    color = if (rem < 3) Ember else FlameSky)
                val p = s?.power ?: 2
                val h = rem / History.rate(p)
                Text("soit environ ${"%.0f".format(h)} h de chauffe à la puissance $p",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress = { (rem / History.TANK_KG).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = if (rem < 3) Ember else FlameBlue, drawStopIndicator = {})
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { History.addPellets(ctx, ctx.bagKg.toDouble()); onChanged() },
                    modifier = Modifier.weight(1f)) { Text("+1 sac versé") }
                OutlinedButton(onClick = { History.addPellets(ctx, History.TANK_KG); onChanged() },
                    modifier = Modifier.weight(1f)) { Text("Plein fait") }
            }
        }
    }
}

@Composable
private fun ConsumptionCard(samples: List<Sample>) {
    val ctx = LocalContext.current
    val now = System.currentTimeMillis()
    val today = History.burned(samples, History.startOfDay(0))
    val week = History.burned(samples, History.startOfDay(6))
    val month = History.burned(samples, History.startOfDay(29))
    val first = samples.firstOrNull()?.t
    Section {
        Column {
            Text("Consommation", fontSize = 15.sp, color = FlamePale)
            Spacer(Modifier.height(6.dp))
            @Composable
            fun line(label: String, v: Pair<Double, Double>) {
                val bags = v.second / ctx.bagKg
                val price = ctx.bagPrice.takeIf { it > 0 }?.let { " · ${"%.2f".format(bags * it)} €" } ?: ""
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(label, Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text("${"%.1f".format(v.first)} h · ${kg(v.second)} kg$price",
                        fontSize = 14.sp, color = FlameSky)
                }
            }
            line("Aujourd'hui", today)
            line("7 derniers jours", week)
            line("30 derniers jours", month)
            if (first != null && now - first < 6 * 86_400_000L) {
                Text("Suivi commencé le ${History.dayOf(first).let { "${it.dayOfMonth}/${it.monthValue}" }}",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (week.second >= 0.05) {
                Spacer(Modifier.height(10.dp))
                DayBars(samples)
            }
        }
    }
}

/** kg par jour sur 7 jours. */
@Composable
private fun DayBars(samples: List<Sample>) {
    val days = (6 downTo 0).map { d ->
        val from = History.startOfDay(d.toLong())
        val to = History.startOfDay(d - 1L)
        History.dayOf(from) to History.burned(samples, from, to).second
    }
    val max = maxOf(days.maxOf { it.second }, 1.0)
    Row(Modifier.fillMaxWidth().height(110.dp), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEachIndexed { i, (day, v) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (v >= 0.05) kg(v) else "", fontSize = 10.sp, color = FlamePale)
                Box(Modifier.fillMaxWidth().height((70 * v / max).dp.coerceAtLeast(2.dp))
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                    .background(if (i == 6) FlameBlue else FlameBlue.copy(alpha = 0.45f)))
                Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TempChart(samples: List<Sample>, from: Long, days: Int) {
    val to = System.currentTimeMillis()
    val temps = samples.map { it.room } + samples.map { it.setpoint.toDouble() }
    val lo = kotlin.math.floor(temps.min() - 0.5)
    val hi = kotlin.math.ceil(temps.max() + 0.5)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    Row {
        Column(Modifier.height(186.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text("${hi.toInt()}°", fontSize = 10.sp, color = FlamePale)
            Text("${lo.toInt()}°", fontSize = 10.sp, color = FlamePale)
        }
        Spacer(Modifier.width(6.dp))
        Canvas(Modifier.weight(1f).height(186.dp)) {
            fun x(t: Long) = ((t - from).toFloat() / (to - from)) * size.width
            val plotH = size.height - 14.sp.toPx()
            fun y(v: Double) = (plotH * (1 - (v - lo) / (hi - lo))).toFloat()
            // Périodes de chauffe
            for (i in 0 until samples.size - 1) {
                val a = samples[i]
                val b = samples[i + 1]
                if (a.burning && b.t - a.t < 3_600_000) {
                    drawRect(Ember.copy(alpha = 0.16f), Offset(x(a.t), 0f), Size(x(b.t) - x(a.t), plotH))
                }
            }
            // Repères : chaque 6 h (24 h) ou chaque jour (7 j)
            val step = if (days == 1) 6 * 3_600_000L else 86_400_000L
            var t = History.startOfDay(days.toLong())
            val paint = android.graphics.Paint().apply {
                color = labelColor; textSize = 10.sp.toPx(); isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val chartH = size.height - 14.sp.toPx()
            while (t < to) {
                if (t > from) {
                    drawLine(grid, Offset(x(t), 0f), Offset(x(t), chartH), 1f)
                    val d = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault())
                    val label = if (days == 1) "%02dh".format(d.hour)
                        else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3)
                    // 7 j : nom du jour centré sur sa journée
                    val lx = if (days == 1) x(t) else minOf(x(t + step / 2), size.width - 12f)
                    drawContext.canvas.nativeCanvas.drawText(label, lx, size.height - 2f, paint)
                }
                t += step
            }
            // Consigne (pointillés)
            val sp = Path()
            samples.forEachIndexed { i, s ->
                if (i == 0) sp.moveTo(x(s.t), y(s.setpoint.toDouble()))
                else { sp.lineTo(x(s.t), y(samples[i - 1].setpoint.toDouble())); sp.lineTo(x(s.t), y(s.setpoint.toDouble())) }
            }
            drawPath(sp, FlamePale.copy(alpha = 0.7f), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            // Température de la pièce (coupée s'il manque plus de 2 h de relevés)
            val tp = Path()
            samples.forEachIndexed { i, s ->
                if (i == 0 || s.t - samples[i - 1].t > 2 * 3_600_000) tp.moveTo(x(s.t), y(s.room)) else tp.lineTo(x(s.t), y(s.room))
            }
            drawPath(tp, FlameSky, style = Stroke(5f))
        }
    }
}

@Composable
private fun Legend() {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(3.dp).background(FlameSky))
        Text(" pièce   ", fontSize = 11.sp, color = FlamePale)
        Box(Modifier.width(14.dp).height(2.dp).background(FlamePale.copy(alpha = 0.7f)))
        Text(" consigne   ", fontSize = 11.sp, color = FlamePale)
        Box(Modifier.width(14.dp).height(10.dp).background(Ember.copy(alpha = 0.3f)))
        Text(" poêle en chauffe", fontSize = 11.sp, color = FlamePale)
    }
}

@Composable
private fun BagSettings(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var weight by remember { mutableStateOf(ctx.bagKg.toString()) }
    var price by remember { mutableStateOf(ctx.bagPrice.takeIf { it > 0 }?.let { "%.2f".format(it) } ?: "") }
    val (t0, lo0, hi0) = History.profile
    var tank by remember { mutableStateOf(kg(t0)) }
    var lo by remember { mutableStateOf(kg(lo0)) }
    var hi by remember { mutableStateOf(kg(hi0)) }
    fun dec(s: String) = s.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Granulés et poêle") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text("Fiche technique du poêle (notice ou site du fabricant)", fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(tank, { tank = dec(it) }, label = { Text("Capacité du réservoir (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(lo, { lo = dec(it) }, label = { Text("Consommation puissance mini (kg/h)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(hi, { hi = dec(it) }, label = { Text("Consommation puissance maxi (kg/h)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Spacer(Modifier.height(12.dp))
                Text("Sacs", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(weight, { weight = it.filter(Char::isDigit).take(2) }, label = { Text("Poids d'un sac (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(price, { price = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6) },
                    label = { Text("Prix d'un sac (€, facultatif)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                weight.toIntOrNull()?.takeIf { it in 5..30 }?.let { ctx.bagKg = it }
                val t = num(tank)?.takeIf { it in 5f..200f } ?: t0.toFloat()
                val a = num(lo)?.takeIf { it in 0.1f..10f } ?: lo0.toFloat()
                val b = num(hi)?.takeIf { it in a..10f } ?: maxOf(a, hi0.toFloat())
                History.saveProfile(ctx, t, a, b)
                ctx.bagPrice = price.replace(',', '.').toFloatOrNull() ?: 0f
                onClose()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
    )
}
