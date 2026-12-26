// Driver AI — reporte de turno (endurecido, PROPUESTA 2026-12-20; ver docs/AUDITORIA_SEGURIDAD.md).
// Cambios vs. v5 desplegada: solo POST, cuerpo ≤ 4 KB, zonas/plataforma validadas, límite diario de
// llamadas al LLM (driverai_contar), caché de 5 min, timeout al proveedor, CORS por lista y sin
// detalles internos en la respuesta. Si se supera el límite, responde igual sin la parte del LLM.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

/** Hora local de Buenos Aires: el runtime y la base corren en UTC. */
function ahoraBA(): { fecha: string; hora: number; minuto: number; dia: number } {
  const p = Object.fromEntries(new Intl.DateTimeFormat("en-CA", { timeZone: "America/Argentina/Buenos_Aires", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(new Date()).map((x) => [x.type, x.value]));
  const fecha = `${p.year}-${p.month}-${p.day}`;
  return { fecha, hora: Number(p.hour), minuto: Number(p.minute), dia: new Date(`${fecha}T12:00:00Z`).getUTCDay() };
}

const FUNCION = "reporte";
const LIMITE_CLIENTE = Number(Deno.env.get("REPORTE_LIMITE_CLIENTE") ?? "60");
const LIMITE_TOTAL = Number(Deno.env.get("REPORTE_LIMITE_TOTAL") ?? "3000");
const MAX_BODY = 4 * 1024;
const PLATAFORMAS = ["todas", "uber", "didi", "cabify", "indrive"];
const ZONAS_DEFAULT = ["Quilmes", "Bernal", "Lomas", "Lan\u00fas", "Avellaneda", "Microcentro", "Palermo"];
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

function sb() {
  return createClient(Deno.env.get("SUPABASE_URL") ?? "", Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "");
}

async function cfg(k: string) {
  const { data } = await sb().from("system_config").select("value").eq("key", k).single();
  return (data?.value as string) ?? "";
}

async function permitido(req: Request): Promise<boolean> {
  const r = await sb().rpc("driverai_contar", { p_funcion: FUNCION, p_cliente: await clienteId(req), p_limite_cliente: LIMITE_CLIENTE, p_limite_total: LIMITE_TOTAL });
  return !r.error && r.data === true; // si el límite no está disponible, no se gasta LLM
}

const DIAS = ["domingo", "lunes", "martes", "mi\u00e9rcoles", "jueves", "viernes", "s\u00e1bado"];
const cache = new Map<string, { t: number; reporte: Record<string, unknown> }>();
const CACHE_MS = 5 * 60 * 1000;

async function getDemandaZonas(zonas: string[], mult: number, hayPartido: boolean, postExplosion: boolean) {
  const ba = ahoraBA();
  const hora = ba.hora;
  const dia = ba.dia;
  const { data: patrones } = await sb()
    .from("demanda_patrones")
    .select("zona, precio_promedio, total_viajes")
    .in("zona", zonas)
    .eq("dia_semana", dia)
    .gte("hora", hora - 1)
    .lte("hora", hora + 2);

  return zonas.map((z, idx) => {
    const pz = (patrones ?? []).filter((p: Record<string, unknown>) => p.zona === z);
    let score = 5;
    if (pz.length) {
      const pp = pz.reduce((s: number, p: Record<string, unknown>) => s + Number(p.precio_promedio), 0) / pz.length;
      score = pp > 5000 ? 8 : pp > 3500 ? 6 : 4;
    } else {
      score = 4 + (idx % 3);
    }
    score = Math.min(10, Math.round(score * Math.min(mult, 2)));
    if (postExplosion) score = Math.min(10, score + 3);
    if (hayPartido && !postExplosion) score = Math.min(10, score + 1);
    return { zona: z, score };
  }).sort((a, b) => b.score - a.score);
}

function validarZonas(v: unknown): string[] {
  if (!Array.isArray(v)) return ZONAS_DEFAULT;
  const zs = v.filter((x) => typeof x === "string").map((x) => x.trim().slice(0, 40)).filter(Boolean).slice(0, 10);
  return zs.length ? zs : ZONAS_DEFAULT;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: headers(req) });
  if (req.method !== "POST") return json(req, { ok: false, error: "Usá POST" }, 405);

  const body = await leerJson(req, MAX_BODY);
  if (body === null) return json(req, { ok: false, error: "Pedido demasiado grande" }, 413);
  const zonas = validarZonas(body.zonas);
  const plataforma = PLATAFORMAS.includes(String(body.plataforma ?? "todas")) ? String(body.plataforma ?? "todas") : "todas";

  const ba = ahoraBA();
  const { data: ctx } = await sb().rpc("get_contexto_turno", { p_fecha: ba.fecha, p_hora: ba.hora, p_dia: ba.dia });
  if (!ctx) return json(req, { ok: false, error: "No se pudo armar el contexto" }, 503);

  const mult = Number(ctx.multiplicador) || 1;
  const hayPartido = Boolean(ctx.hay_partido);
  const postExp = Boolean(ctx.post_explosion);
  const clima = ctx.clima as Record<string, unknown> | null;
  const eventos = (ctx.eventos ?? []) as Record<string, unknown>[];
  const senales = (ctx.senales ?? []) as Record<string, unknown>[];
  const scoreBase = Number(ctx.score_turno);
  const quincena = Boolean(ctx.quincena);

  const demandaZonas = await getDemandaZonas(zonas, mult, hayPartido, postExp);

  const climaTxt = clima
    ? `${clima.temperatura}\u00b0C, ${clima.lluvia_ahora ? "LLOVIENDO" : clima.prob_lluvia_3h && Number(clima.prob_lluvia_3h) >= 50 ? `lluvia probable ${clima.prob_lluvia_3h}%` : "seco"}`
    : "sin datos";
  const eventosTxt = eventos.length
    ? eventos.map((e) => `${e.titulo} (${e.impacto}, patr\u00f3n: ${e.demanda_patron})`).join("; ")
    : "Ninguno";

  const clave = `${ctx.hora}|${plataforma}|${zonas.join(",")}`;
  let reporte: Record<string, unknown> = {};
  let llm = "ok";
  const enCache = cache.get(clave);
  if (enCache && Date.now() - enCache.t < CACHE_MS) {
    reporte = enCache.reporte;
    llm = "cache";
  } else if (!(await permitido(req))) {
    llm = "limite";
  } else {
    const groqKey = await cfg("GROQ_API_KEY");
    if (!groqKey) {
      llm = "sin_configurar";
    } else {
      const prompt = `Sos DriverAI. Gener\u00e1 un reporte de turno para conductores de ridesharing en Buenos Aires.

CONTEXTO ACTUAL:
- Hora: ${ctx.hora}:00 (${DIAS[ctx.dia_semana as number]})
- Score del turno: ${scoreBase}/10 (multiplicador: ${mult}x)
- Clima: ${climaTxt}
- Plataforma: ${plataforma}
- Eventos hoy: ${eventosTxt}
${postExp ? "PATRON POST-PARTIDO ACTIVO: m\u00e1xima demanda en toda la ciudad ahora mismo." : ""}
${hayPartido && !postExp ? "Partido importante hoy: preparar para pico post-partido." : ""}
${quincena ? "Quincena: d\u00eda de cobro, mayor consumo esperado." : ""}
- Se\u00f1ales comunidad: ${senales.length ? senales.map((s) => `${s.tipo} en ${s.zona}`).join(", ") : "ninguna"}

DEMANDA POR ZONA:
${demandaZonas.map((z) => `- ${z.zona}: ${z.score}/10`).join("\n")}

Respond\u00e9 \u00fanicamente con el JSON, sin texto antes ni despu\u00e9s, sin markdown, sin explicar tu razonamiento:
{
  "resumen": "2-3 oraciones directas en rioplatense sobre c\u00f3mo est\u00e1 la noche",
  "precio_minimo_sugerido": numero,
  "mejor_zona_ahora": "zona",
  "mejor_zona_en_2h": "zona",
  "zonas_rankeadas": [{"zona":"...","score":1-10,"razon":"una oraci\u00f3n corta","mejor_horario":"ej:20-23hs"}],
  "estrategia_viajes": "consejo concreto de qu\u00e9 viajes aceptar o rechazar hoy",
  "alertas": ["solo si hay algo cr\u00edtico, sino array vac\u00edo"],
  "factor_lluvia": true|false,
  "nivel_demanda_general": "bajo|medio|alto|muy_alto"
}`;
      try {
        const r = await fetch("https://api.groq.com/openai/v1/chat/completions", {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${groqKey}` },
          body: JSON.stringify({ model: "openai/gpt-oss-120b", max_tokens: 1800, temperature: 0.3, reasoning_effort: "low", messages: [{ role: "user", content: prompt }] }),
          signal: AbortSignal.timeout(20000),
        });
        if (!r.ok) {
          console.error("reporte: proveedor", r.status);
          llm = "error";
        } else {
          const gd = await r.json();
          const raw = String(gd?.choices?.[0]?.message?.content ?? "");
          const m = raw.match(/\{[\s\S]*\}/);
          reporte = m ? JSON.parse(m[0]) : {};
          cache.set(clave, { t: Date.now(), reporte });
        }
      } catch (e) {
        console.error("reporte:", String(e).slice(0, 200));
        llm = "error";
      }
    }
  }

  return json(req, {
    ok: true,
    reporte,
    llm,
    demanda_por_zona: demandaZonas,
    clima,
    eventos,
    hora: ctx.hora,
    dia: DIAS[ctx.dia_semana as number],
    score_turno: scoreBase,
    multiplicador: mult,
    hay_partido: hayPartido,
    post_explosion: postExp,
    quincena,
  });
});
