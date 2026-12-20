// Driver AI — OCR de capturas de viajes (endurecido, PROPUESTA 2026-12-20; ver docs/AUDITORIA_SEGURIDAD.md).
// La app Android no la usa: por política (AGENTS.md) no se envían capturas al backend.
// Cambios vs. v3 desplegada:
// - Desactivada salvo DRIVERAI_OCR_HABILITADO=1.
// - Imagen ≤ 2 MB en base64 válido; fecha_override y plataforma_hint validadas; hasta 30 viajes con
//   valores numéricos acotados.
// - conductor_id del cliente se ignora (sin autenticación cualquiera podía escribir a nombre de otro).
// - No se guarda ni se devuelve el texto crudo del modelo (raw_ocr puede traer datos de pasajeros).
// - Límite diario (driverai_contar), timeout y errores sin detalles del proveedor. CORS por lista.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const HABILITADA = Deno.env.get("DRIVERAI_OCR_HABILITADO") === "1";
const FUNCION = "ocr";
const LIMITE_CLIENTE = Number(Deno.env.get("OCR_LIMITE_CLIENTE") ?? "20");
const LIMITE_TOTAL = Number(Deno.env.get("OCR_LIMITE_TOTAL") ?? "200");
const MAX_IMAGEN = 2 * 1024 * 1024;
const MAX_BODY = MAX_IMAGEN + 4 * 1024;
const PLATAFORMAS = ["uber", "cabify", "didi", "indrive", "desconocido"];
const ORIGENES = (Deno.env.get("DRIVERAI_CORS_ORIGINS") ?? "https://driverai-ba.lovable.app").split(",").map((s) => s.trim()).filter(Boolean);

function headers(req: Request): Record<string, string> {
  const h: Record<string, string> = { "Content-Type": "application/json", Vary: "Origin" };
  const o = req.headers.get("origin");
  if (o && ORIGENES.includes(o)) {
    h["Access-Control-Allow-Origin"] = o;
    h["Access-Control-Allow-Methods"] = "POST, OPTIONS";
    h["Access-Control-Allow-Headers"] = "Content-Type, X-DriverAI-Install";
  }
  return h;
}
const json = (req: Request, d: unknown, s = 200) => new Response(JSON.stringify(d), { status: s, headers: headers(req) });

async function leerJson(req: Request, max: number): Promise<Record<string, unknown> | null> {
  if (Number(req.headers.get("content-length") ?? "0") > max) return null;
  const buf = await req.arrayBuffer();
  if (buf.byteLength > max) return null;
  if (buf.byteLength === 0) return {};
  try {
    const v = JSON.parse(new TextDecoder().decode(buf));
    return v && typeof v === "object" && !Array.isArray(v) ? v : {};
  } catch { return {}; }
}

async function clienteId(req: Request): Promise<string> {
  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim() || "desconocido";
  const inst = (req.headers.get("x-driverai-install") ?? "").slice(0, 64);
  const h = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`${inst || ip}|driverai`)));
  return Array.from(h.slice(0, 12)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

function sb() { return createClient(Deno.env.get("SUPABASE_URL") ?? "", Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? ""); }
async function cfg(k: string) { const { data } = await sb().from("system_config").select("value").eq("key", k).single(); return (data?.value as string) ?? ""; }

async function normalizarZona(zona: unknown): Promise<string | null> {
  if (typeof zona !== "string" || !zona.trim()) return null;
  const z = zona.trim().slice(0, 60);
  const { data } = await sb().rpc("normalizar_zona", { input_text: z });
  return (data as string) ?? z;
}

async function getClimaPorFecha(zona: string, fecha: string) {
  const hoy = new Date().toISOString().split("T")[0];
  if (fecha < hoy) return null;
  const zonaBase = zona.split("/")[0].trim().replace(/[%_]/g, "");
  const { data: c } = await sb().from("senales").select("payload").eq("tipo", "clima").ilike("zona", `%${zonaBase}%`).limit(1).maybeSingle();
  if (!c) {
    const { data: fb } = await sb().from("senales").select("payload").eq("tipo", "clima").order("updated_at", { ascending: false }).limit(1).maybeSingle();
    return fb?.payload ?? null;
  }
  return c.payload;
}

async function getEventosPorFecha(fecha: string) {
  const { data } = await sb().from("eventos").select("titulo").eq("activo", true).eq("fecha", fecha).limit(20);
  return (data ?? []).map((e: Record<string, string>) => e.titulo);
}

const FECHA = /^\d{4}-\d{2}-\d{2}$/;
const HORA = /^([01]\d|2[0-3]):[0-5]\d$/;
function fechaValida(v: unknown, hoy: string): string | null {
  if (typeof v !== "string" || !FECHA.test(v) || isNaN(new Date(v + "T12:00:00").getTime())) return null;
  return v >= "2024-01-01" && v <= hoy ? v : null;
}
function num(v: unknown, min: number, max: number): number | null {
  const n = typeof v === "number" ? v : typeof v === "string" ? Number(v) : NaN;
  return Number.isFinite(n) && n >= min && n <= max ? n : null;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: headers(req) });
  if (!HABILITADA) return json(req, { ok: false, error: "Función desactivada" }, 410);
  if (req.method !== "POST") return json(req, { ok: false, error: "Usá POST" }, 405);

  const body = await leerJson(req, MAX_BODY);
  if (body === null) return json(req, { ok: false, error: "Imagen demasiado grande" }, 413);
  const imagen = typeof body.imagen_base64 === "string" ? body.imagen_base64 : "";
  if (!imagen || imagen.length > MAX_IMAGEN || !/^[A-Za-z0-9+/=\s]+$/.test(imagen)) return json(req, { ok: false, error: "imagen_base64 inválida" }, 400);
  const hoy = new Date().toISOString().split("T")[0];
  const fechaOverride = body.fecha_override == null ? null : fechaValida(body.fecha_override, hoy);
  if (body.fecha_override != null && !fechaOverride) return json(req, { ok: false, error: "fecha_override inválida" }, 400);
  const hint = PLATAFORMAS.includes(String(body.plataforma_hint ?? "")) ? String(body.plataforma_hint) : null;

  const ok = await sb().rpc("driverai_contar", { p_funcion: FUNCION, p_cliente: await clienteId(req), p_limite_cliente: LIMITE_CLIENTE, p_limite_total: LIMITE_TOTAL });
  if (ok.error || ok.data !== true) return json(req, { ok: false, error: "Límite diario alcanzado" }, 429);

  const groqKey = await cfg("GROQ_API_KEY");
  if (!groqKey) return json(req, { ok: false, error: "Servicio sin configurar" }, 503);

  const esHistorico = !!fechaOverride && fechaOverride < hoy;
  const systemPrompt = `Extraé TODOS los viajes visibles en esta captura de pantalla de una app de ridesharing (Uber, DiDi, Cabify, InDrive) para conductores en Argentina.
${esHistorico ? `IMPORTANTE: Esta captura es del ${fechaOverride}. Si ves fechas en la imagen que coinciden, usálas. Si no, usá ${fechaOverride} para todos los viajes.` : ""}
No transcribas nombres, teléfonos ni direcciones exactas: solo barrio.
Devolvé SOLO JSON sin markdown:
{"plataforma":"uber|cabify|didi|indrive|desconocido","viajes":[{"fecha":"YYYY-MM-DD o null","hora_inicio":"HH:MM o null","zona_origen":"barrio o null","zona_destino":"barrio o null","precio":numero o null,"distancia_km":numero o null,"duracion_min":numero o null}],"confianza":0-100}
Si no ves un dato claramente usá null. No inventes precios ni distancias.`;

  let parsed: Record<string, unknown> = {};
  try {
    const r = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${groqKey}` },
      body: JSON.stringify({
        model: "meta-llama/llama-4-scout-17b-16e-instruct", max_tokens: 1500, temperature: 0.1,
        messages: [{ role: "user", content: [{ type: "text", text: systemPrompt }, { type: "image_url", image_url: { url: `data:image/jpeg;base64,${imagen.replace(/\s/g, "")}` } }] }],
      }),
      signal: AbortSignal.timeout(30000),
    });
    if (!r.ok) {
      console.error("ocr: proveedor", r.status);
      return json(req, { ok: false, error: "No se pudo leer la imagen" }, 502);
    }
    const raw = String((await r.json())?.choices?.[0]?.message?.content ?? "{}");
    const m = raw.match(/\{[\s\S]*\}/);
    parsed = m ? JSON.parse(m[0]) : {};
  } catch (e) {
    console.error("ocr:", String(e).slice(0, 200));
    return json(req, { ok: false, error: "No se pudo leer la imagen" }, 502);
  }

  const viajes = (Array.isArray(parsed.viajes) ? parsed.viajes : []).slice(0, 30) as Record<string, unknown>[];
  const plataforma = hint ?? (PLATAFORMAS.includes(String(parsed.plataforma)) ? String(parsed.plataforma) : "desconocido");
  const confianza = num(parsed.confianza, 0, 100) ?? 0;
  if (!viajes.length) return json(req, { ok: false, error: "No se encontraron viajes en la imagen", confianza });

  const client = sb();
  const guardados: unknown[] = [];
  for (const v of viajes) {
    const fecha = fechaValida(v.fecha, hoy) ?? fechaOverride ?? hoy;
    const zonaOrigen = await normalizarZona(v.zona_origen);
    const zonaDestino = await normalizarZona(v.zona_destino);
    const climaPayload = zonaOrigen ? await getClimaPorFecha(zonaOrigen, fecha) : null;
    const eventos = await getEventosPorFecha(fecha);
    const d = new Date(fecha + "T12:00:00");
    const row = {
      conductor_id: null,
      plataforma,
      zona_origen: zonaOrigen,
      zona_destino: zonaDestino,
      precio: num(v.precio, 0, 10_000_000),
      distancia_km: num(v.distancia_km, 0, 1000),
      duracion_min: (() => { const n = num(v.duracion_min, 0, 1440); return n === null ? null : Math.round(n); })(),
      hora_inicio: typeof v.hora_inicio === "string" && HORA.test(v.hora_inicio) ? v.hora_inicio : null,
      dia_semana: isNaN(d.getTime()) ? null : d.getDay(),
      fecha,
      clima_lluvia: climaPayload?.lluvia_ahora ?? null,
      clima_temp: climaPayload?.temperatura ?? null,
      eventos_activos: eventos,
      fuente: esHistorico ? "screenshot_historico" : "screenshot",
      raw_ocr: null,
    };
    const { data, error } = await client.from("viajes_historicos").insert(row).select("id,plataforma,zona_origen,zona_destino,precio,distancia_km,duracion_min,hora_inicio,fecha").single();
    if (!error && data) guardados.push(data);
  }
  if (guardados.length > 0) await client.rpc("refresh_demanda_patrones").then(() => {}, () => {});

  return json(req, { ok: true, viajes_extraidos: viajes.length, viajes_guardados: guardados.length, plataforma, confianza, es_historico: esHistorico, viajes: guardados });
});
