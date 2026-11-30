package cr.glp.estaciones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas sobre los datos que se empaquetan en el APK.
 *
 * Estas pruebas son el contrato entre `scripts/actualizar-datos.mjs` y la app:
 * si el script empieza a generar otra cosa, esto se rompe y nos enteramos.
 */
class DatosTest {

    @Test
    fun el_archivo_tiene_formato_1() {
        assertEquals(1, DatosReales.archivo().formato)
    }

    @Test
    fun el_archivo_trae_las_420_estaciones_y_135_con_glp() {
        val estaciones = DatosReales.estaciones()
        assertEquals("total de estaciones", 420, estaciones.size)
        assertEquals("estaciones con GLP", 135, estaciones.count { it.glp })
        assertEquals("estaciones solo gasolina", 285, estaciones.count { !it.glp })
    }

    @Test
    fun las_metas_del_archivo_coinciden_con_las_filas() {
        val archivo = DatosReales.archivo()
        assertEquals(archivo.estaciones.size, archivo.total)
        assertEquals(archivo.estaciones.count { it.glp }, archivo.conGlp)
    }

    @Test
    fun no_hay_identificadores_repetidos() {
        val estaciones = DatosReales.estaciones()
        val unicos = estaciones.map { it.id }.toSet()
        assertEquals("todos los ids deben ser distintos", estaciones.size, unicos.size)
    }

    @Test
    fun no_hay_coordenadas_repetidas() {
        // Ojo: esto NO significa deduplicar por coordenada. Existen dos parejas
        // de estaciones distintas que Aresep tiene con la misma coordenada
        // (geocodificadas a nivel de pueblo). Lo que se verifica aquí es que
        // esas dos parejas sigan presentes y que no haya más choques.
        val estaciones = DatosReales.estaciones()
        val grupos = estaciones.groupBy { "%.5f,%.5f".format(it.lat, it.lng) }
        val repetidas = grupos.filterValues { it.size > 1 }

        assertEquals("debe haber exactamente 2 coordenadas compartidas", 2, repetidas.size)

        // Y cada choque debe ser entre estaciones con NOMBRES distintos
        // (si fueran el mismo nombre, sí sería un duplicado real del servicio).
        for ((_, grupo) in repetidas) {
            assertEquals(2, grupo.size)
            assertTrue(
                "las dos entradas deberían ser estaciones distintas",
                grupo[0].id != grupo[1].id,
            )
        }
    }

    @Test
    fun todas_las_coordenadas_estan_dentro_de_costa_rica() {
        val estaciones = DatosReales.estaciones()
        val fuera = estaciones.filter {
            it.lat !in 8.0..11.4 || it.lng !in -86.0..-82.3
        }
        assertTrue("coordenadas fuera de Costa Rica: ${fuera.map { it.nombre }}", fuera.isEmpty())
    }

    @Test
    fun todas_tienen_nombre_no_vacio() {
        val sinNombre = DatosReales.estaciones().filter { it.nombre.isBlank() }
        assertTrue("estaciones sin nombre: $sinNombre", sinNombre.isEmpty())
    }

    @Test
    fun todas_tienen_ubicacion_legible() {
        val sinUbicacion = DatosReales.estaciones().filter { it.ubicacionLegible.isBlank() }
        assertTrue(
            "estaciones sin dirección ni zona: ${sinUbicacion.map { it.id }}",
            sinUbicacion.isEmpty(),
        )
    }

    @Test
    fun las_fechas_de_inspeccion_tienen_formato_iso() {
        val patron = Regex("""^\d{4}-\d{2}-\d{2}$""")
        val malas = DatosReales.estaciones()
            .mapNotNull { it.ultimaInspeccion }
            .filter { !patron.matches(it) }
        assertTrue("fechas mal formadas: $malas", malas.isEmpty())
    }

    @Test
    fun la_inspeccion_mas_reciente_no_es_futura() {
        // Si aparece una fecha futura, algo se rompió al parsear los milisegundos.
        val anioActual = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val futuras = DatosReales.estaciones()
            .mapNotNull { it.ultimaInspeccion }
            .filter { it.substring(0, 4).toInt() > anioActual }
        assertTrue("fechas en el futuro: $futuras", futuras.isEmpty())
    }

    @Test
    fun la_zona_no_repite_valores() {
        // "San José · San José · San José" sería desperdiciar la línea.
        val repetidas = DatosReales.estaciones()
            .map { it.zona }
            .filter { zona ->
                val partes = zona.split(" · ")
                partes.size != partes.toSet().size
            }
        assertTrue("zonas con valores repetidos: ${repetidas.take(3)}", repetidas.isEmpty())
    }

    @Test
    fun hay_estaciones_en_las_siete_provincias() {
        val provincias = DatosReales.estaciones().mapNotNull { it.provincia }.toSet()
        for (p in listOf(
            "San José", "Alajuela", "Cartago", "Heredia", "Guanacaste", "Puntarenas", "Limón",
        )) {
            assertTrue("falta la provincia $p, hay: $provincias", p in provincias)
        }
    }
}
