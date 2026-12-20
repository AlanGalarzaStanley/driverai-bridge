# Decisiones de producto/ingeniería

## 2026-11-27 — Cobro en un toque

- **Decisión:** Permitir pasar de `ACCEPTED` a `PAID` en una sola acción (`confirmCollected`) con el monto de la oferta precargado.
- **Por qué:** El chofer no puede hacer 6 pasos al volante. El ingreso sigue requiriendo confirmación humana.
- **Alternativa descartada:** Mantener COMPLETED obligatorio; generaba fricción sin valor.
- **Riesgo:** Confirmar el monto de la oferta cuando el cobro real difiere. Mitigación: botón «Otro monto / más tarde» y corrección en Registro.

## 2026-11-27 — No auto-aceptar viajes

- Sin cambios: la app nunca toca la UI de Uber/DiDi/Cabify/inDrive.

## 2026-12-06 — Candidata piloto `release/piloto-2026-12-06`

### D-F0-01 · Base e integración
- **Decisión:** rama propia desde `feature/v2-necesaria` (`88301a1`) + merge `--no-ff` de `fix/radar-final-polish` (`cc7176b`, idéntica a `product/copiloto-unificado-2026-12-04`, PR #15/#16).
- **Por qué:** era la línea más completa (copiloto unificado + mapa nativo) y ya pasaba unitarias; las otras ramas de Radar tenían el mismo `RadarMapGeo`.
- **Descartado:** `fix/lectura-cobro-firma` (código anterior a v2, superado); solo se rescataron los nombres de secretos de firma. `fix/radar-map-visible-validation` (PR #14): su aviso de eventos sin ubicación se reimplementó dentro del Radar único.
- **Consecuencia:** PR #14, #15 y #16 quedan cubiertas por esta PR; se pueden cerrar después de revisarla.

### D-F1-01 · Tres estados de reconocimiento
- **Decisión:** el parser devuelve OFERTA / INCOMPLETA / NO_ES_OFERTA, con regla y campos encontrados/faltantes. Pantallas de ganancias, historial y actividad sin contexto de pedido se descartan.
- **Por qué:** distinguir “no hay oferta” de “hay oferta pero falta un dato” evita tanto tarjetas falsas como tarjetas con ceros inventados.
- **Consecuencia:** INCOMPLETA muestra “Revisar” y puede justificar un OCR; NO_ES_OFERTA nunca.

### D-F1-02 · OCR automático con motivo y espera creciente
- **Decisión:** el OCR automático solo corre con motivo (indicios de oferta, ventana nueva, cambio de contenido) y duplica la espera tras cada intento sin oferta (hasta 60 s). El OCR automático no muestra avisos de error; el manual sí.
- **Por qué:** antes se disparaba con cada cambio de contenido cada 4 s y mostraba errores en pantalla: batería y ruido.
- **Descartado:** apagar el OCR automático (perdía ofertas que accesibilidad no ve).

### D-F1-03 · Ocultar tarjeta cuando la oferta desaparece
- **Decisión:** tras 2 lecturas sin oferta dentro de la misma ventana, se oculta la tarjeta.
- **Por qué:** causa raíz del test intermitente del emulador (`accesibilidad_simulador_extremoAExtremo`): la tarjeta solo se limpiaba al cambiar de ventana y dependía del auto-ocultado de 25 s.

### D-F2-01 · Un solo Radar, geografía en un solo lugar
- **Decisión:** `RadarMapGeo` (datos) + `RadarMapLayout` (cálculo puro) + `RadarMapCard` (dibujo). El toque usa el mismo diseño calculado que el dibujo.
- **Por qué:** permite probar en JVM proyección, agua, separación, etiquetas y toques, y elimina el mapa con grilla/diagonales falsas.
- **Descartado:** WebView/Leaflet (requiere red, no se puede probar en CI, ya no está en esta base); “modo calles reales” (fuera de alcance del piloto).
- **Consecuencia:** encuadre núcleo lat −34.50…−34.74, lon −58.56…−58.20; San Isidro, Morón, Lomas, Ezeiza y La Plata van al borde con flecha y valor.

### D-F2-02 · Coordenadas de recintos aproximadas
- **Decisión:** se agregaron 12 recintos sin coordenadas propias (Ducó, Lanús, Florencio Sola, Maradona AJ, Vicente López, Tigre, Único LP, UNO, Bosque, Defensa, Centenario, Barracas) con precisión aproximada (±500 m).
- **Por qué:** sin ellas, sus eventos caían en el centro genérico de la zona.
- **Riesgo:** no se verificaron contra una fuente cartográfica oficial. Es un mapa esquemático; verificar antes de usar para navegación (no es su función).

### D-F2-03 · Paleta única de niveles
- **Decisión:** Muy alta ≥80 rojo, Alta ≥60 naranja, Media ≥35 amarillo, Baja <35 azul en mapa, leyenda, fichas y listas.
- **Descartado:** la paleta anterior (verde/menta para alto) que contradecía al mapa.

### D-F3-01 · Copia de seguridad
- **Decisión:** JSON versionado con SHA-256; reemplazo total en una transacción con copia previa para deshacer; no se exporta la clave deportiva.
- **Descartado:** fusionar registros (riesgo de duplicar cobros).

### D-F3-02 · Firma y binario validado
- **Decisión:** firma estable opcional vía secretos `DRIVERAI_KEYSTORE_BASE64`, `DRIVERAI_KEYSTORE_PASSWORD`, `DRIVERAI_KEY_ALIAS`, `DRIVERAI_KEY_PASSWORD`; sin secretos, firma debug. El emulador prueba el mismo APK que compila el job build.
- **Por qué:** antes el emulador recompilaba: el APK publicado no era exactamente el probado.
- **Riesgo abierto:** con firma estable, confirmar en la primera corrida que el APK de pruebas instrumentadas se firma con la misma clave.

### D-F4-01 · Paso “Probá el lector” en primeros pasos
- **Decisión:** 4 pasos; el nuevo abre la oferta de prueba y se marca solo cuando el lector automático reconoce una oferta (`readerVerifiedAt`).
- **Por qué:** el conductor confirma que el lector funciona en su teléfono antes de salir a trabajar.

### D-F5-01 · Copiloto con IA en el backend real (Groq)
- **Decisión:** desplegar `driverai-copiloto` usando la misma clave de Groq que ya usa `driverai-reporte` (leída en el servidor desde `system_config`) y el mismo modelo `openai/gpt-oss-120b`. Activarlo por defecto en la app con respaldo local.
- **Motivo:** el propietario pidió conectar la app al backend real con Groq y autorizó explícitamente el despliegue. Reutilizar la clave existente evita pedir secretos nuevos.
- **Resguardos:** límite diario por instalación (80) y total (1500); validación del contrato en servidor y en la app; prompt que prohíbe inventar demanda o ingresos y tratar el índice como cantidad; se puede apagar en Ajustes avanzados.

### D-F5-02 · Firma estable del piloto
- **Decisión:** clave RSA 2048 generada en el entorno del agente, cargada como secretos `DRIVERAI_*` de GitHub (autorización explícita del propietario). Copia de respaldo entregada al propietario fuera del repositorio.
- **Consecuencia:** quien tenga instalada una build con firma debug debe desinstalarla una vez (exportando antes la copia de seguridad). Desde esta build, las actualizaciones se instalan encima.

### D-F5-03 · Distribución a los 10 conductores
- **Decisión:** pre-release de GitHub `piloto-2026-12-06` marcada como pre-release y "piloto, no producción", con el APK validado por CI (mismo SHA-256 que probó el emulador).
- **Motivo:** los artefactos de Actions exigen cuenta de GitHub; un conductor no la tiene. El propietario autorizó la pre-release sabiendo que el repositorio es público.
- **No es** una release de producción ni distribución pública: no se marca como "latest", no se anuncia, y el texto lo aclara.

### D-F5-04 · Seguridad de tablas existentes (pendiente)
- **Hallazgo:** con la clave pública (anon) se pueden leer y escribir `conductores` (nombre, teléfono, PIN), `turnos`, `viajes_historicos` y otras tablas; y ejecutar `buscar_conductor_por_telefono`.
- **Propuesta:** `supabase/migrations/20261206_driverai_cerrar_tablas_privadas.sql` (RLS sin políticas en tablas privadas, lectura pública en tablas de referencia, revocar ejecución anon). Verificado que todas las funciones `driverai-*` usan `service_role` y que la web publicada no consulta Supabase.
- **Estado:** aplicada antes del 2026-12-20 (RLS activo, revocado EXECUTE anon). Pendiente detectado en la auditoría del 2026-12-20: `system_config` seguía abierta (ver D-F7-SEC-01).

### D-F5-05 · Escáner de secretos en dos niveles
- **Problema:** la corrida 157 falló porque el escáner prohibía la palabra `service_role` en todo el repo, y la función `driverai-copiloto` (servidor) la necesita para leer la clave de Groq.
- **Decisión:** los patrones de **valores** de claves (Groq, OpenAI, JWT, claves privadas) siguen prohibidos en todo el repo; los **nombres** del rol de servicio siguen prohibidos fuera de `supabase/`; y dentro de `supabase/` la clave de servicio solo puede aparecer como `Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")`. La regla sobre el cliente no se debilita.

## 2026-12-08 — Frescura de señales del Radar

- **Decisión:** distinguir fetchedAt (cuándo DriverAI obtuvo el dato) de sourceUpdatedAt (cuándo la fuente declara haberlo actualizado) y validUntil (vencimiento operativo de la señal).
- **Por qué:** un informe externo o una interrupción guardada no puede seguir influyendo en el índice solo porque el evento aún aparece en el horizonte. El estado “viejo” en la interfaz no alcanza si el motor lo sigue puntuando.
- **Regla inicial:** informe IA 6 h; clima de API 90 min; vuelos 2 h; cruceros 24 h; paros/cortes 6 h; eventos programados 48 h; feriados 7 días. Son límites conservadores de producto, no garantías de frescura de la fuente; se deben calibrar por proveedor.
- **Además:** cuando una señal tiene validUntil, no contribuye a ventanas futuras posteriores a ese instante, aunque siga vigente al momento de abrir el Radar.
- **Alternativas descartadas:** convertir la hora de consulta en “actualización de fuente”; tratar una fuente caída como cero eventos; conservar señales IA vencidas dentro del índice.
- **Consecuencia:** el Radar puede mostrar menos señales cuando están viejas. Eso es preferible a crear falsa precisión; la UI debe explicar el motivo y mantener la hora de consulta separada de la actualización de fuente.
- **Límite de datos en vivo:** el mapa de calor de Uber Driver se trata como observación manual del conductor hasta que exista un feed/API autorizado. No se presupone acceso privado ni se automatiza la app de transporte.

## 2026-12-20 — Auditoría de seguridad del backend (detalle en [AUDITORIA_SEGURIDAD.md](AUDITORIA_SEGURIDAD.md))

### D-F7-SEC-01 · `system_config` solo para service_role
- **Hallazgo:** una política `FOR ALL TO public USING (true)` dejaba leer y modificar las claves de Groq, Serper y Foursquare con la clave anon.
- **Decisión:** sin políticas y sin grants para anon/authenticated. **Aplicada** el 2026-12-20. Las 3 claves se consideran expuestas: rotarlas es acción pendiente del propietario.

### D-F7-SEC-02 · Funciones sin cliente quedan apagadas por defecto
- **Decisión:** `driverai-proxy`, `driverai-ocr` y `driverai-registro` responden 410 salvo `DRIVERAI_PROXY_HABILITADO` / `DRIVERAI_OCR_HABILITADO` / `DRIVERAI_REGISTRO_HABILITADO` = `1`.
- **Motivo:** la app no las usa, no tienen autenticación y exponían costo (proxy, OCR) o identidad de conductores (registro). Apagar es reversible; dejarlas abiertas no.

### D-F7-SEC-03 · Límite de costo genérico y degradación sin LLM
- **Decisión:** `driverai_uso` / `driverai_contar(funcion, cliente, limite_cliente, limite_total)` para toda función que llame a un LLM. Reporte y posición, al superar el límite, responden igual sin la parte del modelo (`llm: "limite"`, `tip: ""`) en vez de fallar.
- **Límite conocido:** el id de cliente lo manda el teléfono; el tope total diario es el control real hasta que haya autenticación.

### D-F7-SEC-04 · PIN con PBKDF2 y sin búsqueda por teléfono
- **Decisión:** `driverai-registro` guarda el PIN como `pbkdf2$iter$sal$hash`, limita intentos por teléfono y por cliente, elimina `GET ?tel=` y no devuelve datos de una cuenta existente al registrarse con su teléfono.

### D-F7-SEC-05 · Retención mínima
- **Decisión:** contadores de uso 35 días, señales comunitarias vencidas 30 días, `raw_ocr` nunca más de 7 días (y el OCR endurecido ya no lo guarda). Función `driverai_retencion()` propuesta; programación con pg_cron a decidir.

### D-F7-SEC-06 · Backend versionado en el repo
- **Decisión:** el código de cada función `driverai-*` vive en `supabase/functions/`. Primero se guardó la copia literal de lo desplegado y después el endurecimiento, para que el diff muestre cada cambio. Lo que está en el repo y no está desplegado se marca "PROPUESTA".
