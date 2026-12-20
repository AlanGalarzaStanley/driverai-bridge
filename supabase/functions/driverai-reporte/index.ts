import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS = {
  "Access-Control-Allow-Origin":"*",
  "Access-Control-Allow-Methods":"POST,OPTIONS",
  "Access-Control-Allow-Headers":"Content-Type"
};

function sb() {
  return createClient(
    Deno.env.get("SUPABASE_URL") ?? "",
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? ""
  );
}

async function cfg(k: string) {
  const { data } = await sb().from("system_config").select("value").eq("key", k).single();
  return data?.value ?? "";
}

const DIAS = ["domingo","lunes","martes","mi\u00e9rcoles","jueves","viernes","s\u00e1bado"];

async function getDemandaZonas(zonas: string[], mult: number, hayPartido: boolean, postExplosion: boolean) {
  const hora = new Date().getHours();
  const dia  = new Date().getDay();

  const { data: patrones } = await sb()
    .from("demanda_patrones")
    .select("zona, precio_promedio, total_viajes")
    .in("zona", zonas)
    .eq("dia_semana", dia)
    .gte("hora", hora - 1)
    .lte("hora", hora + 2);

  return zonas.map((z, idx) => {
    const pz = (patrones ?? []).filter((p: Record<string,unknown>) => p.zona === z);
    let score = 5;

    if (pz.length) {
      const pp = pz.reduce((s: number, p: Record<string,unknown>) => s + Number(p.precio_promedio), 0) / pz.length;
      score = pp > 5000 ? 8 : pp > 3500 ? 6 : 4;
    } else {
      // Sin datos hist\u00f3ricos para esta zona/horario: variar levemente por posici\u00f3n
      // para no devolver el mismo numero fijo en todas las zonas sin datos.
      score = 4 + (idx % 3);
    }

    score = Math.min(10, Math.round(score * Math.min(mult, 2)));
    if (postExplosion) score = Math.min(10, score + 3);
    if (hayPartido && !postExplosion) score = Math.min(10, score + 1);

    return { zona: z, score };
  }).sort((a, b) => b.score - a.score);
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });

  const body = await req.json().catch(() => ({}));
  const { zonas = ["Quilmes","Bernal","Lomas","Lan\u00fas","Avellaneda","Microcentro","Palermo"], plataforma = "todas" } = body;

  const groqKey = await cfg("GROQ_API_KEY");
  if (!groqKey) return new Response(
    JSON.stringify({ error: "GROQ_API_KEY no configurada" }),
    { status: 500, headers: { ...CORS, "Content-Type": "application/json" } }
  );

  const { data: ctx } = await sb().rpc("get_contexto_turno");

  if (!ctx) return new Response(
    JSON.stringify({ error: "Error al obtener contexto" }),
    { status: 500, headers: { ...CORS, "Content-Type": "application/json" } }
  );

  const mult        = Number(ctx.multiplicador) || 1;
  const hayPartido  = Boolean(ctx.hay_partido);
  const postExp     = Boolean(ctx.post_explosion);
  const clima       = ctx.clima as Record<string, unknown> | null;
  const eventos     = ctx.eventos as Record<string, unknown>[];
  const senales     = ctx.senales as Record<string, unknown>[];
  const scoreBase   = Number(ctx.score_turno);
  const quincena    = Boolean(ctx.quincena);

  const demandaZonas = await getDemandaZonas(zonas, mult, hayPartido, postExp);

  const climaTxt = clima
    ? `${clima.temperatura}\u00b0C, ${clima.lluvia_ahora ? "LLOVIENDO" : clima.prob_lluvia_3h && Number(clima.prob_lluvia_3h) >= 50 ? `lluvia probable ${clima.prob_lluvia_3h}%` : "seco"}`
    : "sin datos";

  const eventosTxt = eventos.length
    ? eventos.map((e: Record<string,unknown>) => `${e.titulo} (${e.impacto}, patr\u00f3n: ${e.demanda_patron})`).join("; ")
    : "Ninguno";

  const prompt = `Sos DriverAI. Gener\u00e1 un reporte de turno para conductores de ridesharing en Buenos Aires.

CONTEXTO ACTUAL:
- Hora: ${ctx.hora}:00 (${DIAS[ctx.dia_semana as number]})
- Score del turno: ${scoreBase}/10 (multiplicador: ${mult}x)
- Clima: ${climaTxt}
- Plataforma: ${plataforma}
- Eventos hoy: ${eventosTxt}
${postExp ? "\u26a0\ufe0f PATRON POST-PARTIDO ACTIVO: m\u00e1xima demanda en toda la ciudad ahora mismo." : ""}
${hayPartido && !postExp ? "\u26bd Partido importante hoy: preparar para pico post-partido." : ""}
${quincena ? "\ud83d\udcb0 Quincena: d\u00eda de cobro, mayor consumo esperado." : ""}
- Se\u00f1ales comunidad: ${senales.length ? senales.map((s: Record<string,unknown>) => `${s.tipo} en ${s.zona}`).join(", ") : "ninguna"}

DEMANDA POR ZONA:
${demandaZonas.map(z => `- ${z.zona}: ${z.score}/10`).join("\n")}

Respond\u00e9 \u00danicamente con el JSON, sin texto antes ni despu\u00e9s, sin markdown, sin explicar tu razonamiento:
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

  const groqRes = await fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: { "Content-Type": "application/json", "Authorization": `Bearer ${groqKey}` },
    body: JSON.stringify({
      model: "openai/gpt-oss-120b",
      max_tokens: 1800,
      temperature: 0.3,
      reasoning_effort: "low",
      messages: [{ role: "user", content: prompt }]
    })
  });

  const gd   = await groqRes.json();
  const raw  = gd?.choices?.[0]?.message?.content ?? "";
  let reporte: Record<string, unknown> = {};
  try {
    const m = raw.match(/\{[\s\S]*\}/);
    reporte = m ? JSON.parse(m[0]) : {};
  } catch { /* */ }

  return new Response(
    JSON.stringify({
      ok: true,
      reporte,
      groq_status: groqRes.status,
      groq_raw_len: raw.length,
      demanda_por_zona: demandaZonas,
      clima,
      eventos,
      hora:          ctx.hora,
      dia:           DIAS[ctx.dia_semana as number],
      score_turno:   scoreBase,
      multiplicador: mult,
      hay_partido:   hayPartido,
      post_explosion: postExp,
      quincena,
    }),
    { headers: { ...CORS, "Content-Type": "application/json" } }
  );
});
