package cr.glp.estaciones

import cr.glp.estaciones.data.ArchivoCargadores
import cr.glp.estaciones.data.Cargador
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pruebas sobre `cargadores.json`, el archivo que genera
 * `scripts/actualizar-cargadores.mjs` a partir de Open Charge Map.
 *
 * Igual que con las estaciones, se prueban los datos REALES que viajan en el
 * APK: si el script se rompe o la API cambia, esto falla y nos enteramos.
 */
class DatosCargadoresTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun cargar(): ArchivoCargadores {
        val candidatos = listOf(
            File("src/main/assets/cargadores.json"),
            File("app/src/main/assets/cargadores.json"),
        )
        val ruta = candidatos.firstOrNull { it.exists() }
            ?: error("No se encontró cargadores.json. Rutas: $candidatos")
        return json.decodeFromString(ruta.readText(Charsets.UTF_8))
    }

    private fun cargadores(): List<Cargador> = cargar().cargadores

    @Test
    fun el_archivo_tiene_formato_1() {
        assertEquals(1, cargar().formato)
    }

    @Test
    fun declara_la_licencia_de_open_charge_map() {
        // Los términos de OCM exigen atribución y licencia visibles: la app las
        // muestra en pantalla, así que el archivo tiene que traerlas.
        val licencia = cargar().licencia.orEmpty()
        assertTrue("la licencia debería nombrar CC BY 4.0: $licencia", licencia.contains("CC BY 4.0"))
        assertTrue(
            "la licencia debería nombrar a Open Charge Map: $licencia",
            licencia.contains("Open Charge Map"),
        )
    }

    @Test
    fun trae_los_cargadores_esperados() {
        // Al 2026-12-01 son 175. Si cambia, es normal (se agregan puntos nuevos),
        // pero un salto grande indicaría un problema con la consulta.
        val total = cargadores().size
        assertTrue("se esperaban ~175 cargadores, hay $total", total in 120..260)
    }

    @Test
    fun todas_las_coordenadas_estan_dentro_de_costa_rica() {
        val fuera = cargadores().filter {
            it.lat !in 8.0..11.4 || it.lng !in -86.0..-82.3
        }
        assertTrue("cargadores fuera de Costa Rica: ${fuera.map { it.nombre }}", fuera.isEmpty())
    }

    @Test
    fun no_hay_identificadores_repetidos() {
        val lista = cargadores()
        assertEquals(lista.size, lista.map { it.id }.toSet().size)
    }

    @Test
    fun no_hay_coordenadas_repetidas() {
        // Dos fichas en el mismo punto serían la misma toma contada dos veces.
        val claves = cargadores().map { "%.5f,%.5f".format(it.lat, it.lng) }
        assertEquals(claves.size, claves.toSet().size)
    }

    @Test
    fun todos_tienen_nombre_y_ubicacion_legible() {
        for (c in cargadores()) {
            assertTrue("cargador sin nombre: ${c.id}", c.nombre.isNotBlank())
            assertTrue("cargador sin ubicación: ${c.nombre}", c.ubicacionLegible.isNotBlank())
        }
    }

    @Test
    fun la_mayoria_declara_conector_y_potencia() {
        val lista = cargadores()
        val conPotencia = lista.count { it.potenciaMaxima != null }
        // El 2026-12-01 eran 160 de 175. Se deja holgura por si OCM empeora el dato.
        assertTrue(
            "solo $conPotencia de ${lista.size} declaran potencia",
            conPotencia > lista.size * 0.7,
        )
    }

    @Test
    fun las_potencias_son_plausibles() {
        val absurdas = cargadores().flatMap { it.conectores }
            .mapNotNull { it.kw }
            .filter { it <= 0 || it > 1000 }
        assertTrue("potencias fuera de rango: $absurdas", absurdas.isEmpty())
    }

    @Test
    fun el_resumen_de_conectores_no_repite() {
        val c = cargadores().first { it.resumenConectores.isNotEmpty() }
        val partes = c.resumenConectores.split(" · ")
        assertEquals(partes.size, partes.toSet().size)
    }

    @Test
    fun clasifica_bien_la_carga_rapida() {
        val rapidos = cargadores().count { it.esRapido }
        assertTrue("debería haber cargadores rápidos (≥50 kW)", rapidos > 0)
        // Coherencia: si es rápido, su potencia máxima no puede ser menor a 50.
        assertTrue(cargadores().filter { it.esRapido }.all { (it.potenciaMaxima ?: 0.0) >= 50.0 })
    }

    @Test
    fun hay_cargadores_en_varias_provincias() {
        val provincias = cargadores().mapNotNull { it.provincia }.toSet()
        assertTrue(
            "se esperaban varias provincias, hay: $provincias",
            provincias.size >= 4,
        )
    }

    @Test
    fun las_provincias_son_nombres_canonicos() {
        // El script normaliza el campo, que en OCM viene con erratas y vacíos.
        val validas = setOf(
            "San José", "Alajuela", "Cartago", "Heredia",
            "Guanacaste", "Puntarenas", "Limón",
        )
        val raras = cargadores().mapNotNull { it.provincia }.filter { it !in validas }.toSet()
        assertTrue("provincias sin normalizar: $raras", raras.isEmpty())
    }
}
