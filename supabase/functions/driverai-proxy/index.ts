import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const DRIVERAI_SECRET = Deno.env.get("DRIVERAI_SECRET") ?? "driverai-dev";
const CORS = {
  "Access-Control-Allow-Origin":  "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, x-driverai-key",
};

function sb() { return createClient(Deno.env.get("SUPABASE_URL") ?? "", Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? ""); }
async function getConfig(key: string): Promise<string> {
  const { data } = await sb().from("system_config").select("value").eq("key", key).single();
  return data?.value ?? "";
}

async function getContextoReal(zona: string) {
  const hoy    = new Date().toISOString().split("T")[0];
  const client = sb();
  const zonaBase = zona.split("/")[0].trim();

  const { data: eventos } = await client.from("eventos").select("titulo, lugar, zona, hora_inicio, impacto").eq("activo", true).eq("fecha", hoy).order("impacto");
  const { data: gnc } = await client.from("lugares").select("nombre, direccion, zona, precios").eq("tipo", "gnc").eq("activo", true).ilike("zona", `%${zonaBase}%`).limit(3);
  const { data: comida } = await client.from("lugares").select("nombre, direccion, zona, horario").eq("tipo", "comida").eq("activo", true).ilike("zona", `%${zonaBase}%`).limit(4);

  // Clima: buscar la zona más cercana en la tabla senales (match exacto o la primera disponible)
  const { data: climaExacto } = await client.from("senales").select("payload, updated_at").eq("tipo", "clima").ilike("zona", `%${zonaBase}%`).maybeSingle();
  let clima = climaExacto;
  if (!clima) {
    const { data: climaFallback } = await client.from("senales").select("payload, updated_at").eq("tipo", "clima").order("updated_at", { ascending: false }).limit(1).maybeSingle();
    clima = climaFallback;
  }

  return { eventos: eventos ?? [], gnc: gnc ?? [], comida: comida ?? [], clima: clima?.payload ?? null };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });

  const clientKey = req.headers.get("x-driverai-key") ?? "";
  if (clientKey !== DRIVERAI_SECRET) {
    return new Response(JSON.stringify({ error: "Unauthorized" }), { status: 401, headers: { ...CORS, "Content-Type": "application/json" } });
  }

  const GROQ_API_KEY = await getConfig("GROQ_API_KEY");
  if (!GROQ_API_KEY) {
    return new Response(JSON.stringify({ error: "GROQ_API_KEY no configurada" }), { status: 500, headers: { ...CORS, "Content-Type": "application/json" } });
  }

  const reqBody = await req.json().catch(() => ({}));
  const messages = reqBody.messages ?? [];

  const userMsg   = messages.find((m: Record<string,string>) => m.role === "user")?.content ?? "";
  const zonaMatch = userMsg.match(/Zona actual del conductor:\s*(.+)/i);
  const zona      = zonaMatch?.[1]?.trim() ?? "";

  const ctx = zona ? await getContextoReal(zona) : { eventos: [], gnc: [], comida: [], clima: null };

  const climaTexto = ctx.clima
    ? `Temperatura: ${ctx.clima.temperatura}\u00b0C. ${ctx.clima.lluvia_ahora ? "LLOVIENDO AHORA (la demanda de viajes sube fuerte con lluvia)." : ctx.clima.lluvia_proxima_3h ? `Probabilidad de lluvia en las pr\u00f3ximas 3hs: ${ctx.clima.prob_lluvia_3h}% (anticipar suba de demanda).` : "Sin lluvia prevista."}`
    : "Sin datos de clima disponibles a\u00fan.";

  const contextReal = `
CONTEXTO REAL DE LA BASE DE DATOS (usá SOLO estos datos, NO inventes nada):

CLIMA ACTUAL: ${climaTexto}

EVENTOS CONFIRMADOS HOY: ${ctx.eventos.length ? ctx.eventos.map(e => `${e.titulo} en ${e.lugar ?? e.zona} (impacto: ${e.impacto})`).join("; ") : "NINGUNO confirmado hoy. No inventes eventos."}

GNC CERCANOS: ${ctx.gnc.length ? ctx.gnc.map(g => `${g.nombre} (${g.direccion ?? g.zona})`).join("; ") : "Sin datos a\u00fan en esta zona."}

COMIDA CERCANA: ${ctx.comida.length ? ctx.comida.map(c => `${c.nombre} - ${c.direccion ?? c.zona}${c.horario ? " " + c.horario : ""}`).join("; ") : "Sin datos a\u00fan en esta zona."}

SI NO HAY EVENTOS: no menciones eventos, no los inventes, no los infieras.
SI HAY LLUVIA O PROBABILIDAD ALTA: menciona explícitamente el impacto en demanda en el campo reasoning.
`;

  const msgsEnriquecidos = messages.map((m: Record<string,string>) =>
    m.role === "system" ? { ...m, content: m.content + "\n\n" + contextReal } : m
  );

  const upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: { "Content-Type": "application/json", "Authorization": `Bearer ${GROQ_API_KEY}` },
    body: JSON.stringify({ ...reqBody, messages: msgsEnriquecidos }),
  });

  const data = await upstream.json();
  return new Response(JSON.stringify(data), { status: upstream.status, headers: { ...CORS, "Content-Type": "application/json" } });
});
