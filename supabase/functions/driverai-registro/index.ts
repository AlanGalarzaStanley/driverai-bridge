import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS = {
  "Access-Control-Allow-Origin":"*",
  "Access-Control-Allow-Methods":"GET,POST,OPTIONS",
  "Access-Control-Allow-Headers":"Content-Type"
};
const json=(d:unknown,s=200)=>new Response(JSON.stringify(d),{status:s,headers:{...CORS,"Content-Type":"application/json"}});
function sb(){return createClient(Deno.env.get("SUPABASE_URL")??"",Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")??"");}
function normTel(t:string){return t.replace(/[^0-9]/g,"");}

Deno.serve(async(req:Request)=>{
  if(req.method==="OPTIONS")return new Response(null,{status:204,headers:CORS});
  const url=new URL(req.url);

  // GET ?qr=TOKEN — buscar por QR
  if(req.method==="GET"){
    const qr=url.searchParams.get("qr");
    const tel=url.searchParams.get("tel");

    if(qr){
      const{data}=await sb().from("conductores")
        .select("id,nombre,zona,qr_token,plataformas")
        .eq("qr_token",qr).eq("activo",true).single();
      return json(data??{error:"no encontrado"});
    }

    if(tel){
      const norm=normTel(tel);
      const{data}=await sb().from("conductores")
        .select("id,nombre,zona,qr_token,plataformas,pin")
        .eq("telefono_norm",norm).eq("activo",true).single();
      if(!data)return json({error:"tel_no_encontrado"},404);
      // No devolver el PIN, solo confirmar que existe
      return json({id:data.id,nombre:data.nombre,zona:data.zona,
        qr_token:data.qr_token,plataformas:data.plataformas,
        tiene_pin:!!data.pin});
    }
    return json({error:"qr o tel requerido"},400);
  }

  // POST — registrar o recuperar
  const body=await req.json().catch(()=>({}));
  const{action="registro"}=body;

  // Verificar PIN para recuperación
  if(action==="verificar_pin"){
    const{telefono,pin}=body;
    if(!telefono||!pin)return json({error:"telefono y pin requeridos"},400);
    const norm=normTel(telefono);
    const{data}=await sb().from("conductores")
      .select("id,nombre,zona,qr_token,plataformas")
      .eq("telefono_norm",norm).eq("pin",pin).eq("activo",true).single();
    if(!data)return json({error:"pin_incorrecto"},401);
    await sb().from("conductores").update({last_seen:new Date().toISOString()}).eq("id",data.id);
    return json(data);
  }

  // Registro nuevo
  const{nombre,telefono,zona,plataformas,pin}=body;
  if(!nombre)return json({error:"nombre requerido"},400);

  const telNorm=telefono?normTel(telefono):null;

  // Si tiene teléfono, verificar si ya existe
  if(telNorm){
    const{data:existing}=await sb().from("conductores")
      .select("id,nombre,zona,qr_token,plataformas")
      .eq("telefono_norm",telNorm).eq("activo",true).single();
    if(existing)return json({...existing,ya_existe:true});
  }

  const{data,error}=await sb().from("conductores").insert({
    nombre, telefono, zona, plataformas:plataformas??[],
    telefono_norm:telNorm,
    pin:pin??null,
    last_seen:new Date().toISOString(),
  }).select("id,nombre,zona,qr_token,plataformas").single();

  if(error)return json({error:error.message},500);
  return json(data);
});
