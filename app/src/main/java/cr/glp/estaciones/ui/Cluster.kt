package cr.glp.estaciones.ui

/**
 * Agrupación de marcadores del mapa por celdas de una grilla en píxeles.
 *
 * ────────────────────────────────────────────────────────────────────────────
 * POR QUÉ HACE FALTA
 * ────────────────────────────────────────────────────────────────────────────
 * Con el radio por defecto de 25 km desde San José entran 166 estaciones.
 * Dibujar 166 pines encimados deja el mapa inservible. Agrupándolos por
 * celdas de ~90 dp, cada celda muestra un solo círculo con el conteo, y al
 * acercar el zoom se van separando solos.
 *
 * La función es pura (sin Android, sin mapa): recibe posiciones en píxeles y
 * devuelve índices agrupados. Por eso se puede probar en la JVM, que es
 * justamente lo que hace `ClusterTest`.
 */
object Cluster {

    /**
     * Agrupa los puntos por celda cuadrada de [celdaPx] píxeles.
     *
     * @param xs coordenada X de cada punto, en píxeles de pantalla.
     * @param ys coordenada Y de cada punto, en píxeles de pantalla.
     * @param celdaPx lado de la celda en píxeles.
     * @return lista de grupos; cada grupo es la lista de índices de entrada
     *         que caen en la misma celda. El orden de los grupos sigue el
     *         orden de aparición, para que el dibujo sea estable entre
     *         recomposiciones.
     */
    fun agrupar(xs: IntArray, ys: IntArray, celdaPx: Int): List<List<Int>> {
        require(xs.size == ys.size) { "xs e ys deben medir lo mismo" }
        if (xs.isEmpty()) return emptyList()

        val celda = if (celdaPx < 1) 1 else celdaPx

        // LinkedHashMap: conserva el orden de inserción.
        val celdas = LinkedHashMap<Long, MutableList<Int>>(xs.size)

        for (i in xs.indices) {
            // floorDiv funciona bien con píxeles negativos (puntos fuera de pantalla).
            val cx = Math.floorDiv(xs[i], celda).toLong()
            val cy = Math.floorDiv(ys[i], celda).toLong()
            // Empaquetamos las dos coordenadas de celda en una sola clave de 64 bits.
            val clave = (cx shl 32) xor (cy and 0xFFFFFFFFL)
            celdas.getOrPut(clave) { ArrayList(2) }.add(i)
        }

        return celdas.values.map { it.toList() }
    }
}
