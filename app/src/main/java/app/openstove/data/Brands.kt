package app.openstove.data

/**
 * Autres marques de poêles à carte Micronova, joignables par le même service en ligne « Agua IOT ».
 * Version d'essai : lecture seule (voir [AguaClient]). Piazzetta n'est pas dans cette liste : elle
 * garde son propre client ([Bridge]) et toutes ses fonctions.
 *
 * Liste des serveurs et codes : projet « home_assistant_micronova_agua_iot » de Vincent Wolsink
 * (https://github.com/vincentwolsink/home_assistant_micronova_agua_iot), licence Apache-2.0,
 * convertie en Kotlin. [label] = nom de l'appli officielle.
 */
data class Brand(
    val label: String,
    val customerCode: String,
    val url: String,
    val brandId: String = "1",
    val brand: String? = null,
) {
    /** Clé enregistrée sur le téléphone. */
    val id: String get() = "$customerCode/$brandId/${brand.orEmpty()}"
}

object Brands {
    val all = listOf(
        Brand("Alfapalm", "862148", "https://alfaplam.agua-iot.com"),
        Brand("APP-O BIOEN", "289982", "https://unical.agua-iot.com"),
        Brand("Boreal Home", "173118", "https://boreal.agua-iot.com"),
        Brand("Bronpi Home", "164873", "https://bronpi.agua-iot.com"),
        Brand("Darwin Evolution", "475219", "https://cola.agua-iot.com"),
        Brand("Easy Connect", "354924", "https://remote.mcz.it"),
        Brand("Easy Connect Plus (Cadel)", "746318", "https://remote.mcz.it"),
        Brand("Easy Connect Poêle", "354925", "https://remote.mcz.it"),
        Brand("EK Home (Edilkamin)", "315792", "https://iot-01.edilkamin.com"),
        Brand("Elcofire Pellet Home", "132679", "https://elcofire.agua-iot.com"),
        Brand("Elfire Wifi", "402762", "https://elfire.agua-iot.com"),
        Brand("EOSS Wifi", "326495", "https://solartecnik.agua-iot.com"),
        Brand("EvaCalòr - PuntoFuoco", "635987", "https://evastampaggi.agua-iot.com"),
        Brand("Fontana Forni", "505912", "https://fontanaforni.agua-iot.com"),
        Brand("Fonte Flamme contrôle 1", "848324", "https://fonteflame.agua-iot.com"),
        Brand("Globe-fire", "634876", "https://globefire.agua-iot.com"),
        Brand("GO HEAT", "859435", "https://amg.agua-iot.com"),
        Brand("Hotomatic", "015142", "https://stufepelletitalia.agua-iot.com", brandId = "2"),
        Brand("Jolly Mec Wi Fi", "732584", "https://jollymec.agua-iot.com"),
        Brand("Karmek Wifi", "403873", "https://karmekone.agua-iot.com"),
        Brand("Klover Home", "143789", "https://klover.agua-iot.com"),
        Brand("LAMINOX Remote Control (2.0)", "352678", "https://laminox.agua-iot.com"),
        Brand("Lorflam Home", "121567", "https://lorflam.agua-iot.com"),
        Brand("Moretti design", "624813", "https://moretti.agua-iot.com"),
        Brand("My Corisit", "101427", "https://mycorisit.agua-iot.com"),
        Brand("Nina", "999999", "https://micronova.agua-iot.com"),
        Brand("Nobis-Fi", "700700", "https://nobis.agua-iot.com"),
        Brand("Nordic Fire 2.0", "132678", "https://nordicfire.agua-iot.com"),
        Brand("Ravelli Wi-Fi", "953712", "https://ravelli.agua-iot.com"),
        Brand("Stufe a pellet Italia", "015142", "https://stufepelletitalia.agua-iot.com"),
        Brand("Thermoflux", "391278", "https://thermoflux.agua-iot.com"),
        Brand("Total Control 3.0 (Extraflame)", "195764", "https://extraflame.agua-iot.com"),
        Brand("TS Smart", "046629", "https://timsistem.agua-iot.com"),
        Brand("TurboFonte", "354924", "https://remote.mcz.it", brandId = "2", brand = "turbofonte"),
        Brand("Wi-Phire", "521228", "https://lineavz.agua-iot.com"),
    )

    fun byId(id: String?): Brand? = all.firstOrNull { it.id == id }
}
