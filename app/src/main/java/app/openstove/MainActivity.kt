package app.openstove

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import app.openstove.ui.LocalUiScale
import app.openstove.ui.UiScale
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.openstove.data.Session
import app.openstove.ui.LoginScreen
import app.openstove.ui.PoeleTheme
import app.openstove.ui.StoveScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var scale by remember { mutableStateOf(Session.uiScale) }
            var theme by remember { mutableStateOf(Session.theme) }
            val dark = when (theme) { 1 -> false; 2 -> true; else -> androidx.compose.foundation.isSystemInDarkTheme() }
            androidx.compose.runtime.LaunchedEffect(dark) {
                // Icônes de la barre d'état lisibles sur le fond choisi, même si le téléphone est dans l'autre mode.
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            val base = LocalDensity.current
            val density = Density(base.density * scale, base.fontScale)
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalUiScale provides UiScale(scale) { scale = it; Session.uiScale = it },
                app.openstove.ui.LocalThemeChoice provides app.openstove.ui.ThemeChoice(theme) {
                    theme = it; Session.theme = it
                    // Le widget suit aussi le thème.
                    lifecycleScope.launch { app.openstove.widget.WidgetState.update(this@MainActivity) { s -> s } }
                },
            ) { PoeleTheme(theme) {
                var logged by remember { mutableStateOf(Session.credentials != null) }
                // Autre marque que Piazzetta : écran à part, en lecture seule
                var trial by remember { mutableStateOf(app.openstove.data.Trial.account(this@MainActivity) != null) }
                if (trial && !logged) {
                    app.openstove.ui.TrialScreen(onLogout = {
                        app.openstove.data.Trial.logout(this@MainActivity); viewModelStore.clear(); trial = false
                    })
                } else if (logged) {
                    StoveScreen(onLogout = { Session.logout(); logged = false })
                } else {
                    LoginScreen(onLoggedIn = {
                        if (Session.credentials == null) trial = true else {
                            logged = true
                            app.openstove.widget.WidgetJobs.schedulePeriodic(this@MainActivity)
                        }
                    })
                }
            } }
        }
    }
}
