package app.openstove

import android.os.Bundle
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
            val base = LocalDensity.current
            val density = Density(base.density * scale, base.fontScale)
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalUiScale provides UiScale(scale) { scale = it; Session.uiScale = it },
            ) { PoeleTheme {
                var logged by remember { mutableStateOf(Session.credentials != null) }
                if (logged) {
                    StoveScreen(onLogout = { Session.logout(); logged = false })
                } else {
                    LoginScreen(onLoggedIn = {
                        logged = true
                        app.openstove.widget.WidgetJobs.schedulePeriodic(this@MainActivity)
                    })
                }
            } }
        }
    }
}
