package app.openstove.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** Lien Bluetooth Low Energy avec le module du poêle. Les autorisations sont vérifiées par l'écran. */
@SuppressLint("MissingPermission")
class Ble(private val ctx: Context) : BtSession {
    private val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var ch: BluetoothGattCharacteristic? = null
    @Volatile private var pending: CompletableDeferred<ByteArray>? = null
    @Volatile private var up = false
    @Volatile private var hungUp: CompletableDeferred<Unit>? = null

    override val connected get() = up && ch != null
    val enabled get() = adapter?.isEnabled == true

    /** Cherche uniquement le poêle de l'utilisateur ; les autres appareils sont ignorés. */
    suspend fun find(mac: String, step: (String) -> Unit): BluetoothDevice {
        val scanner = adapter?.bluetoothLeScanner ?: throw BtException(BtException.Kind.OFF, "bluetooth off")
        val found = CompletableDeferred<BluetoothDevice>()
        val seen = java.util.Collections.synchronizedMap(mutableMapOf<String, Boolean>())
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                val name = r.scanRecord?.deviceName ?: r.device.name
                seen[r.device.address] = name?.startsWith("T009_", ignoreCase = true) == true
                if (Navel.isMine(mac, name, r.device.address)) found.complete(r.device)
            }
            override fun onScanFailed(code: Int) { found.completeExceptionally(BtException(BtException.Kind.LINK, "scan failed, code $code")) }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        try {
            return withTimeoutOrNull(25_000) { found.await() }?.also { step("found") }
                // Seulement des nombres : jamais le nom ni l'adresse des appareils voisins
                ?: throw BtException(BtException.Kind.NOT_FOUND, "devices seen ${seen.size}, stove modules ${seen.values.count { it }}")
        } finally { runCatching { scanner.stopScan(cb) } }
    }

    /** Le module refuse souvent une connexion juste après la recherche ou une connexion précédente : on insiste. */
    suspend fun connect(d: BluetoothDevice, step: (String) -> Unit) {
        var last = "?"
        delay(700)
        repeat(6) { n ->
            try { open(d); step("connected"); return } catch (e: kotlinx.coroutines.TimeoutCancellationException) { last = "timeout" }
            catch (e: BtException) { last = e.detail }
            close()
            step("connection ${n + 1} failed ($last)")
            delay(1_500L + 1_000L * n)
        }
        throw BtException(BtException.Kind.LINK, last)
    }

    private suspend fun open(d: BluetoothDevice) {
        val ready = expect()
        gatt = d.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
        withTimeout(20_000) { ready.await() }
        val c = gatt?.getService(SERVICE)?.getCharacteristic(CHARACTERISTIC)
            ?: throw BtException(BtException.Kind.LINK, "stove service missing")
        ch = c
        // Comme l'appli officielle : on s'abonne aux annonces. Sans gravité si le module refuse.
        c.getDescriptor(CCCD)?.let { des ->
            gatt?.setCharacteristicNotification(c, true)
            val done = expect()
            if (Build.VERSION.SDK_INT >= 33) gatt?.writeDescriptor(des, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            else @Suppress("DEPRECATION") { des.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; gatt?.writeDescriptor(des) }
            withTimeoutOrNull(5_000) { runCatching { done.await() } }
        }
    }

    override suspend fun write(bytes: ByteArray) {
        val c = ch ?: throw BtException(BtException.Kind.LINK, "not connected")
        val done = expect()
        val ok = if (Build.VERSION.SDK_INT >= 33)
            gatt?.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        else @Suppress("DEPRECATION") {
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; c.value = bytes; gatt?.writeCharacteristic(c) == true
        }
        if (!ok) throw BtException(BtException.Kind.LINK, "write refused")
        done.await()
    }

    override suspend fun read(): ByteArray {
        val done = expect()
        if (gatt?.readCharacteristic(ch ?: throw BtException(BtException.Kind.LINK, "not connected")) != true) throw BtException(BtException.Kind.LINK, "read refused")
        return done.await()
    }

    /** Attend que le module ait vraiment raccroché : sinon il se croit occupé et refuse la suite. */
    override suspend fun close() = withContext(NonCancellable) {
        pending = null; ch = null
        gatt?.let { g ->
            if (up) { val end = CompletableDeferred<Unit>(); hungUp = end; g.disconnect(); withTimeoutOrNull(3_000) { end.await() } }
            g.close()
        }
        gatt = null; up = false; hungUp = null
    }

    private fun expect() = CompletableDeferred<ByteArray>().also { pending = it }
    private fun answer(status: Int, v: ByteArray = ByteArray(0)) {
        val p = pending ?: return
        if (status == BluetoothGatt.GATT_SUCCESS) p.complete(v) else p.completeExceptionally(BtException(BtException.Kind.LINK, "gatt error $status"))
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
            // Réponse tardive d'un essai précédent : ignorée
            if (gatt != null && g != gatt) return
            up = state == BluetoothProfile.STATE_CONNECTED
            if (!up) hungUp?.complete(Unit)
            if (up && status == BluetoothGatt.GATT_SUCCESS) { if (!g.discoverServices()) answer(-1) }
            else pending?.completeExceptionally(BtException(BtException.Kind.LINK, "disconnected, code $status"))
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = answer(status)
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = answer(status)
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = answer(status)
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray, status: Int) = answer(status, v.copyOf())
        @Deprecated("Android 12 et avant")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 33) answer(status, c.value?.copyOf() ?: ByteArray(0))
        }
    }

    companion object {
        val SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        val CHARACTERISTIC: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
