package app.openstove

import app.openstove.data.AguaReading
import app.openstove.data.AguaRegister
import app.openstove.data.Brand
import app.openstove.data.CadelAlarms
import app.openstove.data.Brands
import app.openstove.data.TrialAlarm
import app.openstove.data.alarm
import app.openstove.data.running
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Alarmes des autres marques ; registres repris d'un vrai rapport Cadel Perla3 7. */
class TrialAlarmTest {
    private fun eng(vararg p: Pair<Int, String>) = p.map { Triple(it.first.toDouble(), "ENG", it.second) }

    private val cadel = listOf(
        AguaRegister("alarms_enable", 33, 65535, "#", "ENABLE", "0", "255", enabledWhen = (0..9).map { it.toDouble() }),
        AguaRegister("alarms_get", 51, 65535, "#", "GET", "0", "255", eng(0 to "OK", 64 to "A05 Pressure switch alarm")),
        AguaRegister("status_get", 33, 65535, "#", "GET", "0", "255", eng(0 to "Off", 1 to "Ignition", 4 to "On", 8 to "Alarm", 9 to "Mem. Alarm")),
    ).associateBy { it.key }

    private fun read(status: Int, alarm: Int) = AguaReading(cadel, mapOf(33 to status, 51 to alarm))

    @Test
    fun poeleNormal() {
        assertNull(read(4, 0).alarm("FRA"))
        assertTrue(read(4, 0).running)
        assertFalse(read(0, 0).running)
    }

    @Test
    fun codeDonneParLeFabricant() {
        val a = read(8, 64).alarm("FRA")!!
        assertEquals("A05", a.code)
        assertFalse(a.memory)
        assertTrue(read(9, 64).alarm("FRA")!!.memory)
    }

    /** Un numéro non décrit n'est jamais transformé en code. */
    @Test
    fun numeroInconnu() {
        val a = read(8, 4).alarm("FRA")!!
        assertNull(a.code); assertNull(a.text)
        assertEquals("4", a.key)
        assertEquals("?", read(8, 0).alarm("FRA")!!.key)
    }

    /** Échec de lecture (0x8000) : pas de fausse alarme. */
    @Test
    fun lectureRatee() {
        assertNull(read(0x8000, 0x8000).alarm("FRA"))
        assertFalse(read(0x8000, 0x8000).running)
        assertNull(read(4, 0x8000).alarm("FRA"))
    }

    @Test
    fun uneSeuleNotificationParAlarme() {
        val a05 = TrialAlarm("A05", 64, null, false)
        val vague = TrialAlarm(null, null, null, true)
        assertTrue(TrialAlarm.isNew(null, a05))
        assertFalse(TrialAlarm.isNew("A05", a05))
        assertFalse(TrialAlarm.isNew("A05", vague))
        assertTrue(TrialAlarm.isNew("4", a05))
        assertTrue(TrialAlarm.isNew(null, vague))
    }

    /** Les explications Cadel ne servent qu'aux comptes Cadel. */
    @Test
    fun codesCadelSeulement() {
        assertEquals(1, Brands.all.count { CadelAlarms.covers(it) })
        assertFalse(CadelAlarms.covers(null))
        assertNull(CadelAlarms.info(Brand("Autre", "111111", "https://exemple.test"), "A05"))
    }
}
