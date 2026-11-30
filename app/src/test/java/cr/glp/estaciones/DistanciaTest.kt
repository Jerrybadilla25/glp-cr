package cr.glp.estaciones

import cr.glp.estaciones.geo.Distancia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de la fórmula de Haversine.
 *
 * La prueba más importante de este archivo es [desdeSanJose_hay62ConGlpEn25km]:
 * compara el cálculo del cliente contra el filtro espacial que hace la propia
 * base de datos de Aresep. Si esa prueba pasa, sabemos que la distancia que
 * le mostramos al chofer es la misma que usa la fuente oficial.
 */
class DistanciaTest {

    // San José centro.
    private val sjLat = 9.9281
    private val sjLng = -84.0907

    @Test
    fun distancia_a_si_mismo_es_cero() {
        val d = Distancia.km(sjLat, sjLng, sjLat, sjLng)
        assertEquals(0.0, d, 1e-9)
    }

    @Test
    fun distancia_es_simetrica() {
        val a = Distancia.km(9.9281, -84.0907, 10.0162, -84.2140)
        val b = Distancia.km(10.0162, -84.2140, 9.9281, -84.0907)
        assertEquals(a, b, 1e-9)
    }

    @Test
    fun distancia_san_jose_alajuela_es_unos_17_km() {
        // Distancia real en línea recta: aproximadamente 16-17 km.
        val d = Distancia.km(9.9281, -84.0907, 10.0162, -84.2140)
        assertTrue("se esperaba ~16.7 km, se obtuvo $d", d in 16.0..17.5)
    }

    @Test
    fun un_grado_de_latitud_son_unos_111_km() {
        val d = Distancia.km(9.0, -84.0, 10.0, -84.0)
        assertTrue("un grado de latitud debe rondar 111 km, se obtuvo $d", d in 110.5..111.5)
    }

    @Test
    fun distancia_san_jose_limon_es_plausible() {
        // Puerto Limón está a unos 110-120 km de San José en línea recta.
        val d = Distancia.km(9.9281, -84.0907, 9.9907, -83.0359)
        assertTrue("se obtuvo $d km", d in 100.0..130.0)
    }

    @Test
    fun desdeSanJose_hay62ConGlpEn25km() {
        // El dato de referencia lo dio el servidor de Aresep:
        //   ?where=...gasLP=1&geometry=-84.0907,9.9281&distance=25000
        //   → {"count": 62}
        // Si esta prueba falla, o cambió el JSON de datos o cambió la fórmula.
        val estaciones = DatosReales.estaciones()
        val dentro = estaciones.count {
            it.glp && Distancia.km(sjLat, sjLng, it.lat, it.lng) <= 25.0
        }
        assertEquals("estaciones con GLP dentro de 25 km de San José", 62, dentro)
    }

    @Test
    fun todas_las_distancias_son_finitas_y_positivas() {
        val estaciones = DatosReales.estaciones()
        for (e in estaciones) {
            val d = Distancia.km(sjLat, sjLng, e.lat, e.lng)
            assertTrue("distancia inválida para ${e.nombre}: $d", d.isFinite() && d >= 0.0)
        }
    }

    // ── Formato de la distancia para pantalla ──

    @Test
    fun formatea_metros_cuando_es_menos_de_un_km() {
        assertEquals("0 m", Distancia.formatear(0.0))
        assertEquals("250 m", Distancia.formatear(0.25))
        assertEquals("850 m", Distancia.formatear(0.854))
    }

    @Test
    fun formatea_con_un_decimal_entre_1_y_10_km() {
        assertEquals("3.2 km", Distancia.formatear(3.21))
        assertEquals("1.0 km", Distancia.formatear(1.0))
    }

    @Test
    fun formatea_sin_decimales_a_partir_de_10_km() {
        assertEquals("47 km", Distancia.formatear(47.4))
        assertEquals("192 km", Distancia.formatear(192.2))
    }
}
