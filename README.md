# GLP CR — Gasolineras con GLP en Costa Rica

App Android nativa para choferes. Al abrirla centra el mapa en tu ubicación y
lista las gasolineras más cercanas **ordenadas por distancia**, con botones
directos a **Waze** y **Google Maps**.

Incluye **las 420 estaciones** del país (135 con GLP, 285 de solo gasolina) y
además **175 puntos de carga eléctricos**, con tres vistas excluyentes:
**Solo GLP**, **Gasolina** y **Eléctrico**.

> **Aviso importante para el chofer:** el dato indica que la estación *vende*
> GLP según el registro de Aresep, **no** que hoy tenga producto disponible.
> Confirmá por teléfono antes de ir.

## Publicado

| | |
|---|---|
| Página de descarga | https://jerrybadilla25.github.io/glp-cr/ |
| Descargar el APK | https://github.com/Jerrybadilla25/glp-cr/releases/latest |
| Datos (JSON) | https://jerrybadilla25.github.io/glp-cr/estaciones.json |
| Código | https://github.com/Jerrybadilla25/glp-cr |

---

## Estado del proyecto

Esto se probó de verdad, ejecutando la app en un emulador de Android 16 (API 37)
con una posición de GPS inyectada:

| Verificación | Resultado |
|---|---|
| Compila debug **y** release | ✅ Los dos |
| 36 pruebas unitarias en JVM | ✅ 36/36 |
| La app arranca y no se cae | ✅ Sin excepciones en logcat |
| El mapa dibuja las estaciones y se redibuja al arrastrar | ✅ 39 etiquetas + 10 grupos de 62 |
| La lista sale ordenada por distancia | ✅ La más cercana a 260 m |
| Radios 5 / 10 / 25 km (solo GLP) | ✅ 19 / 34 / **62** |
| Filtro "Todas" en 10 / 25 km | ✅ 100 / 166 |
| El radio de 25 km coincide con el servidor de Aresep | ✅ 62 = 62 |
| Detalle con última inspección y aviso | ✅ "7 ago 2025" |
| Tocar el mapa busca desde ese punto | ✅ 166 → 167 estaciones |
| Permiso negado → San José + aviso | ✅ Funciona |
| Funciona sin red (modo avión) | ✅ Las 62 estaciones siguen ahí |
| Botón Waze sin Waze instalado | ✅ Cayó al Play Store |
| Botón Google Maps | ✅ Abrió Maps en navegación |
| APK de release firmado se instala y corre | ✅ 8,5 MB |

Los conteos de la tabla (19, 34, 62, 100, 166) se calcularon **por separado** con
un script de Node sobre el mismo JSON, y coinciden exactamente con lo que muestra
la app en pantalla.

### La prueba que más importa

La fórmula de Haversine del cliente y el filtro espacial de la base de datos de
Aresep dan **exactamente el mismo resultado**:

```
Aresep  → ?where=...gasLP=1&geometry=-84.0907,9.9281&distance=25000  →  {"count": 62}
La app  → Haversine desde San José, radio 25 km, solo GLP             →  62
```

Eso está grabado como prueba automática (`DistanciaTest.desdeSanJose_hay62ConGlpEn25km`).
Si alguien rompe la fórmula o el JSON cambia, la prueba falla.

---

## Requisitos

- **Android 7.0** (API 24) o superior.
- Para compilar: JDK 17 y el SDK de Android (platform 36, build-tools 36).
- Para actualizar los datos: Node.js 18 o superior (no necesita `npm install`).

---

## Compilar y correr en local

```bash
# 1. Indicar dónde está el SDK. Crear local.properties con:
echo "sdk.dir=/ruta/a/tu/Android/Sdk" > local.properties

# 2. Compilar
./gradlew assembleDebug

# 3. El APK queda en
#    app/build/outputs/apk/debug/app-debug.apk

# 4. Instalarlo en un teléfono conectado por USB (con depuración activada)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Para correr las pruebas:

```bash
./gradlew testDebugUnitTest
# Reporte en app/build/reports/tests/testDebugUnitTest/index.html
```

> **Nota sobre el tamaño:** el APK de *debug* pesa ~12 MB porque incluye
> herramientas de depuración de Compose. El de *release* pesa **8,5 MB**. Lo que
> se reparte a los choferes es el de release.

---

## Actualizar los datos (cada ~6 meses)

La app **nunca** consulta a Aresep. Eso es a propósito: así no se les satura el
servidor, la app abre al instante y funciona sin señal.

Los datos **viajan dentro del APK**. La app no descarga nada en tiempo de
ejecución: las actualizaciones llegan a los usuarios con la versión nueva de la
app. (Hasta la 1.0.5 había un botón "Actualizar datos" que bajaba el JSON de
GitHub Pages; se quitó a propósito para tener un solo camino de datos.)

El flujo es este:

```
Aresep (ArcGIS)          Open Charge Map (API)
      │                          │
      ▼                          ▼
scripts/actualizar-datos.mjs   scripts/actualizar-cargadores.mjs
      │                          │
      ├──► app/src/main/assets/estaciones.json
      │    app/src/main/assets/cargadores.json
      │                          │
      └──► docs/estaciones.json · docs/cargadores.json
                                     │
                              ./gradlew assembleRelease
                                     │
                                  APK nuevo
```

Los dos scripts se corren a mano. Aresep y Open Charge Map reciben **una sola
consulta cada uno**, y la hacen los scripts, nunca la app.

La llave de Open Charge Map va en un archivo `.ocm-key` en la raíz (excluido de
git) o en la variable de entorno `OCM_API_KEY`:

```bash
node scripts/actualizar-datos.mjs
node scripts/actualizar-cargadores.mjs
```

Después: `./gradlew assembleRelease` y publicar.

```bash
node scripts/actualizar-datos.mjs
```

El script:

- Hace **una sola** consulta a Aresep.
- Revisa el campo `error` del JSON (ArcGIS devuelve errores con HTTP 200).
- Lee los campos por sufijo, ignorando el prefijo `sde.PR05_VISTAMESTACIONESCR.`
  y descartando las columnas rotas de `SDE.Tabla_IE_EstServSello`.
- Convierte las fechas de milisegundos a `YYYY-MM-DD` **en UTC**, para no
  correrse un día.
- Descarta filas con coordenadas inválidas o fuera de Costa Rica.
- Deduplica por **código de estación**, no por coordenada (ver más abajo).
- Verifica que el total siga siendo 420 y que haya 135 con GLP; si no, avisa.
- Escribe de forma atómica: si algo falla, tus datos anteriores quedan intactos.

Después de correrlo, **volvé a compilar el APK** para que el respaldo interno
lleve los datos nuevos. Si no querés recompilar, alcanza con subir
`docs/estaciones.json` a GitHub Pages y tocar **Actualizar** dentro de la app.

---

## Firmar el APK para repartirlo

> **En este proyecto la llave YA está creada.** Existen `glp-release.jks` y
> `keystore.properties` en la raíz, y `./gradlew assembleRelease` ya produce un
> APK firmado en `app/build/outputs/apk/release/app-release.apk`.
>
> **Respaldá `glp-release.jks` y `keystore.properties` AHORA** (copialos a un
> pendrive, a tu nube, o donde no los pierdas). Están excluidos de git a
> propósito, así que un `git clone` **no** los trae. Si los perdés, no vas a
> poder publicar actualizaciones: Android exige que todas las versiones de una
> app estén firmadas con la misma llave, y habría que desinstalar y reinstalar
> en todos los teléfonos.
>
> Si querés empezar de cero con otra llave, borrá esos dos archivos y seguí
> los pasos de abajo.

Un APK sin firmar no se puede instalar. La llave se genera una sola vez:

```bash
keytool -genkeypair -v \
  -keystore glp-release.jks \
  -alias glpcr \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass TU_CONTRASEÑA -keypass TU_CONTRASEÑA \
  -dname "CN=GLP CR, O=GLP CR, C=CR"
```

Creá `keystore.properties` en la raíz (ya está en `.gitignore`):

```properties
storeFile=glp-release.jks
storePassword=TU_CONTRASEÑA
keyAlias=glpcr
keyPassword=TU_CONTRASEÑA
```

Y compilá:

```bash
./gradlew assembleRelease
# app/build/outputs/apk/release/app-release.apk
```

> ⚠️ **Guardá `glp-release.jks` y la contraseña en un lugar seguro y respaldado.**
> Si los perdés, no vas a poder publicar actualizaciones: Android exige que
> todas las versiones de una app estén firmadas con la misma llave.

---

## Publicar gratis con HTTPS

Todo el hosting es gratis y sin tarjeta.

### 1. Subir el repositorio  ✅ ya hecho

```bash
git init
git add .
git commit -m "GLP CR: app de gasolineras"
git branch -M main
git remote add origin https://github.com/Jerrybadilla25/glp-cr.git
git push -u origin main
```

### 2. Activar GitHub Pages (para los datos)  ✅ ya hecho

*Settings → Pages → Source:* **Deploy from a branch**, rama `main`, carpeta **`/docs`**.

En unos minutos `docs/index.html` y `docs/estaciones.json` quedan en:

```
https://jerrybadilla25.github.io/glp-cr/
https://jerrybadilla25.github.io/glp-cr/estaciones.json
```

### 3. Apuntar la app a esa URL  ✅ ya hecho

Este proyecto ya la tiene configurada en
`app/src/main/java/cr/glp/estaciones/data/Config.kt`:

```kotlin
const val URL_DATOS = "https://jerrybadilla25.github.io/glp-cr/estaciones.json"
```

Si hacés un fork, cambiá esa línea y recompilá. Sin eso, el botón **Actualizar datos** avisa que falta configurar
la URL (la app sigue funcionando con el respaldo interno).

### 4. Publicar el APK en Releases  ✅ ya hecho

```bash
./gradlew assembleRelease
```

*Releases → Draft a new release →* etiqueta `v1.0.1`, arrastrá
`app-release.apk`, publicá.

El enlace `https://github.com/Jerrybadilla25/glp-cr/releases/latest` siempre lleva
a la última versión, pero **GitHub cachea ese redirect** y durante un rato puede
seguir mandando a la versión anterior. Por eso el botón de `docs/index.html`
apunta directo al archivo:

```html
https://github.com/Jerrybadilla25/glp-cr/releases/download/v1.0.3/GLP-CR-1.0.3.apk
```

> **Al publicar una versión nueva hay que actualizar el número en esa URL y el
> texto del botón** (está comentado en el HTML, paso a paso). Si se olvida, la
> página sigue repartiendo la versión anterior aunque haya una más nueva.

### 5. Cómo lo instala un chofer

1. Abre `https://jerrybadilla25.github.io/glp-cr/` en el teléfono.
2. Toca **Descargar la app (APK)**.
3. Chrome avisa que el archivo puede ser dañino: toca **Descargar de todos modos**.
4. Abre el archivo y acepta instalar apps de origen desconocido.
5. Aparece **GLP CR** en el cajón de aplicaciones.

---

## Cómo está hecho

```
app/src/main/java/cr/glp/estaciones/
├── MainActivity.kt            Permisos de ubicación y arranque de la UI
├── data/
│   ├── Config.kt              ★ URL_DATOS, radios, San José de respaldo
│   ├── Modelo.kt              Estación y ArchivoEstaciones (@Serializable)
│   ├── Repositorio.kt         Lee el caché y el respaldo del APK, descarga
│   └── Fechas.kt              "2025-07-03" → "3 jul 2025" sin java.time
├── geo/
│   ├── Distancia.kt           Haversine + formato de distancia
│   ├── Ubicacion.kt           FusedLocation con respaldo a LocationManager
│   └── DeepLinks.kt           Intents nativos de Waze y Google Maps
└── ui/
    ├── Estado.kt              ViewModel: todo el estado de la pantalla
    ├── Pantalla.kt            Panel deslizable, tarjetas, detalle
    ├── Mapa.kt                osmdroid + agrupación de marcadores
    ├── Cluster.kt             Agrupación por celdas (función pura, probada)
    └── Tema.kt                Colores y tipografía grande
```

### Decisiones que vale la pena conocer

**osmdroid en vez de Google Maps.** No requiere API key ni cuenta de
facturación, y cachea las teselas en el teléfono (el mapa ya visto funciona sin
señal). El costo es que el mapa es más simple que el de Google.

**Pines dibujados a mano, no con `Marker`.** La primera versión usaba los
`Marker` de osmdroid y reventaba en ejecución:

```
NullPointerException: Attempt to invoke virtual method
'MapViewRepository MapView.getRepository()' on a null object reference
    at org.osmdroid.views.overlay.infowindow.InfoWindow.<init>
    at org.osmdroid.views.overlay.Marker.<init>
```

El constructor de `Marker` arrastra la maquinaria de ventanas emergentes.
Como la app no necesita globitos (abre su propia tarjeta), la capa
`OverlayEstaciones` dibuja los pines directamente en el canvas y resuelve los
toques con un hit-test. Es más rápido, más simple y no depende de esa
maquinaria.

**Deduplicar por código, no por coordenada.** En Aresep hay estaciones
**distintas** con exactamente la misma coordenada, porque el geocodificado se
hizo a nivel de pueblo. Ejemplos reales:

```
10.31320,-84.18270  →  "Full Cariblanco" (sin GLP)  y  "JSM San Miguel" (con GLP)
10.20470,-83.74300  →  "JSM Expo Guápiles" (con GLP)  y  "Servicentro M y S Jiménez"
```

Deduplicar por coordenada borraría gasolineras reales. Hay una prueba que
verifica que esas dos parejas sigan ahí.

**kotlinx-serialization en vez de `org.json`.** `org.json` viene en Android pero
está *stubeado* en las pruebas unitarias de JVM: devolvería datos falsos y las
pruebas pasarían sin probar nada.

**Marcadores con etiqueta, no puntos de color.** Cada resultado se dibuja como
una píldora con un ícono y la distancia ("~1.3 km"):

| Tipo | Marcador |
|---|---|
| Vende GLP | píldora verde con un gotón |
| Solo gasolina | píldora gris, sin ícono |
| Cargador eléctrico | píldora celeste con un rayo |

Los grupos toman el aro del color del tipo que contienen.

> Hubo una versión anterior que dibujaba las estaciones sin GLP como un punto
> gris sin texto. Se cambió: en el modo "Gasolina" esos son el resultado
> principal y había que tocarlos para saber qué eran.

Texto viejo conservado abajo por si se necesita la explicación completa:

```
┌─────────────┐        ┌─────────────┐
│    GLP y    │        │    Solo     │
│  Gasolina   │        │  Gasolina   │
└─────────────┘        └─────────────┘
     verde                 casi negro
  vende las dos          no vende GLP
```

Dos decisiones detrás de esto:

- **Texto en vez de solo color.** Un punto de color obliga a recordar qué
  significa cada uno; la etiqueta se lee de reojo manejando.
- **Dos líneas en vez de "GLP" / "GAS".** "GAS" se puede leer como abreviatura
  de GLP o de gasolina, justo la confusión que hay que evitar. Con "Gasolina"
  escrita completa y la diferencia entre "GLP y" y "Solo", no queda ambiguo.

La estación seleccionada va en ámbar y los grupos muestran solo el número, en
púrpura, para distinguirlos de una estación suelta. El púrpura es el único color
de la paleta que no choca con el verde (GLP), el casi negro (gasolina), el ámbar
(selección) ni el azul (ubicación del chofer).

**El mapa se centra en el área visible, no en la pantalla.** La hoja inferior
tapa el 42% de abajo, y al abrir el detalle todavía más. Sin corregir eso, al
tocar una estación el marcador quedaba escondido detrás de la hoja. Se corrige
con `MapView.setMapCenterOffset` usando la altura real de la hoja.

**Rotación con dos dedos.** La maneja `RotationGestureOverlay` de osmdroid. Se
verificó que los marcadores giran junto con el mapa: al rotar 35°, el eje
principal de la nube de píldoras se movió 36,18°, o sea que la proyección de
osmdroid rota las coordenadas y la capa propia los sigue.

**Agrupación de marcadores.** Con 25 km de radio desde San José entran 166
estaciones. Sin agrupar, el mapa es una mancha de etiquetas encimadas. La lógica
de agrupación es una función pura y tiene 10 pruebas.

**R8 desactivado.** osmdroid y kotlinx-serialization dependen de reflexión y el
APK no es grande. Se prefiere que no se rompa en el teléfono.

---

## Limitaciones de los datos

Son cosas del registro de Aresep, no de la app:

1. **La capa parece congelada desde septiembre de 2025.** La inspección más
   reciente que trae es del `2025-09-12`. Puede haber estaciones nuevas que
   falten o cerradas que sigan apareciendo.
2. **No hay teléfono ni horario.** Por eso el aviso dice "confirmá antes de ir"
   en vez de ofrecer un botón de llamada.
3. **`mantenimiento` e `incumplimiento` son constantes** hoy (`0` y `"CUMPLE"`
   en las 420). La app los guarda pero no los muestra, para no fingir que
   aportan información.
4. **El cruce con la tabla de sello de calidad está roto** en el servicio: los
   nombres no coinciden y 19 de 135 filas vienen en nulo. Se ignoran a propósito.
5. **Dos parejas de estaciones comparten coordenada** (ver arriba).
6. **`gasLP = 1` significa que la estación vende GLP**, no que haya producto hoy.

---

## Lo que no se pudo probar

Todo lo de arriba se probó en un **emulador**, no en un teléfono. Eso deja
estos huecos, y conviene leerlos antes de confiar la app a un chofer:

- **GPS real.** El emulador recibe una posición inyectada por `adb`. No se probó
  la precisión real, el tiempo de fix en frío, el consumo de batería ni el
  comportamiento entre edificios o en carretera.
- **Teléfonos sin Google Play Services** (Huawei y similares). El código cae a
  `LocationManager`, pero ese camino nunca se ejecutó.
- **Rendimiento en un teléfono modesto.** 420 estaciones y el mapa se movieron
  bien en el emulador, que corre en una PC. Un gama baja puede ir más lento.
- **El mapa con señal intermitente en carretera.** Sin red la lista funciona
  (probado), pero no se probó cómo se comporta el mapa al ir cargando teselas a
  pedazos.
- **La instalación real** del APK y el aviso de "origen desconocido", que cambia
  en cada fabricante (Xiaomi, Samsung, etc.).
- **El botón "Actualizar datos" dentro de la app.** El JSON ya está publicado y
  verificado: `https://jerrybadilla25.github.io/glp-cr/estaciones.json` responde
  200 y sirve 420 estaciones / 135 con GLP con el formato correcto, y ese mismo
  contenido es el que las pruebas parsean. Lo que **no** se ejecutó es el toque
  del botón en un dispositivo, que agrega la descarga por HTTPS y el guardado en
  el teléfono. Es lo primero que conviene probar.
- **Publicación en Play Store**, que además exige subir el `targetSdk` cada año.
- **La política de uso de las teselas de OpenStreetMap** si la app crece mucho.
  Para uso masivo conviene pasar a un proveedor con capa gratuita.

Si algo falla al probarlo en un teléfono real, los sospechosos son
`Ubicacion.kt` (permisos y GPS) y `Mapa.kt` (renderizado). Los deep links de
Waze y Google Maps, en cambio, ya se probaron de verdad contra el sistema.

---

## Pendientes conocidos

Cosas anotadas para una próxima versión. Ninguna es bloqueante; la app funciona
completa sin ellas.

- **El botón "Actualizar datos" es solo un ícono (⟳)**, arriba a la derecha del
  panel inferior. Funciona, pero es difícil de encontrar: no tiene etiqueta
  visible, solo `contentDescription` para lectores de pantalla. Debería ser un
  botón con el texto "Actualizar" a la vista. Aprovechar para mostrar ahí mismo
  la antigüedad de los datos, que hoy queda escondida en el subtítulo del panel.
- **Confirmaciones de choferes (fase 2 del proyecto original).** Botón para
  marcar "sí despacha / no despacha" y el tipo de conector. Sin backend, se
  guardaría solo en el teléfono del chofer: le sirve a él para no volver a
  preguntar en la misma estación.


---

## Créditos y licencias

- **Datos:** [ARESEP](https://aresep.go.cr) — registro público de estaciones de
  servicio. Servicio ArcGIS en `mapas.aresep.go.cr`.
- **Mapas:** © colaboradores de [OpenStreetMap](https://www.openstreetmap.org/copyright),
  servidos por osmdroid.
- **Cargadores eléctricos:** [Open Charge Map](https://openchargemap.org),
  licencia **CC BY 4.0**. La atribución se muestra en pantalla cuando se ve el
  modo eléctrico, como exigen sus términos.
- **Código de esta app:** tuyo, hacé con él lo que quieras.
