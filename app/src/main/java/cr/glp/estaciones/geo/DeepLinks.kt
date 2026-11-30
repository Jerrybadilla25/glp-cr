package cr.glp.estaciones.geo

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

/**
 * Abre Waze o Google Maps con la estación como destino.
 *
 * Se prefieren los esquemas nativos (waze://, google.navigation:) sobre las
 * URLs https, porque abren la APP y arrancan la navegación directamente, no
 * el navegador.
 *
 * Sobre la visibilidad de paquetes (Android 11+): en vez de preguntar con
 * resolveActivity (que devolvería null sin declarar <queries> en el manifest),
 * intentamos abrir cada opción en orden y atrapamos ActivityNotFoundException.
 * Así funciona sin permisos extra ni fragilidad.
 */
object DeepLinks {

    /** Abre Waze. Devuelve false solo si no se pudo abrir nada. */
    fun abrirWaze(ctx: Context, lat: Double, lng: Double): Boolean {
        val ll = String.format(Locale.US, "%f,%f", lat, lng)
        return abrirEnOrden(
            ctx,
            listOf(
                // 1. App de Waze instalada.
                Intent(Intent.ACTION_VIEW, Uri.parse("waze://?ll=$ll&navigate=yes")),
                // 2. Sin la app: a la Play Store.
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=com.waze"),
                ),
                // 3. Último recurso: la web de Waze.
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://waze.com/ul?ll=$ll&navigate=yes"),
                ),
            ),
        )
    }

    /** Abre Google Maps en modo navegación. */
    fun abrirGoogleMaps(ctx: Context, lat: Double, lng: Double): Boolean {
        val ll = String.format(Locale.US, "%f,%f", lat, lng)
        return abrirEnOrden(
            ctx,
            listOf(
                // 1. Navegación paso a paso en la app de Maps.
                Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$ll")),
                // 2. Cualquier app de mapas que entienda geo:.
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:$ll?q=$ll(${Uri.encode("Estación")})")),
                // 3. Web de Google Maps.
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$ll"),
                ),
            ),
        )
    }

    /**
     * Prueba cada intent hasta que uno se abra.
     * Devuelve true si alguno funcionó.
     */
    private fun abrirEnOrden(ctx: Context, intents: List<Intent>): Boolean {
        for (base in intents) {
            // Copia nueva: un Intent no se puede reutilizar tras fallar limpiamente
            // en algunos fabricantes, así que usamos una copia por intento.
            val intent = Intent(base).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                ctx.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Probamos la siguiente opción.
            } catch (_: SecurityException) {
                // Algunos fabricantes bloquean esquemas; seguimos con la siguiente.
            }
        }
        return false
    }
}
