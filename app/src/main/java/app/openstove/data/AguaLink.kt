package app.openstove.data

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Un poêle d'une autre marque, par internet ou en Bluetooth : mêmes lectures, mêmes ordres.
 * Les ordres viennent toujours de [AguaReading.control] et [AguaReading.switch], qui refusent au moindre doute.
 */
interface AguaLink {
    suspend fun read(): Map<Int, Int>
    /** Envoie UNE fois. Seule une nouvelle lecture dit si le poêle l'a pris. */
    suspend fun set(c: AguaControl, value: Int)
    suspend fun switch(s: AguaSwitch)
    suspend fun close()
}

class AguaNetLink(private val client: AguaClient, private val dev: AguaDevice) : AguaLink {
    override suspend fun read() = client.read(dev)
    override suspend fun set(c: AguaControl, value: Int) = client.set(dev, c, value)
    override suspend fun switch(s: AguaSwitch) = client.switch(dev, s)
    override suspend fun close() {}
}

class AguaBtLink(
    s: BtStove, appId: String, pauseMs: Long = 1_500, connecting: (Boolean) -> Unit = {}, open: suspend () -> BtSession,
) : BtConn(s, appId, pauseMs, connecting, open), AguaLink {
    val device = AguaDevice(s.idDevice, s.idProduct, s.name, null, s.mac, s.code)
    val map = s.map.associateBy { it.key }

    override suspend fun read() = values()
    override suspend fun set(c: AguaControl, value: Int) {
        require(value in c.range)
        order(Triple(c.register.offset, 255, value))
    }
    override suspend fun switch(s: AguaSwitch) = order(Triple(s.register.offset, 255, s.value))

    /** Un ordre part en entier, une seule fois : jamais renvoyé après une coupure. */
    private suspend fun order(o: Order) {
        val n = talk()
        try { withContext(NonCancellable) { n.write(listOf(o)) } } catch (e: BtException) { close(); throw e }
    }
}
