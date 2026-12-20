// Driver AI — aeropuertos (endurecido, PROPUESTA 2026-12-20; ver docs/AUDITORIA_SEGURIDAD.md).
// Cambios vs. v1 desplegada: corrige ReferenceError en cuandoSalir (variable inexistente
// minutosHastaPicoMin), solo GET y CORS por lista. Sin LLM: no necesita límite de costo.
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

/** Hora local de Buenos Aires: el runtime y la base corren en UTC. */
function ahoraBA(): { fecha: string; hora: number; minuto: number; dia: number } {
  const p = Object.fromEntries(new Intl.DateTimeFormat("en-CA", { timeZone: "America/Argentina/Buenos_Aires", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(new Date()).map((x) => [x.type, x.value]));
  const fecha = `${p.year}-${p.month}-${p.day}`;
  return { fecha, hora: Number(p.hour), minuto: Number(p.minute), dia: new Date(`${fecha}T12:00:00Z`).getUTCDay() };
}

const ORIGENES=(Deno.env.get("DRIVERAI_CORS_ORIGINS")??"https://driverai-ba.lovable.app").split(",").map(x=>x.trim()).filter(Boolean);
function corsDe(req:Request):Record<string,string>{
  const h:Record<string,string>={Vary:"Origin"};
  const o=req.headers.get("origin");
  if(o&&ORIGENES.includes(o)){h["Access-Control-Allow-Origin"]=o;h["Access-Control-Allow-Methods"]="GET,OPTIONS";h["Access-Control-Allow-Headers"]="Content-Type";}
  return h;
}
function sb(){return createClient(Deno.env.get("SUPABASE_URL")??"",Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")??"")};

function proximoPico(patrones:{hora_inicio:number,hora_fin:number,intensidad:string}[], horaActual:number){
  // Buscar próximo período de alta intensidad
  const altas=patrones.filter(p=>p.intensidad==="alta");
  const proxima=altas.find(p=>p.hora_inicio>horaActual)
    ??altas.find(p=>p.hora_inicio+24>horaActual); // siguiente día
  return proxima;
}

function minutosHastaPico(hora_inicio_pico:number, horaActual:number, minutoActual:number):number{
  if(hora_inicio_pico>horaActual){
    return (hora_inicio_pico-horaActual)*60-minutoActual;
  }
  // Pico mañana
  return (24-horaActual+hora_inicio_pico)*60-minutoActual;
}

function estadoActual(patrones:{hora_inicio:number,hora_fin:number,intensidad:string,pax_estimados:number,notas:string}[], hora:number){
  return patrones.find(p=>hora>=p.hora_inicio&&hora<p.hora_fin)
    ??patrones[patrones.length-1];
}

function cuandoSalir(tiempoViajeMin:number, minutosHastaPicoVal:number):string{
  const salirEnMinutos=Math.max(0,Math.round(minutosHastaPicoVal-tiempoViajeMin-10));
  if(salirEnMinutos<=0)return"Salir AHORA";
  if(salirEnMinutos<60)return`Salir en ${salirEnMinutos} min`;
  const h=Math.floor(salirEnMinutos/60);
  const m=salirEnMinutos%60;
  return`Salir en ${h}h ${m>0?m+"min":""}`;
}

Deno.serve(async(req:Request)=>{
  const CORS=corsDe(req);
  if(req.method==="OPTIONS")return new Response(null,{status:204,headers:CORS});
  if(req.method!=="GET")return new Response(JSON.stringify({ok:false,error:"Usá GET"}),{status:405,headers:{...CORS,"Content-Type":"application/json"}});

  const ba = ahoraBA();
  const hora  = ba.hora;
  const minuto= ba.minuto;
  const client= sb();

  // Cargar datos de los dos aeropuertos en paralelo
  const[{data:aepPat},{data:ezePat},{data:infos}]=await Promise.all([
    client.from("aeropuertos_patrones").select("*").eq("codigo","AEP").order("hora_inicio"),
    client.from("aeropuertos_patrones").select("*").eq("codigo","EZE").order("hora_inicio"),
    client.from("aeropuertos_info").select("*"),
  ]);

  // Clima para multiplicador
  const{data:climaData}=await client.from("senales").select("payload").eq("tipo","clima").order("updated_at",{ascending:false}).limit(1).maybeSingle();
  const clima=climaData?.payload as Record<string,unknown>|null;
  const lluvia=Boolean(clima?.lluvia_ahora)||(Number(clima?.prob_lluvia_3h)>=50);

  function procesar(patrones:Record<string,unknown>[],info:Record<string,unknown>){
    if(!patrones?.length||!info)return null;

    const pat=patrones as {hora_inicio:number,hora_fin:number,intensidad:string,pax_estimados:number,notas:string}[];
    const estado=estadoActual(pat,hora);
    const pico=proximoPico(pat,hora);
    const minsHastaPico=pico?minutosHastaPico(pico.hora_inicio,hora,minuto):null;
    const salidaRecomendada=minsHastaPico!==null
      ?cuandoSalir(Number(info.tiempo_viaje_min),minsHastaPico)
      :"Esperar próximo pico";

    // Multiplicador lluvia: más demanda en aeropuertos con lluvia
    const multLluvia=lluvia?1.3:1.0;
    const paxEfectivos=Math.round((estado.pax_estimados||0)*multLluvia);

    // Score del momento (0-10)
    let score=estado.intensidad==="alta"?9:estado.intensidad==="media"?6:3;
    if(lluvia)score=Math.min(10,score+1);

    // Tarifa con inflación de lluvia
    const tarifaMin=Math.round(Number(info.tarifa_min_pesos)*(lluvia?1.2:1));
    const tarifaMax=Math.round(Number(info.tarifa_max_pesos)*(lluvia?1.2:1));

    return{
      codigo:info.codigo,
      nombre:info.nombre,
      tipo:info.tipo,
      estado_actual:estado.intensidad,
      notas_estado:estado.notas,
      pax_estimados:paxEfectivos,
      score,
      proximo_pico:pico?{
        hora_inicio:pico.hora_inicio,
        hora_fin:pico.hora_fin,
        en_minutos:minsHastaPico,
      }:null,
      salida_recomendada:salidaRecomendada,
      tiempo_viaje_min:info.tiempo_viaje_min,
      espera_cola_min:estado.intensidad==="alta"
        ?info.espera_cola_pico
        :info.espera_cola_normal,
      tarifa_min:tarifaMin,
      tarifa_max:tarifaMax,
      distancia_km:info.distancia_centro_km,
      lluvia_activa:lluvia,
    };
  }

  const aepInfo=infos?.find((i:Record<string,unknown>)=>i.codigo==="AEP");
  const ezeInfo=infos?.find((i:Record<string,unknown>)=>i.codigo==="EZE");

  const aep=procesar(aepPat??[],aepInfo);
  const eze=procesar(ezePat??[],ezeInfo);

  return new Response(JSON.stringify({
    ok:true,hora,minuto,lluvia,
    aeropuertos:[aep,eze].filter(Boolean),
  }),{headers:{...CORS,"Content-Type":"application/json"}});
});
