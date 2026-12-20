import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS = {"Access-Control-Allow-Origin":"*","Access-Control-Allow-Methods":"POST,OPTIONS","Access-Control-Allow-Headers":"Content-Type"};
function sb(){return createClient(Deno.env.get("SUPABASE_URL")??"",Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")??"");}
async function cfg(k:string){const{data}=await sb().from("system_config").select("value").eq("key",k).single();return data?.value??"";}

async function normalizarZona(zona:string|null):Promise<string|null>{
  if(!zona)return null;
  const{data}=await sb().rpc("normalizar_zona",{input_text:zona});
  return data??zona;
}

async function getClimaPorFecha(zona:string, fecha:string){
  const hoy=new Date().toISOString().split("T")[0];
  // Si es fecha histórica, no tenemos clima real de ese día
  // Marcamos como null para no contaminar el dataset
  if(fecha < hoy) return null;
  const zonaBase=zona.split("/")[0].trim();
  const{data:c}=await sb().from("senales").select("payload").eq("tipo","clima").ilike("zona",`%${zonaBase}%`).maybeSingle();
  if(!c){const{data:fb}=await sb().from("senales").select("payload").eq("tipo","clima").order("updated_at",{ascending:false}).limit(1).maybeSingle();return fb?.payload??null;}
  return c.payload;
}

async function getEventosPorFecha(fecha:string){
  const{data}=await sb().from("eventos").select("titulo").eq("activo",true).eq("fecha",fecha);
  return(data??[]).map((e:Record<string,string>)=>e.titulo);
}

Deno.serve(async(req:Request)=>{
  if(req.method==="OPTIONS")return new Response(null,{status:204,headers:CORS});

  const body=await req.json().catch(()=>({}));
  const{imagen_base64,conductor_id,plataforma_hint,fecha_override}=body;
  if(!imagen_base64)return new Response(JSON.stringify({error:"imagen_base64 requerida"}),{status:400,headers:{...CORS,"Content-Type":"application/json"}});

  const groqKey=await cfg("GROQ_API_KEY");
  if(!groqKey)return new Response(JSON.stringify({error:"GROQ_API_KEY no configurada"}),{status:500,headers:{...CORS,"Content-Type":"application/json"}});

  const esHistorico = fecha_override && fecha_override < new Date().toISOString().split("T")[0];

  const systemPrompt=`Extraé TODOS los viajes visibles en esta captura de pantalla de una app de ridesharing (Uber, DiDi, Cabify, InDrive) para conductores en Argentina.
${esHistorico ? `IMPORTANTE: Esta captura es del ${fecha_override}. Si ves fechas en la imagen que coinciden, usálas. Si no, usá ${fecha_override} para todos los viajes.` : ""}
Devolvé SOLO JSON sin markdown:
{"plataforma":"uber|cabify|didi|indrive|desconocido","viajes":[{"fecha":"YYYY-MM-DD o null","hora_inicio":"HH:MM o null","zona_origen":"barrio exacto o null","zona_destino":"barrio exacto o null","precio":numero o null,"distancia_km":numero o null,"duracion_min":numero o null}],"confianza":0-100}
Si no ves un dato claramente usá null. No inventes precios ni distancias.`;

  const groqRes=await fetch("https://api.groq.com/openai/v1/chat/completions",{
    method:"POST",
    headers:{"Content-Type":"application/json","Authorization":`Bearer ${groqKey}`},
    body:JSON.stringify({
      model:"meta-llama/llama-4-scout-17b-16e-instruct",
      max_tokens:1500,temperature:0.1,
      messages:[{role:"user",content:[
        {type:"text",text:systemPrompt},
        {type:"image_url",image_url:{url:`data:image/jpeg;base64,${imagen_base64}`}}
      ]}]
    })
  });

  if(!groqRes.ok){
    const err=await groqRes.json().catch(()=>({}));
    return new Response(JSON.stringify({error:`Groq error: ${err?.error?.message??groqRes.status}`}),{status:500,headers:{...CORS,"Content-Type":"application/json"}});
  }

  const groqData=await groqRes.json();
  const raw=groqData?.choices?.[0]?.message?.content??"{}";
  let parsed:Record<string,unknown>;
  try{const m=raw.match(/\{[\s\S]*\}/);parsed=m?JSON.parse(m[0]):{};}catch{parsed={};}

  const viajes=(parsed.viajes as Record<string,unknown>[])??[];
  const plataforma=plataforma_hint??parsed.plataforma??"desconocido";

  if(!viajes.length)return new Response(JSON.stringify({ok:false,error:"No se encontraron viajes en la imagen",raw_ocr:raw,confianza:parsed.confianza??0}),{headers:{...CORS,"Content-Type":"application/json"}});

  const client=sb();
  const guardados:unknown[]=[];
  const hoy=new Date().toISOString().split("T")[0];

  for(const v of viajes){
    // Prioridad: fecha del viaje en imagen > fecha_override > hoy
    const fecha=(v.fecha as string) ?? fecha_override ?? hoy;

    const zonaOrigenNorm=await normalizarZona(v.zona_origen as string|null);
    const zonaDestinoNorm=await normalizarZona(v.zona_destino as string|null);

    // Para datos históricos: clima = null (no tenemos el clima de ese día)
    const climaPayload=zonaOrigenNorm?await getClimaPorFecha(zonaOrigenNorm,fecha):null;
    const eventos=await getEventosPorFecha(fecha);

    let diaSemana:number|null=null;
    if(fecha){const d=new Date(fecha+"T12:00:00");diaSemana=isNaN(d.getTime())?null:d.getDay();}

    const row={
      conductor_id:conductor_id??null,
      plataforma:String(plataforma),
      zona_origen:zonaOrigenNorm,
      zona_destino:zonaDestinoNorm,
      precio:v.precio??null,
      distancia_km:v.distancia_km??null,
      duracion_min:v.duracion_min??null,
      hora_inicio:(v.hora_inicio as string)??null,
      dia_semana:diaSemana,
      fecha,
      clima_lluvia:climaPayload?.lluvia_ahora??null, // null = sin dato (histórico)
      clima_temp:climaPayload?.temperatura??null,
      eventos_activos:eventos.length?eventos:[],
      fuente:esHistorico?"screenshot_historico":"screenshot",
      raw_ocr:raw.slice(0,300),
    };

    const{data,error}=await client.from("viajes_historicos").insert(row).select().single();
    if(!error&&data)guardados.push(data);
  }

  if(guardados.length>0){
    await client.rpc("refresh_demanda_patrones").catch(()=>{});
  }

  return new Response(JSON.stringify({
    ok:true,
    viajes_extraidos:viajes.length,
    viajes_guardados:guardados.length,
    plataforma,
    confianza:parsed.confianza??0,
    es_historico:!!esHistorico,
    viajes:guardados,
  }),{headers:{...CORS,"Content-Type":"application/json"}});
});
