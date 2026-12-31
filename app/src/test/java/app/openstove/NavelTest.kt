package app.openstove

import app.openstove.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** Faux module : même découpage en blocs de 20 octets que le vrai, et note tout ce qu'il reçoit. */
class FakeModule(private val buffers: List<Int> = listOf(1, 131), private val refuse: String? = null,
    state: Int = 7, alarm: Int = 0, private val deaf: Boolean = false) : BtSession {
    /** Le poêle simulé : registre → valeur. */
    val regs = mutableMapOf(1 to 42, 33 to state, 51 to alarm, 32893 to 20, 32895 to 2, 232 to 170, 32998 to 255, 142 to 0, 32796 to 60)
    val cmds get() = asked.map { it["pl"]!!.jsonObject["Cmd"]!!.jsonPrimitive.content }
    val writes get() = asked.map { it["pl"]!!.jsonObject }.filter { it["Cmd"]!!.jsonPrimitive.content == "RequestWriting" }
    override var connected = true
    /** Coupe la connexion à la prochaine demande de ce type. */
    var cut: String? = null
    override suspend fun close() { connected = false; expected = -1; out = ByteArray(0) }
    val asked = mutableListOf<JsonObject>()
    private var expected = -1
    private var got = ByteArray(0)
    private var out = ByteArray(0)
    private var late = 1

    override suspend fun write(bytes: ByteArray) {
        assertTrue(bytes.size <= 20)
        if (expected < 0) {
            assertEquals(8, bytes.size); assertEquals("JSON", String(bytes, 0, 4))
            expected = (bytes[4].toInt() and 255) or ((bytes[5].toInt() and 255) shl 8)
            assertEquals(20, bytes[6].toInt()); assertEquals(0, bytes[7].toInt()); got = ByteArray(0); return
        }
        got += bytes
        if (got.size == expected) { answer(Json.parseToJsonElement(String(got)).jsonObject); expected = -1; late = 1 }
    }

    private fun answer(q: JsonObject) {
        asked += q
        val cmd = q["pl"]!!.jsonObject["Cmd"]!!.jsonPrimitive.content
        if (cmd == cut) { cut = null; connected = false; throw BtException(BtException.Kind.LINK, "disconnected") }
        val pl = when (cmd) {
            refuse -> """{"Cmd":"$cmd","NackErrCode":-995}"""
            "Identity" -> """{"Cmd":"Identity","Note":"poêle éteint, été","Devices":[{"Type":"W005_0","Revision":"0099"}]}"""
            "GetBufferId" -> """{"Cmd":"GetBufferId","Indexes":$buffers,"BufferCnt":${buffers.size}}"""
            "RequestWriting" -> {
                val p = q["pl"]!!.jsonObject
                fun n(k: String) = p[k]!!.jsonArray.map { it.jsonPrimitive.int }
                val masks = n("Masks"); val values = n("Values")
                if (!deaf) n("Items").forEachIndexed { i, o ->
                    regs[o] = ((regs[o] ?: 0) and masks[i].inv()) or values[i]
                    if (o == 232) regs[33] = if (values[i] == 85) 1 else 6
                }
                """{"Cmd":"$cmd"}"""
            }
            else -> """{"Cmd":"$cmd","Items":${regs.keys.toList()},"Values":${regs.values.toList()}}"""
        }
        out = """{"mt":"${if (cmd == refuse) "N" else "R"}","pl":$pl}""".toByteArray()
    }

    override suspend fun read(): ByteArray {
        if (late > 0) { late--; return "Navel".toByteArray() } // pas encore prêt
        if (out.isEmpty()) return "Navel\u0000".toByteArray()
        return out.copyOf(minOf(20, out.size)).also { out = out.copyOfRange(it.size, out.size) }
    }
}

class NavelTest {
    private val ids = BtStove(null, "dev", "prod", "SERIE99", "Chez Paul", "A1B2C3D4E5FF", "12345678")
    private fun navel(m: FakeModule) = Navel(m, "app", ids)

    @Test fun litToutesLesValeurs() = runBlocking {
        val m = FakeModule(); val r = navel(m).readAll()
        assertEquals(m.regs, r.raw)
        assertEquals("W005_0 rev 0099", r.module)
        assertEquals("12345678", m.asked[0]["pl"]!!.jsonObject["Security"]!!.jsonPrimitive.content)
    }

    @Test fun neDemandeQueDesLectures() = runBlocking {
        val m = FakeModule(); navel(m).readAll()
        assertEquals(listOf("Identity", "GetBufferId", "GetBufferReading"), m.asked.map { it["pl"]!!.jsonObject["Cmd"]!!.jsonPrimitive.content })
        assertTrue(m.asked.all { it["mt"]!!.jsonPrimitive.content == "Q" })
    }

    @Test fun listeAbsenteRienNEstCree() = runBlocking {
        val m = FakeModule(buffers = listOf(131))
        try { navel(m).readAll(); fail() } catch (e: BtException) { assertEquals(BtException.Kind.ANSWER, e.kind) }
        assertEquals(2, m.asked.size)
    }

    @Test fun refusDuModule() = runBlocking {
        try { navel(FakeModule(refuse = "Identity")).readAll(); fail() } catch (e: BtException) { assertEquals(BtException.Kind.REFUSED, e.kind); assertTrue("-995" in e.detail) }
    }

    @Test fun reconnaitSeulementLeBonPoele() {
        assertEquals("A1:B2:C3:D4:E6:01", Navel.bluetoothAddress("A1:B2:C3:D4:E5:FF"))
        assertTrue(Navel.isMine("A1B2C3D4E5FF", "T009_D4E5FF", "00:00:00:00:00:00"))
        assertTrue(Navel.isMine("A1B2C3D4E5FF", null, "A1:B2:C3:D4:E6:01"))
        assertFalse(Navel.isMine("A1B2C3D4E5FF", "T009_000000", "00:00:00:00:00:00"))
        assertFalse(Navel.isMine("A1B2C3D4E5FF", "Montre D4E5FF", "00:00:00:00:00:00"))
        assertFalse(Navel.isMine("", "T009_", "00:00:00:00:00:00"))
    }

    @Test fun rapportSansSecret() {
        val s = BtStove("746318/1/", "idpoele-2", "idproduit-3", "SERIE99", "Chez Paul", "A1B2C3D4E5FF", "12345678")
        val t = Bluetooth.report("x", s, listOf("0.3 s: found"), BtReading(mapOf(1 to 42), "W005_0", listOf(1)))
        for (x in listOf("A1B2C3D4E5FF", "12345678", "SERIE99", "Chez Paul", "idpoele-2", "idproduit-3")) assertFalse(x, t.contains(x, true))
        assertTrue("1;42" in t && "Cadel" in t)
    }

    @Test fun reponseIncompleteNEffaceRien() {
        val good = BtStove("c", "d", "p", null, "n", "mac", "code", listOf(AguaRegister("k", 1, 255, "#", "GET", "0", "1")))
        val m = Bluetooth.merge(listOf(good), good.copy(mac = null, code = "", map = emptyList()))
        assertEquals(listOf(good), m)
        // Autre compte ou autre marque : les anciennes informations partent
        assertEquals(1, Bluetooth.merge(m, good.copy(brand = null, idDevice = "z")).size)
    }

    @Test fun carteGardeeSurLeTelephone() {
        val s = BtStove("c", "d", "p", null, "n", "m", "x", listOf(AguaRegister("status_get", 33, 255, "#", "GET", "0", "9", listOf(Triple(7.0, "ENG", "Stand-by")), listOf(1.0))))
        assertEquals(s, Json.decodeFromString<BtStove>(Json.encodeToString(s)))
    }
}
