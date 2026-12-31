package app.openstove

import app.openstove.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Pilotage complet en Bluetooth, sur un poêle simulé. */
class BtLinkTest {
    private val ids = BtStove(null, "dev", "prod", "SERIE99", "Chez Paul", "A1B2C3D4E5FF", "12345678")
    private var opened = 0
    private var offMarked = 0
    private fun link(m: FakeModule, owner: String? = "dev") =
        BtLink(ids, "app", { owner }, pauseMs = 1, onSwitchOff = { offMarked++ }) { opened++; m.connected = true; m }

    private fun send(m: FakeModule, vararg o: Order) = runBlocking { link(m).let { it.writeMany(it.device, o.toList()) } }
    private fun fails(kind: BtException.Kind, m: FakeModule, vararg o: Order) {
        try { send(m, *o); fail("aurait dû échouer") } catch (e: BtException) { assertEquals(e.detail, kind, e.kind) }
    }
    private fun nothingSent(m: FakeModule, vararg o: Order) { fails(BtException.Kind.NOT_SENT, m, *o); assertTrue(m.writes.isEmpty()) }
    private fun one(offset: Int, value: Int, mask: Int = 255) = Triple(offset, mask, value)

    @Test fun reglageEnvoyeUneFoisPuisConfirme() = runBlocking {
        val m = FakeModule(); val l = link(m)
        l.read(l.device)
        l.write(l.device, Reg.SETPOINT, 22)
        assertEquals(22, l.read(l.device)[32893])
        // Une seule connexion, un seul envoi, et la relecture de contrôle sert à l'écran
        assertEquals(listOf("Identity", "GetBufferId", "GetBufferReading", "RequestWriting", "GetBufferReading"), m.cmds)
        assertEquals(1, opened)
        val w = m.writes.single()
        assertEquals("[32893]", w["Items"].toString()); assertEquals("[22]", w["Values"].toString()); assertEquals("[255]", w["Masks"].toString())
        assertEquals("[8]", w["BitData"].toString()); assertEquals("[\"L\"]", w["Endianess"].toString())
        assertEquals("\"RWMSmaster\"", w["Protocol"].toString()); assertEquals("\"SERIE99\"", w["registration_number"].toString())
    }

    @Test fun planningCompletEnUnSeulMessage() {
        val m = FakeModule(); m.regs[Program.BASES[0] + 7] = 0b1100000
        val p = Program(0, true, 36, 48, 21, 2, 0b0011111)
        send(m, *p.writes().toTypedArray())
        assertEquals(1, m.writes.size)
        assertEquals(p, Program.parse(m.regs)[0])
        send(m, *p.cleared().writes().toTypedArray())
        assertTrue(Program.parse(m.regs)[0].isEmpty)
    }

    @Test fun allumerEtEteindre() {
        val off = FakeModule(state = 0); send(off, one(Reg.ON_OFF, Reg.ON)); assertEquals(1, off.regs[33]); assertEquals(0, offMarked)
        val on = FakeModule(state = 4); send(on, one(Reg.ON_OFF, Reg.OFF)); assertEquals(6, on.regs[33]); assertEquals(1, offMarked)
    }

    @Test fun allumageRefuseSiCeNEstPasSur() {
        for (state in listOf(1, 4, 5, 6, 7, 8, 9, 42)) nothingSent(FakeModule(state = state), one(Reg.ON_OFF, Reg.ON))
        nothingSent(FakeModule(state = 0, alarm = 4), one(Reg.ON_OFF, Reg.ON))
        // Brasier à vider, ou vis en cours de chargement
        nothingSent(FakeModule(state = 0).also { it.regs[32998] = 1 }, one(Reg.ON_OFF, Reg.ON))
        nothingSent(FakeModule(state = 0).also { it.regs[142] = 10 }, one(Reg.ON_OFF, Reg.ON))
        for (state in listOf(0, 6)) nothingSent(FakeModule(state = state), one(Reg.ON_OFF, Reg.OFF))
        nothingSent(FakeModule(state = 0), one(Reg.ON_OFF, 1))
        nothingSent(FakeModule().also { it.regs.remove(33) }, one(Reg.SETPOINT, 21))
        nothingSent(FakeModule().also { it.regs.remove(51) }, one(Reg.SETPOINT, 21))
    }

    @Test fun allumageRelitToujoursLePoele() = runBlocking {
        val m = FakeModule(state = 0); val l = link(m)
        l.read(l.device)
        m.regs[33] = 9 // une alarme arrive entre-temps
        try { l.write(l.device, Reg.ON_OFF, Reg.ON); fail() } catch (e: BtException) { assertEquals(BtException.Kind.NOT_SENT, e.kind) }
        assertTrue(m.writes.isEmpty())
    }

    @Test fun valeursEtRegistresImprevusRefuses() {
        for (o in listOf(one(Reg.SETPOINT, 31), one(Reg.SETPOINT, 6), one(Reg.POWER_SET, 5), one(Reg.POWER_SET, 0), one(Reg.ENERGY_STOP, 4),
            one(Reg.SETPOINT, 1, mask = 1), one(12345, 1), one(Program.BASES[0] + 1, 145), one(Program.BASES[0] + 5, 1),
            one(Program.BASES[0] + 7, 127), one(Reg.CLOCK_HOUR, 0x24), one(Reg.CLOCK_MINUTE, 0x5A)))
            nothingSent(FakeModule(), o)
        // Un seul ordre interdit bloque tout le message
        nothingSent(FakeModule(), one(Reg.SETPOINT, 21), one(Reg.POWER_SET, 9))
    }

    @Test fun vis() {
        val start = arrayOf(one(Reg.AUGER_STATE, 255), one(Reg.AUGER_LEFT, 60))
        val m = FakeModule(state = 0); send(m, *start); assertEquals(60, m.regs[142])
        send(m, one(Reg.AUGER_STATE, 1), one(Reg.AUGER_LEFT, 0)); assertEquals(0, m.regs[142])
        send(m, one(Reg.AUGER_STATE, 255), one(Reg.AUGER_LEFT, 0)); assertEquals(255, m.regs[32998])
        nothingSent(FakeModule(state = 4), *start)
        nothingSent(FakeModule(state = 0), one(Reg.AUGER_STATE, 255), one(Reg.AUGER_LEFT, 200))
    }

    @Test fun horloge() {
        val m = FakeModule()
        send(m, *clockWrites(java.time.LocalDateTime.of(2026, 12, 30, 21, 58)).toTypedArray())
        assertEquals(java.time.LocalDateTime.of(2026, 12, 30, 21, 58), Stove.from(m.regs).clock)
    }

    @Test fun sansConfirmationJamaisRenvoye() {
        val a = FakeModule(deaf = true); fails(BtException.Kind.NOT_CONFIRMED, a, one(Reg.SETPOINT, 21)); assertEquals(1, a.writes.size)
        val b = FakeModule(deaf = true, state = 0); fails(BtException.Kind.SWITCH_NOT_CONFIRMED, b, one(Reg.ON_OFF, Reg.ON)); assertEquals(1, b.writes.size)
        val c = FakeModule(refuse = "RequestWriting"); fails(BtException.Kind.NOT_CONFIRMED, c, one(Reg.SETPOINT, 21)); assertEquals(1, c.writes.size)
        val d = FakeModule(state = 0).also { it.cut = "RequestWriting" }
        fails(BtException.Kind.SWITCH_NOT_CONFIRMED, d, one(Reg.ON_OFF, Reg.ON)); assertEquals(1, d.writes.size)
    }

    @Test fun lectureCoupeeRefaiteUneFois() = runBlocking {
        val m = FakeModule().also { it.cut = "GetBufferReading" }; val l = link(m)
        assertEquals(20, l.read(l.device)[32893]); assertEquals(2, opened)
    }

    @Test fun carteDUnAutrePoele() = runBlocking {
        val m = FakeModule(); val l = link(m, owner = "autre")
        try { l.write(l.device, Reg.SETPOINT, 21); fail() } catch (e: BtException) { assertEquals(BtException.Kind.NOT_SENT, e.kind) }
        assertTrue(m.writes.isEmpty())
    }

    @Test fun multicomfort() {
        val m = FakeModule(); m.regs[33024] = 1; m.regs[32965] = 233
        assertEquals(true, Stove.from(m.regs).multicomfort)
        send(m, one(Reg.MULTICOMFORT, 0)); assertEquals(false, Stove.from(m.regs).multicomfort)
        nothingSent(FakeModule(), one(Reg.MULTICOMFORT, 2))
        // Fonction absente de ce poêle : rien à l'écran
        m.regs[32965] = 232; assertNull(Stove.from(m.regs).multicomfort)
        assertNull(Stove.from(mapOf(33 to 4)).multicomfort)
    }
}
