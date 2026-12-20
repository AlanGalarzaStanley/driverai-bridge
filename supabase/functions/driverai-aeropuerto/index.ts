import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Methods":"GET,OPTIONS","Access-Control-Allow-Headers":"Content-Type"};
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
  const salirEnMinutos=Math.max(0,minutosHastaPicoMin-tiempoViajeMin-10);
  if(salirEnMinutos<=0)return"Salir AHORA";
  if(salirEnMinutos<60)return`Salir en ${salirEnMinutos} min`;
  const h=Math.floor(salirEnMinutos/60);
  const m=salirEnMinutos%60;
  return`Salir en ${h}h ${m>0?m+"min":""}`;
}

Deno.serve(async(req:Request)=>{
  if(req.method==="OPTIONS")return new Response(null,{status:204,headers:CORS});

  const hora  = new Date().getHours();
  const minuto= new Date().getMinutes();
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
