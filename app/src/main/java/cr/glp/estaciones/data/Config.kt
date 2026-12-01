package cr.glp.estaciones.data

/**
 * Constantes de configuración de la app.
 *
 * Los datos viajan dentro del APK (ver `RepositorioDatos`): no hay URL que
 * configurar ni descargas en tiempo de ejecución.
 */
object Config {


    /** Radios de búsqueda que ofrece el selector, en kilómetros. */
    val RADIOS_KM = listOf(5, 10, 25, 50, 100)

    /** Radio con el que arranca la app. */
    const val RADIO_DEFECTO_KM = 25

    /**
     * Radio inicial en modo "Solo GLP".
     *
     * Más chico que el general a propósito: al abrir, el chofer quiere ver lo
     * que tiene cerca, no un mapa lleno. Si no hay nada, la app amplía sola.
     */
    const val RADIO_DEFECTO_GLP = 10

    /** Radio inicial al mostrar todas las estaciones. */
    const val RADIO_DEFECTO_TODAS = 25

    /**
     * Radios a los que se amplía automáticamente cuando no hay estaciones con
     * GLP en el radio elegido. Solo estos tres: más allá de 50 km la lista deja
     * de ser útil para una parada y pasa a ser un viaje.
     */
    val RADIOS_AMPLIACION = listOf(10, 25, 50)

    /** Distancia con la que avisamos que los datos no son por carretera. */
    const val LEYENDA_DISTANCIA = "en línea recta"

    /**
     * A qué distancia del centro de búsqueda se considera que el chofer "movió
     * el mapa a otra zona" y conviene ofrecerle buscar desde ahí.
     */
    const val KM_PARA_BUSCAR_EN_ZONA = 3.0

    /** Modo con el que arranca la app. */
    const val MODO_DEFECTO = 0 // 0 = GLP, 1 = GASOLINA, 2 = ELECTRICO

    /** Centro de respaldo cuando el chofer niega el permiso de ubicación. */
    const val SAN_JOSE_LAT = 9.9281
    const val SAN_JOSE_LNG = -84.0907

    /**
     * Cuánto esperamos la ubicación antes de rendirnos y usar la última conocida.
     * El prompt original pedía 10 s; aquí es el techo duro.
     */
    const val TIEMPO_MAX_UBICACION_MS = 10_000L

    /** Zoom inicial del mapa al centrar en la ubicación. */
    const val ZOOM_INICIAL = 13.0

    /** Zoom al que se vuela cuando tocás una estación. */
    const val ZOOM_SELECCION = 16.0

    /**
     * A partir de cuándo avisamos que los datos guardados están viejos.
     * (El script de Aresep se corre a mano cada ~6 meses; 180 días es el aviso.)
     */
    const val DIAS_DATOS_VIEJOS = 180

    // ── Claves de preferencias guardadas en el teléfono ──
    const val PREF_RADIO = "radio_km"
    const val PREF_MODO = "modo"

}
