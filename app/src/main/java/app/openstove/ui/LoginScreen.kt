package app.openstove.ui

import app.openstove.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import app.openstove.R
import app.openstove.data.Bridge
import app.openstove.data.Session
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(onLoggedIn: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // null = Piazzetta (toutes les fonctions) ; sinon une autre marque, en lecture seule
    var brand by remember { mutableStateOf<app.openstove.data.Brand?>(null) }
    var pickBrand by remember { mutableStateOf(false) }
    if (pickBrand) BrandDialog(brand, onPick = { brand = it; error = null; pickBrand = false }, onDismiss = { pickBrand = false })
    var guide by remember { mutableStateOf(false) }
    if (guide) {
        SetupGuide(onBack = { guide = false })
        return
    }
    // Serveur en panne au point de refuser la connexion : le poêle déjà connu reste utilisable en Bluetooth
    val appCtx = app.openstove.PoeleApp.ctx
    val btKnown = remember { app.openstove.data.Bluetooth.supported(appCtx) && app.openstove.data.Bluetooth.stoves(appCtx).any { it.ready } }
    var bt by remember { mutableStateOf(false) }
    if (bt) {
        if (app.openstove.data.Bluetooth.piazzetta(appCtx) != null) StoveScreen(onLogout = { bt = false }, btOnly = true)
        else BluetoothScreen { bt = false }
        return
    }
    var accepted by remember { mutableStateOf(Session.disclaimerAccepted) }
    val activity = androidx.activity.compose.LocalActivity.current
    if (!accepted) DisclaimerDialog(
        onAccept = { Session.disclaimerAccepted = true; accepted = true },
        onRefuse = { activity?.finish() },
    )

    fun submit() {
        if (busy || email.isBlank() || password.isBlank()) return
        busy = true; error = null
        scope.launch {
            val b = brand
            if (b == null) runCatching { Bridge.login(email.trim(), password, Session.appId) }
                .onSuccess { onLoggedIn() }
                .onFailure { error = it.message ?: tr(R.string.login_failed) }
            else runCatching { app.openstove.data.AguaClient(b, Session.appId, email.trim(), password).login() }
                .onSuccess {
                    app.openstove.data.Trial.save(app.openstove.PoeleApp.ctx, app.openstove.data.Trial.Account(b, email.trim(), password))
                    onLoggedIn()
                }
                .onFailure { error = aguaError(it) }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding()
            .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_launcher_fg), null, Modifier.size(120.dp))
        Text(androidx.compose.ui.res.stringResource(R.string.app_name), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        Spacer(Modifier.height(6.dp))
        Text(
            brand?.let { tr(R.string.login_hint_brand, it.label) } ?: tr(R.string.login_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        androidx.compose.material3.OutlinedButton(onClick = { pickBrand = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(tr(R.string.brand_button, brand?.label ?: PIAZZETTA))
        }
        if (brand != null) { Spacer(Modifier.height(8.dp)); TrialNotice(brand) }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            email, { email = it }, Modifier.fillMaxWidth(),
            label = { Text(tr(R.string.email)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(),
            label = { Text(tr(R.string.password)) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text(tr(R.string.login), fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (btKnown) androidx.compose.material3.TextButton(onClick = { bt = true }) { Text(tr(if (app.openstove.data.Bluetooth.piazzetta(appCtx) != null) R.string.bt_use else R.string.bt_read), color = FlameSky) }
        // Le guide d'installation ne concerne que MyPiazzetta
        if (brand == null) androidx.compose.material3.TextButton(onClick = { guide = true }) {
            Text(tr(R.string.login_no_account), color = FlameSky, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
