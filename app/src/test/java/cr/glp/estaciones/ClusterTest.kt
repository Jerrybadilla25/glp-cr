package cr.glp.estaciones

import cr.glp.estaciones.ui.Cluster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de la agrupación de marcadores del mapa.
 *
 * La agrupación es la única parte del mapa con lógica propia (el resto lo hace
 * osmdroid), así que es justo la que conviene probar. Se prueba en la JVM
 * pasándole píxeles; no hace falta emulador ni pantalla.
 */
class ClusterTest {

    @Test
    fun sin_puntos_devuelve_lista_vacia() {
        assertTrue(Cluster.agrupar(IntArray(0), IntArray(0), 90).isEmpty())
    }

    @Test
    fun un_solo_punto_forma_un_grupo_de_uno() {
        val grupos = Cluster.agrupar(intArrayOf(10), intArrayOf(10), 90)
        assertEquals(1, grupos.size)
        assertEquals(listOf(0), grupos[0])
    }

    @Test
    fun puntos_cercanos_caen_en_el_mismo_grupo() {
        // Todos dentro de una celda de 90 px.
        val grupos = Cluster.agrupar(
            intArrayOf(10, 30, 60),
            intArrayOf(10, 45, 80),
            90,
        )
        assertEquals(1, grupos.size)
        assertEquals(3, grupos[0].size)
    }

    @Test
    fun puntos_lejanos_caen_en_grupos_distintos() {
        val grupos = Cluster.agrupar(
            intArrayOf(10, 500),
            intArrayOf(10, 500),
            90,
        )
        assertEquals(2, grupos.size)
    }

    @Test
    fun agrupa_por_celda_no_por_distancia() {
        // (0,0) y (89,89) están en la misma celda (celda 0,0) aunque estén
        // lejos en diagonal. Es el comportamiento esperado de una grilla.
        val grupos = Cluster.agrupar(intArrayOf(0, 89), intArrayOf(0, 89), 90)
        assertEquals(1, grupos.size)

        // (0,0) y (91,0) caen en celdas distintas.
        val separados = Cluster.agrupar(intArrayOf(0, 91), intArrayOf(0, 0), 90)
        assertEquals(2, separados.size)
    }

    @Test
    fun maneja_pixeles_negativos() {
        // Un punto fuera de pantalla puede proyectarse a coordenadas negativas.
        // Math.floorDiv debe evitar que -10 y 10 terminen en la misma celda.
        val grupos = Cluster.agrupar(intArrayOf(-10, 10), intArrayOf(0, 0), 90)
        assertEquals(2, grupos.size)
    }

    @Test
    fun conserva_todos_los_indices_sin_perder_ni_duplicar() {
        val xs = intArrayOf(5, 200, 5, 800, 200, 1500)
        val ys = intArrayOf(5, 200, 10, 800, 240, 1500)
        val grupos = Cluster.agrupar(xs, ys, 90)

        val indices = grupos.flatten().sorted()
        assertEquals("deben aparecer todos los índices exactamente una vez", xs.indices.toList(), indices)
    }

    @Test
    fun el_orden_de_los_grupos_es_estable() {
        val xs = intArrayOf(500, 10, 900, 20)
        val ys = intArrayOf(10, 500, 900, 520)

        val primera = Cluster.agrupar(xs, ys, 90)
        val segunda = Cluster.agrupar(xs, ys, 90)
        assertEquals(primera, segunda)
    }

    @Test
    fun un_radio_de_cero_no_revienta() {
        // Defensa contra una celda mal calculada: se fuerza a 1 px.
        val grupos = Cluster.agrupar(intArrayOf(1, 3), intArrayOf(1, 3), 0)
        assertEquals(2, grupos.size)
    }

    @Test
    fun escenario_realista_de_san_jose() {
        // Simula 166 estaciones esparcidas en una pantalla de 1080x1900 px.
        // Con celdas de 90 px deben salir bastantes grupos, pero muchos menos
        // que 166: eso es justamente lo que evita el amontonamiento.
        val cantidad = 166
        val ancho = 1080
        val alto = 1900
        val xs = IntArray(cantidad) { (it * 97) % ancho }
        val ys = IntArray(cantidad) { (it * 61) % alto }

        val grupos = Cluster.agrupar(xs, ys, 90)

        assertTrue("deberían salir varios grupos, salieron ${grupos.size}", grupos.size > 20)
        assertTrue("no deberían sobrar pines sueltos", grupos.size < cantidad)
        assertEquals(cantidad, grupos.sumOf { it.size })
    }
}
