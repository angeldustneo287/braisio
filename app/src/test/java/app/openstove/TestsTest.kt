package app.openstove

import app.openstove.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Écran « Essais », sur des poêles simulés. */
class TestsTest {
    private val kept = mutableListOf<Undo?>()
    private val steps = mutableListOf<String>()
    private fun runner(t: Tester) = TestRunner(t, true, { steps += it }, pauseMs = 1) { kept += it }

    private val ids = BtStove(null, "dev", "prod", "SERIE99", "Chez Paul", "A1B2C3D4E5FF", "12345678")
    private fun piazzetta(m: FakeModule) = BtLink(ids, "app", { "dev" }, pauseMs = 1) { m.connected = true; m }.let { PiazzettaTester(it, it.device) }
    private fun sent(m: FakeModule) = m.writes.map { it["Items"].toString() + it["Values"].toString() }

    private fun fails(kind: TestException.Kind, block: suspend () -> Unit) = runBlocking {
        try { block(); fail("aurait dû échouer") } catch (e: TestException) { assertEquals(e.message, kind, e.kind) }
    }

    // Vrai Cadel, d'après son rapport
    private fun eng(vararg p: Pair<Int, String>) = p.map { Triple(it.first.toDouble(), "ENG", it.second) }
    private val cadelMap = listOf(
        AguaRegister("alarms_get", 51, 65535, "#", "GET", "0", "255"),
        AguaRegister("status_get", 33, 65535, "#", "GET", "0", "255", eng(0 to "Off", 1 to "Ignition", 4 to "On", 6 to "Shut Off", 7 to "Stand-by", 8 to "Alarm")),
        AguaRegister("status_managed_get", 232, 65535, "#", "GET", "0", "255", eng(85 to "ON", 170 to "OFF"), inverse = "#"),
        AguaRegister("temp_air_set", 32893, 255, "#", "SET", "5", "35", inverse = "#"),
        AguaRegister("power_set", 32895, 255, "#", "SET", "1", "5", inverse = "#"),
        AguaRegister("chrono_p1_enable_set", 32825, 1, "#", "SET", "0", "1"),
        AguaRegister("chrono_p1_start_set", 32826, 255, "#", "SET", "0", "144"),
        AguaRegister("chrono_p1_stop_set", 32827, 255, "#", "SET", "0", "144"),
        AguaRegister("chrono_p2_enable_set", 32835, 1, "#", "SET", "0", "1"),
        AguaRegister("chrono_p2_start_set", 32836, 255, "#", "SET", "0", "144"),
    ) + listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday").mapIndexed { i, d ->
        AguaRegister("chrono_p1_day_${d}_set", 32828 + i, 1, "#", "SET", "0", "1") }
    private fun cadelLink(m: FakeModule) = AguaBtLink(ids.copy(brand = "cadel", map = cadelMap), "app", 1) { m.connected = true; m }
    private fun cadel(m: FakeModule) = cadelLink(m).let { AguaTester(it.map, it) }

    @Test fun cadelCoupureJamaisDeDeuxiemeEnvoi() = runBlocking {
        val m = FakeModule(state = 4); val l = cadelLink(m)
        val r = AguaReading(l.map, l.read())
        m.cut = "RequestWriting"
        try { l.switch(r.switch()!!); fail() } catch (e: BtException) { assertEquals(BtException.Kind.LINK, e.kind) }
        assertEquals(1, m.writes.size)
        assertEquals(4, AguaReading(l.map, l.read()).raw[33]) // reconnecté pour lire, rien renvoyé
        assertEquals(1, m.writes.size)
        try { l.set(r.control(AguaControl.TEMP)!!, 36); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(1, m.writes.size)
    }

    /** Poêle qui obéit, sauf ce que le test casse. */
    private class Fake(var temp: Int = 20, var heating: Boolean = true) : Tester {
        var usable = true; var deaf = false; var blind = false; var blindAfterSet = false; var late = 0
        val orders = mutableListOf<Int>()
        private var coming: Int? = null
        override suspend fun read(): Snap {
            if (blind) throw BtException(BtException.Kind.LINK, "perdu")
            coming?.let { if (--late <= 0) { temp = it; coming = null } }
            return Snap(mapOf(1 to temp), if (heating) "4" else "7", usable, heating, !heating, true, mapOf(Setting.TEMP to (temp to 7..30)), null, emptyList())
        }
        override suspend fun set(s: Setting, value: Int) {
            orders += value
            if (blindAfterSet) blind = true
            if (late > 0) coming = value else if (!deaf) temp = value
        }
        override suspend fun switch(on: Boolean) {}
    }

    @Test fun changeUnCranPuisRemet() = runBlocking {
        // En veille : on baisse, pour ne jamais provoquer un allumage
        val rest = FakeModule(state = 7); runner(piazzetta(rest)).setting(Setting.TEMP)
        assertEquals(listOf("[32893][19]", "[32893][20]"), sent(rest)); assertEquals(20, rest.regs[32893])
        // En chauffe : on monte, pour ne pas le mettre en veille
        val hot = FakeModule(state = 4); runner(piazzetta(hot)).setting(Setting.TEMP)
        assertEquals(listOf("[32893][21]", "[32893][20]"), sent(hot))
        val p = FakeModule(state = 4); runner(piazzetta(p)).setting(Setting.POWER)
        assertEquals(listOf("[32895][3]", "[32895][2]"), sent(p))
        assertEquals(Undo(true, Setting.POWER, 2, 3), kept[kept.size - 2]); assertNull(kept.last())
    }

    @Test fun cadelEnBluetooth() = runBlocking {
        val m = FakeModule(state = 4); val t = cadel(m)
        runner(t).setting(Setting.TEMP); runner(t).setting(Setting.POWER)
        assertEquals(listOf("[32893][21]", "[32893][20]", "[32895][3]", "[32895][2]"), sent(m))
        runner(t).switch(false); assertEquals("[232][170]", sent(m).last())
        val off = FakeModule(state = 0); runner(cadel(off)).switch(true); assertEquals(listOf("[232][85]"), sent(off))
        val sick = FakeModule(state = 8, alarm = 9); val s = cadel(sick)
        fails(TestException.Kind.BLOCKED) { runner(s).setting(Setting.TEMP) }
        fails(TestException.Kind.BLOCKED) { runner(s).switch(true) }
        assertTrue(sent(sick).isEmpty())
    }

    @Test fun rienNePartSiLePoeleNEstPasPret() {
        for (state in listOf(1, 5, 6, 8, 9)) FakeModule(state = state).let { m ->
            for (s in Setting.entries) fails(TestException.Kind.BLOCKED) { runner(piazzetta(m)).setting(s) }; assertTrue(m.writes.isEmpty()) }
        FakeModule(state = 4, alarm = 9).let { m ->
            fails(TestException.Kind.BLOCKED) { runner(piazzetta(m)).setting(Setting.POWER) }; assertTrue(m.writes.isEmpty()) }
        val max = Fake(temp = 30); fails(TestException.Kind.BLOCKED) { runner(max).setting(Setting.TEMP) }; assertTrue(max.orders.isEmpty())
        assertTrue(kept.isEmpty())
    }

    @Test fun allumerEtEteindre() = runBlocking {
        val m = FakeModule(state = 0); assertEquals(true, runner(piazzetta(m)).read().switch)
        runner(piazzetta(m)).switch(true); assertEquals(listOf("[232][85]"), sent(m))
        runner(piazzetta(m)).switch(false); assertEquals(6, m.regs[33])
        fails(TestException.Kind.BLOCKED) { runner(piazzetta(m)).switch(true) }
        assertEquals(2, m.writes.size)
        val deaf = FakeModule(state = 0, deaf = true)
        fails(TestException.Kind.NOT_CONFIRMED) { runner(piazzetta(deaf)).switch(true) }; assertEquals(1, deaf.writes.size)
    }

    @Test fun poelePerduApresLEnvoi() = runBlocking {
        val f = Fake().also { it.blindAfterSet = true }
        fails(TestException.Kind.NOT_RESTORED) { runner(f).setting(Setting.TEMP) }
        val u = kept.last()!!; assertEquals(20, u.original) // gardé : l'écran proposera de remettre
        f.blind = false; f.blindAfterSet = false
        runner(f).restore(u); assertEquals(20, f.temp); assertNull(kept.last())
    }

    @Test fun ordreIgnoreOuEnRetard() = runBlocking {
        val deaf = Fake().also { it.deaf = true }
        fails(TestException.Kind.NOT_CONFIRMED) { runner(deaf).setting(Setting.TEMP) }
        assertEquals(listOf(21), deaf.orders); assertNull(kept.last())
        // Pris en compte seulement après nos trois relectures : remis quand même
        val slow = Fake().also { it.late = 4 }
        fails(TestException.Kind.NOT_CONFIRMED) { runner(slow).setting(Setting.TEMP) }
        assertEquals(20, slow.temp); assertNull(kept.last())
    }

    @Test fun choixDeQuelquUnDAutreRespecte() = runBlocking {
        val f = Fake(temp = 24); runner(f).restore(Undo(true, Setting.TEMP, 20, 21))
        assertEquals(24, f.temp); assertTrue(f.orders.isEmpty()); assertNull(kept.last())
    }

    @Test fun horairesDuCadel() {
        val raw = mapOf(33 to 4, 51 to 0, 32825 to 1, 32826 to 36, 32827 to 72, 32835 to 0, 32836 to 41) + (0..6).associate { 32828 + it to if (it < 5) 1 else 0 }
        val p = AguaTester.plans(AguaReading(cadelMap.associateBy { it.key }, raw)).single() // P2 incomplet : ignoré
        assertEquals("6:00 – 12:00", p.hoursLabel()); assertEquals(0x1F, p.days); assertTrue(p.enabled)
    }

    @Test fun rapportSansDonneePersonnelle() = runBlocking {
        val r = runner(cadel(FakeModule(state = 4))); r.read()
        val all = mapOf(TestId.BT_READ to TestResult(true, 5, "9.9", "texte affiché", steps, r.last!!.raw), TestId.NET_TEMP to TestResult(false, 3, "9.9", "", listOf("stopped: X")))
        val text = Tests.report("9.9", "Easy Connect Plus (cadel)", null, all, cadelMap)
        for (x in listOf("SERIE99", "Paul", "A1B2C3", "12345678", "texte affiché")) assertFalse(x, x in text)
        assertTrue("## BT_READ: OK (Braisio 9.9)" in text); assertTrue("## NET_TEMP: FAILED" in text); assertTrue("## NET_READ: not done" in text)
        assertTrue(text, "temp_air_set;32893;255;#;5..35;20;;20;SET" in text)
        assertEquals("OFF address", Tests.short(BtException(BtException.Kind.OFF, "address")))
    }

    @Test fun lectureAbandonneeFermeLaConnexion() = runBlocking {
        val m = FakeModule(state = 4); var opened = 0
        val slow = object : BtSession by m {
            override suspend fun read(): ByteArray { if (opened == 1) kotlinx.coroutines.awaitCancellation(); return m.read() }
        }
        val l = AguaBtLink(ids.copy(brand = "cadel", map = cadelMap), "app", 1) { opened++; m.connected = true; slow }
        assertNull(kotlinx.coroutines.withTimeoutOrNull(100) { l.read() })
        assertFalse(m.connected)
        assertEquals(4, l.read()[33]); assertEquals(2, opened)
    }
}
