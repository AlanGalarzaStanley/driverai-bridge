# Decisiones de producto/ingeniería

## 2026-12-30 — Gramática corta y cero guardados por voz

- **Decisión:** las frases cortas del blueprint se mapean a intenciones existentes. «La tomé» y «cobré» no escriben historial ni billetera.
- **Por qué:** en marcha no hay conversación libre, y ninguna acción se guarda sin confirmación.
- **Límite:** la tasa de comprensión en la calle no está medida.

## 2026-12-30 — El veredicto hablado se pregunta, no se enciende solo

- **Decisión:** `speakVerdicts` sigue en `false`. En Ahora aparece una sola pregunta; «Sí, decilo» lo enciende.
- **Por qué:** el blueprint pide probarlo en la calle antes de dejarlo activo, con un asistente inicial.
- **Límite:** no se midió si el aviso hablado ayuda o distrae en una oferta real.

## 2026-12-30 — Preguntar por voz sin abrir el chat

- **Decisión:** `VoiceAskActivity` dicta, responde local y habla. Se abre desde Ahora y desde la notificación fija del turno. Sin wake word.
- **Por qué:** hoy había que abrir la app, ir a Preguntar y tocar Voz.
- **Límite:** no se tocó la tarjeta flotante (`overlay/`) para no chocar con ese frente. Falta probar el flujo en el auto.

## 2026-12-30 — Dictado con preferencia offline

- **Decisión:** el intent de dictado manda `EXTRA_PREFER_OFFLINE` y `es-AR`.
- **Por qué:** de noche y con mala señal el dictado no puede depender solo de la nube.
- **Límite:** Android trata el extra como preferencia. Falta probarlo en el teléfono del conductor, con y sin paquete offline instalado.

## 2026-12-30 — Copiloto local primero, IA con tope de 4 s

- **Decisión:** la consulta muestra y habla la respuesta por reglas al instante. La IA remota puede mejorar el texto en pantalla si responde en 4 s. El cliente HTTP del copiloto corta a los 4 s.
- **Por qué:** con mala señal, esperar 18 s deja al conductor sin respuesta mientras maneja.
- **Límite:** no se midió latencia real de red en la calle.

## 2026-12-30 — Mejor voz es-AR disponible

- **Decisión:** al iniciar TTS se recorren las voces instaladas y se elige con `VoicePicker`: es-AR, después es-419, voces locales antes que de red, más calidad y menos latencia. Si el motor no lista voces, se mantiene el respaldo por idioma.
- **Por qué:** `setLanguage` solo no garantiza acento rioplatense ni una voz usable sin red.
- **Límite:** la lista real de voces depende del teléfono; no se oyó en dispositivo.

## 2026-12-30 — Voz con foco de audio transitorio

- **Decisión:** cada aviso hablado pide `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, usa `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` y suelta el foco al terminar. Si el modo de audio es llamada, comunicación o tono, no habla.
- **Por qué:** el conductor usa música y GPS de noche; la voz no puede cortarlos ni tapar una llamada.
- **Límite:** no se probó en teléfono real con música, GPS ni llamada.

## 2026-11-27 — Cobro en un toque

- **Decisión:** Permitir pasar de `ACCEPTED` a `PAID` en una sola acción (`confirmCollected`) con el monto de la oferta precargado.
- **Por qué:** El chofer no puede hacer 6 pasos al volante. El ingreso sigue requiriendo confirmación humana.
- **Alternativa descartada:** Mantener COMPLETED obligatorio; generaba fricción sin valor.
- **Riesgo:** Confirmar el monto de la oferta cuando el cobro real difiere. Mitigación: botón «Otro monto / más tarde» y corrección en Registro.

## 2026-11-27 — No auto-aceptar viajes

- Sin cambios: la app nunca toca la UI de Uber/DiDi/Cabify/inDrive.

## 2026-12-30 — Un parser por plataforma, sin cambiar Uber

- **Decisión:** `OfferPipeline` deja de llamar siempre a `OfferTextParser.parse` y pasa por `OfferParsers.forPlatform`. Uber usa `UberOfferParser`; el resto, por ahora, el parser genérico. El resultado numérico no cambia.
- **Por qué:** DiDi, Cabify e inDrive no muestran la misma tarjeta que Uber. Separar el parser permite calibrar cada app sin arriesgar la lectura verificada de Uber.
- **Límite:** ninguna plataforma nueva pasa a `verified = true` sin muestras reales. Ver `LECTURA_POR_PLATAFORMA.md`.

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

## 2026-12-20 — Consolidación de demanda (PR #30, #23, #24)

### D-F7-DEM-01 · Lógica del PR #30 ya presente en la base: no se duplica
- **Hallazgo:** la base (`bf37d14`) ya tenía, con nombres propios, casi todo el PR #30: exclusión de señales vencidas (`DemandRadar.isStale`, más estricta que el PR porque además caduca por antigüedad según tipo), `deduplicateSignals` con el mismo criterio, `SignalFactType` ampliado (CONFIRMADO, ESTIMADO), metadatos de frescura y asistencia en `DemandSignal` y `AiReport`, prompt con procedencia y la línea de destino «oportunidad estimada … índice relativo».
- **Decisión:** no se hizo cherry-pick de ningún commit del PR #30; se conservan los nombres y la UI actuales. Los tests del PR equivalen a `senalVencidaNoAportaAlRadar`, `senalesDuplicadasNoInflanElIndice`, `parse_preservaProcedenciaAforoAsistenciaYVigencia`, `parse_sinTimestampDeFuenteReduceConfianza` y `zonaDeDestino_combinaConElRadar`, que ya existían.

### D-F7-DEM-02 · Capacidad del catálogo y aforo publicado, separados en las fichas
- **Problema:** la ficha de evento mostraba `reportedCapacity ?: capacidad del catálogo` en una sola línea «Capacidad del lugar»: el conductor no podía saber si el número venía del catálogo de DriverAI o de la fuente. La lista de señales mostraba solo la del catálogo como «aforo».
- **Decisión:** `RadarSheetText.capacityLines` (función pura con test) emite líneas separadas, o una sola si coinciden, siempre seguidas del aviso «no es asistencia confirmada ni cantidad de viajes». Se usa en el mapa y en la lista sin cambiar el diseño (mismas `SheetLine`/`SectionCaption`).

### D-F7-DEM-03 · Alias del esquema del PR #30 en el informe IA
- **Problema:** un informe generado con el prompt del PR #30 traía `vigencia_hasta` y `estado_entradas`; la base solo leía `valido_hasta` y `entradas_agotadas`, así que la vigencia se perdía y la confianza quedaba recortada sin motivo visible.
- **Decisión:** aceptar `vigencia_hasta` como alias y `estado_entradas` solo con valores conocidos (`agotadas_confirmadas`, `venta_activa`); cualquier otro texto se descarta en lugar de guardarse como estado de entradas.

### D-F7-DEM-04 · Test de duplicados en toda la ventana de impacto
- **Decisión:** el test existente comparaba una sola franja. Ahora compara índice y confianza en cada franja de la ventana de impacto (equivalente a `30a9971` del PR #30) y verifica que se conserva la señal con mejor evidencia.

### D-F7-DEM-05 · Limpieza de `DemandSignal.isValid`
- **Decisión:** se quitaron cinco condiciones repetidas por una integración anterior. El resultado de la validación no cambia.

### D-F7-DEM-06 · `docs/DEMANDA_PREDICTIVA_FUSION.md` reescrito contra el código
- **Decisión:** se porta el documento pero acotado a las reglas implementadas, con tabla regla → código → test, y la tabla de nombres de campos actuales vs. alias del PR #30. El diseño amplio sigue en `DEMAND_INTELLIGENCE_FUSION.md`.
- **Descartado:** «Economía visual universal» con ✓/✕/! (contradice `LENGUAJE_VISUAL.md`, que prohíbe emojis/símbolos sueltos) y «conservar todas las fuentes corroborantes» como hecho (el código conserva solo la mejor; queda como pendiente).

### D-F7-DEM-07 · `VehicleWearTest` del PR #23
- **Decisión:** se porta sin cambios (`data/VehicleWearTest.kt`): la API `WearItem`/`VehicleWear` no cambió. Se superpone en parte con `DemandSymbolsWearTest` (ítem más rápido, falta de precio, 0 km) pero agrega intervalo solo por tiempo, agregación mensual/anual exacta y reserva por km 0 cuando falta el precio. Se conserva por esa cobertura extra.

### D-F7-DEM-08 · `docs/PRODUCT_DECISION_ENGINE.md` del PR #24, con estado real
- **Decisión:** se porta con una sección «Estado en el código». Corrige lo que el texto podía dar a entender: `StrategicOfferAdvisor` existe como modelo puro con tests pero no está conectado a la tarjeta; los dos veredictos no existen en la UI; el máximo de recogida en `OfferEvaluator` es una falla, no una regla blanda; no hay planificación de GNC ni feedback de reposicionamiento por viaje.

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

### D-F7-SEC-07 · Hora de Buenos Aires en el backend
- **Hallazgo (20/12, verificado en producción):** `driverai-reporte`, `driverai-posicion` y `driverai-aeropuerto` usaban `new Date().getHours()` y `get_contexto_turno()` sin parámetros. El runtime y la base corren en UTC, así que todas las recomendaciones salían corridas 3 horas. A las 19:14 de Buenos Aires, aeropuerto respondía "hora 22, últimos vuelos" en lugar del pico vespertino.
- **Decisión:** helper `ahoraBA()` con `Intl.DateTimeFormat` y la zona `America/Argentina/Buenos_Aires`. Se pasa `p_fecha`, `p_hora` y `p_dia` explícitos a `get_contexto_turno`. Desplegado y verificado: reporte v7, posicion v5 y aeropuerto v3 responden la hora local.
- **También:** el prompt del consejo de posición generaba frases absurdas ("dejá el auto y tomá el colectivo"). Ahora aclara que es un conductor con auto propio y prohíbe inventar datos y hablar de transporte público.

## 2026-12-20 — Auditoría financiera (ver `docs/AUDITORIA_FINANCIERA.md`)

### D-F7-FIN-01 · Centavos en el dominio, Double en el almacenamiento
- **Decisión:** toda suma, resta y comparación de dinero se hace en `Long` centavos (`MoneyCents`). El JSON guardado y el de las copias de seguridad siguen usando `amountArs: Double`.
- **Por qué:** con el tope de 1e8 ARS (1e10 centavos, menos que 2^53), un Double con hasta dos decimales se recupera exacto con `round(x·100)`. Cambiar el esquema (agregar `amountCents` o pasar a una versión 2 de la copia) habría hecho que las versiones anteriores de la app rechacen copias nuevas, y habría dejado dos fuentes de verdad.
- **Migración:** al leer, los importes válidos se normalizan a su valor canónico. Los inválidos se conservan sin cambios (no se borra nada), pero no se suman y se cuentan en `invalidAmountCount`.

### D-F7-FIN-02 · La billetera nunca descarta movimientos
- **Decisión:** se elimina `takeLast(MAX_ENTRIES)` y el tope pasa de 3000 a 10.000. Al llegar, el alta falla con un mensaje claro (`LEDGER_FULL`).
- **Alternativa descartada:** seguir descartando los más viejos, porque cambia en silencio los totales de meses anteriores.

### D-F7-FIN-03 · Idempotencia y corrección de cobros
- **Decisión:** el diálogo de alta manual genera un `requestId` al abrirse, que se usa como id del movimiento. El cobro de un viaje ya era único por `tripHistoryId`. Al corregirlo se conserva la hora original. Borrar un movimiento manual se puede deshacer con `restore`, que es idempotente.

### D-F7-FIN-04 · Zona horaria de la plata
- **Decisión:** los cortes de día de la billetera, los informes y el CSV usan siempre `America/Argentina/Buenos_Aires` (`MoneyTime.ZONE`), no la zona del teléfono.
- **Por qué:** el ledger es en ARS y la única ciudad soportada es AMBA, que ya usa esa zona en el Radar. Si se suman ciudades de otros países, la zona deberá salir del `CityPack` elegido.

### D-F7-FIN-05 · Jornada que cruza medianoche
- **Decisión:** si hay un turno abierto que empezó un día anterior y tiene 20 h o menos, «Cobrado» y la meta diaria suman desde el día de inicio del turno, con la etiqueta «Cobrado jornada». Si no, se usa el día calendario. En Plata, «hoy» sigue siendo el día calendario.

### D-F7-FIN-06 · Copia de seguridad: integridad, no autenticidad
- **Decisión:** además del checksum, la importación valida el contenido con las reglas de la billetera (importe, ids únicos, períodos) y rechaza la copia entera si algo falla. La copia automática previa a importar se restaura sin esa validación, para que deshacer siempre funcione.
- **Límite:** el SHA-256 no lleva clave, así que quien edite el archivo puede recalcularlo. Un HMAC necesitaría un secreto compartido entre teléfonos (una contraseña del usuario). Queda fuera de este alcance.

### D-F7-FIN-07 · Una sola regla de totales
- **Decisión:** el resumen semanal y el informe de flota usan `summarizeRange`, igual que Plata: resúmenes importados por período y sin doble conteo. Sin turno abierto, el copiloto no recibe estadísticas de «turno».

### D-F8-RAD-03 · Alertas de pico con caducidad y presupuesto
- **Decisión:** `PeakAlerts` aplica 1 aviso / 20 min, 3 / hora, no repetir zona sin ±8 puntos, silencio, 0–6 h ART, y corte si la tarjeta de oferta está visible. El aviso caduca al cerrar la ventana de impacto.
- **Por qué:** el blueprint pide menos de 8 alertas por turno y cero spam.
- **Límite:** el horario de no molestar es fijo; un ajuste propio queda para después. La utilidad real se mide en calle.

### D-F8-RAD-02 · Vuelos y cruceros sin feed inventado
- **Decisión:** no scrapear AA2000 ni AGP. El radar cita esas fuentes, acepta conteos solo si vienen publicados y deja el feed automático detrás de configuración apagada.
- **Por qué:** no hay API pública con licencia clara; un hueco no es cero vuelos ni cero pasajeros.
- **Tarea del propietario:** obtener licencia/clave si se quiere un feed automático. No cargar la clave en el repositorio.

### D-F8-RAD-01 · Ranking de eventos por impacto, no por existencia
- **Decisión:** el listado del Radar ordena con `EventImpactRank` (fin/salida, escala de aforo o asistencia publicada, cercanía a la zona elegida, confianza). El aforo sigue sin presentarse como asistencia. El consejo de espera es una regla aproximada por tipo de sede.
- **Por qué:** el blueprint de producto (fase 4) pide ranking por impacto; `operationalPriority` no miraba hora de fin ni cercanía.
- **Límite:** las esquinas de espera no están relevadas en calle. Queda **a verificar** con el conductor.

### D-F7-FIN-08 · Doble confirmación y visualización con centavos
- **Decisión:** se pide un segundo «Sí, guardar» cuando el cobro es 3 veces la tarifa ofrecida o más, o cuando un movimiento llega a $1.000.000. No se bloquea el guardado. Los importes reales se muestran con centavos cuando los hay (`$1.234,50`) para que cobrado − gastos = balance también en pantalla. Las estimaciones siguen en pesos enteros.
