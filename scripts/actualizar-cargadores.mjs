#!/usr/bin/env node
/**
 * Descarga los puntos de carga para vehículos eléctricos de Open Charge Map y
 * los convierte al formato que consume la app.
 *
 * ────────────────────────────────────────────────────────────────────────────
 * POR QUÉ ES UN SCRIPT APARTE
 * ────────────────────────────────────────────────────────────────────────────
 * `actualizar-datos.mjs` baja las gasolineras de Aresep y ya está probado.
 * Este hace lo mismo con los cargadores eléctricos, pero contra otra API.
 * Al estar separados, si Open Charge Map falla no se pierde la actualización
 * de Aresep, y viceversa.
 *
 * La app NUNCA llama a Open Charge Map: los datos viajan dentro del APK.
 * Se actualizan desde el desarrollo y llegan a los usuarios con la versión
 * nueva de la app.
 *
 * Uso:
 *   OCM_API_KEY=tu_llave node scripts/actualizar-cargadores.mjs
 *
 *   o bien, guardá la llave en un archivo `.ocm-key` en la raíz del proyecto
 *   (está en .gitignore) y corré:
 *   node scripts/actualizar-cargadores.mjs
 *
 * Licencia de los datos: © Open Charge Map contributors, CC BY 4.0.
 * La atribución es obligatoria y la app la muestra en pantalla.
 */

import { writeFileSync, mkdirSync, renameSync, existsSync, readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const RAIZ = join(dirname(fileURLToPath(import.meta.url)), "..");

// ── Configuración ───────────────────────────────────────────────────────────

const URL_API = "https://api.openchargemap.io/v3/poi/";

/** Límites de Costa Rica: descarta puntos mal georreferenciados. */
const CR = { latMin: 8.0, latMax: 11.4, lngMin: -86.0, lngMax: -82.3 };

/** Conteo de referencia al 2026-12-01, para avisar si cambia mucho. */
const REFERENCIA = 175;

const DESTINOS = [
  join(RAIZ, "app", "src", "main", "assets", "cargadores.json"),
  join(RAIZ, "docs", "cargadores.json"),
];

/** Las siete provincias, para arreglar el campo que viene sucio. */
const PROVINCIAS = [
  "San José", "Alajuela", "Cartago", "Heredia", "Guanacaste", "Puntarenas", "Limón",
];

// ── Utilidades ──────────────────────────────────────────────────────────────

function texto(valor) {
  if (valor === null || valor === undefined) return null;
  const limpio = String(valor).trim();
  return limpio === "" ? null : limpio;
}

/** Lee la llave del entorno o del archivo `.ocm-key`. */
function leerLlave() {
  const delEntorno = process.env.OCM_API_KEY?.trim();
  if (delEntorno) return delEntorno;

  const archivo = join(RAIZ, ".ocm-key");
  if (existsSync(archivo)) {
    const deArchivo = readFileSync(archivo, "utf8").trim();
    if (deArchivo) return deArchivo;
  }

  throw new Error(
    "Falta la llave de Open Charge Map.\n" +
      "  Opción 1:  OCM_API_KEY=tu_llave node scripts/actualizar-cargadores.mjs\n" +
      "  Opción 2:  guardala en .ocm-key en la raíz del proyecto\n\n" +
      "La llave sale de https://openchargemap.org/profile (es gratis).",
  );
}

/**
 * Normaliza el campo StateOrProvince, que en los datos viene muy sucio:
 * "San José" y "San Jose", "Guancaste" con error, "Cantón Heredia", o vacío.
 */
function provincia(valor) {
  const crudo = texto(valor);
  if (!crudo) return null;

  const sinAcentos = (s) =>
    s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();

  const buscado = sinAcentos(crudo);
  for (const p of PROVINCIAS) {
    if (buscado.includes(sinAcentos(p))) return p;
  }
  return null;
}

/** Traduce el tipo de uso a algo que el chofer entienda de un vistazo. */
function acceso(usageType) {
  const t = (usageType?.Title ?? "").toLowerCase();
  if (!t) return null;
  if (t.includes("membership")) return "Requiere membresía";
  if (t.includes("private")) return "Privado";
  if (t.includes("pay")) return "Pago en el sitio";
  if (t.includes("notice")) return "Público, avisar";
  if (t.includes("public")) return "Público";
  return null;
}

/** Estado operativo del punto. */
function estado(statusType) {
  const t = (statusType?.Title ?? "").toLowerCase();
  if (t.includes("not operational")) return "No operativo";
  if (t.includes("planned")) return "Planeado";
  if (t.includes("operational")) return "Operativo";
  return null;
}

/** Nombres de conector que se entiendan sin ser ingeniero. */
function tipoConector(titulo) {
  const t = texto(titulo);
  if (!t) return "Conector sin especificar";
  const m = {
    "Type 1 (J1772)": "Type 1 (J1772)",
    "CCS (Type 1)": "CCS",
    "GB-T DC - GB/T 20234.3": "GB/T (chino)",
    "CHAdeMO": "CHAdeMO",
    "Type 2 (Socket Only)": "Type 2",
    "Tesla (Model S/X)": "Tesla",
  };
  return m[t] ?? t;
}

// ── Consulta ────────────────────────────────────────────────────────────────

async function consultar(llave, intentos = 3) {
  const params = new URLSearchParams({
    output: "json",
    countrycode: "CR",
    maxresults: "500",
    compact: "false", // trae los objetos anidados con nombres, no solo IDs
    verbose: "true",
    key: llave,
  });

  let ultimoError;

  for (let intento = 1; intento <= intentos; intento++) {
    try {
      process.stdout.write(`  Consultando Open Charge Map (intento ${intento}/${intentos})… `);

      const respuesta = await fetch(`${URL_API}?${params}`, {
        signal: AbortSignal.timeout(60_000),
        headers: { Accept: "application/json" },
      });

      if (!respuesta.ok) {
        throw new Error(`HTTP ${respuesta.status} ${respuesta.statusText}`);
      }

      const json = await respuesta.json();

      if (!Array.isArray(json)) {
        throw new Error(
          "La respuesta no es una lista. ¿Cambió la API o la llave es inválida?",
        );
      }

      console.log(`OK (${json.length} puntos)`);
      return json;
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
    `No se pudo consultar Open Charge Map.\nÚltimo error: ${ultimoError?.message}\n\n` +
      "No se modificó ningún archivo.",
  );
}

// ── Normalización ───────────────────────────────────────────────────────────

function normalizar(punto) {
  const a = punto?.AddressInfo;
  if (!a) return null;

  const lat = Number(a.Latitude);
  const lng = Number(a.Longitude);
  if (!Number.isFinite(lat) || !Number.isFinite(lng)) return null;
  if (lat < CR.latMin || lat > CR.latMax || lng < CR.lngMin || lng > CR.lngMax) return null;

  const conectores = (punto.Connections ?? [])
    .map((c) => ({
      tipo: tipoConector(c?.ConnectionType?.Title),
      kw: Number.isFinite(Number(c?.PowerKW)) && Number(c.PowerKW) > 0
        ? Number(c.PowerKW)
        : null,
      cantidad: Number.isFinite(Number(c?.Quantity)) ? Number(c.Quantity) : 1,
      corriente: texto(c?.CurrentType?.Title),
    }))
    // Los conectores sin potencia ni tipo útil no le sirven a nadie.
    .filter((c) => c.tipo !== "Conector sin especificar" || c.kw !== null);

  const nombre =
    texto(a.Title) ??
    texto(punto?.OperatorInfo?.Title) ??
    "Punto de carga sin nombre";

  return {
    id: String(punto.ID),
    nombre,
    direccion: texto(a.AddressLine1),
    ciudad: texto(a.Town),
    provincia: provincia(a.StateOrProvince),
    lat: Number(lat.toFixed(6)),
    lng: Number(lng.toFixed(6)),
    operador: texto(punto?.OperatorInfo?.Title),
    acceso: acceso(punto.UsageType),
    estado: estado(punto.StatusType),
    tomas: Number.isFinite(Number(punto.NumberOfPoints)) ? Number(punto.NumberOfPoints) : 1,
    conectores,
    verificado: texto(punto.DateLastVerified)?.slice(0, 10) ?? null,
  };
}

// ── Programa principal ──────────────────────────────────────────────────────

async function main() {
  console.log("GLP CR — actualización de cargadores eléctricos\n");

  const llave = leerLlave();
  const crudos = await consultar(llave);

  const normalizados = [];
  const descartados = [];

  for (const p of crudos) {
    const c = normalizar(p);
    if (c) normalizados.push(c);
    else descartados.push(p?.AddressInfo?.Title ?? `ID ${p?.ID}`);
  }

  // Deduplicar por coordenada: dos fichas en el mismo punto son la misma toma.
  const porClave = new Map();
  for (const c of normalizados) {
    const clave = `${c.lat.toFixed(5)},${c.lng.toFixed(5)}`;
    if (!porClave.has(clave)) porClave.set(clave, c);
  }

  const cargadores = [...porClave.values()].sort((a, b) =>
    a.nombre.localeCompare(b.nombre, "es"),
  );

  const datos = {
    formato: 1,
    fuente: "Open Charge Map",
    licencia: "CC BY 4.0 · © Open Charge Map contributors",
    urlFuente: "https://openchargemap.org",
    generadoEl: new Date().toISOString(),
    total: cargadores.length,
    cargadores,
  };

  const contenido = JSON.stringify(datos);

  for (const destino of DESTINOS) {
    mkdirSync(dirname(destino), { recursive: true });
    const temporal = destino + ".tmp";
    writeFileSync(temporal, contenido, "utf8");
    renameSync(temporal, destino);
  }

  const conPotencia = cargadores.filter((c) => c.conectores.some((k) => k.kw !== null)).length;
  const operativos = cargadores.filter((c) => c.estado === "Operativo").length;
  const rapidos = cargadores.filter((c) =>
    c.conectores.some((k) => (k.kw ?? 0) >= 50),
  ).length;

  console.log("\n── Resumen ─────────────────────────────");
  console.log(`  Puntos recibidos        : ${crudos.length}`);
  console.log(`  Válidos                 : ${normalizados.length}`);
  console.log(`  Descartados (fuera de CR): ${descartados.length}`);
  console.log(`  Duplicados colapsados   : ${normalizados.length - cargadores.length}`);
  console.log(`  Total final             : ${cargadores.length}`);
  console.log(`  Operativos              : ${operativos}`);
  console.log(`  Con carga rápida (≥50kW): ${rapidos}`);
  console.log(`  Con potencia declarada  : ${conPotencia}`);
  console.log(`  Tamaño                  : ${(Buffer.byteLength(contenido) / 1024).toFixed(0)} KB`);
  console.log("  Escrito en:");
  for (const d of DESTINOS) console.log(`    ${d.replace(RAIZ + "/", "")}`);

  if (cargadores.length === 0) {
    console.error("\n✗ El resultado quedó vacío. Revisá la consulta.");
    process.exitCode = 1;
    return;
  }

  if (Math.abs(cargadores.length - REFERENCIA) > REFERENCIA * 0.25) {
    console.log(
      `\n  ⚠ Cambió mucho el conteo (referencia ${REFERENCIA}). ` +
        `Ahora hay ${cargadores.length}. Revisá si es normal.`,
    );
  }

  const sinConectores = cargadores.filter((c) => c.conectores.length === 0).length;
  if (sinConectores > 0) {
    console.log(`  ⚠ ${sinConectores} punto(s) sin conectores utilizables.`);
  }

  console.log("\n✓ Listo. Recompilá el APK para que los datos viajen dentro.\n");
}

main().catch((error) => {
  console.error(`\n✗ ${error.message}\n`);
  process.exitCode = 1;
});
