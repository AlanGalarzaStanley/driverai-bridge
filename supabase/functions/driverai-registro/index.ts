// Driver AI — registro y recuperación de conductores (endurecido, PROPUESTA 2026-12-20;
// ver docs/AUDITORIA_SEGURIDAD.md). La app Android no la usa. Cambios vs. v2 desplegada:
// - Desactivada salvo DRIVERAI_REGISTRO_HABILITADO=1.
// - GET ?tel= eliminado: devolvía id y qr_token de cualquier teléfono sin PIN (toma de cuenta).
// - Registro con teléfono ya existente ya no devuelve los datos del conductor existente.
// - PIN: 4 a 6 dígitos, guardado como PBKDF2-SHA256 con sal (nunca en claro), comparación en tiempo
//   constante e intentos limitados por teléfono y por cliente (driverai_contar).
// - Entradas validadas, cuerpo ≤ 2 KB, errores sin mensajes de la base. CORS por lista.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const HABILITADA = Deno.env.get("DRIVERAI_REGISTRO_HABILITADO") === "1";
const MAX_BODY = 2 * 1024;
const PLATAFORMAS = ["uber", "didi", "cabify", "indrive"];
const ITER = 60000;
const ORIGENES = (Deno.env.get("DRIVERAI_CORS_ORIGINS") ?? "https://driverai-ba.lovable.app").split(",").map((s) => s.trim()).filter(Boolean);

function headers(req: Request): Record<string, string> {
  const h: Record<string, string> = { "Content-Type": "application/json", Vary: "Origin" };
  const o = req.headers.get("origin");
  if (o && ORIGENES.includes(o)) {
    h["Access-Control-Allow-Origin"] = o;
    h["Access-Control-Allow-Methods"] = "GET, POST, OPTIONS";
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

const hex = (b: Uint8Array) => Array.from(b).map((x) => x.toString(16).padStart(2, "0")).join("");
const unhex = (s: string) => new Uint8Array((s.match(/.{2}/g) ?? []).map((x) => parseInt(x, 16)));
async function sha(s: string) { return hex(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s)))).slice(0, 24); }

async function clienteId(req: Request): Promise<string> {
  const ip = (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim() || "desconocido";
  const inst = (req.headers.get("x-driverai-install") ?? "").slice(0, 64);
  return await sha(`${inst || ip}|driverai`);
}

async function pbkdf2(pin: string, sal: Uint8Array, iter: number): Promise<Uint8Array> {
  const k = await crypto.subtle.importKey("raw", new TextEncoder().encode(pin), "PBKDF2", false, ["deriveBits"]);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: sal as BufferSource, iterations: iter }, k, 256));
}
async function hashPin(pin: string): Promise<string> {
  const sal = crypto.getRandomValues(new Uint8Array(16));
  return `pbkdf2$${ITER}$${hex(sal)}$${hex(await pbkdf2(pin, sal, ITER))}`;
}
function igualSeguro(a: Uint8Array, b: Uint8Array): boolean {
  let d = a.length ^ b.length;
  for (let i = 0; i < Math.max(a.length, b.length); i++) d |= (a[i] ?? 0) ^ (b[i] ?? 0);
  return d === 0;
}
async function verificarPin(pin: string, guardado: string | null): Promise<boolean> {
  if (!guardado) return false;
  const p = guardado.split("$");
  if (p.length === 4 && p[0] === "pbkdf2") return igualSeguro(await pbkdf2(pin, unhex(p[2]), Number(p[1])), unhex(p[3]));
  // PIN heredado en claro (al 2026-12-20 no hay ninguno): comparar y migrar al hash.
  return igualSeguro(new TextEncoder().encode(pin), new TextEncoder().encode(guardado));
}

function sb() { return createClient(Deno.env.get("SUPABASE_URL") ?? "", Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? ""); }
async function contar(funcion: string, cliente: string, porCliente: number, total: number): Promise<boolean> {
  const r = await sb().rpc("driverai_contar", { p_funcion: funcion, p_cliente: cliente, p_limite_cliente: porCliente, p_limite_total: total });
  return !r.error && r.data === true;
}

const normTel = (t: unknown) => (typeof t === "string" ? t.replace(/[^0-9]/g, "") : "");
const telValido = (t: string) => t.length >= 8 && t.length <= 15;
const PIN = /^\d{4,6}$/;
const texto = (v: unknown, max: number) => (typeof v === "string" ? v.trim().slice(0, max) : "");

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: headers(req) });
  if (!HABILITADA) return json(req, { ok: false, error: "Función desactivada" }, 410);
  const cliente = await clienteId(req);

  if (req.method === "GET") {
    const qr = new URL(req.url).searchParams.get("qr") ?? "";
    if (!/^[0-9a-f]{16}$/.test(qr)) return json(req, { error: "qr requerido" }, 400);
    if (!(await contar("registro_qr", cliente, 60, 3000))) return json(req, { error: "Demasiados intentos" }, 429);
    const { data } = await sb().from("conductores").select("id,nombre,zona,qr_token,plataformas").eq("qr_token", qr).eq("activo", true).maybeSingle();
    return data ? json(req, data) : json(req, { error: "no encontrado" }, 404);
  }
  if (req.method !== "POST") return json(req, { error: "Método no permitido" }, 405);

  const body = await leerJson(req, MAX_BODY);
  if (body === null) return json(req, { error: "Pedido demasiado grande" }, 413);
  const action = String(body.action ?? "registro");

  if (action === "verificar_pin") {
    const tel = normTel(body.telefono);
    const pin = String(body.pin ?? "");
    if (!telValido(tel) || !PIN.test(pin)) return json(req, { error: "telefono y pin requeridos" }, 400);
    const porTel = await contar("registro_pin_tel", await sha(`tel|${tel}`), 5, 100000);
    const porCliente = await contar("registro_pin_cli", cliente, 20, 5000);
    if (!porTel || !porCliente) return json(req, { error: "Demasiados intentos, probá mañana" }, 429);
    const { data } = await sb().from("conductores").select("id,nombre,zona,qr_token,plataformas,pin").eq("telefono_norm", tel).eq("activo", true).maybeSingle();
    if (!data || !(await verificarPin(pin, data.pin as string | null))) return json(req, { error: "pin_incorrecto" }, 401);
    const cambios: Record<string, unknown> = { last_seen: new Date().toISOString() };
    if (!String(data.pin).startsWith("pbkdf2$")) cambios.pin = await hashPin(pin);
    await sb().from("conductores").update(cambios).eq("id", data.id);
    const { pin: _p, ...publico } = data;
    return json(req, publico);
  }

  if (action !== "registro") return json(req, { error: "acción desconocida" }, 400);
  if (!(await contar("registro_alta", cliente, 5, 300))) return json(req, { error: "Demasiados registros hoy" }, 429);

  const nombre = texto(body.nombre, 60);
  if (!nombre) return json(req, { error: "nombre requerido" }, 400);
  const tel = body.telefono == null || body.telefono === "" ? "" : normTel(body.telefono);
  if (body.telefono && !telValido(tel)) return json(req, { error: "teléfono inválido" }, 400);
  const pin = body.pin == null || body.pin === "" ? "" : String(body.pin);
  if (pin && !PIN.test(pin)) return json(req, { error: "el PIN tiene que ser de 4 a 6 números" }, 400);
  if (tel && !pin) return json(req, { error: "con teléfono hace falta un PIN" }, 400);
  const plataformas = Array.isArray(body.plataformas) ? body.plataformas.map(String).filter((p) => PLATAFORMAS.includes(p)).slice(0, 4) : [];

  if (tel) {
    const { data: existe } = await sb().from("conductores").select("id").eq("telefono_norm", tel).eq("activo", true).maybeSingle();
    // Sin datos del existente: recuperar la cuenta exige verificar_pin.
    if (existe) return json(req, { error: "ya_registrado", ya_existe: true }, 409);
  }

  const { data, error } = await sb().from("conductores").insert({
    nombre,
    telefono: tel || null,
    zona: texto(body.zona, 60) || null,
    plataformas,
    telefono_norm: tel || null,
    pin: pin ? await hashPin(pin) : null,
    last_seen: new Date().toISOString(),
  }).select("id,nombre,zona,qr_token,plataformas").single();

  if (error) {
    console.error("registro: insert", error.code);
    return json(req, { error: "No se pudo registrar" }, 500);
  }
  return json(req, data);
});
