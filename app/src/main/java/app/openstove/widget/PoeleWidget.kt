package app.openstove.widget

import app.openstove.R
import app.openstove.tr

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.openstove.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Couleur du widget en sombre et en clair. */
private class Tone(val dark: Color, val light: Color)

private val Bg = Tone(Color(0xFF05080F), Color(0xFFFFFFFF))
private val Blue = Tone(Color(0xFF3B82F6), Color(0xFF2563EB))
private val Sky = Tone(Color(0xFF60A5FA), Color(0xFF1D4ED8))
private val Pale = Tone(Color(0xFF93C5FD), Color(0xFF3F5F8F))
private val Dim = Tone(Color(0xFF6B7F9E), Color(0xFF6B7A90))
private val Ember = Tone(Color(0xFFFF8A3D), Color(0xFFEA580C))
private val Red = Tone(Color(0xFFFF6B6B), Color(0xFFDC2626))
private val Chip = Tone(Color(0xFF111A2B), Color(0xFFE1E9F5))
private val InkT = Tone(Color.White, Color(0xFF0F1B2D))

/** Suit le thème choisi dans l'appli ; « comme le téléphone » = bascule jour/nuit d'Android. */
private fun c(t: Tone): ColorProvider = when (app.openstove.data.Session.theme) {
    1 -> ColorProvider(t.light)
    2 -> ColorProvider(t.dark)
    else -> androidx.glance.color.ColorProvider(day = t.light, night = t.dark)
}

/** Facteur de taille choisi dans l'appli. */
private val K: Float get() = app.openstove.data.Session.uiScale

class PoeleWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode = SizeMode.Responsive(setOf(TINY, ROW, SMALL, WIDE, TALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val s = WidgetState.decode(currentState<Preferences>())
            val size = LocalSize.current
            when {
                size.height < SMALL.height -> if (size.width >= ROW.width) RowLayout(s) else Small(s)
                size.width < WIDE.width -> if (size.height >= TALL.height && size.width >= TALL.width) Tall(s) else Small(s)
                size.height >= TALL.height -> Tall(s)
                else -> Wide(s)
            }
        }
    }

    companion object {
        val TINY = DpSize(110.dp, 50.dp)
        val ROW = DpSize(200.dp, 50.dp)
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val TALL = DpSize(200.dp, 170.dp)
    }
}

private fun accent(s: WidgetState) = when {
    s.alarm != null -> Red
    s.heating -> Ember
    s.on -> Blue
    else -> Dim
}

private fun status(s: WidgetState) = when {
    s.alarm != null -> tr(R.string.st_alarm, s.alarm)
    s.busy -> tr(R.string.sending)
    else -> s.headline
}

private fun temp(s: WidgetState) =
    s.roomTemp?.let { String.format(Locale.getDefault(), "%.1f°", it) + if (s.probeLost) " ?" else "" } ?: "—"

@Composable
private fun Shell(content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().background(c(Bg)).cornerRadius(24.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) { content() }
}

@Composable
private fun Small(s: WidgetState) = Shell {
    Column(GlanceModifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(c(accent(s)))) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(status(s), maxLines = 1, style = TextStyle(color = c(Pale), fontSize = (11 * K).sp))
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(temp(s), style = TextStyle(color = c(InkT), fontSize = (34 * K).sp, fontWeight = FontWeight.Medium))
        val sp = s.pending ?: s.setpoint
        Text(if (sp != null) tr(R.string.setpoint_short, sp) else "", style = TextStyle(color = c(Sky), fontSize = (12 * K).sp))
    }
}

@Composable
private fun Wide(s: WidgetState) = Shell {
    Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(c(accent(s)))) {}
                    Spacer(GlanceModifier.width(6.dp))
                    Text(status(s), maxLines = 1, style = TextStyle(color = c(Pale), fontSize = (12 * K).sp))
                }
                Text(temp(s), maxLines = 1,
                    style = TextStyle(color = c(InkT), fontSize = (34 * K).sp, fontWeight = FontWeight.Medium))
            }
            Spacer(GlanceModifier.width(16.dp))
            SetpointControls(s)
        }
        Footer(s)
    }
}

@Composable
private fun Footer(s: WidgetState) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val foot = listOfNotNull(
                s.error,
                if (s.probeLost) tr(R.string.probe_lost) else null,
                if (s.pelletsLow) tr(R.string.pellets_low) else null,
                s.next?.let { "⏱ $it" },
            ).joinToString(" · ").ifEmpty { androidx.glance.LocalContext.current.getString(app.openstove.R.string.app_name) }
            Text(foot, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = c(if (s.error != null || s.probeLost || s.pelletsLow) Ember else Dim), fontSize = (11 * K).sp))
            Text(
                "⟳ " + if (s.updatedAt > 0) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(s.updatedAt)) else "",
                modifier = GlanceModifier.cornerRadius(10.dp).padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable(actionRunCallback<RefreshAction>()),
                style = TextStyle(color = c(Sky), fontSize = (11 * K).sp),
            )
        }
}

/** Une seule rangée de haut : température à gauche, consigne à droite. */
@Composable
private fun RowLayout(s: WidgetState) = Shell {
    Row(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(c(accent(s)))) {}
                Spacer(GlanceModifier.width(5.dp))
                Text(status(s), maxLines = 1, style = TextStyle(color = c(Pale), fontSize = (10 * K).sp))
            }
            Text(temp(s), maxLines = 1,
                style = TextStyle(color = c(InkT), fontSize = (26 * K).sp, fontWeight = FontWeight.Medium))
        }
        Spacer(GlanceModifier.width(14.dp))
        SetpointControls(s, key = 34)
    }
}

/** Plus haut que large : état et température en haut, consigne centrée dessous. */
@Composable
private fun Tall(s: WidgetState) = Shell {
    Column(GlanceModifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(c(accent(s)))) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(status(s), maxLines = 1, style = TextStyle(color = c(Pale), fontSize = (12 * K).sp))
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(temp(s), style = TextStyle(color = c(InkT), fontSize = (42 * K).sp, fontWeight = FontWeight.Medium))
        Spacer(GlanceModifier.defaultWeight())
        SetpointControls(s, key = 44)
        Spacer(GlanceModifier.height(8.dp))
        Footer(s)
    }
}

@Composable
private fun SetpointControls(s: WidgetState, key: Int = 40) {
    val sp = s.pending ?: s.setpoint
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundKey("−", -1, key)
        Spacer(GlanceModifier.width(4.dp))
        Column(GlanceModifier.width((52 * K).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(sp?.let { "$it°" } ?: "—",
                style = TextStyle(color = c(if (s.pending != null) Pale else Sky), fontSize = (24 * K).sp, fontWeight = FontWeight.Bold))
            Text(tr(R.string.setpoint_word), style = TextStyle(color = c(Dim), fontSize = (10 * K).sp))
        }
        Spacer(GlanceModifier.width(4.dp))
        RoundKey("+", +1, key)
    }
}

@Composable
private fun RoundKey(label: String, delta: Int, size: Int) {
    Box(
        GlanceModifier.size((size * K).dp).cornerRadius((size * K / 2).dp).background(c(Chip))
            .clickable(actionRunCallback<BumpAction>(actionParametersOf(DeltaKey to delta))),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = TextStyle(color = c(Sky), fontSize = (22 * K).sp, fontWeight = FontWeight.Bold)) }
}

private val DeltaKey = ActionParameters.Key<Int>("delta")

class BumpAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[DeltaKey] ?: return
        var target: Int? = null
        WidgetState.update(context) { s ->
            val base = s.pending ?: s.setpoint ?: return@update s
            val t = (base + delta).coerceIn(7, 30)
            target = t
            s.copy(pending = t, error = null)
        }
        target?.let { WidgetJobs.sendSetpoint(context, it) }
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetState.update(context) { it.copy(busy = true, error = null) }
        WidgetJobs.refreshNow(context)
    }
}

class PoeleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PoeleWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetJobs.schedulePeriodic(context)
        WidgetJobs.refreshNow(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // La surveillance continue : elle sert aussi aux notifications.
    }
}
