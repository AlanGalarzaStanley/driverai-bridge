// Driver AI — copiloto con IA (contrato v1). NO desplegada todavía: ver docs/COPILOTO_IA.md.
// Las claves del proveedor viven solo como secretos de Supabase; nunca en la app.
// Variables: COPILOTO_PROVIDER (openai | anthropic), COPILOTO_MODEL, COPILOTO_API_KEY.

type Req = {
  version?: number;
  pregunta?: string;
  observados?: Record<string, string>;
  calculos?: Record<string, string>;
  respuestaLocal?: string | null;
};

const SYSTEM = `Sos el copiloto de un conductor de apps en AMBA. Respondé en español rioplatense, breve.
Usá SOLO los datos recibidos. No inventes demanda, eventos ni ingresos. El índice del Radar es relativo, no una predicción de viajes.
Nunca digas que aceptaste o rechazaste un viaje: el conductor decide.
Devolvé SOLO JSON: {"observados":[],"calculos":[],"inferencias":[],"recomendacion":"","confianza":"alta|media|baja","fuentes":[]}.
"observados" y "calculos" deben copiar datos recibidos; lo que deduzcas va en "inferencias".`;

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

async function callProvider(provider: string, model: string, key: string, user: string): Promise<string> {
  if (provider === "anthropic") {
    const r = await fetch("https://api.anthropic.com/v1/messages", {
      method: "POST",
      headers: { "x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json" },
      body: JSON.stringify({ model, max_tokens: 500, system: SYSTEM, messages: [{ role: "user", content: user }] }),
    });
    if (!r.ok) throw new Error(`proveedor ${r.status}`);
    const d = await r.json();
    return d.content?.[0]?.text ?? "";
  }
  const r = await fetch("https://api.openai.com/v1/chat/completions", {
    method: "POST",
    headers: { Authorization: `Bearer ${key}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      model, max_tokens: 500, response_format: { type: "json_object" },
      messages: [{ role: "system", content: SYSTEM }, { role: "user", content: user }],
    }),
  });
  if (!r.ok) throw new Error(`proveedor ${r.status}`);
  const d = await r.json();
  return d.choices?.[0]?.message?.content ?? "";
}

function valid(a: any): boolean {
  return a && typeof a.recomendacion === "string" && a.recomendacion.trim().length > 0 &&
    ["alta", "media", "baja"].includes(String(a.confianza).toLowerCase());
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ ok: false, error: "Usá POST" }, 405);
  const provider = Deno.env.get("COPILOTO_PROVIDER") ?? "";
  const model = Deno.env.get("COPILOTO_MODEL") ?? "";
  const key = Deno.env.get("COPILOTO_API_KEY") ?? "";
  if (!provider || !model || !key) return json({ ok: false, error: "Copiloto con IA sin configurar en el servidor" });

  let body: Req;
  try { body = await req.json(); } catch { return json({ ok: false, error: "JSON inválido" }, 400); }
  const pregunta = (body.pregunta ?? "").toString().slice(0, 300).trim();
  if (!pregunta) return json({ ok: false, error: "Falta la pregunta" }, 400);

  const user = JSON.stringify({
    pregunta,
    observados: body.observados ?? {},
    calculos: body.calculos ?? {},
    respuestaLocal: body.respuestaLocal ?? null,
  });
  try {
    const text = await callProvider(provider, model, key, user);
    const parsed = JSON.parse(text.replace(/^```json\s*|```$/g, ""));
    if (!valid(parsed)) return json({ ok: false, error: "El modelo no cumplió el formato" });
    return json({ ok: true, proveedor: provider, modelo: model, respuesta: parsed });
  } catch (e) {
    // No se reenvían detalles del proveedor (podrían incluir datos de la cuenta).
    return json({ ok: false, error: "No se pudo consultar el modelo" });
  }
});
