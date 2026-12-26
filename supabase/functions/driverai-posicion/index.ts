// Driver AI — recomendación de posición (endurecido, PROPUESTA 2026-12-20; ver docs/AUDITORIA_SEGURIDAD.md).
// Cambios vs. v3 desplegada: solo POST, cuerpo ≤ 2 KB, zona_actual validada (≤ 60), límite diario solo
// para el tip con LLM (si se supera, responde sin tip), timeout al proveedor y CORS por lista.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

/** Hora local de Buenos Aires: el runtime y la base corren en UTC. */
function ahoraBA(): { fecha: string; hora: number; minuto: number; dia: number } {
  const p = Object.fromEntries(new Intl.DateTimeFormat("en-CA", { timeZone: "America/Argentina/Buenos_Aires", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(new Date()).map((x) => [x.type, x.value]));
  const fecha = `${p.year}-${p.month}-${p.day}`;
  return { fecha, hora: Number(p.hour), minuto: Number(p.minute), dia: new Date(`${fecha}T12:00:00Z`).getUTCDay() };
}

const FUNCION = "posicion";
const LIMITE_CLIENTE = Number(Deno.env.get("POSICION_LIMITE_CLIENTE") ?? "120");
const LIMITE_TOTAL = Number(Deno.env.get("POSICION_LIMITE_TOTAL") ?? "4000");
const MAX_BODY = 2 * 1024;
const PLATAFORMAS = ["todas", "uber", "didi", "cabify", "indrive"];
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

const ZONAS_CERCANAS:Record<string,string[]>={
  "Microcentro": ["Palermo","Recoleta","San Telmo","Belgrano","Puerto Madero"],
  "Palermo":     ["Belgrano","Recoleta","Villa Crespo","Microcentro","N\u00fa\u00f1ez"],
  "Belgrano":    ["Palermo","N\u00fa\u00f1ez","Recoleta","San Isidro","Microcentro"],
  "Recoleta":    ["Palermo","Microcentro","Belgrano","San Telmo","Caballito"],
  "San Telmo":   ["Microcentro","La Boca","Barracas","Caballito","Constituci\u00f3n"],
  "Caballito":   ["Flores","Palermo","Almagro","San Telmo","Microcentro"],
  "Flores":      ["Caballito","Liniers","Almagro","Microcentro","Palermo"],
  "Liniers":     ["Flores","Caballito","Ramos Mej\u00eda","Haedo","Mor\u00f3n"],
  "Quilmes":     ["Bernal","Lan\u00fas","Avellaneda","Berazategui","Lomas"],
  "Bernal":      ["Quilmes","Lomas","Avellaneda","Berazategui","Lan\u00fas"],
  "Lomas":       ["Banfield","Lan\u00fas","Bernal","Avellaneda","Quilmes"],
  "Lan\u00fas":  ["Avellaneda","Lomas","Quilmes","Banfield","San Telmo"],
  "Avellaneda":  ["Lan\u00fas","San Telmo","La Boca","Quilmes","Lomas"],
  "San Isidro":  ["Vicente L\u00f3pez","Tigre","Belgrano","Palermo","Olivos"],
};

function getZonasCercanas(zona:string):string[]{
  return ZONAS_CERCANAS[zona]??["Microcentro","Palermo","Belgrano","San Telmo","Recoleta"];
}

async function getScoreZona(zona:string,hora:number,dia:number,ctx:Record<string,unknown>,idx:number):Promise<number>{
  const{data:patrones}=await sb().from("demanda_patrones")
    .select("precio_promedio,total_viajes")
    .eq("zona",zona).eq("dia_semana",dia)
    .gte("hora",hora-1).lte("hora",hora+1).limit(5);

  let score=5;
  if(patrones?.length){
    const pp=patrones.reduce((s:number,p:Record<string,unknown>)=>s+Number(p.precio_promedio),0)/patrones.length;
    score=pp>5000?8:pp>3500?6:4;
  } else {
    score=4+(idx%3);
  }

  const mult=Number(ctx.multiplicador)||1;
  score=Math.min(10,Math.round(score*Math.min(mult,2)));

  const{data:senales}=await sb().from("senales_comunidad")
    .select("tipo,votos_confirman").eq("activa",true)
    .eq("zona",zona).gt("expira_at",new Date().toISOString());

  for(const s of senales??[]){
    if(s.tipo==="demanda_alta"||s.tipo==="partido")score=Math.min(10,score+2);
    if(s.tipo==="demanda_baja")score=Math.max(1,score-2);
    if(s.tipo==="control")score=Math.max(1,score-1);
  }

  const{data:eventos}=await sb().from("calendario_fijo")
    .select("hora_fin,impacto").eq("activo",true)
    .not("hora_fin","is",null);

  for(const ev of eventos??[]){
    const hFin=parseInt(String(ev.hora_fin).split(":")[0]);
    const minutos=Math.abs(hFin-hora)*60;
    if(minutos<=40&&ev.impacto==="muy_alto")score=Math.min(10,score+3);
    else if(minutos<=40&&ev.impacto==="alto")score=Math.min(10,score+2);
  }

  if([7,8,9,17,18,19,20,21,22].includes(hora))score=Math.min(10,score+1);
  if([0,1,2,3,4].includes(hora))score=Math.max(1,score-2);

  return Math.round(score);
}

const DIAS = ["domingo", "lunes", "martes", "mi\u00e9rcoles", "jueves", "viernes", "s\u00e1bado"];

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: headers(req) });
  if (req.method !== "POST") return json(req, { ok: false, error: "Usá POST" }, 405);

  const body = await leerJson(req, MAX_BODY);
  if (body === null) return json(req, { ok: false, error: "Pedido demasiado grande" }, 413);
  const zona_actual = typeof body.zona_actual === "string" ? body.zona_actual.trim().slice(0, 60) : "";
  if (!zona_actual) return json(req, { ok: false, error: "zona_actual requerida" }, 400);
  const plataforma = PLATAFORMAS.includes(String(body.plataforma ?? "todas")) ? String(body.plataforma ?? "todas") : "todas";

  const ba = ahoraBA();
  const hora = ba.hora;
  const dia = ba.dia;
  const { data: ctx } = await sb().rpc("get_contexto_turno", { p_fecha: ba.fecha, p_hora: ba.hora, p_dia: ba.dia });

  const scoreActual = await getScoreZona(zona_actual, hora, dia, ctx ?? {}, 0);
  const zonasCercanas = getZonasCercanas(zona_actual).slice(0, 5);
  const scoresZonas = await Promise.all(zonasCercanas.map(async (z, i) => ({ zona: z, score: await getScoreZona(z, hora, dia, ctx ?? {}, i + 1) })));
  const rankeadas = scoresZonas.sort((a, b) => b.score - a.score);
  const mejor = rankeadas[0];
  const decision = mejor.score > scoreActual + 1 ? "moverte" : "quedarte";

  let tip = "";
  if (await permitido(req)) {
    const groqKey = await cfg("GROQ_API_KEY");
    if (groqKey) {
      try {
        const lluvia = ctx?.clima ? ((ctx.clima as Record<string, unknown>).lluvia_ahora ? "lluvia" : "seco") : "ok";
        const r = await fetch("https://api.groq.com/openai/v1/chat/completions", {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${groqKey}` },
          body: JSON.stringify({
            model: "openai/gpt-oss-120b", max_tokens: 400, temperature: 0.3, reasoning_effort: "low",
            messages: [{
              role: "user",
              content: `Sos asistente de un conductor de app de viajes (Uber, DiDi, Cabify) que maneja su propio auto en el AMBA. Está en ${zona_actual} (plataforma: ${plataforma}). Índice relativo de la zona: ${scoreActual}/10. ${decision === "moverte" ? `El cálculo sugiere reposicionarse con el auto hacia ${mejor.zona} (índice ${mejor.score}/10).` : "El cálculo sugiere quedarse en la zona."} Son las ${hora}:00 del ${DIAS[dia]}. Clima: ${lluvia}. Escribí UNA sola oración corta en español rioplatense con un consejo práctico para el conductor sobre esa decisión. No inventes datos (ni cantidad de autos, ni tarifas, ni eventos), no hables de transporte público y no expliques tu razonamiento.`,
            }],
          }),
          signal: AbortSignal.timeout(12000),
        });
        if (r.ok) {
          const d = await r.json();
          tip = String(d?.choices?.[0]?.message?.content ?? "").trim().slice(0, 300);
        } else console.error("posicion: proveedor", r.status);
      } catch (e) { console.error("posicion:", String(e).slice(0, 200)); }
    }
  }

  const espera = decision === "quedarte" ? Math.round(15 / Math.max(scoreActual, 1) * 5) : Math.round(15 / Math.max(mejor.score, 1) * 5);

  return json(req, {
    ok: true,
    zona_actual,
    score_actual: scoreActual,
    decision,
    zona_recomendada: decision === "moverte" ? mejor.zona : zona_actual,
    score_recomendado: decision === "moverte" ? mejor.score : scoreActual,
    alternativas: rankeadas.slice(0, 3),
    espera_estimada_min: espera,
    tip,
    clima: ctx?.clima,
    hay_partido: ctx?.hay_partido,
  });
});
