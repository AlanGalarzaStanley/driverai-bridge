# Auditoría de seguridad — backend y cliente (2026-12-20)

Alcance: funciones Edge `driverai-*` del proyecto Supabase `bzjvfexqqxeccmbxwipe` (compartido con otras apps; solo se revisaron objetos de DriverAI), tablas y funciones SQL de DriverAI, advisors de Supabase y la app Android de este repo. Revisión de código desplegado (`get_edge_function`), consultas SQL de solo lectura (conteos y metadatos, sin leer valores de claves ni datos personales) y lectura del código del cliente. No se llamó a las funciones productivas.

Código desplegado versionado en `supabase/functions/<nombre>/index.ts` (commit "versionar código desplegado"). No había claves literales en ninguna función: todas leen `GROQ_API_KEY` de `system_config` y la service role de `Deno.env`.

Uso observado (logs de las últimas 24 h): solo `driverai-posicion` y `driverai-copiloto`, una llamada cada una. La app Android usa `driverai-reporte`, `driverai-posicion` y `driverai-copiloto`; `driverai-proxy`, `-ocr`, `-registro` y `-aeropuerto` no tienen cliente en este repo.

Datos al 2026-12-20 (conteos): `conductores` 1 fila (con teléfono, sin PIN), `viajes_historicos` 0, `turnos` 0, `senales_comunidad` 1, `driverai_copiloto_uso` 51.

## Resumen por severidad

| ID | Severidad | Hallazgo | Estado |
|---|---|---|---|
| SEC-01 | Crítica | `system_config` legible y modificable con la clave pública (3 claves de proveedores) | Cierre **aplicado** 2026-12-20; rotación de claves **pendiente del propietario** |
| SEC-02 | Alta | `driverai-registro`: `GET ?tel=` y alta con teléfono existente devuelven `id` y `qr_token` sin PIN | **Desplegado** 2026-12-20 (v3, en 410) |
| SEC-03 | Alta | `driverai-proxy`: clave por defecto `driverai-dev` y reenvío del cuerpo entero a Groq | **Desplegado** 2026-12-20 (v6, en 410) |
| SEC-04 | Alta | `driverai-reporte`, `-posicion`, `-ocr`, `-proxy` llaman a Groq sin límite de uso | Ocr y proxy apagados (desplegado); reporte y posición: propuesta |
| SEC-05 | Media | `driverai-registro`: PIN en claro, sin límite de intentos ni validación | **Desplegado** 2026-12-20 (v3, en 410) |
| SEC-06 | Media | `driverai-ocr`: acepta `conductor_id` del cliente, guarda y devuelve texto crudo del modelo, sin tope de imagen | **Desplegado** 2026-12-20 (v4, en 410) |
| SEC-07 | Media | Sin tope de tamaño de cuerpo ni validación de entrada; errores que reenvían mensajes de la base o del proveedor | Propuesta |
| SEC-08 | Media | Límite por cliente evitable (id de instalación y `x-forwarded-for` los manda el cliente) | Mitigado por tope total; documentado |
| SEC-09 | Media | Sin retención definida para contadores, señales y `raw_ocr` | Propuesta |
| SEC-10 | Baja | `search_path` mutable en 4 funciones DriverAI | Propuesta |
| SEC-11 | Baja | anon/authenticated conservan INSERT/UPDATE/DELETE/TRUNCATE sobre tablas DriverAI (RLS bloquea salvo TRUNCATE) | Propuesta |
| SEC-12 | Baja | CORS `*` en todas las funciones salvo copiloto | Propuesta |
| SEC-13 | Baja (funcional) | `driverai-aeropuerto` falla con `ReferenceError` (`minutosHastaPicoMin` no existe) | Propuesta |
| SEC-14 | Info | Cliente Android: sin secretos, solo HTTPS, sin logs, backup desactivado | Correcto; mejora menor aplicada en código |
| SEC-15 | Info (fuera de alcance) | `public.transacciones` (no DriverAI) con RLS desactivado y anon con CRUD; referencia `conductores` | Avisar al dueño |

## Detalle

### SEC-01 · `system_config` expuesta (Crítica)
- **Evidencia:** política `config_service_only` `FOR ALL TO public USING (true) WITH CHECK (true)` y grants SELECT/INSERT/UPDATE a `anon`. Con `set local role anon` se contaron 3 de 3 filas visibles: `GROQ_API_KEY`, `SERPER_API_KEY`, `FOURSQUARE_API_KEY` (no se leyeron valores). La clave anon es pública, así que cualquiera podía leerlas o reemplazarlas.
- **Arreglo:** `drop policy config_service_only`, RLS activo, `revoke all ... from anon, authenticated` (`supabase/migrations/20261220_driverai_cerrar_system_config.sql`).
- **Estado:** aplicado en producción el 2026-12-20 por el agente raíz; verificado con la clave pública (SELECT y PATCH devuelven 42501) y `driverai-copiloto` sigue respondiendo. **Pendiente del propietario:** rotar las 3 claves en Groq, Serper y Foursquare, y cargar los valores nuevos con service_role. Hay que asumirlas expuestas.

### SEC-02 · Toma de cuenta en `driverai-registro` (Alta)
- **Evidencia:** `GET ?tel=` devuelve `id`, `nombre`, `zona`, `qr_token` y `tiene_pin` de cualquier teléfono, sin PIN. `POST` de registro con un teléfono existente devuelve el registro existente con `qr_token` (`ya_existe:true`). Cualquiera que sepa un teléfono obtiene la identidad del conductor.
- **Arreglo:** se elimina `GET ?tel=`; el alta con teléfono existente responde 409 sin datos; recuperar la cuenta exige `verificar_pin`. Función desactivada salvo `DRIVERAI_REGISTRO_HABILITADO=1` porque no tiene cliente.

### SEC-03 · `driverai-proxy` como relé abierto (Alta)
- **Evidencia:** `DRIVERAI_SECRET ?? "driverai-dev"` (si la variable falta, la clave es conocida; no se pudo verificar si está configurada) y `body: JSON.stringify({ ...reqBody, messages })`: el cliente elige modelo, `max_tokens` y cualquier parámetro con la clave de Groq del proyecto. La respuesta del proveedor se reenvía tal cual. No hay SSRF: la URL de destino es fija.
- **Arreglo:** desactivada salvo `DRIVERAI_PROXY_HABILITADO=1` y `DRIVERAI_SECRET` de ≥ 24 caracteres; comparación en tiempo constante; modelo por lista, `max_tokens` ≤ 800, ≤ 8 mensajes de ≤ 6000 caracteres; límite diario; respuesta reducida a `choices`/`usage`/`model`.

### SEC-04 · Costo sin límite (Alta)
- **Evidencia:** `driverai-reporte` (gpt-oss-120b, 1800 tokens), `-posicion` (400 tokens), `-ocr` (visión, 1500 tokens) y `-proxy` llaman a Groq en cada pedido, con `verify_jwt=false` y sin contador. Solo `-copiloto` tiene límite (`driverai_copiloto_contar`).
- **Arreglo:** tabla y función genéricas `driverai_uso` / `driverai_contar(funcion, cliente, limite_cliente, limite_total)` (migración propuesta). Límites por defecto, configurables por variable de entorno: reporte 60/3000 por día, posición 120/4000, ocr 20/200, proxy 100/1000. Reporte y posición, si se supera el límite o el contador no está disponible, **responden igual sin la parte del LLM** (`llm: "limite"`, `tip: ""`), así la app no se rompe. Reporte además cachea 5 min por hora/plataforma/zonas.

### SEC-05 · PIN en claro (Media)
- **Evidencia:** `pin: pin ?? null` se inserta tal cual; `verificar_pin` filtra `.eq("pin", pin)` sin límite de intentos. Hoy no hay PINs guardados (0 filas).
- **Arreglo:** PIN de 4–6 dígitos guardado como `pbkdf2$60000$sal$hash` (WebCrypto, SHA-256, sal de 16 bytes) en la misma columna, sin cambio de esquema; comparación en tiempo constante; 5 intentos por teléfono y 20 por cliente por día; migración automática si apareciera un PIN heredado en claro. Probado localmente (hash y verificación correcta/incorrecta).

### SEC-06 · `driverai-ocr` (Media)
- **Evidencia:** escribe en `viajes_historicos` con el `conductor_id` que mande el cliente (sin autenticación), guarda `raw_ocr` (300 caracteres del modelo) y lo devuelve en errores; imagen sin tope. Choca con la regla de AGENTS.md de no enviar capturas al backend.
- **Arreglo:** desactivada salvo `DRIVERAI_OCR_HABILITADO=1`; `conductor_id` siempre null; `raw_ocr` nunca se guarda ni se devuelve; imagen ≤ 2 MB en base64 válido; fechas, horas y números acotados; hasta 30 viajes.

### SEC-07 · Entrada, tamaño y errores (Media)
- **Evidencia:** ninguna función acota el cuerpo; `registro` devuelve `error.message` de Postgres; `ocr` devuelve `err.error.message` del proveedor; `reporte` expone `groq_status` y `groq_raw_len`.
- **Arreglo:** cuerpo ≤ 2–8 KB según la función (≤ 2 MB en OCR), validación de tipos y largos, métodos explícitos (405), errores genéricos en español y detalle solo en logs del servidor (sin claves).

### SEC-08 · Identificación del cliente para límites (Media)
- **Evidencia:** el límite por cliente usa el hash de `X-DriverAI-Install` (lo genera la app) o del primer valor de `x-forwarded-for`. Ambos los puede elegir quien llama, así que el tope por cliente se puede evitar.
- **Mitigación:** el tope **total** diario por función es el control real de costo. Para un control fuerte hace falta autenticación (por ejemplo, Supabase Auth anónimo + `verify_jwt=true`), que es un cambio de producto. La app ahora manda el id de instalación también a reporte y posición (antes solo al copiloto), para que conductores detrás de la misma IP no compartan cupo.

### SEC-09 · Retención (Media)
- **Arreglo:** `driverai_retencion()` (propuesta): borra contadores de uso de más de 35 días, señales comunitarias vencidas hace más de 30 días y deja `raw_ocr` en null a los 7 días. `pg_cron` está instalado; la programación queda comentada en la migración.

### SEC-10 a SEC-12 (Bajas)
- `search_path` fijo para `normalizar_zona`, `buscar_conductor_por_telefono`, `get_contexto_turno` y `refresh_demanda_patrones` (advisor `function_search_path_mutable`).
- `revoke` de escritura (y TRUNCATE, que RLS no cubre) a anon/authenticated en tablas DriverAI. Con RLS ya activo no cambia el comportamiento de PostgREST; es defensa en profundidad.
- CORS: la app nativa no usa CORS. Se pasa de `*` a una lista (`DRIVERAI_CORS_ORIGINS`, por defecto `https://driverai-ba.lovable.app`).
- Advisor de performance: se agrega índice para la FK `senales_comunidad.conductor_id`. Hay 21 índices DriverAI sin uso; no se borran porque las tablas casi no tienen datos todavía.
- Advisor `rls_enabled_no_policy` en `conductores`, `turnos`, `viajes_historicos`, `senales_comunidad` y `driverai_copiloto_uso`: es intencional (solo service_role).

### SEC-13 · `driverai-aeropuerto` roto (Baja, funcional)
- **Evidencia:** `cuandoSalir` usa `minutosHastaPicoMin`, que no existe; `deno check` del código desplegado lo marca (TS2552). En ejecución lanza `ReferenceError` cada vez que hay un próximo pico (por lectura de código; no se llamó a la función).
- **Arreglo:** usar el parámetro `minutosHastaPicoVal`; solo GET.

### SEC-14 · Cliente Android (Info)
- Sin secretos: la app solo conoce `BACKEND_BASE_URL` (HTTPS) y no usa la clave anon; el escáner de la CI cubre valores de claves y menciones del rol de servicio.
- Red: `usesCleartextTraffic="false"`, sin `TrustManager`/`HostnameVerifier` propios ni WebView. No hay `network_security_config`; con targetSdk 35 y cleartext desactivado no hace falta.
- Componentes: solo `MainActivity` es exportada (launcher y `SEND text/plain`, con texto recortado a `AiReport.MAX_INPUT_CHARS` y confirmación del conductor). `EXTRA_TAB` externo solo cambia de pestaña. Servicios no exportados; el de accesibilidad exige `BIND_ACCESSIBILITY_SERVICE`. `PendingIntent` con `FLAG_IMMUTABLE`.
- Permisos: INTERNET, SYSTEM_ALERT_WINDOW (tarjeta opcional), FOREGROUND_SERVICE(+MEDIA_PROJECTION) y POST_NOTIFICATIONS; coherentes con `docs/ANDROID_PERMISSIONS.md`. Sin ubicación ni contactos.
- Logs: no hay llamadas a `android.util.Log`, `println` ni `printStackTrace` en `app/src/main`.
- Backup: `allowBackup="false"` y reglas de extracción que excluyen todo.
- Release con `isMinifyEnabled = false` (el piloto distribuye debug firmado); no es un problema de secretos.

### SEC-15 · `transacciones` (fuera de alcance)
- RLS desactivado y anon con SELECT/INSERT/UPDATE/DELETE; tiene `conductor_id` (FK a `conductores`), `telegram_chat_id` e importes. Hoy 0 filas. Pertenece a otra app del proyecto: no se incluye en la migración; hay que avisar a su dueño.

## Qué hay que aplicar y desplegar (pendiente de autorización)

Orden: primero la migración (crea `driverai_contar`), después las funciones. Si se despliegan antes, reporte y posición responden sin LLM y proxy/ocr devuelven 429.

Ya desplegadas el 2026-12-20 (commit `e9e3385`): `driverai-registro` v3, `driverai-proxy` v6 y `driverai-ocr` v4. Verificado por el agente raíz: las tres responden 410 "Función desactivada" y el copiloto sigue ok. Quedan así hasta que alguien defina `*_HABILITADO=1` (y `DRIVERAI_SECRET` en el proxy); para volver a usarlas hace falta antes la migración (`driverai_contar`).

1. Migración `supabase/migrations/20261220_driverai_endurecimiento_seguridad.sql`.
2. Funciones: `driverai-reporte`, `driverai-posicion`, `driverai-aeropuerto`, `driverai-copiloto` (con `verify_jwt=false`, como hoy).
3. Opcional: `select cron.schedule('driverai-retencion', '17 6 * * *', 'select public.driverai_retencion()');`
4. Propietario: rotar `GROQ_API_KEY`, `SERPER_API_KEY` y `FOURSQUARE_API_KEY`.

Contrato con la app: reporte y posición conservan todos los campos que lee `DriverAiApi` (se quitan solo `groq_status` y `groq_raw_len`, que la app no usa; se agrega `llm`). Hay pruebas unitarias para la respuesta sin LLM y para el encabezado de instalación.
