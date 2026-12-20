-- PROPUESTA, no aplicada. Revisión: docs/AUDITORIA_SEGURIDAD.md (2026-12-20).
-- Proyecto compartido (aether-core): solo toca objetos de DriverAI.
-- Todas las funciones Edge driverai-* usan service_role, que ignora RLS y estos REVOKE.

-- 1) [CRÍTICO, SEC-01] system_config: ya cerrada y APLICADA el 2026-12-20 (ver
--    20261220_driverai_cerrar_system_config.sql). Pendiente del propietario: rotar las 3 claves.

-- 2) [ALTO, SEC-04] Límite de uso genérico para funciones con costo (LLM). Mismo diseño que
--    driverai_copiloto_uso: cliente = hash, nunca IP ni identificador en claro.
create table if not exists public.driverai_uso (
  dia date not null default (now() at time zone 'America/Argentina/Buenos_Aires')::date,
  funcion text not null check (length(funcion) <= 40),
  cliente text not null check (length(cliente) <= 64),
  n integer not null default 0,
  primary key (dia, funcion, cliente)
);
alter table public.driverai_uso enable row level security;
revoke all on public.driverai_uso from anon, authenticated;

create or replace function public.driverai_contar(p_funcion text, p_cliente text, p_limite_cliente int, p_limite_total int)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
  v_dia date := (now() at time zone 'America/Argentina/Buenos_Aires')::date;
  v_n int;
  v_total int;
begin
  select coalesce(sum(n), 0) into v_total from driverai_uso where dia = v_dia and funcion = p_funcion;
  if v_total >= p_limite_total then return false; end if;
  insert into driverai_uso(dia, funcion, cliente, n) values (v_dia, p_funcion, p_cliente, 1)
    on conflict (dia, funcion, cliente) do update set n = driverai_uso.n + 1
    returning n into v_n;
  return v_n <= p_limite_cliente;
end;
$$;
revoke all on function public.driverai_contar(text, text, int, int) from public, anon, authenticated;
grant execute on function public.driverai_contar(text, text, int, int) to service_role;

-- 3) [BAJO, SEC-10] search_path fijo en funciones DriverAI (advisor function_search_path_mutable).
--    pg_trgm y unaccent viven en public; pgcrypto en extensions.
alter function public.normalizar_zona(text) set search_path = public, extensions;
alter function public.buscar_conductor_por_telefono(text) set search_path = public;
alter function public.get_contexto_turno(date, integer, integer) set search_path = public, extensions;
alter function public.refresh_demanda_patrones() set search_path = public, extensions;

-- 4) [BAJO, SEC-11] Defensa en profundidad: RLS ya bloquea, pero anon/authenticated conservan
--    INSERT/UPDATE/DELETE/TRUNCATE por defecto (TRUNCATE no pasa por RLS). Dejar solo lectura
--    en tablas de referencia y nada en tablas con datos de conductores.
revoke all on public.conductores, public.turnos, public.viajes_historicos, public.senales_comunidad
  from anon, authenticated;
revoke insert, update, delete, truncate, references, trigger
  on public.eventos, public.lugares, public.zonas_canonicas, public.calendario_fijo,
     public.patrones_conocidos, public.aeropuertos_patrones, public.aeropuertos_info, public.senales
  from anon, authenticated;

-- 5) [INFO, advisor unindexed_foreign_keys] FK sin índice.
create index if not exists idx_senales_comunidad_conductor on public.senales_comunidad (conductor_id);

-- 6) [MEDIO, SEC-09] Retención: contadores de uso 35 días; señales vencidas 30 días;
--    texto crudo del OCR (puede traer datos de pasajeros) nunca más de 7 días.
create or replace function public.driverai_retencion()
returns void
language sql
security definer
set search_path = public
as $$
  delete from driverai_uso where dia < (now() at time zone 'America/Argentina/Buenos_Aires')::date - 35;
  delete from driverai_copiloto_uso where dia < (now() at time zone 'America/Argentina/Buenos_Aires')::date - 35;
  delete from senales_comunidad where expira_at < now() - interval '30 days';
  update viajes_historicos set raw_ocr = null where raw_ocr is not null and created_at < now() - interval '7 days';
$$;
revoke all on function public.driverai_retencion() from public, anon, authenticated;
grant execute on function public.driverai_retencion() to service_role;
-- pg_cron está instalado. Programar una vez aplicada la función:
-- select cron.schedule('driverai-retencion', '17 6 * * *', 'select public.driverai_retencion()');

-- Fuera de alcance (no DriverAI, avisar a su dueño): public.transacciones tiene RLS desactivado y
-- anon con SELECT/INSERT/UPDATE/DELETE; referencia conductores y guarda telegram_chat_id.
-- Sugerencia, NO incluida: alter table public.transacciones enable row level security;
