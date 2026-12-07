-- PENDIENTE DE AUTORIZACIÓN DEL PROPIETARIO (no aplicada).
-- Cierra el acceso público (clave anon) a datos personales de conductores.
-- Todas las funciones driverai-* usan service_role, que ignora RLS; la web driverai-ba.lovable.app no consulta Supabase.
alter table public.conductores enable row level security;
alter table public.turnos enable row level security;
alter table public.viajes_historicos enable row level security;
alter table public.senales_comunidad enable row level security;
do $$
declare t text;
begin
  foreach t in array array['eventos','lugares','zonas_canonicas','calendario_fijo','patrones_conocidos','aeropuertos_patrones','aeropuertos_info','senales'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('drop policy if exists driverai_lectura_publica on public.%I', t);
    execute format('create policy driverai_lectura_publica on public.%I for select to anon, authenticated using (true)', t);
  end loop;
end $$;
revoke select on public.demanda_patrones from anon, authenticated;
revoke execute on function public.buscar_conductor_por_telefono(text) from public, anon, authenticated;
revoke execute on function public.get_contexto_turno(date, integer, integer) from public, anon, authenticated;
revoke execute on function public.refresh_demanda_patrones() from public, anon, authenticated;
grant execute on function public.buscar_conductor_por_telefono(text) to service_role;
grant execute on function public.get_contexto_turno(date, integer, integer) to service_role;
grant execute on function public.refresh_demanda_patrones() to service_role;
