package app.openstove

import app.openstove.data.AguaClient
import app.openstove.data.AguaException
import app.openstove.data.AguaReading
import app.openstove.data.AguaRegister
import app.openstove.data.Brand
import app.openstove.data.Brands
import app.openstove.data.Formula
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Autres marques : faux serveur, carte des registres volontairement différente de celle du P122. */
class AguaTest {
    private val brand = Brand("Essai", "123456", "https://exemple.test", brandId = "2", brand = "essai")
    private val seen = mutableListOf<Request>()

    private fun client(answers: (String, Int) -> Pair<Int, String>): AguaClient {
        val count = mutableMapOf<String, Int>()
        val fake = Interceptor { chain ->
            val q = chain.request(); seen += q
            val action = q.url.encodedPath.trim('/')
            val n = count.merge(action, 1, Int::plus)!!
            val (code, body) = answers(action, n)
            Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }
        return AguaClient(brand, "app-1", "a@b.c", "secret", OkHttpClient.Builder().addInterceptor(fake).build(), pollMs = 1)
    }

    private fun server(action: String, n: Int): Pair<Int, String> = when (action) {
        "appSignup" -> 201 to "{}"
        "userLogin" -> 200 to """{"token":"jeton$n"}"""
        // Session expirée au premier appel : l'appli doit se reconnecter seule
        "deviceList" -> if (n == 1) 401 to "{}" else
            200 to """{"device":[{"id_device":"D","id_product":"P","name":"Salon","name_product":"X1"}]}"""
        "deviceGetInfo" -> 200 to """{"device_info":[{"id_registers_map":"bonne"}]}"""
        "deviceGetRegistersMap" -> 200 to """{"device_registers_map":{"registers_map":[
            {"id":"autre","registers":[{"reg_key":"temp_air_get","offset":1,"mask":255,"formula":"#"}]},
            {"id":"bonne","registers":[
              {"reg_key":"TEMP_AIR2_GET","offset":70,"mask":255,"formula":"#/2","reg_type":"GET"},
              {"reg_key":"status_get","offset":71,"mask":255,"formula":"#","enc_val":[
                {"value":4,"lang":"ENG","description":"WORK"},{"value":4,"lang":"FRA","description":"TRAVAIL"}]}]}]}}"""
        "deviceGetBufferReading" -> 200 to """{"idRequest":"J"}"""
        "deviceJobStatus/J" -> 200 to if (n == 1) """{"jobAnswerStatus":"waiting"}"""
            else """{"jobAnswerStatus":"completed","jobAnswerData":{"Items":[1,70,71],"Values":[99,43,4]}}"""
        else -> 404 to "{}"
    }

    @Test
    fun lectureComplete() = runBlocking {
        val c = client(::server)
        val d = c.devices().single()
        val r = AguaReading(c.registers(d), c.read(d))
        assertEquals("Salon", d.name)
        assertEquals(21.5, r.room!!, 0.0)
        assertEquals("TRAVAIL", r.text("status_get", "FRA"))
        assertEquals("WORK", r.text("status_get", "DEU"))
        assertNull(r.value("temp_water_get"))
        assertTrue(seen.all { it.header("customer_code") == "123456" && it.header("id_brand") == "2" && it.header("brand") == "essai" })
        assertEquals("jeton2", seen.last().header("Authorization"))
        // Lecture seule : aucun ordre ne part vers le poêle
        assertFalse(seen.any { "Writing" in it.url.toString() })
    }

    @Test
    fun carteDUnAutreModeleRefusee() = runBlocking {
        val c = client { a, n -> if (a == "deviceGetInfo") 200 to """{"device_info":[{"id_registers_map":"inconnue"}]}""" else server(a, n) }
        try { c.registers(c.devices().single()); fail() } catch (e: AguaException) { assertEquals(AguaException.Kind.NO_MAP, e.kind) }
    }

    @Test
    fun mauvaisMotDePasse() = runBlocking {
        val c = client { a, n -> if (a == "userLogin") 404 to """{"Text":"LOGIN_USER_NOT_FOUND"}""" else server(a, n) }
        try { c.login(); fail() } catch (e: AguaException) {
            assertEquals(AguaException.Kind.AUTH, e.kind); assertEquals("LOGIN_USER_NOT_FOUND", e.detail)
        }
    }

    @Test
    fun fonctionAbsenteOuNonLue() {
        fun reg(k: String, o: Int, type: String = "GET", on: List<Double> = emptyList()) =
            AguaRegister(k, o, 255, "#", type, "0", "255", enabledWhen = on)
        val map = listOf(reg("temp_water_get", 1), reg("temp_water_enable", 2, "ENABLE", listOf(3.0)), reg("power_set", 3))
            .associateBy { it.key }
        assertNull(AguaReading(map, mapOf(1 to 50, 2 to 0)).value("temp_water_get"))
        assertEquals(50.0, AguaReading(map, mapOf(1 to 50, 2 to 3)).value("temp_water_get")!!, 0.0)
        assertNull(AguaReading(map, mapOf(3 to 0x8000)).value("power_set"))
    }

    @Test
    fun nomsVariants() {
        assertEquals("temp_air_get", AguaReading.canonical("temp_air2_get"))
        assertEquals("canalization_dx_get", AguaReading.canonical("canalization_2dx_get"))
        assertEquals("canalization_1_set", AguaReading.canonical("canalization_1_set"))
        assertEquals("fan2_mode_set", AguaReading.canonical("fan2_mode_set"))
    }

    @Test
    fun formules() {
        fun f(s: String, v: Int) = Formula.eval(s, v)
        assertEquals(20.5, f("#/2", 41)!!, 0.0)
        assertEquals(2250.0, f("(# * 10)+250", 200)!!, 0.0)
        assertEquals(1.0, f("5-#", 4)!!, 0.0)
        assertEquals(-6.0, f("IF(#>127,#-256,#)", 250)!!, 0.0)
        assertEquals(20.0, f("int(#/2)", 41)!!, 0.0)
        assertEquals(1.0, f("# Mod 2", 41)!!, 0.0)
        assertNull(f("sqrt(#)", 4))
        assertNull(f("#/0", 4))
        assertNull(f("", 4))
    }

    @Test
    fun listeDesMarques() {
        assertEquals(Brands.all.size, Brands.all.map { it.id }.toSet().size)
        assertTrue(Brands.all.all { it.url.startsWith("https://") && !it.url.endsWith("/") })
        assertTrue(Brands.all.none { "piazzetta" in it.url })
        assertEquals("746318", Brands.all.single { "Cadel" in it.label }.customerCode)
    }

    // Réglages repris du rapport d'un vrai Cadel Perla3 7
    private fun cadel(change: (AguaRegister) -> AguaRegister = { it }) = listOf(
        AguaRegister("temp_air_set", 32893, 255, "#", "SET", "5", "35", inverse = "#"),
        AguaRegister("power_set", 32895, 255, "#", "SET", "1", "5", inverse = "#"),
        AguaRegister("eco_stop_set", 32798, 65535, "#", "SET", "0", "1", inverse = "#"),
        AguaRegister("status_managed_get", 232, 65535, "#", "GET", "0", "255"),
    ).map(change).associateBy { it.key }

    private val values = mapOf(32893 to 18, 32895 to 3, 32798 to 0, 232 to 32)
    private fun control(key: String, raw: Map<Int, Int> = values, change: (AguaRegister) -> AguaRegister = { it }) =
        AguaReading(cadel(change), raw).control(key)

    @Test
    fun reglagesAutorises() {
        assertEquals(5..35, control("temp_air_set")!!.range)
        assertEquals(18, control("temp_air_set")!!.now)
        assertEquals(1..5, control("power_set")!!.range)
        // Ni marche, ni arrêt, ni rien d'autre
        assertNull(control("status_managed_get"))
        assertNull(control("eco_stop_set"))
    }

    /** Au moindre doute sur le registre, aucun réglage n'est proposé. */
    @Test
    fun reglagesDouteuxRefuses() {
        val k = "temp_air_set"
        assertNull(control(k) { it.copy(formula = "#/2") })
        assertNull(control(k) { it.copy(inverse = "#*2") })
        assertNull(control(k) { it.copy(hex = true) })
        assertNull(control(k) { it.copy(type = "GET") })
        assertNull(control(k) { it.copy(max = "") })
        assertNull(control(k) { it.copy(min = "35", max = "5") })
        assertNull(control(k) { it.copy(mask = 1) })
        assertNull(control(k, values - 32893))
        assertNull(control(k, values + (32893 to 0x8000)))
        assertNull(control(k, values + (32893 to 200)))
    }

    private fun body(r: Request) = okio.Buffer().also { r.body!!.writeTo(it) }.readUtf8()
    private fun writer(answer: String) = client { a, n -> when (a) {
        "deviceRequestWriting" -> 200 to """{"idRequest":"W"}"""
        "deviceJobStatus/W" -> 200 to answer
        else -> server(a, n)
    } }

    @Test
    fun envoiDUnReglage() = runBlocking {
        val c = writer("""{"jobAnswerStatus":"completed","jobAnswerData":{"Cmd":1}}""")
        c.set(c.devices().single(), control("temp_air_set")!!, 19)
        val sent = seen.filter { it.url.encodedPath == "/deviceRequestWriting" }
        assertEquals(1, sent.size)
        assertEquals("""{"id_device":"D","id_product":"P","Protocol":"RWMSmaster","BitData":[8],"Endianess":["L"],""" +
            """"Items":[32893],"Masks":[255],"Values":[19]}""", body(sent.single()))
    }

    @Test
    fun reglageHorsLimitesOuNonConfirme() = runBlocking {
        val c = writer("""{"jobAnswerStatus":"completed","jobAnswerData":{}}""")
        val d = c.devices().single()
        for (v in listOf(4, 36, -1, 300)) {
            try { c.set(d, control("temp_air_set")!!, v); fail() } catch (_: IllegalArgumentException) { }
        }
        assertFalse(seen.any { "Writing" in it.url.toString() })
        try { c.set(d, control("power_set")!!, 2); fail() } catch (e: AguaException) {
            assertEquals(AguaException.Kind.NOT_CONFIRMED, e.kind)
        }
        // Jamais renvoyé tout seul
        assertEquals(1, seen.count { "Writing" in it.url.toString() })
    }

    // Allumage et arrêt
    private fun eng(vararg p: Pair<Int, String>) = p.map { Triple(it.first.toDouble(), "ENG", it.second) }
    private fun power(status: Int, alarm: Int = 0, change: (AguaRegister) -> AguaRegister = { it }): app.openstove.data.AguaSwitch? {
        val map = listOf(
            AguaRegister("alarms_get", 51, 65535, "#", "GET", "0", "255"),
            // Vrai Cadel : le code d'alarme n'est déclaré valable que pendant une alarme (états 8 et 9)
            AguaRegister("alarms_enable", 33, 65535, "#", "ENABLE", "0", "255", enabledWhen = listOf(8.0, 9.0)),
            AguaRegister("status_get", 33, 65535, "#", "GET", "0", "255", eng(0 to "Off", 1 to "Ignition", 2 to "Awaiting flame",
                3 to "Starting", 4 to "On", 5 to "Cleaning", 6 to "Shut Off", 7 to "Stand-by", 8 to "Alarm", 9 to "Mem. Alarm")),
            AguaRegister("status_managed_get", 232, 65535, "#", "GET", "0", "255", eng(85 to "ON", 170 to "OFF"), inverse = "#"),
            AguaRegister("status_managed_on_enable", 33, 65535, "#", "ENABLE", "0", "65535", enabledWhen = listOf(0.0)),
            AguaRegister("status_managed_off_enable", 33, 65535, "#", "ENABLE", "0", "65535",
                enabledWhen = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 7.0)),
        ).map(change).associateBy { it.key }
        return AguaReading(map, mapOf(33 to status, 51 to alarm, 232 to 32)).switch()
    }

    @Test
    fun allumageEtArretSelonLEtat() {
        assertEquals(85, power(0)!!.value)
        for (s in listOf(1, 2, 3, 4, 7)) assertEquals(170, power(s)!!.value)
        // Nettoyage, extinction, alarmes, état inconnu ou non lu : aucun ordre
        for (s in listOf(5, 6, 8, 9, 42, 0x8000)) assertNull(power(s))
        assertNull(power(0, alarm = 64))
        assertNull(power(4, alarm = 0x8000))
    }

    @Test
    fun allumageDouteuxRefuse() {
        fun only(k: String, f: (AguaRegister) -> AguaRegister) = power(0) { if (it.key == k) f(it) else it }
        val k = "status_managed_get"
        assertNull(only(k) { it.copy(texts = eng(1 to "ON", 0 to "OFF")) })
        assertNull(only(k) { it.copy(texts = emptyList()) })
        assertNull(only(k) { it.copy(formula = "#/2") })
        assertNull(only(k) { it.copy(offset = 0) })
        assertNull(only("status_managed_on_enable") { it.copy(enabledWhen = listOf(3.0)) })
    }

    @Test
    fun ordreEnvoyeUneFois() = runBlocking {
        val c = writer("""{"jobAnswerStatus":"completed","jobAnswerData":{}}""")
        try { c.switch(c.devices().single(), power(0)!!); fail() } catch (e: AguaException) {
            assertEquals(AguaException.Kind.NOT_CONFIRMED, e.kind)
        }
        val sent = seen.filter { "Writing" in it.url.toString() }
        assertEquals(1, sent.size)
        assertTrue(""""Items":[232],"Masks":[65535],"Values":[85]""" in body(sent.single()))
    }
}
