-- Límite de uso del copiloto con IA. Solo accesible con service_role (la función Edge).
create table if not exists public.driverai_copiloto_uso (
  dia date not null default (now() at time zone 'America/Argentina/Buenos_Aires')::date,
  cliente text not null,  -- hash, no IP ni identificador en claro
  n integer not null default 0,
  primary key (dia, cliente)
);
alter table public.driverai_copiloto_uso enable row level security;
revoke all on public.driverai_copiloto_uso from anon, authenticated;

create or replace function public.driverai_copiloto_contar(p_cliente text, p_limite_cliente int, p_limite_total int)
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
  select coalesce(sum(n), 0) into v_total from driverai_copiloto_uso where dia = v_dia;
  if v_total >= p_limite_total then return false; end if;
  insert into driverai_copiloto_uso(dia, cliente, n) values (v_dia, p_cliente, 1)
    on conflict (dia, cliente) do update set n = driverai_copiloto_uso.n + 1
    returning n into v_n;
  return v_n <= p_limite_cliente;
end;
$$;
revoke all on function public.driverai_copiloto_contar(text, int, int) from public, anon, authenticated;
grant execute on function public.driverai_copiloto_contar(text, int, int) to service_role;
