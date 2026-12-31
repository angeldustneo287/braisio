package app.openstove

import app.openstove.data.*
import org.junit.Assert.*
import org.junit.Test

/** Raison d'un arrêt, vérifiée sur de vrais arrêts d'un P122 (historique du 26 au 31 décembre 2026). */
class StopTest {
    private fun stove(status: Int, room: Double, target: Int, flags: Int, stop: Int = 1, start: Int = 0) = Stove.from(mapOf(
        Reg.STATUS to status, Reg.ROOM_TEMP to (room * 2).toInt(), Reg.SETPOINT to target, Reg.FLAGS_57 to flags, Reg.PELLET_OK to 1,
        Reg.ENERGY_STOP to stop, Reg.ENERGY_START to start, Reg.ALARM to 0))
    private fun why(s: Stove, prevRoom: Double, before: Int? = null, ordered: Boolean = false, plan: Boolean = false, cold: Boolean = false) =
        Stop.of(s, 0, prevRoom, before, ordered, plan, cold)

    @Test fun objectifBaisse() {
        val r = why(stove(6, 21.0, 20, 16), 20.5, before = 21)!! // 31/12 18h20
        assertEquals(Why.ENERGY, r.why); assertEquals(21, r.loweredFrom); assertEquals(21, r.stopAt); assertNull(r.restartAt)
        // Baissé, mais l'ancien objectif aurait coupé aussi : ce n'est pas la cause
        assertNull(why(stove(6, 23.0, 20, 16), 22.5, before = 21)!!.loweredFrom)
        assertEquals(18, why(stove(7, 21.0, 20, 16, start = 2), 20.5)!!.restartAt)
    }
    @Test fun arretNormalSansBaisse() { val r = why(stove(6, 21.5, 21, 16), 21.0)!!; assertEquals(Why.ENERGY, r.why); assertNull(r.loweredFrom) } // 31/12 08h40
    @Test fun reservoirVide() {
        assertEquals(Why.EMPTY, why(stove(6, 22.0, 22, 160), 22.0)!!.why) // 31/12 12h36
        assertEquals(Why.EMPTY, why(stove(6, 20.5, 21, 160), 20.5)!!.why) // 27/12 07h54
        assertEquals(Why.EMPTY, why(stove(6, 20.0, 20, 160), 19.5)!!.why) // 29/12 08h27
        // Le capteur passe avant la température
        assertEquals(Why.EMPTY, why(stove(6, 25.0, 20, 160), 25.0)!!.why)
    }
    @Test fun autreAppliOuTelecommande() = assertEquals(Why.UNKNOWN, why(stove(6, 20.5, 22, 16), 20.5)!!.why) // 31/12 16h03
    @Test fun sansCapteurOuReserve() {
        assertEquals(Why.MAYBE_EMPTY, why(stove(6, 20.5, 22, 0), 20.5)!!.why)
        assertEquals(Why.MAYBE_EMPTY, why(stove(6, 20.5, 22, 129), 20.5)!!.why)
        assertEquals(Why.MAYBE_EMPTY, why(stove(7, 18.0, 22, 0), 18.0, cold = true)!!.why)
    }
    @Test fun ordreEtPlanning() {
        assertEquals(Why.ORDER, why(stove(6, 21.0, 20, 16), 21.0, ordered = true)!!.why)
        assertEquals(Why.PLAN, why(stove(6, 18.0, 20, 16), 18.0, plan = true)!!.why)
        assertEquals(Why.UNKNOWN, why(stove(6, 23.0, 20, 16, stop = 0), 23.0)!!.why) // économie d'énergie désactivée
        assertNull(why(stove(7, 20.0, 20, 16, stop = 0), 20.0)) // simple veille
    }
    @Test fun capteurAvantLAutreRegistre() {
        fun p(f: Int) = stove(4, 20.0, 20, f).pellets
        assertEquals(Pellets.OK, p(16)); assertEquals(Pellets.OK, p(80)); assertEquals(Pellets.OK, p(0))
        assertEquals(Pellets.RESERVE, p(129)); assertEquals(Pellets.EMPTY, p(160))
    }
    @Test fun recalibrationBornee() {
        assertTrue(History.plausible(1.09, 0.77, 0.77)); assertTrue(History.plausible(1.4, 0.84, 0.77))
        assertFalse(History.plausible(1.41, 1.62, 0.77)) // les 2,28 kg/h du 31/12
        assertFalse(History.plausible(1.7, 0.77, 0.77))
    }
}
