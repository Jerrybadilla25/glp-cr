package cr.glp.estaciones

import cr.glp.estaciones.data.Fechas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FechasTest {

    @Test
    fun convierte_iso_a_espanol_corto() {
        assertEquals("3 jul 2025", Fechas.desdeIso("2025-07-03"))
        assertEquals("1 ene 2024", Fechas.desdeIso("2024-01-01"))
        assertEquals("31 dic 2025", Fechas.desdeIso("2025-12-31"))
    }

    @Test
    fun acepta_iso_con_hora() {
        // El campo generadoEl del archivo viene como "2026-11-30T20:23:28.945Z".
        assertEquals("30 nov 2026", Fechas.desdeIso("2026-11-30T20:23:28.945Z"))
    }

    @Test
    fun devuelve_null_si_no_sirve() {
        assertNull(Fechas.desdeIso(null))
        assertNull(Fechas.desdeIso(""))
        assertNull(Fechas.desdeIso("2025"))
        assertNull(Fechas.desdeIso("no es una fecha"))
        assertNull(Fechas.desdeIso("2025-13-01")) // mes inválido
        assertNull(Fechas.desdeIso("2025-00-01"))
        assertNull(Fechas.desdeIso("2025-07-99")) // día inválido
        assertNull(Fechas.desdeIso("abcd-07-03"))
    }

    @Test
    fun no_se_corre_de_dia() {
        // El error clásico: Aresep guarda medianoche UTC y al formatear en hora
        // de Costa Rica (UTC-6) el día se va para atrás. Aquí no usamos zona
        // horaria, así que el 3 siempre se lee como 3.
        assertEquals("3 jul 2025", Fechas.desdeIso("2025-07-03"))
    }
}
