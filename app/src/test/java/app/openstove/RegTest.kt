package app.openstove

import app.openstove.data.Program
import app.openstove.data.Reg
import app.openstove.data.Stove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegTest {
    @Test
    fun carteDuServeurRemplaceLesOffsets() {
        Reg.apply(mapOf("status_get" to 40, "temp_air_get" to 3, "temp_air_set" to 900, "chrono_p1_enable_set" to 500))
        try {
            assertEquals(40, Reg.STATUS)
            assertEquals(900, Reg.SETPOINT)
            // Fonctions absentes de la carte : désactivées ; fonctions de base : valeur par défaut gardée.
            assertEquals(Reg.ABSENT, Reg.SETPOINT_LEFT)
            assertEquals(Reg.ABSENT, Reg.AUGER_STATE)
            assertEquals(32895, Reg.POWER_SET)
            assertEquals(500, Program.BASES[0])
            assertEquals(Reg.ABSENT, Program.BASES[1])

            val s = Stove.from(mapOf(40 to 4, 3 to 42, 900 to 21, 500 to 1, 501 to 36, 502 to 48, 507 to 0x1F))
            assertEquals(4, s.status)
            assertEquals(21.0, s.roomTemp, 0.0)
            assertEquals(21, s.setpoint)
            assertNull(s.setpointLeft)
            assertNull(s.augerState)
            assertEquals(1, s.programs.size)
            assertEquals("6:00 – 8:00", s.programs[0].hoursLabel())
        } finally {
            // Retour aux valeurs P122 pour les autres tests.
            Reg.apply(P122)
        }
    }

    /** Rapport réel d'un P122 : télécommande déplacée, le poêle envoie 0 et la télécommande 39 (19,5 °C). */
    @Test
    fun sondePerdue() {
        Reg.apply(P122)
        val lost = Stove.from(mapOf(33 to 4, 1 to 0, 143 to 39, 32893 to 21))
        assertTrue(lost.probeLost)
        assertEquals(19.5, lost.shownTemp!!, 0.0)
        assertTrue(lost.shownTempLabel.endsWith("° ?"))

        // Ni sonde ni télécommande : aucune température plutôt qu'un faux 0°
        for (bad in listOf(0, 255)) {
            val none = Stove.from(mapOf(33 to 4, 1 to bad, 143 to bad))
            assertTrue(none.probeLost)
            assertNull(none.shownTemp)
            assertEquals("—", none.shownTempLabel)
        }

        // Fonctionnement normal : la sonde du poêle reste la référence
        val ok = Stove.from(mapOf(33 to 4, 1 to 41, 143 to 39))
        assertFalse(ok.probeLost)
        assertEquals(20.5, ok.shownTemp!!, 0.0)
        assertFalse(ok.shownTempLabel.contains("?"))
    }

    private val P122 = mapOf(
        "status_get" to 33, "alarms_get" to 51, "temp_air_get" to 1, "temp_air_palm_get" to 143,
        "temp_gas_flue_get" to 2, "temp_air_set" to 32893, "canalization_sx_set" to 33025,
        "canalization_sx_enable" to 33024, "power_set" to 32895, "real_power_get" to 52,
        "status_managed_get" to 232, "ris_pellet_empty_get" to 57, "ris_pellet_ok_get" to 32966,
        "ore_lavoro_tot_get" to 33002, "ore_service_get" to 32999, "ore_service_soglia_get" to 33034,
        "calendar_day_week_set" to 33016, "clock_hour_set" to 33017, "clock_minute_set" to 33018,
        "calendar_day_set" to 33019, "calendar_month_set" to 33020, "calendar_year_set" to 33021,
        "coclea_load_get" to 32998, "coclea_load_set" to 142, "coclea_timer_get" to 32796,
        "es_air_stop_set" to 32912, "es_air_start_set" to 32913,
        "chrono_p1_enable_set" to 32828, "chrono_p2_enable_set" to 32848, "chrono_p3_enable_set" to 32856,
        "chrono_p4_enable_set" to 32864, "chrono_p5_enable_set" to 32872, "chrono_p6_enable_set" to 32880,
    )
}
