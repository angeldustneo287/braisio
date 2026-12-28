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
}
