// Driver AI — copiloto con IA (contrato v1).
// La clave del proveedor NO está en la app: se lee en el servidor desde system_config (GROQ_API_KEY),
// igual que driverai-reporte. Proveedor intercambiable por variables de entorno.
// Límite de uso diario por cliente y total (tabla driverai_copiloto_uso) para acotar costos.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const LIMITE_CLIENTE = Number(Deno.env.get("COPILOTO_LIMITE_CLIENTE") ?? "80");
const LIMITE_TOTAL = Number(Deno.env.get("COPILOTO_LIMITE_TOTAL") ?? "1500");
const PROVIDER = Deno.env.get("COPILOTO_PROVIDER") ?? "groq";
const MODEL = Deno.env.get("COPILOTO_MODEL") ?? "openai/gpt-oss-120b";

const SYSTEM = `Sos el copiloto de un conductor de apps de viaje en AMBA. Español rioplatense, frases cortas, sin vueltas.
Reglas:
- Usá SOLO los datos recibidos. No inventes demanda, eventos, tarifas ni ingresos.
- El índice del Radar es relativo (0-100, compara zonas entre sí). No digas "alta demanda" ni cantidades de viajes: decí "índice más alto que..." o "mejor ubicada en el Radar".
- La confianza nunca es "alta" si la recomendación depende solo del Radar: usá "media" o "baja".
- Los ingresos solo cuentan si el conductor los anotó como cobrados.
- Nunca digas que aceptaste o rechazaste un viaje: el conductor decide.
- Si faltan datos para responder, decilo y bajá la confianza.
Respondé SOLO con JSON válido, sin texto extra:
{"observados":[],"calculos":[],"inferencias":[],"recomendacion":"","confianza":"alta|media|baja","fuentes":[]}
- "observados" y "calculos": copiá los datos recibidos que usaste, en formato "nombre: valor" (máx. 3 cada uno). No los dejes vacíos si recibiste datos.
- "inferencias": lo que deducís (máx. 3).
- "recomendacion": 1 o 2 oraciones, máximo 300 caracteres.
- "fuentes": de dónde salen los datos (ej. "Radar local", "Billetera", "última oferta").`;

const HEADERS = { "Content-Type": "application/json" };
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: HEADERS });

function sb() {
  return createClient(Deno.env.get("SUPABASE_URL") ?? "", Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "");
}

async function providerKey(): Promise<string> {
  const env = Deno.env.get("COPILOTO_API_KEY");
  if (env) return env;
  const { data } = await sb().from("system_config").select("value").eq("key", "GROQ_API_KEY").single();
  return (data?.value as string) ?? "";
}

async function clientId(req: Request): Promise<string> {
  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim() || "desconocido";
  const inst = (req.headers.get("x-driverai-install") ?? "").slice(0, 64);
  const raw = new TextEncoder().encode(`${inst || ip}|driverai`);
  const h = new Uint8Array(await crypto.subtle.digest("SHA-256", raw));
  return Array.from(h.slice(0, 12)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function callProvider(key: string, user: string, jsonMode = true): Promise<string> {
  const url = PROVIDER === "openai" ? "https://api.openai.com/v1/chat/completions" : "https://api.groq.com/openai/v1/chat/completions";
  const body: Record<string, unknown> = {
    model: MODEL, max_tokens: 900, temperature: 0.2,
    messages: [{ role: "system", content: SYSTEM }, { role: "user", content: user }],
  };
  if (jsonMode) body.response_format = { type: "json_object" };
  if (PROVIDER === "groq" && MODEL.startsWith("openai/gpt-oss")) body.reasoning_effort = "low";
  const r = await fetch(url, { method: "POST", headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" }, body: JSON.stringify(body), signal: AbortSignal.timeout(8000) });
  if (!r.ok) {
    const detalle = (await r.text()).slice(0, 300).replace(/gsk_[A-Za-z0-9]+/g, "[clave]");
    throw new Error(`proveedor ${r.status}: ${detalle}`);
  }
  const d = await r.json();
  return d?.choices?.[0]?.message?.content ?? "";
}

function clean(a: any) {
  const list = (v: unknown) => Array.isArray(v) ? v.filter((x) => typeof x === "string").map((x) => x.slice(0, 160)).slice(0, 3) : [];
  return {
    observados: list(a.observados), calculos: list(a.calculos), inferencias: list(a.inferencias),
    recomendacion: String(a.recomendacion ?? "").trim().slice(0, 400),
    confianza: String(a.confianza ?? "").toLowerCase(),
    fuentes: list(a.fuentes),
  };
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ ok: false, error: "Usá POST" }, 405);
  // Cuerpo acotado (8 KB): el contrato v1 manda pregunta ≤ 300 y hasta 15+15 campos cortos.
  if (Number(req.headers.get("content-length") ?? "0") > 8192) return json({ ok: false, error: "Pedido demasiado grande" }, 413);
  let body: any;
  try {
    const buf = await req.arrayBuffer();
    if (buf.byteLength > 8192) return json({ ok: false, error: "Pedido demasiado grande" }, 413);
    body = JSON.parse(new TextDecoder().decode(buf));
  } catch { return json({ ok: false, error: "JSON inválido" }, 400); }
  const pregunta = String(body?.pregunta ?? "").slice(0, 300).trim();
  if (!pregunta) return json({ ok: false, error: "Falta la pregunta" }, 400);

  const permitido = await sb().rpc("driverai_copiloto_contar", { p_cliente: await clientId(req), p_limite_cliente: LIMITE_CLIENTE, p_limite_total: LIMITE_TOTAL });
  if (permitido.error) return json({ ok: false, error: "Límite de uso no disponible" });
  if (permitido.data !== true) return json({ ok: false, error: "Límite diario de consultas con IA alcanzado" });

  const key = await providerKey();
  if (!key) return json({ ok: false, error: "Copiloto con IA sin configurar en el servidor" });

  const obj = (v: unknown) => (v && typeof v === "object" && !Array.isArray(v)) ? Object.fromEntries(Object.entries(v as Record<string, unknown>).slice(0, 15).map(([k, x]) => [k.slice(0, 40), String(x).slice(0, 120)])) : {};
  const user = JSON.stringify({
    pregunta,
    observados: obj(body.observados),
    calculos: obj(body.calculos),
    respuestaLocal: body.respuestaLocal ? String(body.respuestaLocal).slice(0, 600) : null,
  });
  try {
    let text: string;
    try {
      text = await callProvider(key, user);
    } catch (e) {
      // Reintento único sin modo JSON estricto (algunos modelos fallan la validación del proveedor).
      console.error("copiloto: primer intento", String(e).slice(0, 300));
      text = await callProvider(key, user, false);
    }
    const m = text.match(/\{[\s\S]*\}/);
    const a = clean(m ? JSON.parse(m[0]) : {});
    if (!a.recomendacion || !["alta", "media", "baja"].includes(a.confianza)) return json({ ok: false, error: "El modelo no cumplió el formato" });
    return json({ ok: true, proveedor: PROVIDER, modelo: MODEL, respuesta: a });
  } catch (e) {
    // Al cliente no se le reenvían detalles del proveedor; quedan solo en los logs del servidor.
    console.error("copiloto:", String(e).slice(0, 400));
    return json({ ok: false, error: "No se pudo consultar el modelo" });
  }
});
