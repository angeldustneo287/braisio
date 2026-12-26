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
import java.time.format.TextStyle
import java.util.Locale

private fun hm(h: Double): String {
    val m = Math.round(h * 60).toInt()
    return if (m < 60) "$m min" else "%d h %02d".format(m / 60, m % 60)
}

private fun deg(x: Double) = "%.1f".format(x)

/** « Aujourd'hui », « Hier », « sam. 6 déc. » ou « 30 nov. – 6 déc. ». */
@Composable
private fun periodLabel(days: Int, back: Int, from: Long, to: Long): String {
    val loc = Locale.getDefault()
    val day = java.time.format.DateTimeFormatter.ofPattern(
        android.text.format.DateFormat.getBestDateTimePattern(loc, "EEEdMMM"), loc)
    val short = java.time.format.DateTimeFormatter.ofPattern(
        android.text.format.DateFormat.getBestDateTimePattern(loc, "dMMM"), loc)
    return when {
        days == 1 && back == 0 -> tr(R.string.today_c)
        days == 1 && back == 1 -> tr(R.string.yesterday)
        days == 1 -> History.dayOf(from).format(day)
        back == 0 -> tr(R.string.last7)
        else -> History.dayOf(from).format(short) + " – " + History.dayOf(to - 1).format(short)
    }
}

private fun kg(x: Double) = "%.2f".format(x).trimEnd('0').trimEnd('.', ',')
private fun num(s: String) = s.replace(',', '.').toFloatOrNull()

@Composable
fun HistoryScreen(vm: StoveVM, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }       // force le recalcul après un remplissage
    var days by remember { mutableIntStateOf(1) }
    var back by remember { mutableIntStateOf(0) }           // 0 = aujourd'hui / cette semaine, 1 = la précédente…
    val samples = remember(version, vm.lastUpdate) { History.load(ctx, History.startOfDay(31)) }
    var settings by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky) }
            Text(tr(R.string.menu_history), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
            // Export CSV de tous les relevés (dans Téléchargements)
            TextButton(onClick = {
                val msg = runCatching { app.openstove.data.Export.save(ctx) }
                    .fold({ name -> name?.let { tr(R.string.export_done, it) } }, { tr(R.string.export_failed) })
                if (msg != null) android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
            }) { Text(tr(R.string.export_btn)) }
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
                        Text(tr(R.string.temperature), Modifier.weight(1f), fontSize = 15.sp, color = FlamePale)
                        Choice(tr(R.string.d24), days == 1) { days = 1; back = 0 }
                        Spacer(Modifier.width(6.dp))
                        Choice(tr(R.string.d7), days == 7) { days = 7; back = 0 }
                    }
                    // Jour (ou semaine) affiché : minuit à minuit, navigation vers les précédents
                    val from = if (days == 1) History.startOfDay(back.toLong()) else History.startOfDay(6L + 7 * back)
                    val to = if (days == 1) History.startOfDay(back - 1L) else History.startOfDay(7L * back - 1)
                    val first = samples.firstOrNull()?.t
                    val canBack = first != null && first < from && (if (days == 1) back < 30 else back < 3)
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { back++ }, enabled = canBack) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr(R.string.prev_period),
                                tint = if (canBack) FlameSky else FlameSky.copy(alpha = 0.25f))
                        }
                        Text(periodLabel(days, back, from, to), Modifier.weight(1f), textAlign = TextAlign.Center,
                            fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                        IconButton(onClick = { back-- }, enabled = back > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr(R.string.next_period),
                                tint = if (back > 0) FlameSky else FlameSky.copy(alpha = 0.25f))
                        }
                    }
                    val shown = samples.filter { it.t in from until to }
                    if (shown.size < 2) {
                        Text(tr(R.string.hist_empty),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        // Relevé juste avant et juste après la période : la courbe touche les bords
                        val ext = buildList {
                            samples.lastOrNull { it.t < from }?.let(::add)
                            addAll(shown)
                            samples.firstOrNull { it.t >= to }?.let(::add)
                        }
                        TempChart(ext, History.tankLevel(ctx, samples, from, to), from, to, days)
                        Legend()
                        val heat = History.burned(samples, from, to)
                        // Lecture à 0 °C = sonde mal lue : ignorée
                        val rooms = shown.map { it.room }.filter { it > 0 }.ifEmpty { listOf(0.0) }
                        val lo = rooms.min()
                        val hi = rooms.max()
                        Text(tr(R.string.hist_summary, hm(heat.first), kg(heat.second), deg(lo), deg(hi)),
                            fontSize = 13.sp, color = FlamePale, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ConsumptionCard(samples, if (days == 1) back else -1) { d -> days = 1; back = d }
            Spacer(Modifier.height(8.dp))
            val (tank, lo, hi) = History.profile
            Text(tr(R.string.estimates, kg(lo), kg(hi), kg(tank)),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            History.lastCalibration(ctx)?.let { (t, f) ->
                val pct = Math.round((f - 1) * 100).toInt()
                val day = History.dayOf(t).format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT))
                Text(tr(R.string.calib_last, day, (if (pct >= 0) "+" else "") + pct),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(20.dp))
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
                Text(tr(R.string.tank), Modifier.weight(1f), fontSize = 15.sp, color = FlamePale)
                TextButton(onClick = onSettings) { Text(tr(R.string.settings_btn), fontSize = 13.sp) }
            }
            if (rem == null) {
                Text(tr(R.string.tank_hint),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(tr(R.string.remaining, kg(rem)), fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    color = if (rem < 3) Ember else FlameSky)
                val p = s?.power ?: 2
                val h = rem / History.rate(p)
                Text(tr(R.string.hours_left, "%.0f".format(h), p),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress = { (rem / History.TANK_KG).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = if (rem < 3) Ember else FlameBlue, drawStopIndicator = {})
            }
            // Plein fait : l'heure du dernier plein confirme qu'il est bien pris en compte
            var tick by remember { mutableIntStateOf(0) }
            val last = remember(tick) { History.lastFill(ctx)?.first }
            Button(onClick = {
                val added = History.addPellets(ctx, History.TANK_KG, full = true)
                android.widget.Toast.makeText(ctx,
                    if (added == null) tr(R.string.full_already) else tr(R.string.full_done, kg(added), kg(History.TANK_KG)),
                    android.widget.Toast.LENGTH_LONG).show()
                tick++; onChanged()
            },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) { Text(tr(R.string.full)) }
            if (last != null) {
                val z = java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault())
                val time = z.format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))
                val day = z.toLocalDate()
                val whenTxt = when (day) {
                    java.time.LocalDate.now() -> tr(R.string.today) + " " + tr(R.string.at_clock, time)
                    java.time.LocalDate.now().minusDays(1) -> tr(R.string.yesterday).lowercase() + " " + tr(R.string.at_clock, time)
                    else -> day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT)) + " " + tr(R.string.at_clock, time)
                }
                val addedTxt = History.lastAdded(ctx)?.let { " (+" + kg(it) + " kg)" } ?: ""
                Text(tr(R.string.last_full, whenTxt) + addedTxt, fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ConsumptionCard(samples: List<Sample>, shownDay: Int, onDay: (Int) -> Unit) {
    val ctx = LocalContext.current
    val now = System.currentTimeMillis()
    val today = History.burned(samples, History.startOfDay(0))
    val week = History.burned(samples, History.startOfDay(6))
    val month = History.burned(samples, History.startOfDay(29))
    val first = samples.firstOrNull()?.t
    Section {
        Column {
            Text(tr(R.string.consumption), fontSize = 15.sp, color = FlamePale)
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
            line(tr(R.string.today_c), today)
            line(tr(R.string.last7), week)
            line(tr(R.string.last30), month)
            if (first != null && now - first < 6 * 86_400_000L) {
                Text(tr(R.string.since, History.dayOf(first).format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT))),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (week.second >= 0.05) {
                Spacer(Modifier.height(10.dp))
                DayBars(samples, shownDay, onDay)
            }
        }
    }
}

/** kg par jour sur 7 jours. */
@Composable
private fun DayBars(samples: List<Sample>, shownDay: Int, onDay: (Int) -> Unit) {
    val days = (6 downTo 0).map { d ->
        val from = History.startOfDay(d.toLong())
        val to = History.startOfDay(d - 1L)
        History.dayOf(from) to History.burned(samples, from, to).second
    }
    val max = maxOf(days.maxOf { it.second }, 1.0)
    Row(Modifier.fillMaxWidth().height(110.dp), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEachIndexed { i, (day, v) ->
            // Toucher une barre affiche ce jour-là dans le graphique
            Column(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onDay(6 - i) },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (v >= 0.05) kg(v) else "", fontSize = 10.sp, color = FlamePale)
                Box(Modifier.fillMaxWidth().height((70 * v / max).dp.coerceAtLeast(2.dp))
                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                    .background(if (6 - i == shownDay) FlameBlue else FlameBlue.copy(alpha = 0.45f)))
                Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TempChart(samples: List<Sample>, pellets: List<Pair<Long, Double>>, from: Long, to: Long, days: Int) {
    // Courbe de la pièce sans les lectures à 0 °C (sonde mal lue)
    val roomSamples = samples.filter { it.room > 0 }.ifEmpty { samples }
    val temps = smooth(roomSamples.map { it.room })
    // Échelles fixes pour comparer les jours : 15–25 °C (pas de 2) et 0–15 kg (pas de 3), 5 intervalles
    // alignés sur les mêmes lignes. Élargies par pas entiers seulement si les valeurs en sortent.
    val lo = minOf(15.0, kotlin.math.floor(temps.min()))
    val tStep = kotlin.math.ceil((maxOf(25.0, temps.max()) - lo) / 5)
    val hi = lo + 5 * tStep
    val kStep = kotlin.math.ceil(maxOf(15.0, History.TANK_KG) / 5)
    val kgMax = 5 * kStep
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val ember = Ember
    val sky = FlameSky
    val paleArgb = FlamePale.toArgb()
    val emberArgb = ember.toArgb()
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val padL = 28.dp.toPx()
        val padR = 36.dp.toPx()
        val top = 6.dp.toPx()
        val plotW = size.width - padL - padR
        val plotB = size.height - 14.sp.toPx()
        val plotH = plotB - top
        fun x(t: Long) = padL + ((t - from).toFloat() / (to - from)) * plotW
        fun y(v: Double) = (top + plotH * (1 - (v - lo) / (hi - lo))).toFloat()
        fun yk(v: Double) = (top + plotH * (1 - v / kgMax)).toFloat()
        val nc = drawContext.canvas.nativeCanvas
        val small = 10.sp.toPx()
        val left = android.graphics.Paint().apply {
            color = paleArgb; textSize = small; isAntiAlias = true; textAlign = android.graphics.Paint.Align.RIGHT }
        val right = android.graphics.Paint().apply {
            color = emberArgb; textSize = small; isAntiAlias = true; textAlign = android.graphics.Paint.Align.LEFT }
        fun n(v: Double) = if (v % 1.0 == 0.0) "${v.toInt()}" else "%.1f".format(v)
        // Lignes horizontales et graduations : °C à gauche, kg à droite
        for (k in 0..5) {
            val gy = top + plotH * (1 - k / 5f)
            drawLine(grid.copy(alpha = 0.5f), Offset(padL, gy), Offset(padL + plotW, gy), 1f)
            nc.drawText(n(lo + k * tStep) + "°", padL - 6.dp.toPx(), gy + small / 3, left)
            nc.drawText(n(k * kStep) + " kg", padL + plotW + 6.dp.toPx(), gy + small / 3, right)
        }
        clipRect(padL, 0f, padL + plotW, size.height) {
            // Périodes de chauffe
            for (i in 0 until samples.size - 1) {
                val a = samples[i]
                val b = samples[i + 1]
                if (a.burning && b.t - a.t < 3_600_000) {
                    drawRect(ember.copy(alpha = 0.16f), Offset(x(a.t), top), Size(x(b.t) - x(a.t), plotH))
                }
            }
            // Repères : chaque 6 h (24 h) ou chaque jour (7 j)
            val step = if (days == 1) 6 * 3_600_000L else 86_400_000L
            var t = from
            val paint = android.graphics.Paint().apply {
                color = labelColor; textSize = small; isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
            }
            while (t < to) {
                if (t > from) {
                    drawLine(grid, Offset(x(t), top), Offset(x(t), plotB), 1f)
                    val d = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault())
                    val label = if (days == 1) "%02dh".format(d.hour)
                        else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3)
                    // 7 j : nom du jour centré sur sa journée
                    val lx = if (days == 1) x(t) else minOf(x(t + step / 2), padL + plotW - 12f)
                    nc.drawText(label, lx, size.height - 2f, paint)
                }
                t += step
            }
            // Niveau du réservoir (remonte d'un coup à chaque sac versé)
            val gp = Path()
            pellets.forEachIndexed { i, (t, v) -> if (i == 0) gp.moveTo(x(t), yk(v)) else gp.lineTo(x(t), yk(v)) }
            drawPath(gp, ember, style = Stroke(3f))
            // Température de la pièce : lissée et continue (les trous sans relevé sont reliés)
            val tp = curve(roomSamples.mapIndexed { i, s -> Offset(x(s.t), y(temps[i])) })
            drawPath(tp, sky, style = Stroke(5f))
        }
    }
}

/** Moyenne glissante sur 5 relevés : gomme les marches de 0,5 °C du capteur. */
private fun smooth(v: List<Double>): List<Double> = v.indices.map { i ->
    val a = maxOf(0, i - 2); val b = minOf(v.size - 1, i + 2)
    (a..b).sumOf { v[it] } / (b - a + 1)
}

/** Courbe arrondie passant près des points (Bézier par les milieux). */
private fun curve(p: List<Offset>): Path = Path().apply {
    if (p.isEmpty()) return@apply
    moveTo(p[0].x, p[0].y)
    for (i in 1 until p.size - 1) {
        quadraticTo(p[i].x, p[i].y, (p[i].x + p[i + 1].x) / 2, (p[i].y + p[i + 1].y) / 2)
    }
    if (p.size > 1) lineTo(p.last().x, p.last().y)
}

@Composable
private fun Legend() {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(3.dp).background(FlameSky))
        Text(" " + tr(R.string.legend_room) + "   ", fontSize = 11.sp, color = FlamePale)
        Box(Modifier.width(14.dp).height(2.dp).background(Ember))
        Text(" " + tr(R.string.legend_pellets) + "   ", fontSize = 11.sp, color = FlamePale)
        Box(Modifier.width(14.dp).height(10.dp).background(Ember.copy(alpha = 0.3f)))
        Text(" " + tr(R.string.legend_heating), fontSize = 11.sp, color = FlamePale)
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
    var ign by remember { mutableStateOf(kg(History.IGNITE_KG)) }
    fun dec(s: String) = s.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr(R.string.settings_title)) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text(tr(R.string.datasheet), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(tank, { tank = dec(it) }, label = { Text(tr(R.string.tank_cap)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(lo, { lo = dec(it) }, label = { Text(tr(R.string.cons_min)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(hi, { hi = dec(it) }, label = { Text(tr(R.string.cons_max)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(ign, { ign = dec(it) }, label = { Text(tr(R.string.cons_ignite)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Text(tr(R.string.calib_help), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(12.dp))
                Text(tr(R.string.bags), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(weight, { weight = it.filter(Char::isDigit).take(2) }, label = { Text(tr(R.string.bag_weight)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(price, { price = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6) },
                    label = { Text(tr(R.string.bag_price)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                weight.toIntOrNull()?.takeIf { it in 5..30 }?.let { ctx.bagKg = it }
                val t = num(tank)?.takeIf { it in 5f..200f } ?: t0.toFloat()
                val a = num(lo)?.takeIf { it in 0.1f..10f } ?: lo0.toFloat()
                val b = num(hi)?.takeIf { it in a..10f } ?: maxOf(a, hi0.toFloat())
                val g = num(ign)?.takeIf { it in 0f..3f } ?: History.IGNITE_KG.toFloat()
                History.saveProfile(ctx, t, a, b, g)
                ctx.bagPrice = price.replace(',', '.').toFloatOrNull() ?: 0f
                onClose()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr(R.string.cancel)) } },
    )
}
