package app.openstove.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.openstove.R
import app.openstove.data.Setting
import app.openstove.data.TestId
import app.openstove.data.TestKind
import app.openstove.tr

/** Tous les essais au même endroit, pour toutes les marques, et un seul rapport à partager. */
@Composable
fun TestsScreen(idDevice: String?, onBack: () -> Unit, vm: TestsVM = viewModel()) {
    LaunchedEffect(idDevice) { vm.open(idDevice) }
    DisposableEffect(Unit) { onDispose { vm.leave() } }
    // Un essai qui agit sur le poêle doit pouvoir remettre le réglage d'avant
    val back = { if (!vm.acting) onBack() }
    BackHandler(onBack = back)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var denied by remember { mutableStateOf(false) }
    var next by remember { mutableStateOf<() -> Unit>({}) }
    val bt = rememberBluetooth({ denied = true }) { denied = false; next() }
    val run: (Boolean, () -> Unit) -> Unit = { needBt, what -> if (needBt) { next = what; bt() } else what() }
    var confirm by remember { mutableStateOf(false) }
    val tests = TestId.entries.filter(vm::visible)

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, enabled = !vm.acting) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back), tint = FlameSky) }
            Text(tr(R.string.menu_report), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlameSky)
        }
        if (vm.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = FlameBlue)
            Text(tr(R.string.tests_running), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), fontSize = 13.sp, color = FlameSky)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.tests_intro), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
            vm.undo?.let { u ->
                Box1 {
                    val name = tr(if (u.setting == Setting.TEMP) R.string.setpoint else R.string.power)
                    Text(tr(R.string.tests_undo, name, u.original), fontSize = 14.sp, color = Ember)
                    vm.undoError?.let { Text(it, fontSize = 13.sp, color = Danger) }
                    Button(onClick = { run(u.bt, vm::restore) }, enabled = !vm.busy) { Text(tr(R.string.tests_undo_do)) }
                }
            }
            if (denied) Text(tr(R.string.bt_permission), fontSize = 13.sp, color = Danger)
            Box1 {
                tests.filter { !it.acts }.forEach { TestRow(it, vm, true) { run(it.bt) { vm.run(it) } } }
                Button(onClick = { run(tests.any { it.bt }, vm::runReads) }, enabled = !vm.busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(tr(R.string.tests_reads)) }
            }
            val acts = tests.filter { it.acts }
            if (acts.isNotEmpty()) Box1 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.tests_act_title), Modifier.weight(1f), fontSize = 15.sp, color = FlamePale)
                    Switch(vm.allowed, { if (it) confirm = true else vm.allow(false) }, enabled = !vm.busy,
                        colors = SwitchDefaults.colors(checkedTrackColor = FlameBlue))
                }
                Text(tr(R.string.tests_act_text), fontSize = 13.sp, color = muted)
                if (vm.allowed) acts.forEach { TestRow(it, vm, vm.undo == null) { run(it.bt) { vm.run(it) } } }
            }
            Button(onClick = vm::share, enabled = !vm.busy && vm.results.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text(tr(R.string.share_report))
            }
        }
    }
    vm.ask?.let { (_, on) -> PowerDialog(on, vm::confirmSwitch, vm::dismissSwitch) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.tests_act_title)) },
        text = { Text(tr(R.string.tests_act_confirm), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { confirm = false; vm.allow(true) }) { Text(tr(R.string.ctl_enable)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun TestRow(id: TestId, vm: TestsVM, on: Boolean, onRun: () -> Unit) {
    val r = vm.results[id]
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            val name = tr(when (id.kind) {
                TestKind.READ -> R.string.tests_read
                TestKind.PLANS -> R.string.tests_plans
                TestKind.TEMP -> R.string.tests_temp
                TestKind.POWER -> R.string.power
                TestKind.SWITCH -> R.string.tests_switch
            })
            Text(name + " · " + if (id.bt) "Bluetooth" else "Internet", fontSize = 15.sp, color = Ink)
            r?.let {
                val (mark, color) = when (it.ok) { true -> "✓ " to Ok; false -> "✗ " to Danger; null -> "– " to Ember }
                Text(mark + it.text, fontSize = 13.sp, color = color)
            }
        }
        TextButton(onClick = onRun, enabled = on && !vm.busy) {
            Text(if (vm.running == id) "…" else tr(if (r == null) R.string.tests_run else R.string.tests_again))
        }
    }
}
