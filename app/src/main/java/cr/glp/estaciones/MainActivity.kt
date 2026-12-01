package cr.glp.estaciones

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import cr.glp.estaciones.geo.Ubicacion
import cr.glp.estaciones.ui.Acciones
import cr.glp.estaciones.ui.EstadoApp
import cr.glp.estaciones.ui.PantallaGlp
import cr.glp.estaciones.ui.TemaGlp

class MainActivity : ComponentActivity() {

    private val modelo: EstadoApp by viewModels()

    /** Resultado del diálogo de permisos del sistema. */
    private val lanzadorPermiso = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (Ubicacion.tienePermiso(this)) {
            modelo.alPermisoConcedido()
        } else {
            modelo.alPermisoNegado()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        modelo.iniciar()

        setContent {
            TemaGlp {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    // Pedimos el permiso una sola vez, ya con la pantalla dibujada:
                    // así el chofer ve la app detrás del diálogo del sistema.
                    LaunchedEffect(Unit) {
                        if (!Ubicacion.tienePermiso(this@MainActivity)) {
                            pedirPermiso()
                        }
                    }

                    PantallaGlp(
                        estado = modelo.ui,
                        peticionCentrado = modelo.peticionCentrado,
                        acciones = Acciones(
                            alSeleccionar = { id -> modelo.seleccionar(id) },
                            alCerrarDetalle = { modelo.cerrarDetalle() },
                            alCambiarRadio = { km -> modelo.cambiarRadio(km) },
                            alCambiarFiltro = { soloGlp -> modelo.cambiarFiltro(soloGlp) },
                            alTocarMapa = { lat, lng -> modelo.buscarDesdeMapa(lat, lng) },
                            alMoverMapa = { lat, lng -> modelo.alMoverMapa(lat, lng) },
                            alVolverAUbicacion = { alPedirUbicacion() },
                            alReintentarUbicacion = { alPedirUbicacion() },
                            alBuscarEnZona = { modelo.buscarEnCentroMapa() },
                            alAlternarMapaOscuro = { modelo.alternarMapaOscuro() },
                            alCerrarAviso = { modelo.cerrarAviso() },
                            alActualizarDatos = { modelo.actualizarDatos() },
                            // Fase 2: todavía no hace nada.
                            alConfirmar = { },
                        ),
                    )
                }
            }
        }
    }

    /**
     * Intenta obtener la ubicación.
     *
     * Si ya hay permiso, ubica. Si no hay, lo pide. Si el chofer lo negó para
     * siempre (el sistema ya no muestra el diálogo), abrimos los ajustes de la
     * app, que es la única salida real.
     */
    private fun alPedirUbicacion() {
        when {
            Ubicacion.tienePermiso(this) -> modelo.pedirUbicacion()

            shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ->
                pedirPermiso()

            else -> abrirAjustesDePermisos()
        }
    }

    private fun pedirPermiso() {
        lanzadorPermiso.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
        )
    }

    private fun abrirAjustesDePermisos() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        runCatching { startActivity(intent) }
    }
}
