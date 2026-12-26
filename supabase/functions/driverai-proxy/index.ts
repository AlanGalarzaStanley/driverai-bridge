// Driver AI — proxy al LLM con contexto real (endurecido, PROPUESTA 2026-12-20; ver docs/AUDITORIA_SEGURIDAD.md).
// La app Android no la usa. Cambios vs. v5 desplegada:
// - Desactivada salvo DRIVERAI_PROXY_HABILITADO=1 y DRIVERAI_SECRET configurado (≥ 24 caracteres).
//   Ya no existe la clave por defecto "driverai-dev".
// - El cuerpo del cliente ya no se reenvía entero al proveedor: modelo por lista, max_tokens ≤ 800,
//   hasta 8 mensajes de ≤ 6000 caracteres. URL de destino fija (sin SSRF).
// - Límite diario (driverai_contar), timeout, CORS por lista y sin reenviar errores del proveedor.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const HABILITADA = Deno.env.get("DRIVERAI_PROXY_HABILITADO") === "1";
const SECRETO = Deno.env.get("DRIVERAI_SECRET") ?? "";
const FUNCION = "proxy";
const LIMITE_CLIENTE = Number(Deno.env.get("PROXY_LIMITE_CLIENTE") ?? "100");
const LIMITE_TOTAL = Number(Deno.env.get("PROXY_LIMITE_TOTAL") ?? "1000");
const MODELO_DEFAULT = Deno.env.get("PROXY_MODELO") ?? "openai/gpt-oss-120b";
const MODELOS = (Deno.env.get("PROXY_MODELOS") ?? MODELO_DEFAULT).split(",").map((s) => s.trim()).filter(Boolean);
const MAX_BODY = 64 * 1024;
const ORIGENES = (Deno.env.get("DRIVERAI_CORS_ORIGINS") ?? "https://driverai-ba.lovable.app").split(",").map((s) => s.trim()).filter(Boolean);

function headers(req: Request): Record<string, string> {
  const h: Record<string, string> = { "Content-Type": "application/json", Vary: "Origin" };
  const o = req.headers.get("origin");
  if (o && ORIGENES.includes(o)) {
    h["Access-Control-Allow-Origin"] = o;
    h["Access-Control-Allow-Methods"] = "POST, OPTIONS";
    h["Access-Control-Allow-Headers"] = "Content-Type, x-driverai-key, X-DriverAI-Install";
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

function igualSeguro(a: string, b: string): boolean {
  const x = new TextEncoder().encode(a), y = new TextEncoder().encode(b);
  let d = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) d |= (x[i] ?? 0) ^ (y[i] ?? 0);
  return d === 0;
}

async function clienteId(req: Request): Promise<string> {
  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim() || "desconocido";
  const inst = (req.headers.get("x-driverai-install") ?? "").slice(0, 64);
  const h = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`${inst || ip}|driverai`)));
  return Array.from(h.slice(0, 12)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

function sb() { return createClient(Deno.env.get("SUPABASE_URL") ?? "", Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? ""); }
async function getConfig(key: string): Promise<string> {
  const { data } = await sb().from("system_config").select("value").eq("key", key).single();
  return (data?.value as string) ?? "";
}

async function getContextoReal(zona: string) {
  const hoy = new Date().toISOString().split("T")[0];
  const client = sb();
  const zonaBase = zona.split("/")[0].trim().replace(/[%_,()]/g, "").slice(0, 40);
  const { data: eventos } = await client.from("eventos").select("titulo, lugar, zona, hora_inicio, impacto").eq("activo", true).eq("fecha", hoy).order("impacto").limit(10);
  const { data: gnc } = await client.from("lugares").select("nombre, direccion, zona, precios").eq("tipo", "gnc").eq("activo", true).ilike("zona", `%${zonaBase}%`).limit(3);
  const { data: comida } = await client.from("lugares").select("nombre, direccion, zona, horario").eq("tipo", "comida").eq("activo", true).ilike("zona", `%${zonaBase}%`).limit(4);
  const { data: climaExacto } = await client.from("senales").select("payload, updated_at").eq("tipo", "clima").ilike("zona", `%${zonaBase}%`).limit(1).maybeSingle();
  let clima = climaExacto;
  if (!clima) {
    const { data: fb } = await client.from("senales").select("payload, updated_at").eq("tipo", "clima").order("updated_at", { ascending: false }).limit(1).maybeSingle();
    clima = fb;
  }
  return { eventos: eventos ?? [], gnc: gnc ?? [], comida: comida ?? [], clima: clima?.payload ?? null };
}

type Msg = { role: string; content: string };
function validarMensajes(v: unknown): Msg[] | null {
  if (!Array.isArray(v) || v.length === 0 || v.length > 8) return null;
  const out: Msg[] = [];
  for (const m of v) {
    if (!m || typeof m !== "object") return null;
    const role = String((m as Record<string, unknown>).role ?? "");
    const content = (m as Record<string, unknown>).content;
    if (!["system", "user", "assistant"].includes(role) || typeof content !== "string") return null;
    out.push({ role, content: content.slice(0, 6000) });
  }
  return out;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: headers(req) });
  if (!HABILITADA || SECRETO.length < 24) return json(req, { ok: false, error: "Función desactivada" }, 410);
  if (req.method !== "POST") return json(req, { ok: false, error: "Usá POST" }, 405);
  if (!igualSeguro(req.headers.get("x-driverai-key") ?? "", SECRETO)) return json(req, { error: "No autorizado" }, 401);

  const reqBody = await leerJson(req, MAX_BODY);
  if (reqBody === null) return json(req, { ok: false, error: "Pedido demasiado grande" }, 413);
  const messages = validarMensajes(reqBody.messages);
  if (!messages) return json(req, { ok: false, error: "messages inválido" }, 400);

  const ok = await sb().rpc("driverai_contar", { p_funcion: FUNCION, p_cliente: await clienteId(req), p_limite_cliente: LIMITE_CLIENTE, p_limite_total: LIMITE_TOTAL });
  if (ok.error || ok.data !== true) return json(req, { ok: false, error: "Límite diario alcanzado" }, 429);

  const GROQ_API_KEY = await getConfig("GROQ_API_KEY");
  if (!GROQ_API_KEY) return json(req, { ok: false, error: "Servicio sin configurar" }, 503);

  const userMsg = messages.find((m) => m.role === "user")?.content ?? "";
  const zona = userMsg.match(/Zona actual del conductor:\s*(.+)/i)?.[1]?.trim().slice(0, 60) ?? "";
  const ctx = zona ? await getContextoReal(zona) : { eventos: [], gnc: [], comida: [], clima: null };

  const climaTexto = ctx.clima
    ? `Temperatura: ${ctx.clima.temperatura}\u00b0C. ${ctx.clima.lluvia_ahora ? "LLOVIENDO AHORA (la demanda de viajes sube fuerte con lluvia)." : ctx.clima.lluvia_proxima_3h ? `Probabilidad de lluvia en las pr\u00f3ximas 3hs: ${ctx.clima.prob_lluvia_3h}% (anticipar suba de demanda).` : "Sin lluvia prevista."}`
    : "Sin datos de clima disponibles a\u00fan.";
  const contextReal = `
CONTEXTO REAL DE LA BASE DE DATOS (usá SOLO estos datos, NO inventes nada):

CLIMA ACTUAL: ${climaTexto}

EVENTOS CONFIRMADOS HOY: ${ctx.eventos.length ? ctx.eventos.map((e: Record<string, unknown>) => `${e.titulo} en ${e.lugar ?? e.zona} (impacto: ${e.impacto})`).join("; ") : "NINGUNO confirmado hoy. No inventes eventos."}

GNC CERCANOS: ${ctx.gnc.length ? ctx.gnc.map((g: Record<string, unknown>) => `${g.nombre} (${g.direccion ?? g.zona})`).join("; ") : "Sin datos a\u00fan en esta zona."}

COMIDA CERCANA: ${ctx.comida.length ? ctx.comida.map((c: Record<string, unknown>) => `${c.nombre} - ${c.direccion ?? c.zona}${c.horario ? " " + c.horario : ""}`).join("; ") : "Sin datos a\u00fan en esta zona."}

SI NO HAY EVENTOS: no menciones eventos, no los inventes, no los infieras.
SI HAY LLUVIA O PROBABILIDAD ALTA: menciona explícitamente el impacto en demanda en el campo reasoning.
`;
  const msgs = messages.map((m) => m.role === "system" ? { ...m, content: m.content + "\n\n" + contextReal } : m);

  const pedido: Record<string, unknown> = {
    model: MODELOS.includes(String(reqBody.model ?? "")) ? String(reqBody.model) : MODELO_DEFAULT,
    max_tokens: Math.min(800, Math.max(1, Number(reqBody.max_tokens) || 600)),
    temperature: Math.min(1, Math.max(0, Number(reqBody.temperature ?? 0.3) || 0)),
    messages: msgs,
  };
  const rf = reqBody.response_format as Record<string, unknown> | undefined;
  if (rf && rf.type === "json_object") pedido.response_format = { type: "json_object" };

  try {
    const upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${GROQ_API_KEY}` },
      body: JSON.stringify(pedido),
      signal: AbortSignal.timeout(25000),
    });
    if (!upstream.ok) {
      console.error("proxy: proveedor", upstream.status);
      return json(req, { ok: false, error: "No se pudo consultar el modelo" }, 502);
    }
    const data = await upstream.json();
    return json(req, { choices: data?.choices ?? [], usage: data?.usage ?? null, model: data?.model ?? pedido.model });
  } catch (e) {
    console.error("proxy:", String(e).slice(0, 200));
    return json(req, { ok: false, error: "No se pudo consultar el modelo" }, 502);
  }
});
