#!/usr/bin/env node
/**
 * Descarga las estaciones de servicio de Aresep y genera estaciones.json.
 *
 * ────────────────────────────────────────────────────────────────────────────
 * POR QUÉ EXISTE ESTE SCRIPT
 * ────────────────────────────────────────────────────────────────────────────
 * La app NUNCA consulta Aresep. Este script lo hace por vos, una sola vez,
 * cuando vos decidas (idealmente cada ~6 meses). Así:
 *   · Aresep recibe una sola consulta y no se le satura el servidor.
 *   · La app abre al instante y funciona sin señal.
 *   · Si Aresep se cae o cambia, a los choferes no les afecta.
 *
 * Produce dos archivos idénticos:
 *   app/src/main/assets/estaciones.json   → viaja dentro del APK (respaldo)
 *   docs/estaciones.json                  → se publica en GitHub Pages
 *
 * Uso:
 *   node scripts/actualizar-datos.mjs
 *
 * Sin dependencias: usa fetch nativo de Node 18+.
 */

import { writeFileSync, mkdirSync, existsSync, renameSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const RAIZ = join(dirname(fileURLToPath(import.meta.url)), "..");

// ── Configuración ───────────────────────────────────────────────────────────

/** Consulta de ArcGIS REST (servicio público, sin API key). */
const URL_CONSULTA =
  "https://mapas.aresep.go.cr/server/rest/services/I_Energia_Externo_PII/I_Energia_Externo_Estaciones/MapServer/0/query";

/**
 * Todos los campos de esta capa vienen con prefijo de esquema.
 * Escribimos el prefijo una sola vez y leemos por sufijo.
 */
const PREFIJO = "sde.PR05_VISTAMESTACIONESCR.";

/**
 * El cruce con la tabla de sello de calidad está roto en el servicio:
 * los nombres no coinciden y 19 de 135 filas vienen en nulo.
 * Estas columnas se ignoran a propósito.
 */
const PREFIJO_ROTO = "SDE.Tabla_IE_EstServSello.";

/**
 * Conteo de referencia validado el 2026-11-30 contra el servicio real:
 * 420 filas en la capa, 135 de ellas con gasLP=1, 418/420 códigos únicos
 * (2 códigos repetidos vienen de filas duplicadas del propio Aresep).
 */
const REFERENCIA = { total: 420, conGlp: 135 };

const DESTINOS = [
  join(RAIZ, "app", "src", "main", "assets", "estaciones.json"),
  join(RAIZ, "docs", "estaciones.json"),
];

// ── Utilidades ──────────────────────────────────────────────────────────────

/**
 * Lee un atributo por sufijo, ignorando el prefijo de esquema.
 * Ej: porSufijo(attrs, "gasLP") encuentra "sde.PR05_VISTAMESTACIONESCR.gasLP".
 */
function porSufijo(attrs, sufijo) {
  // Camino rápido: la clave exacta con el prefijo conocido.
  const directa = PREFIJO + sufijo;
  if (directa in attrs) return attrs[directa];

  // Camino general: cualquier clave que termine en ".<sufijo>".
  for (const clave of Object.keys(attrs)) {
    if (clave.startsWith(PREFIJO_ROTO)) continue;
    if (clave === sufijo || clave.endsWith("." + sufijo)) return attrs[clave];
  }
  return undefined;
}

/** Convierte un entero de milisegundos a fecha ISO (YYYY-MM-DD) en UTC. */
function aFecha(ms) {
  if (typeof ms !== "number" || !Number.isFinite(ms) || ms <= 0) return null;
  const fecha = new Date(ms);
  if (Number.isNaN(fecha.getTime())) return null;
  // Aresep guarda medianoche UTC. Formatear en UTC evita correrse un día.
  return fecha.toISOString().slice(0, 10);
}

/** Texto limpio o null. */
function texto(valor) {
  if (valor === null || valor === undefined) return null;
  const limpio = String(valor).trim();
  return limpio === "" ? null : limpio;
}

/** Número finito o null. */
function numero(valor) {
  const n = Number.parseFloat(String(valor));
  return Number.isFinite(n) ? n : null;
}

// ── Consulta a Aresep ───────────────────────────────────────────────────────

/**
 * Consulta el servicio y devuelve el array de features.
 *
 * Ojo: ArcGIS devuelve HTTP 200 incluso cuando hay error; el error viene
 * dentro del JSON como { error: { code, message } }. Siempre hay que revisarlo.
 */
async function consultar(intentos = 3) {
  const params = new URLSearchParams({
    where: "1=1", // todas las estaciones, con GLP y sin GLP
    outFields: "*",
    outSR: "4326",
    returnGeometry: "true",
    f: "json",
  });

  let ultimoError;

  for (let intento = 1; intento <= intentos; intento++) {
    try {
      process.stdout.write(
        `  Consultando Aresep (intento ${intento}/${intentos})… `,
      );

      const respuesta = await fetch(`${URL_CONSULTA}?${params}`, {
        signal: AbortSignal.timeout(60_000),
        headers: { Accept: "application/json" },
      });

      if (!respuesta.ok) {
        throw new Error(`HTTP ${respuesta.status} ${respuesta.statusText}`);
      }

      const json = await respuesta.json();

      // ArcGIS reporta errores con HTTP 200. Este chequeo no se puede omitir.
      if (json.error) {
        const e = json.error;
        throw new Error(
          `ArcGIS devolvió error ${e.code ?? "?"}: ${e.message ?? "sin mensaje"}`,
        );
      }

      if (!Array.isArray(json.features)) {
        throw new Error(
          "La respuesta no trae 'features'. ¿Cambió el esquema del servicio?",
        );
      }

      console.log(`OK (${json.features.length} filas)`);
      return json.features;
    } catch (error) {
      ultimoError = error;
      console.log(`falló: ${error.message}`);
      if (intento < intentos) {
        const espera = intento * 2000;
        console.log(`  Reintentando en ${espera / 1000}s…`);
        await new Promise((r) => setTimeout(r, espera));
      }
    }
  }

  throw new Error(
    `No se pudo consultar Aresep después de ${intentos} intentos.\n` +
      `Último error: ${ultimoError?.message}\n\n` +
      `Posibles causas:\n` +
      `  · Sin conexión a internet.\n` +
      `  · El servicio de Aresep está caído o cambió de URL.\n` +
      `  · Aresep bloqueó la consulta.\n\n` +
      `No se modificó ningún archivo: tus datos anteriores siguen intactos.`,
  );
}

// ── Normalización ───────────────────────────────────────────────────────────

/**
 * Convierte una fila cruda de ArcGIS al formato compacto que consume la app.
 * Devuelve null si la fila no sirve (sin coordenadas válidas, etc.).
 */
function normalizar(feature) {
  const attrs = feature?.attributes;
  if (!attrs) return null;

  const lat = numero(porSufijo(attrs, "latitud"));
  const lng = numero(porSufijo(attrs, "longitud"));

  // Costa Rica cae aproximadamente entre 8–11.3 de latitud y -86 a -82.4 de longitud.
  // Si algo se sale de ahí, el dato está malo y no queremos un pin en el océano.
  if (lat === null || lng === null) return null;
  if (lat < 8 || lat > 11.4 || lng < -86 || lng > -82.3) return null;

  const nombre =
    texto(porSufijo(attrs, "nombreComercial")) ??
    texto(porSufijo(attrs, "estacion")) ??
    "Estación sin nombre";

  // Si el nombre comercial viene vacío usamos la razón social como respaldo.
  const nombreFinal =
    nombre === "Estación sin nombre"
      ? (texto(porSufijo(attrs, "razon_social")) ?? nombre)
      : nombre;

  const codigo = texto(porSufijo(attrs, "codigo_minae"));
  const objectId = porSufijo(attrs, "objectID");

  return {
    id: codigo ?? `oid-${objectId ?? `${lat}-${lng}`}`,
    nombre: nombreFinal,
    direccion: texto(porSufijo(attrs, "direccionExacta")),
    provincia: texto(porSufijo(attrs, "provincia")),
    canton: texto(porSufijo(attrs, "canton")),
    distrito: texto(porSufijo(attrs, "distrito")),
    lat: Number(lat.toFixed(6)),
    lng: Number(lng.toFixed(6)),
    glp: porSufijo(attrs, "gasLP") === 1,
    ultimaInspeccion: aFecha(porSufijo(attrs, "fecha_inspeccion1")),
    // Estos dos son constantes hoy (todo "CUMPLE" y 0), pero se guardan
    // para que la app los muestre automáticamente si algún día cambian.
    incumplimiento: texto(porSufijo(attrs, "incumplimiento")),
    mantenimiento: porSufijo(attrs, "mantenimiento") === 1,
  };
}

// ── Programa principal ──────────────────────────────────────────────────────

async function main() {
  console.log("GLP CR — actualización de datos\n");

  const features = await consultar();

  // 1. Normalizar
  const normalizadas = [];
  const descartadas = [];

  for (const f of features) {
    const e = normalizar(f);
    if (e) normalizadas.push(e);
    else descartadas.push(porSufijo(f?.attributes ?? {}, "nombreComercial"));
  }

  // 2. Deduplicar por CÓDIGO de estación (codigo_minae), no por coordenadas.
  //
  //    Esto importa y no es obvio: en Aresep hay estaciones DISTINTAS que
  //    comparten exactamente la misma coordenada, porque el geocodificado
  //    se hizo a nivel de pueblo. Ejemplos reales en esta capa:
  //       10.31320,-84.18270 → "Full Cariblanco" (sin GLP) y "JSM San Miguel" (con GLP)
  //       10.20470,-83.74300 → "JSM Expo Guápiles" (con GLP) y "Servicentro M y S Jiménez"
  //    Si deduplicáramos por coordenada, borraríamos gasolineras reales.
  //    El código de estación (ES x-xx-xx-xx) sí identifica la estación.
  const porClave = new Map();
  const duplicadasLog = [];

  for (const e of normalizadas) {
    const previa = porClave.get(e.id);

    if (!previa) {
      porClave.set(e.id, e);
      continue;
    }

    duplicadasLog.push(e.nombre);
    // Misma estación repetida: nos quedamos con la fila más completa
    // y, en empate, con la de inspección más reciente.
    const ganaNueva =
      (previa.glp === false && e.glp) ||
      (previa.glp === e.glp &&
        (e.ultimaInspeccion ?? "") > (previa.ultimaInspeccion ?? ""));

    if (ganaNueva) porClave.set(e.id, e);
  }

  const duplicadas = duplicadasLog.length;

  const estaciones = [...porClave.values()].sort((a, b) =>
    a.nombre.localeCompare(b.nombre, "es"),
  );

  const conGlp = estaciones.filter((e) => e.glp).length;

  // 3. Construir el archivo
  const datos = {
    formato: 1,
    fuente: "Aresep — Estaciones de servicio de combustible",
    urlFuente: URL_CONSULTA.replace("/query", ""),
    generadoEl: new Date().toISOString(),
    total: estaciones.length,
    conGlp,
    estaciones,
  };

  const contenido = JSON.stringify(datos);

  // 4. Escribir de forma atómica (que un fallo no deje un JSON a medias)
  for (const destino of DESTINOS) {
    mkdirSync(dirname(destino), { recursive: true });
    const temporal = destino + ".tmp";
    writeFileSync(temporal, contenido, "utf8");
    renameSync(temporal, destino);
  }

  // 5. Resumen
  const kb = (Buffer.byteLength(contenido) / 1024).toFixed(0);

  console.log("\n── Resumen ─────────────────────────────");
  console.log(`  Filas recibidas de Aresep : ${features.length}`);
  console.log(`  Válidas                   : ${normalizadas.length}`);
  console.log(`  Descartadas (sin coord.)  : ${descartadas.length}`);
  console.log(`  Duplicadas colapsadas     : ${duplicadas}`);
  console.log(`  Total final               : ${estaciones.length}`);
  console.log(`  Con GLP                   : ${conGlp}`);
  console.log(`  Solo gasolina             : ${estaciones.length - conGlp}`);
  console.log(`  Tamaño                    : ${kb} KB`);
  console.log("  Escrito en:");
  for (const d of DESTINOS) {
    console.log(`    ${d.replace(RAIZ + "/", "")}`);
  }

  // 6. Avisos de sanidad. No abortan: los datos ya se escribieron.
  if (descartadas.length > 0) {
    console.log(
      `\n  ⚠ ${descartadas.length} fila(s) descartada(s) por coordenadas inválidas.`,
    );
  }

  if (estaciones.length === 0) {
    console.error("\n✗ El resultado quedó vacío. Revisá la consulta.");
    process.exitCode = 1;
    return;
  }

  if (conGlp !== REFERENCIA.conGlp || estaciones.length !== REFERENCIA.total) {
    console.log(
      `\n  ⚠ Cambió el conteo respecto a la referencia del 2026-11-30 ` +
        `(${REFERENCIA.total} total / ${REFERENCIA.conGlp} con GLP).\n` +
        `    Ahora hay ${estaciones.length} / ${conGlp}.\n` +
        `    Puede ser normal (abrieron o cerraron estaciones) o indicar un\n` +
        `    cambio en el servicio. Revisá unos cuantos nombres y coordenadas.`,
    );
  }

  const sinInspeccion = estaciones.filter((e) => !e.ultimaInspeccion).length;
  if (sinInspeccion > 0) {
    console.log(`  ⚠ ${sinInspeccion} estación(es) sin fecha de inspección.`);
  }

  const masReciente = estaciones
    .map((e) => e.ultimaInspeccion)
    .filter(Boolean)
    .sort()
    .at(-1);
  if (masReciente) {
    console.log(`  Última inspección en el conjunto: ${masReciente}`);
  }

  console.log("\n✓ Listo. Recordá: también hay que volver a compilar el APK");
  console.log("  para que el respaldo interno lleve los datos nuevos.\n");
}

main().catch((error) => {
  console.error(`\n✗ ${error.message}\n`);
  process.exitCode = 1;
});
