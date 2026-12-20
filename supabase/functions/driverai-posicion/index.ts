import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Methods":"POST,OPTIONS","Access-Control-Allow-Headers":"Content-Type"};
function sb(){return createClient(Deno.env.get("SUPABASE_URL")??"",Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")??"")};
async function cfg(k:string){const{data}=await sb().from("system_config").select("value").eq("key",k).single();return data?.value??""}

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

Deno.serve(async(req:Request)=>{
  if(req.method==="OPTIONS")return new Response(null,{status:204,headers:CORS});

  const body=await req.json().catch(()=>({}));
  const{zona_actual,plataforma="todas"}=body;
  if(!zona_actual)return new Response(JSON.stringify({error:"zona_actual requerida"}),{status:400,headers:{...CORS,"Content-Type":"application/json"}});

  const groqKey=await cfg("GROQ_API_KEY");
  const hora=new Date().getHours();
  const dia=new Date().getDay();

  const{data:ctx}=await sb().rpc("get_contexto_turno");

  const scoreActual=await getScoreZona(zona_actual,hora,dia,ctx??{},0);

  const zonasCercanas=getZonasCercanas(zona_actual).slice(0,5);
  const scoresPromises=zonasCercanas.map(async (z,i)=>({
    zona:z,
    score:await getScoreZona(z,hora,dia,ctx??{},i+1)
  }));
  const scoresZonas=await Promise.all(scoresPromises);
  const rankeadas=scoresZonas.sort((a,b)=>b.score-a.score);
  const mejor=rankeadas[0];

  const decision=mejor.score>scoreActual+1?"moverte":"quedarte";

  let tip="";
  if(groqKey){
    try{
      const dias=["domingo","lunes","martes","mi\u00e9rcoles","jueves","viernes","s\u00e1bado"];
      const r=await fetch("https://api.groq.com/openai/v1/chat/completions",{
        method:"POST",
        headers:{"Content-Type":"application/json","Authorization":`Bearer ${groqKey}`},
        body:JSON.stringify({model:"openai/gpt-oss-120b",max_tokens:400,temperature:0.3,reasoning_effort:"low",
          messages:[{
            role:"user",
            content:`Conductor en ${zona_actual}, score ${scoreActual}/10. ${decision==="moverte"?`Se recomienda ir a ${mejor.zona} (score ${mejor.score}/10)`:"Se recomienda quedarse"}. Son las ${hora}:00 del ${dias[dia]}. Clima: ${ctx?.clima?(ctx.clima as Record<string,unknown>).lluvia_ahora?"lluvia":"seco":"ok"}. Responde SOLO con una oracion de tip en rioplatense, sin explicar tu razonamiento, sin introducir la respuesta.`
          }]
        })
      });
      const d=await r.json();
      tip=(d?.choices?.[0]?.message?.content??"").trim();
    }catch{}
  }

  const espera=decision==="quedarte"
    ?Math.round(15/Math.max(scoreActual,1)*5)
    :Math.round(15/Math.max(mejor.score,1)*5);

  return new Response(JSON.stringify({
    ok:true,
    zona_actual,
    score_actual:scoreActual,
    decision,
    zona_recomendada:decision==="moverte"?mejor.zona:zona_actual,
    score_recomendado:decision==="moverte"?mejor.score:scoreActual,
    alternativas:rankeadas.slice(0,3),
    espera_estimada_min:espera,
    tip,
    clima:ctx?.clima,
    hay_partido:ctx?.hay_partido,
  }),{headers:{...CORS,"Content-Type":"application/json"}});
});
