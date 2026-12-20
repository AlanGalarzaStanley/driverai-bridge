-- APLICADA en producción el 2026-12-20 (migración "cerrar_system_config"), hallazgo SEC-01.
-- Antes: política config_service_only (FOR ALL, rol public, USING true) + grants a anon: la clave
-- pública leía y modificaba GROQ_API_KEY, SERPER_API_KEY y FOURSQUARE_API_KEY.
-- Verificado después con la clave pública: SELECT y PATCH devuelven 42501; driverai-copiloto sigue ok.
drop policy if exists config_service_only on public.system_config;
alter table public.system_config enable row level security;
revoke all on public.system_config from anon, authenticated;
-- Pendiente del propietario: rotar las 3 claves en sus proveedores (asumirlas expuestas).
