# Handoff — Paleta de marca (2026-12-30)

- **Rama:** `cursor/propuesta-paleta-marca-9b81`, PR #55, base `main`. No mergear desde el agente.
- **Qué cambió:** asfalto `#0E1210`, blanco roto `#F3F6F1`, acento `#F0B429`. REVISAR sigue `#FFC266` y en la tarjeta flotante pasa a borde + tinte, para no confundirse con el botón relleno «La acepté».
- **Tests:** `BrandPaletteContrastTest`. Capturas del emulador: tarjeta CONVIENE / NO CONVIENE / REVISAR y Ahora.
- **CI:** [run 52801234411](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52801234411) en `e2a615d`: build y emulador verdes (24 tests). El contrato en vivo falló en `copilotoReal_cumpleContrato`.
- **No validado:** teléfono real de noche; ícono de launcher.

---

# Handoff — Parser inDrive en beta (2026-12-30)

- **Rama:** `cursor/indrive-offer-parser-f49f`, apilada sobre `cursor/cabify-offer-parser-f49f`. No integrar sin el dueño.
- **Qué cambió:** `IndriveOfferParser`, contraoferta solo leída, fixtures **NO VALIDADAS**. Overlay no se tocó.
- **Validación:** `IndriveOfferParserTest`. CI: **a completar**.
- **No validado:** pedidos reales de inDrive ni textos actuales de contraoferta en Argentina.
- **Siguiente:** el dueño junta muestras (`docs/CAPTURAR_MUESTRAS_OFERTAS.md`). No marcar `verified` sin eso.

---

# Handoff — Parser Cabify en beta (2026-12-30)

- **Rama:** `cursor/cabify-offer-parser-f49f`, apilada sobre `cursor/didi-offer-parser-f49f`. No integrar sin el dueño.
- **Qué cambió:** `CabifyOfferParser` y fixtures sintéticas **NO VALIDADAS**. Overlay no se tocó.
- **Validación:** `CabifyOfferParserTest`. CI: **a completar**.
- **No validado:** ofertas reales de Cabify Driver.
- **Siguiente:** parser inDrive. Muestras: `docs/CAPTURAR_MUESTRAS_OFERTAS.md`.

---

# Handoff — Parser DiDi en beta (2026-12-30)

- **Rama:** `cursor/didi-offer-parser-f49f`, apilada sobre `cursor/platform-parser-abstraction-f49f`. No integrar sin el dueño.
- **Qué cambió:** `DidiOfferParser` y fixtures sintéticas **NO VALIDADAS**. Negociación con varios importes → incompleta. Chip «DiDi · beta» en Ahora. Overlay no se tocó (la tarjeta ya dice «Leída de DiDi»).
- **Validación:** `DidiOfferParserTest`. CI: **a completar**.
- **No validado:** ninguna oferta real de DiDi Conductor.
- **Siguiente:** parser Cabify. El dueño junta dumps/capturas con `docs/CAPTURAR_MUESTRAS_OFERTAS.md`.

---

# Handoff — Abstracción de parsers por plataforma (2026-12-30)

- **Rama:** `cursor/platform-parser-abstraction-f49f`, base `main`. No integrar sin el dueño.
- **Qué cambió:** `OfferParsers` / `UberOfferParser` / `GenericOfferParser`. El pipeline resuelve la app y parsea por plataforma, todavía con las mismas reglas. `<queries>` del manifest alineado con los paquetes del servicio. Docs: `LECTURA_POR_PLATAFORMA.md`, `CAPTURAR_MUESTRAS_OFERTAS.md`. Overlay, voz, copiloto y radar no se tocaron.
- **Validación:** tests `OfferParserRoutingTest` (mismo resultado Uber, paquetes XML, aviso). CI [run 52696815764](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52696815764): unitarias, lint, APK y contrato OK; el emulador falló en `tarjetaCompacta_confirmaAceptacionYActualizaEstimacionSinCrearIngreso` (timeout 8 s). Las PRs apiladas #62 y #64, que incluyen este commit, pasaron el emulador. Este push vacío de docs reintenta CI.
- **No validado:** DiDi/Cabify/inDrive reales; diseño nuevo de Uber.
- **Siguiente:** parser DiDi en beta, después Cabify e inDrive, cada uno en su PR. El dueño junta muestras con la guía de captura.

---

# Handoff — Desgaste real del vehículo en el evaluador (2026-12-30)

- **Rama:** `cursor/vehiclewear-costo-km-176c`, base `cursor/veredicto-neto-176c`. No integrar sin el dueño. No tocar colores.
- **Verificado:** Vehículo no mostraba `VehicleWear`. Se agregó la carga de costos y km/mes.
- **Qué cambió:** con reserva real, el evaluador usa ese $/km de desgaste. Sin datos, sigue Ajustes. Combustible aparte.
- **Tests:** `VehicleWearCostTest`. CI: [run 52731575624](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52731575624) verde (unitarias, lint, APK, emulador, contrato).
- **No validado:** teléfono, costos reales de taller.
- **Siguiente:** si #68 entra en `main`, retarget y rebase. El otro agente hace el tren de merges.

---

# Handoff — Veredicto sobre ganancia neta (2026-12-30)

- **Rama:** `cursor/veredicto-neto-176c`, base `cursor/neto-tarjeta-evaluacion-176c` (#68). Depende de #51 y #65→#66→#68. No integrar sin el dueño. No tocar colores (#55).
- **Qué cambió:** con costos, el veredicto y el motivo comparan neto. Los mínimos siguen cargándose como bruto; se deriva un mínimo neto (bruto − costo/km) para no cambiar el resultado en silencio. Sin costos, todo sigue en bruto. El motivo dice «neto» o «bruto».
- **Tests:** `NetVerdictTest`. CI: [run 52731215945](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52731215945) verde (unitarias, lint, APK, emulador, contrato).
- **No validado:** teléfono real, noche, Uber.
- **Siguiente:** conectar `VehicleWear` al costo por km cuando haya datos reales del vehículo. #68 aún no está en `main`.

---

# Handoff — Tarjeta y evaluación: neto estimado (2026-12-30)

- **Rama:** `cursor/neto-tarjeta-evaluacion-176c`, base `cursor/neto-costos-estimados-176c`. Depende de #51, #65 y #66. No integrar sin el dueño. Paleta intacta (no tocar #55).
- **Qué cambió:** el héroe de la tarjeta, Ahora y Cargar oferta es el neto $/h (o $/km) si hay costos. Evaluar muestra Neto/km y Neto/h. Jerarquía de #51: veredicto grande, mínimo 14 sp, alto ~48 %.
- **Tests:** `OfferCopyNetTest`; instrumentada `evaluacionYTarjeta_muestranNetoSiHayCostos` (captura `tarjeta-neto`). CI: [run 52700622137](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52700622137) verde (unitarias, lint, APK, emulador `OK (23 tests)`, contrato).
- **No validado:** teléfono real, noche, Uber.
- **Siguiente:** el dueño valida en el auto si el neto se lee de un vistazo y si los estimados coinciden con su surtidor.

---

# Handoff — Costos estimados de nafta, GNC y desgaste (2026-12-30)

- **Rama:** `cursor/neto-costos-estimados-176c`, base `cursor/neto-motor-calculo-176c`. Depende de #51 y de la PR del motor. No integrar sin el dueño.
- **Qué cambió:** primera instalación carga estimados editables (nafta 10 l/100 km a $2.200; GNC 10 m³/100 km a $850; desgaste = 2× combustible/km). Ajustes: selector nafta/GNC, campos visibles, aviso de que no son precios oficiales. Ajustes viejos sin costos no se rellenan solos.
- **Tests:** `EstimatedOperatingCostsTest`; decode de ajustes vacíos vs JSON viejo. CI: [run 52699562955](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52699562955) verde (unitarias, lint, APK, emulador, contrato).
- **No validado:** precios reales del chofer, teléfono.
- **Siguiente:** mostrar el neto en tarjeta y evaluación.

---

# Handoff — Motor: neto estimado por km y por hora (2026-12-30)

- **Rama:** `cursor/neto-motor-calculo-176c`, base `cursor/tarjeta-legibilidad-nocturna-9b81` (PR #51). Depende de #51. No integrar sin el dueño. No tocar `main`.
- **Qué cambió:** `OfferEvaluator` calcula `netPerKm` y `netPerHour` (tarifa − combustible − desgaste, sobre km/min totales con recogida). Desglose `fuelCost` / `wearCost`. Tests en `NetEarningsTest`. La tarjeta y Evaluar **siguen mostrando bruto**.
- **Ya existía:** `effectiveCostPerKm`, `variableCost`, `estimatedProfitBeforeFixed`. Combustible y costo por km en Ajustes, vacíos por defecto. `VehicleWear` no está cableado al evaluador ni a la pantalla Vehículo.
- **Tests:** unitarias del neto (nafta, GNC con las mismas unidades, desgaste, recogida, retorno vacío). CI: [run 52697585097](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52697585097) verde (unitarias, lint, APK, emulador, contrato).
- **No validado:** UI del neto, precios reales del chofer, teléfono.
- **Siguiente:** estimados editables de nafta/GNC; después mostrar el neto en tarjeta y evaluación, respetando jerarquía de #51.

---

# Handoff — Tarjeta flotante: legibilidad nocturna (2026-12-30)

- **Rama:** `cursor/tarjeta-legibilidad-nocturna-9b81`, base `main`. No integrar sin el dueño.
- **Qué cambió:** `overlay/OverlayCardStyle.kt` (tamaños, contraste, política de ocultado) y `overlay/OverlayManager.kt` (veredicto y número héroe grandes, mínimo 14 sp, toques 48/52 dp). La evaluación ya no usa el auto-ocultado de 25 s; el lector sigue ocultando 8 s después de que desaparece la oferta (`OfferPipeline.OFFER_GONE_HIDE_MS`). Paleta de `Theme.kt` intacta.
- **Tests:** `OverlayCardStyleTest` (jerarquía, toques, ocultado, contraste WCAG AA). CI de la PR: [run 52668011816](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52668011816) verde (unitarias, lint, APK, emulador, contrato).
- **No validado:** teléfono real, noche, Uber real (incluye la pantalla nueva de ofertas), OCR sin accesibilidad.
- **Siguiente:** el dueño valida en el auto; la paleta de marca va en una PR aparte, marcada como propuesta.

---

# Handoff — Preguntar por voz sin abrir el chat (2026-12-30)

- **Rama:** `cursor/voz-preguntar-sin-abrir-d5ec`, encima de `cursor/voz-dictado-offline-d5ec`.
- **Qué cambió:** botón en Ahora, notificación del turno y `VoiceAskActivity`. No toca `overlay/`.
- **No validado:** dictado y respuesta hablada en el auto.
- **Siguiente:** onboarding del veredicto hablado (sigue apagado por defecto) y gramática corta.


---

# Handoff — Gramática corta de voz (2026-12-30)

- **Rama:** `cursor/voz-gramatica-corta-d5ec`, encima de `cursor/voz-onboarding-veredicto-d5ec`. Frente de voz completo en PRs apiladas; no toca `overlay/` ni `Theme.kt`.
- **Qué cambió:** frases cortas; «la tomé» y «cobré» no guardan nada.
- **No validado:** comprensión de voz en el auto, ruido de calle, música y GPS.
- **Pendiente del propietario:** protocolo de teléfono y calle al final de las PRs. El botón Voz en la tarjeta flotante queda para el frente de overlay.

---

# Handoff — Alertas de radar con caducidad (2026-12-30)

- **Rama:** `cursor/radar-alertas-caducidad-2e2d`, apilada sobre vuelos/cruceros. `main` no se tocó.
- **Qué cambió:** `PeakAlerts` con presupuesto, caducidad, silencio, horario 0–6 h y corte si la tarjeta de oferta está visible. Cableado en `App.kt` leyendo `overlay.isCardVisible` sin tocar `overlay/`.
- **No validado:** notificaciones en teléfono real ni una semana de uso.

---

# Handoff — Vuelos y cruceros del Radar (2026-12-30)

- **Rama:** `cursor/radar-vuelos-cruceros-2e2d`, apilada sobre el ranking de eventos. `main` no se tocó.
- **Qué cambió:** `FlightCruiseIntel` cita fuentes oficiales, parsea conteos publicados y no convierte ausencias en cero. Feed automático apagado, sin claves en el repo.
- **No validado:** tablero real de AA2000/AGP en el día; licencia comercial.

---

# Handoff — Ranking de eventos del Radar (2026-12-30)

- **Rama:** `cursor/radar-ranking-impacto-2e2d`, desde `main`. Frente: radar de demanda. `main` no se tocó.
- **Qué cambió:** `EventImpactRank` ordena eventos vigentes por salida, escala, cercanía y confianza. El listado del Radar usa ese orden y muestra fin estimado y consejo de espera aproximado.
- **PR #30:** no se integra; `main` ya contiene y supera frescura, deduplicación y procedencia. Ver el reporte de la PR.
- **Validación:** unitarias locales de ranking. CI de esta rama: unitarias, lint, APK y contrato en verde. El emulador falló una vez en `vehiculo_guardaKilometrosYRecordatorio` (pantalla de vehículo, no tocada por este cambio); se re-dispara CI. Las PRs apiladas #52 y #57, que incluyen este ranking, pasaron el emulador.
- **No validado:** teléfono real, esquinas de espera en calle.

---

# Handoff — Voz: elegir es-AR (2026-12-30)

- **Rama:** `cursor/voz-elegir-es-ar-d5ec`, encima de `cursor/voz-tts-foco-audio-d5ec`.
- **Qué cambió:** `VoicePicker` elige la mejor voz es-AR/es-419 instalada; Diagnóstico muestra idioma y nombre.
- **No validado:** voces reales del teléfono del conductor.
- **Siguiente:** respuesta local rápida si la IA tarda, dictado offline, disparo de voz sin abrir Preguntar.

---

# Handoff — Fase 0: higiene de CI del emulador (2026-12-30)

- **Rama:** `cursor/ci-emulador-reintento-0bfd`. No toca `main` hasta revisión.
- **Qué cambió:** reintento único de las pruebas instrumentadas; espera de arranque del emulador; el test de vehículo espera el guardado y busca «Pendiente» en el árbol semántico sin fusionar. Diagnóstico en `docs/CI_EMULADOR_INTERMITENTE_2026-12-27.md`.
- **Validación:** CI de la PR (compilación, unitarias, contrato y emulador). El reintento no se puede forzar en local sin emulador.
- **No validado:** teléfono real. El timeout de arranque no se tocó: en los fallos 306/307 el emulador ya había arrancado.

---

# Handoff — Consolidación y pre-release `piloto-2026-12-20` (2026-12-20)

- **Rama:** `perplexity/consolidacion-2026-12-20`, PR #36 (borrador, base `main`, **no integrar sin el dueño**). Integra #31–#35 (vía `manus/driverai-release-candidate-2026-12-18`), #37 demanda, #38 seguridad y #39 Billetera, todos con merge normal.
- **CI:** run 299 (Actions 50687906850) `success` en build+unitarias+lint, contrato con backend real y emulador, sobre a02388e (merge ref 1eb102e con main 2543ea3).
- **APK:** pre-release [`piloto-2026-12-20`](https://github.com/AlanGalarzaStanley/driverai-bridge/releases/tag/piloto-2026-12-20), `DriverAI-piloto-2026-12-20-v299.apk`, versionCode 299, 47.080.428 bytes, SHA-256 `f844e31f8eda0ccfd9a2ea5571b5a5665dcb70bf1b0dc0bfc5d485118677b0c0` (igual al probado en emulador y al descargado públicamente), certificado estable `f0ef2221…3ede`.
- **Producción Supabase (aplicado y verificado):** migraciones `cerrar_tablas_privadas`, `cerrar_system_config`, `driverai_endurecimiento_seguridad`; funciones registro v3/proxy v6/ocr v4 apagadas (410), copiloto v4, reporte v7, posicion v5, aeropuerto v3 (hora de Buenos Aires, D-F7-SEC-07); cron `driverai-retencion` diario 06:17 ART.
- **Pendiente del dueño:** rotar GROQ/SERPER/FOURSQUARE y cargarlas en `system_config` desde el panel; `public.transacciones` (no DriverAI) sigue abierta a anon.
- **No validado:** teléfono real y campo (Uber/DiDi/Cabify/inDrive). Próximo paso: protocolo de `PILOTO_FLOTA.md` con el dueño y luego 5–10 conductores.

---

# Handoff — Auditoría de seguridad backend y cliente (2026-12-20)

- **Rama:** `perplexity/consol-backend-2026-12-20`, desde `bf37d14` (`perplexity/consolidacion-2026-12-20`). `main` no se tocó; sin force push ni Release.
- **Qué cambió:** código desplegado de las 7 funciones `driverai-*` versionado en `supabase/functions/` y después endurecido (`-registro`, `-proxy` y `-ocr` desplegados 2026-12-20 y apagados con 410; el resto PROPUESTA); migraciones `20261220_driverai_cerrar_system_config.sql` (aplicada) y `20261220_driverai_endurecimiento_seguridad.sql` (PROPUESTA); la app manda el id de instalación también a reporte y posición. Detalle y estado en [AUDITORIA_SEGURIDAD.md](AUDITORIA_SEGURIDAD.md); decisiones D-F7-SEC-01..06.
- **Validación local:** `deno check` de las 7 funciones sin errores; prueba local de hash/verificación de PIN; `BackendTest` 12/12 (Gradle con `ANDROID_HOME=/home/user/android`).
- **Pendiente:** propietario rota GROQ/SERPER/FOURSQUARE; con autorización, aplicar la migración propuesta y luego desplegar reporte, posición, aeropuerto y copiloto (orden en la auditoría).

---

# Handoff — Candidata verificable DriverAI (2026-12-18)

- **Rama/commit candidato:** `manus/driverai-release-candidate-2026-12-18`, código `4ff2f431992486d051ba2b19d39f2ad56c71e475`, basado en `ac161c7` (`origin/perplexity/estetica-2026-12-17`). Sin merge a `main`, Release ni cambios productivos.
- **Alcance de esta candidata:** evita doble conteo de resúmenes de billetera superpuestos y exige confirmar cobro liquidado al importar OCR; marca las señales IA como estimadas/no verificadas, abre sus fuentes HTTPS, filtra señales vencidas y solo puntúa arribos explícitos de vuelos. Sin dato de recogida no calcula llegada de destino.
- **CI:** [run 50405990550](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50405990550), `success` sobre el mismo SHA `4ff2f431…`: unit tests, lint, APK debug y emulador API 30 (22 pruebas) pasaron. Contrato Supabase y Release quedaron omitidos.
- **APK candidato:** artefacto [driverai-debug-apk-289](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50405990550/artifacts/17275391300) (30 días). Versión `0.2.0-piloto-4ff2f43` / versionCode 289; 47.064.044 bytes; SHA-256 `7a7e1ece3b66b9daa62691d417acce384f3b45f896e9106ee24db080f0d2c032`; certificado estable `f0ef2221dce58ce343865043d5c83534ee8ab156000fa7a89a545b6464c03ede`. Descargar el artefacto ZIP y extraer el APK.
- **Validación local:** `git diff --check` pasó. Gradle local no pudo arrancar por falta de Android SDK (`ANDROID_HOME`/`sdk.dir`); CI sí compiló y ejecutó el conjunto completo.
- **Integridad:** `/home/ubuntu/driverai-current` conserva sus 24 rutas WIP sin tocar; no afirmar validación física, compatibilidad fuera de Uber ni feeds oficiales/precisión calibrada. Ver [limitaciones conocidas](KNOWN_LIMITATIONS.md).
- **Próximo paso:** instalar el APK con consentimiento y ejecutar el protocolo en teléfono real con ofertas anonimizadas; después, pruebas de campo. No fusionar a `main` ni ampliar integración backend sin autorización y revisión de seguridad.

---

# Handoff — Estética sofisticada + propuesta de cerebro IA (2026-12-17)

- **Rama:** `perplexity/estetica-2026-12-17`, desde `90eef65` (cabeza de la PR #33). `main` no se tocó; sin force push, Release ni despliegue en Supabase.
- **Qué cambió:** tipografía Manrope (OFL, 5 pesos estáticos en `res/font`, licencia en `docs/licencias/`), iconografía propia `ui/DriverIcons.kt`, `Modifier.driverSurface` / `driverBackdrop` / `Overline` en `ui/Theme.kt`, veredicto en píldora, botón primario con degradé, barra inferior propia (`DriverNavBar` en `MainActivity`, tags `tab_*` conservados con `selectable`), encabezado de marca `BrandHeader` + `LiveDot` + `DriverMark` en Ahora, tira de métricas unificada, mapa y fichas con la misma superficie, tarjeta flotante con Manrope y degradé, resultado de Cargar oferta con `DecisionCard`, ícono adaptativo con monocromo. Especificación al final de `docs/LENGUAJE_VISUAL.md`.
- **Cerebro IA:** solo propuesta, `docs/CEREBRO_IA.md` (3 niveles, herramientas locales de Groq, `browser_search` para eventos, router premium). Nada desplegado.
- **Tests:** sin cambios de textos ni tags; `VerdictTag` fusiona semántica para que `assertTextContains` siga funcionando.
- **No validado:** legibilidad al sol, en pantallas de gama baja y con choferes reales; ícono temático en Android 13+ real.
- **Próximo paso:** probar con 2–3 choferes; con autorización, v2 de `driverai-copiloto` con herramientas locales detrás de una bandera.

---

# Handoff — Lenguaje visual y comunicacional (2026-12-17)

- **Rama:** `perplexity/lenguaje-visual-2026-12-17`, desde `ad4da26` (cabeza de la PR #31). `main` no se tocó; sin force push ni Release.
- **Qué cambió:** especificación `docs/LENGUAJE_VISUAL.md`. `ui/Theme.kt` con tokens nuevos (base, decisión, oportunidad violeta, acento celeste) y componentes compartidos (`DecisionCard`, `ProvenanceChip`, `ConfidenceChip`, `Notice`, `EmptyState`, `NavRow`, `PrimaryButton`/`SecondaryButton`, `HonestyFooter`). Pestañas Ahora/Mapa/Plata/Más (ids internos sin cambio). `ui/OfferCopy.kt` da la misma gramática a la tarjeta flotante y a Ahora. Mapa sin la tarjeta del turno (vive en Ahora), con la bitácora y el contexto del servidor movidos a Más › Avanzado (`tools_advanced`). `Symbols` sin emojis.
- **Tests:** `radar_muestraPronosticoYFuentes` reescrito para el recorrido Ahora → Mapa → Más › Avanzado; textos actualizados ("Tarjeta de oferta", "$/km", "EVENTOS SUMADOS"); `tab_diag` ahora detrás de `tools_advanced`.
- **No validado:** legibilidad en sol directo y con choferes reales; contraste del violeta bajo en pantallas de baja calidad.
- **Próximo paso:** probar con 2–3 choferes y medir si entienden la tarjeta en menos de 2 segundos.

---

# Handoff — Copiloto de turno: Radar + Plan del día unificados (2026-12-17)

- **Rama:** `perplexity/copiloto-turno-2026-12-17`, desde `b6030bd` (cabeza de la PR #31). `main` no se tocó; sin force push ni Release.
- **Qué cambió:**
  1. `copilot/ShiftCopilot.kt` (puro, sin red/GPS): decide QUEDARSE / MOVERSE / PREPARARSE / SIN_REFERENCIA / POCA_EVIDENCIA. Compara oportunidad relativa (índice promedio ponderado) de los próximos 90 min en la zona actual contra cada otra zona, multiplicada por minutos productivos (90 − viaje vacío − costo del traslado convertido a minutos con el $/h mínimo). Mueve solo si gana ≥ 15 % neto, ≥ 8 puntos y confianza ≥ 0,45. Si no, busca un pico concreto que **sube** en las próximas 4 h (traslado ≤ 60 min) y calcula la hora de salida (pico − traslado − 10 min). Sin hechos concretos y con confianza baja no sugiere traslados. Momentos próximos salen de `DayPlanner`.
  2. Pestaña **Turno** (id interno sigue siendo `radar`, tags conservados): Ahora (acción, motivos, confianza, procedencia, ranking de la franja, selector de zona sin GPS), franja de rendimiento del turno, "Lo que viene" (tag `radar_day_plan`), mapa y detalles.
  3. Inicio: `NowCard` usa el mismo brief en versión compacta. Se eliminó `PlanDelDiaSection.kt`.
  4. Tests: `ShiftCopilotTest` (8 casos) y pasos nuevos en `radar_muestraPronosticoYFuentes`.
- **Tramo 2 (pulso, aprendizaje, avisos, bitácora):**
  - `HistoryEntry.originZoneId` (zona elegida al llegar la oferta; no GPS), seteado en `OfferPipeline.publish`.
  - `copilot/OfferPulse.kt`: `OfferPulseCalc.pulse` (30 min, solo lecturas automáticas dentro del turno) y `learning` (±1 h, 60 días, ≥ 6 muestras). `ShiftCopilot.learningFactors` acota 0,85–1,20.
  - `ShiftCopilot.build(..., pulse, learning)`: caliente ×1,25 y QUEDARSE con motivo observado; seca ×0,7, umbral de ventaja a la mitad y confianza mínima 0,35. `ShiftMove.observed/personal/key`.
  - `copilot/ShiftBriefSource.kt`: mismo brief para la UI y para `AppGraph` (aviso id 32 en canal radar, voz si está activa; registra en `CopilotLogRepository`).
  - `copilot/CopilotLog.kt`: bitácora DataStore `copilot_log_v1` (máx. 400), respuesta Voy/Me quedo, `CopilotLogStats` (resultados a 30 min, CSV).
  - UI: Iniciar turno en Turno (`shift_start`), `shift_basis`, `shift_feedback_go/stay`, sección `copilot_log` en detalles.
  - Guía para choferes: `docs/GUIA_PILOTO_CHOFERES.md`.
- **Tramo 3 (dinámica, calificación, auditoría):**
  - `OfferTextParser`: `uberCardRating` «4,92 (348)» solo con contexto de solicitud y tarifa (conf. 0,85); `OfferData.includedExtra` (suma de «+X ARS incluido»); `readVisibleSurge` para pantallas no-oferta (etiquetas cortas «+$X» / «1,4x»; excluye ganancias, solicitudes y extras incluidos).
  - `copilot/VisibleSurge.kt` (TTL 12 min, mínimos $150 / x1,2) en `AppGraph.visibleSurge`, seteado por `OfferPipeline.noteVisibleSurge`. `HistoryEntry.includedExtraArs`. `OfferPulse.withExtra/maxExtraArs/visibleSurge`; `hot` = ritmo ∨ extra en ≥ 2 ofertas ∨ dinámica visible.
  - Auditoría independiente y correcciones: `docs/AUDITORIA_2026-12-17.md`. Nuevos `copilot/AlertGate.kt`, `ShiftBriefSource.currentZoneId` (vence a 4 h), `DriverSettings.currentZoneSetAt`, `HistoryRepository.MAX = 500`, `RemoteCopilotContract.redact`.
- **CI tramo 3:** [run 50176543523](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50176543523) sobre `5e566ce`: build, unit, lint, APK y emulador `OK (22 tests)`, contrato omitido. APK `0.2.0-piloto-5e566ce` (versionCode 274), SHA-256 `25dd6c08552616d0674393a8d45c1a11982a875c66611a62b76eb0c9e5c964f2`.
- **No validado:** formatos de dinámica en el mapa y de DiDi/Cabify (sin capturas reales); tiempos de traslado y umbrales no calibrados en calle; ver `KNOWN_LIMITATIONS.md` y `VALIDACION_FISICA.md` (sección Copiloto de turno).
- **Próximo paso:** probar en teléfono real con el protocolo; calibrar velocidades/umbrales con traslados reales; luego integrar a la PR #31 o abrir PR propia.

---

# Handoff — PR #31 «decisiones compactas, radar accionable y billetera verificable» (2026-12-17)

- **Rama:** `feature/product-experience-rebuild-2026-12-17` (PR #31, borrador, base `main`). Trabajo de esta toma hecho en `perplexity/pr31-takeover-2026-12-17` y llevado a la PR por fast-forward. `main` no se tocó; sin force push ni Release.
- **Base heredada:** `7e27cdb` (otro agente), CI de PR [50128365210](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50128365210) verde completa.
- **CI de esta toma (sin contrato live, `workflow_dispatch run_live_contract=false`):** [run 50129645623](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50129645623) sobre `f42d4ca`: build, unit tests, lint, APK y emulador API 30 `OK (22 tests)`. APK `0.2.0-piloto-f42d4ca` (versionCode 259), SHA-256 `de6e1b81e4206760884ef31fbae00888f36ef9eba65d4db5c307fd4907fc6174`, igual en build y emulador; firma estable, certificado `f0ef2221…3ede`.

## Cambios de esta toma
1. **Billetera — conciliación de resúmenes importados:** un resumen de una plataforma reemplaza en los totales a los cobros individuales de esa plataforma dentro de su período (antes se sumaban dos veces). Deduplicación también por plataforma + período + importe (otra captura del mismo resumen da otro texto OCR). El diálogo avisa cobros ya anotados, ingresos manuales sin plataforma y resúmenes superpuestos. Test `billetera_resumenImportadoReemplazaCobrosDeLaMismaPlataformaSinDuplicar`.
2. **Tarjeta flotante — aceptar y deshacer:** tras «La acepté» la tarjeta confirma y ofrece **Deshacer** en un toque (vuelve a «observado», sin tocar cobros). El doble toque es idempotente: informa que ya estaba aceptada. La recogida aparece en la vista compacta solo si el conductor configuró un límite de recogida (entonces decide el veredicto); si no, queda en el detalle.
3. **Radar — eventos sin zona:** `zoneId = null` en el Radar significa «toda la ciudad». Un evento con recinto fuera del catálogo y sin zona sumaba puntos a todas las zonas. Ahora va a cuarentena visible con título; el mapper lo descarta como defensa. Clima, paros y feriados sin lugar se aceptan como señales de ciudad. Test `recintoFueraDelCatalogoSinZona_noSeVuelveSenalDeCiudad` (regresión Campo Argentino de Polo).

## Caso Campo Argentino de Polo (verificado 2026-12-17)
Final del 133° Abierto: sábado 12/12/2026, 16:30, cancha 1 ([sitio oficial](https://abiertoargentinodepolo.com/en/dates)); la agenda de la Ciudad publicó 14:00 ([BA](https://linda.buenosaires.gob.ar/eventos/133deg-abierto-argentino-de-polo)). El recinto **sí** está en el catálogo (`campo_polo` → `palermo`), así que la omisión no fue de catálogo sino de descubrimiento: ninguna fuente automática de la app cubre agendas de recintos/federaciones y el informe de IA externa depende de que el modelo navegue. No se creó fixture con datos inventados. Pendiente: adaptador de agendas oficiales (AAP, Ciudad) con licencia/condiciones revisadas.

## Pendiente / no validado
- Nada probado en teléfono real ni en la calle. Protocolo: [`VALIDACION_FISICA.md`](VALIDACION_FISICA.md) + sección «PR #31».
- OCR de resúmenes: sin prueba instrumentada con imágenes reales de Uber/DiDi/Cabify; el importe sugerido siempre se revisa a mano.
- Ingresos manuales sin plataforma no se concilian automáticamente (solo se avisa).
- La billetera no filtra aún por plataforma ni por turno; solo día/semana/mes.

## Próximo agente
1. No integrar a `main` sin autorización. Revisar la corrida `pull_request` de la PR #31 tras el fast-forward.
2. Filtros por plataforma y turno en Billetera; adaptador de agendas oficiales para Radar.
3. Ejecutar el protocolo físico con el dueño.

---

# Handoff — candidata de piloto `release/piloto-2026-12-06` (2026-12-06)

- **Rama:** `release/piloto-2026-12-06`, desde `feature/v2-necesaria` `88301a1`. **PR #17** (borrador) contra `feature/v2-necesaria`. `main` no se tocó; no hubo force push.
- **Integra:** `fix/radar-final-polish` `cc7176b` (= PR #15/#16). PR #14 queda cubierta (su aviso de eventos sin ubicación se reimplementó). `fix/lectura-cobro-firma` no se integró (código superado; solo se rescataron los nombres de secretos de firma).
- **Evidencia exacta del APK:** en la descripción de la PR #17 (commit, corrida, artefacto, tamaño, SHA-256, versión, firma).
- **Decisiones:** [`DECISIONS.md`](DECISIONS.md) (D-F0-01 … D-F4-01). **Revisión hostil:** [`REVIEW_LOG.md`](REVIEW_LOG.md).

## Estado por capacidad
Niveles: 1 Implementado · 2 Probado en CI/emulador · 3 Probado en teléfono real · 4 Validado en campo.

| Capacidad | Nivel | Evidencia / falta |
|---|---|---|
| Lectura de ofertas (simulador, accesibilidad) | 2 | `accesibilidad_simulador_extremoAExtremo`, batería `OfferReaderRegressionTest`. Falta Uber/DiDi/Cabify/inDrive reales. |
| Lectura por captura (OCR) | 1 | Controlada por motivo y espera; sin prueba instrumentada con MediaProjection real. |
| Estados oferta / incompleta / no es oferta → "Revisar" | 2 | Pruebas unitarias del parser. |
| Cálculo económico y veredicto | 2 | `OfferEvaluatorTest`, `evaluacionManual_conviene`. |
| Oferta → Tomada → Terminada → Cobrada; solo cobro confirmado cuenta | 2 | `tarjetaCompacta_…SinCrearIngreso`, `historial_completaViajeYRegistraCobro…`. |
| Sin duplicados | 2 | `deduplicacion_mismaOfertaNoSeRepite`. |
| Copia de seguridad exportar/importar/deshacer | 2 (JVM) | `BackupTest` (6). La pantalla no tiene prueba instrumentada con selector de archivos. |
| Diagnóstico exportable anonimizado | 2 (JVM) | `DiagnosticTextSanitizerTest`, `OfferReaderRegressionTest`. |
| Radar: mapa, niveles, fichas, selector, sin datos | 2 | `RadarMapInstrumentedTest` (5, píxeles dentro del lienzo) + `RadarMapLayoutTest` (19). Coordenadas aproximadas. |
| Primeros pasos con "Probá el lector" | 2 | `primerosPasos_seMuestranYSeOcultan` + captura. |
| Informe IA externa en 6 pasos | 2 | `informeIA_pegarRevisarYCargarAlRadar`. |
| Firma estable | 2 | Clave del piloto creada y cargada como secretos de GitHub (2026-12-06); CI firma app y pruebas con ella. Huella en `docs/SIGNING.md`. |
| Copiloto local por reglas | 2 | Captura `copiloto`. |
| Copiloto con IA en servidor | 2 | Desplegado con Groq `openai/gpt-oss-120b`, activado por defecto con respaldo local y límite diario; contrato probado en vivo en CI. Sin prueba en teléfono real. |

Nada está en nivel 3 ni 4: **no hubo pruebas en teléfono real ni en la calle.**

## Próximo agente
1. No integrar a `main`. Revisar y, si corresponde, fusionar la PR #17 en `feature/v2-necesaria`.
2. Ejecutar el kit [`VALIDACION_FISICA.md`](VALIDACION_FISICA.md) con el propietario y cargar resultados reales (sin inventar).
3. Firma estable: activada (2026-12-06).

---

## Estado posterior a la integración del Radar visual — 2026-12-01

- PR #13 «Radar visual: mapa de calor y eventos por horario» se integró por squash en `feature/v2-necesaria`: commit `c0878abd85ef7b5372f76ecc40c95519877b83f1`. No se modificó `main`.
- CI run [123](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46783273950), intento 2: compilación, pruebas unitarias, lint, contrato backend y emulador pasaron. Instrumentación: `OK (17 tests)`. El primer intento tuvo un timeout aislado en una prueba de tarjeta compacta no relacionada con el mapa; el reintento pasó.
- APK debug generado desde la candidata de integración: versión `0.1.0-f870eed`, versionCode 123, 46,454,768 bytes; SHA-256 `8956e589a84a8046351d75c31eb36dd9e4fd5b61420aaeef5cec6e67a769849e`. Artefacto [driverai-debug-apk-123](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46783273950/artifacts/15557364004).
- El Radar ahora usa mapa OpenStreetMap/Leaflet con zonas coloreadas por índice relativo, selector de tiempo y marcadores de eventos. El índice sigue siendo una estimación heurística, no demanda medida. La ubicación de barrios es aproximada y el mapa requiere Internet.
- Pendiente obligatorio antes de ampliar el piloto: prueba física en un Android real con Uber, validando permisos, lectura, tarjeta flotante, batería y que el mapa cargue con conexión real. El APK es de depuración, no un release de producción.

---

## Cambio en curso — Radar visual con mapa (2026-12-01)

- Rama: `feature/radar-map-ux`, basada en `feature/v2-necesaria`; todavía no fusionada ni validada por CI.
- `RadarMapCard.kt` añade mapa OpenStreetMap/Leaflet, calor por zona usando el índice relativo existente, selector de franja temporal y marcadores con ventana de impacto y confianza. Coordenadas de zonas aproximadas; algunos recintos tienen puntos específicos.
- `RadarScreen.kt` pone el mapa como vista principal y oculta plan textual, rankings y picos detrás de «Ver señales, fuentes y clima». Se preserva el lector/OCR y el motor determinístico.
- Se agregó una comprobación instrumentada de presencia del mapa y del selector horario. Próximo paso: ejecutar CI, corregir cualquier fallo, obtener APK y comprobar artefacto/hash. Prueba física con Uber y disponibilidad del mapa con red real siguen pendientes.
- Limitación: el mapa depende de CDN Leaflet y teselas OSM; revisar condiciones del proveedor antes de escalar. El índice no es demanda medida ni garantía de viajes.

---

## Estado confirmado para piloto — 2026-12-01 (actualización posterior)

- Rama de trabajo: `feature/v2-necesaria`; PR #12 se integró en esta rama. PR #9 sigue abierto como validación candidata hacia `main`; no se fusionó.
- CI run [120](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46762870765), para la candidata de integración de V2: build, pruebas unitarias, lint, contrato backend y pruebas instrumentadas en emulador completaron con éxito. La instrumentación reporta `OK (17 tests)`.
- APK de la corrida: `0.1.0-1f0c0cd`, versionCode 120, 46,438,384 bytes; SHA-256 `4d18d3f2632905cfd264eeceed453b8d46f8361b229c6211b8aedca576c2ef09`. Artefacto: [driverai-debug-apk-120](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46762870765/artifacts/15547369087). Es debug-signed y no un release de producción.
- **La prueba real en teléfono con Uber sigue pendiente.** Iniciar solo con 1–2 conductores que acepten participar; no prometer compatibilidad universal ni precisión del Radar. Registrar resultados anonimizados y comprobar permisos, lectura, tarjeta, falsos positivos, batería y registro económico.
- Auditoría de trabajo de otros agentes: PR #8 (fallback de lectura/OCR) ya está integrado en V2. La rama `fix/lectura-cobro-firma` está divergida (17 commits por delante y 8 detrás) y modifica archivos de captura y repositorios; no se incorporó a ciegas porque podría sobrescribir correcciones más nuevas. Revisar cambios por separado antes de cualquier integración.
- No modificar `main`, publicar Release de producción ni ampliar sincronización Supabase sin revisión de seguridad y evidencia de prueba en dispositivo.

---

# Handoff para continuar DriverAI

**Actualizado:** 2026-12-01. Base activa: `feature/v2-necesaria`. Integración de Radar: merge squash `77a7cf08a4d1659f0f678d26e458f3c871b908f0` (PR #11). APK generado desde el merge de PR para validación: CI run [46756232005](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46756232005), versión `0.1.0-457bf95`, versionCode 116.

## Continuación: Radar priorizado y datos de volumen
- La lectura automática y OCR se preservan; no se modificaron los flujos de captura.
- `DemandSignal.operationalPriority` ordena señales por tipo, intensidad, confianza y capacidad del recinto cuando está disponible.
- `DemandRadar` modula el impacto de shows/partidos por escala del recinto; la capacidad no se presenta como asistencia real.
- El catálogo incluye Movistar Arena, Gran Rex y Teatro Flores con capacidades aproximadas.
- `AiReport.prompt` solicita cantidades de vuelos (llegadas y partidas por franja) y cruceros (arribos/partidas); el import conserva `detalle_volumen` y Radar lo muestra.
- Las alertas incluyen confianza y recomendación cautelosa de reposicionamiento.
- CI run 116: pruebas unitarias, lint, APK y contrato de backend pasaron; pruebas instrumentadas en emulador todavía estaban en ejecución al actualizar este handoff.
- Artefacto APK verificado: `driverai-debug-apk-116`, artifact ID `15545950315`. SHA-256 APK: `c054c459e84a7856e95eb3cd60cc8881c909a54c7d60f58a648f692e160082ef`.
- El APK es de depuración, no firmado para producción. La validación de Uber real en teléfono físico sigue pendiente; el emulador no prueba la lectura real de Uber.
- No modificar `main` ni publicar Release de producción sin revisar el estado del PR #9 y la estrategia de firma.

# Handoff para continuar DriverAI

**Actualizado:** 2026-12-01. Rama de trabajo: `feature/radar-prioridad-operativa`, creada desde `feature/v2-necesaria`. Cambios en desarrollo; CI pendiente al momento de esta nota.

## Continuación: Radar priorizado y datos de volumen
- La lectura automática y OCR se preservan; no se modificaron los flujos de captura.
- `DemandSignal.operationalPriority` ordena señales por tipo, intensidad, confianza y capacidad del recinto cuando está disponible.
- `DemandRadar` modula el impacto de shows/partidos por escala del recinto; la capacidad no se presenta como asistencia real.
- `AiReport.prompt` solicita cantidades de vuelos (llegadas y partidas por franja) y cruceros (arribos/partidas), y el import conserva `detalle_volumen` para mostrarlo en Radar.
- `RadarScreen` ordena señales por prioridad y muestra prioridad, confianza, detalle de volumen y aforo disponible.
- `PeakAlerts` incluye nivel de confianza y recomendación cautelosa de reposicionamiento.
- Prueba añadida en `IntelTest` para jerarquía por capacidad e importación de cantidades.
- Pendiente obligatorio: validar CI completo, corregir fallos, verificar artefacto APK y publicar el enlace final. No afirmar que el trabajo está validado hasta que termine CI.
- Sigue pendiente la prueba en teléfono físico con Uber real; emulador no valida la captura real.

# Handoff para continuar DriverAI

**Actualizado:** 2026-12-01. Base activa: `feature/v2-necesaria`. Rama actual: `gpt/history-delete-confirmation-2026-12-01`. Confirmá HEAD y CI antes de continuar.

## Continuación de product owner (2026-12-01)
- La auditoría de producto y la investigación inicial están en [PRODUCT_OWNER_AUDIT.md](PRODUCT_OWNER_AUDIT.md) y [DRIVER_RESEARCH.md](DRIVER_RESEARCH.md).
- PR #1 (integridad de datos) y PR #2 (Plan del día/lectura) ya están integrados en V2.
- PR #6 centralizó la vigencia de informes de IA importados. Se integró en `feature/v2-necesaria` con squash en `9881ca8`; CI [run 46699677151, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46699677151), incluyendo contrato backend, tests, lint, APK y emulador.
- Esta rama añade confirmación antes de borrar el historial: cancelar conserva los registros y confirmar borra solo el historial de ofertas; el texto aclara que no altera los cobros registrados en Billetera. La prueba instrumentada nueva debe validarse en CI.
- No modificar `main`, no publicar Releases ni ampliar sincronización Supabase sin autorización y revisión de seguridad.
- Próximos pasos: validar esta rama; luego auditar el flujo de lectura multi-app y tarjeta flotante. Lectura en Uber real y otras apps sigue pendiente de prueba en teléfono; el emulador no la demuestra. Mantener las limitaciones actualizadas.

## Última continuación: confirmación compacta, retención y seguridad backend (2026-11-27)

- Rama `manus/offer-reading-card-cleanup`; funcionalidad en `6e27bf1` y corrección de aserción instrumental en `2ce6650`, ambos subidos a `origin`. `main` sigue intacta; no se abrió PR ni se publicó Release.
- La tarjeta compacta predeterminada ahora ofrece “La acepté” (50 dp). Solo informa éxito con resultado `UPDATED`; los errores/transiciones inválidas no se presentan como guardados. Si se desactivó el historial, explica que debe habilitarse.
- `markTaken` devuelve `JournalResult`. La prueba del repositorio cubre doble confirmación/no encontrado. Los viajes `ACCEPTED`/`COMPLETED` sin cobro ya no se expulsan al superar 100; las evaluaciones restantes siguen acotadas. Una prueba instrumentada comprueba el CTA, Billetera y que aceptar no crea un ingreso real.
- El [run 45943464271](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45943464271) tuvo un único fallo de test: se comparaba como texto exacto una etiqueta a la que Billetera agrega la tarifa. Se corrigió en `2ce6650` para buscar la subcadena. El [run 45944488905, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45944488905), con `run_live_contract=false`, pasó unit tests, lint, APK debug y 16 pruebas instrumentadas en emulador API 30. El contrato Supabase se omitió y no se publicó Release. [APK debug, artefacto 15174048009 (30 días)](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45944488905/artifacts/15174048009); SHA-256 `095ca90b99960ec54b2c99bf8738e6ca3b588b66a6b5b43bc3595e1bf0796034`. El sandbox no tiene Android SDK; la validación local no se ejecutó.
- Lectura automática no modificada: el código ya acumula eventos durante el debounce, combina árbol y eventos del mismo paquete y reintenta dos veces. Una revisión de código recomendó no aumentar la retención sin una oferta real, por riesgo de mezclar tarjetas y elevar CPU. Sigue pendiente validar en teléfono estacionario, con muestra anonimizada; fixtures sintéticas no prueban ML Kit ni el árbol real de Uber.
- Supabase está parcialmente conectado: APK llama a `driverai-reporte` y `driverai-posicion`, pero no sincroniza diario/Billetera ni usa Auth/PostgREST. La revisión de seguridad productiva encontró bloqueos para ampliar acceso; no invocar OCR/registro ni enviar capturas, texto OCR o datos personales hasta resolver autenticación, RLS, autorización por conductor/tenant y retención con consentimiento. No se hicieron escrituras ni invocaciones en producción; el resumen seguro está en `docs/KNOWN_LIMITATIONS.md`.
- Próximos pasos: (1) instalar el APK validado y probar el CTA compacto más la lectura en teléfono estacionario con muestra anonimizada; (2) mantener Supabase sin nuevas sincronizaciones hasta completar autenticación, RLS, autorización por usuario/tenant, retención y consentimiento; (3) no modificar `main` ni abrir PR sin decisión expresa del usuario.

## Última continuación: Billetera, contraste y lectura de ofertas (2026-11-26)

- Rama `manus/offer-reading-card-cleanup`; la corrección de parser/OCR está en `dbdbee7` y el handoff/changelog están actualizados y subidos a `origin`. `main` sigue intacta; no se abrió PR.
- Billetera deriva una sección aparte para viajes aceptados/completados sin cobro vinculado: suma tarifas ofrecidas como **estimación**, sin crear movimiento ni alterar ingresos/balance. La acción abre Registro; el cobro real continúa requiriendo completar el viaje y confirmar manualmente el importe.
- Inicio ahora separa tarifas aceptadas estimadas de cobros vinculados. Se aclararon los nombres de los resúmenes de Billetera. `Scaffold` fija el color de contenido claro para el tema oscuro y Evaluar usa el color atenuado de la paleta en lugar de gris fijo.
- La fixture de la oferta listada comprueba ambas fuentes (`ACCESSIBILITY` y `OCR`) con texto simulado: tarifa 7.575 ARS; bonos `+685,00` y `+749,00` y `1.038 ARS/km` quedan excluidos; recogida 7 min/1,1 km y viaje 22 min/6,2 km prevalecen sobre el resumen total 29 min/7,3 km. El parser acepta “Me interesa” solo como contexto junto con tarifa y métricas requeridas; no hace clic, acepta ni registra viajes.
- CI [run 45768434221, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45768434221), desde `dbdbee7`: unit tests, lint, APK debug y pruebas instrumentadas en emulador API 30 pasaron. El contrato contra backend real quedó desactivado. [APK debug, artefacto 15093361424 (retención de 30 días)](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45768434221/artifacts/15093361424); SHA-256 `fe9d64f657bc1a211db9af681fe2276bf7b89b01d5ea928fa255f2bf2755c1b6`. La compilación local no se pudo ejecutar porque el sandbox no tiene Android SDK.
- El diagnóstico del reporte de “no la leyó ni con OCR” identifica un falso negativo probable del parser: la compuerta exigía contexto como “Aceptar”/“Solicitud”, pero la tarjeta listada usa “Me interesa”. Esto no demuestra que ML Kit haya reconocido las líneas de la captura real. La captura ahora muestra mensajes distintos para OCR sin texto y para texto no clasificado, sin guardar ni transmitir el texto crudo.
- La captura previa originó una fixture anonimizada en `OfferTextParserTest.kt`, sin direcciones, con tarifa 23.913 ARS, recogida 5 min/1,1 km y viaje 48 min/41,2 km; CI [run 45758510594, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45758510594) validó esa prueba.
- **Pendiente:** instalar el APK de `dbdbee7` en el teléfono y probar la tarjeta de lista por OCR y Accesibilidad. Las fixtures validan reglas del parser, no reconocimiento de píxeles de ML Kit ni el árbol real que Uber expone. No automatizar aceptar/rechazar ni usar el backend productivo.

## Último trabajo: MVP para piloto con flota (2026-11-25)

- Rama `feature/copiloto-radar-latam`, commits `208d2ad` y `7896670` (fix de test). **`main` no se tocó y no hay PR abierto.**
- Entregado:
  - Inicio simplificado: tarjetas Ahora, Turno, Última oferta y Hoy, más primeros pasos (`home_first_steps`) que se pueden ocultar. Cuatro pestañas: Inicio, Radar, Billetera y Más. Evaluar (`home_open_evaluate`) y el copiloto (`home_open_copilot`) son rutas sin pestaña.
  - **Informe IA** (`intel/AiReport.kt`, `ui/AiUpdateScreen.kt`): pedido para una IA externa, respuesta pegada o compartida (intent SEND text/plain), validación local y carga al radar con origen `IA_EXTERNA` y confianza máxima de 0,55 (0,35 sin URL https).
  - Alertas de pico (`intel/PeakAlerts.kt`, canal `radar`, notificación 31 y voz con el turno activo).
  - Mínimos rápidos (`engine/QuickThresholds.kt`, `ui/QuickSetupDialog.kt`).
  - Resumen semanal para flota con CSV (`insights/FleetReport.kt`, Informes).
  - Ajustes con `settings_advanced`. El Radar pliega fuentes, contexto del servidor y carga manual en `radar_details` (`ui/ContextCards.kt`).
- Documentación: [`PILOTO_FLOTA.md`](PILOTO_FLOTA.md), brief del MVP en `PRODUCT_VISION.md` y la sección Informe IA en `RADAR_DEMANDA.md`.
- Validación local: `testDebugUnitTest`, `lintDebug`, `assembleDebug` y `compileDebugAndroidTestKotlin` en verde.
- CI: [run 45694670753, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45694670753). Pasaron compilación, unit tests, lint, APK y 15 pruebas en el emulador API 30. El contrato se omitió y no hubo Release. [APK debug](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45694670753/artifacts/15060910822).
  - El intento previo ([run 45692863004](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45692863004)) falló porque Evaluar ahora viene precargado con la última oferta y el test escribía encima. Se corrigió usando `performTextReplacement`.
- Próximos pasos:
  1. Fase 0 del piloto en el teléfono del usuario: lectura de Uber, alertas e Informe IA con 2 o 3 IAs reales.
  2. Fases 1 y 2 con 5 y luego 15 autos; juntar muestras anonimizadas de otras apps.
  3. Implementar el tablero de aciertos (previsto vs observado) y los umbrales aprendidos del historial.
  4. Decidir con el usuario si se abre un PR a `main`.

## Trabajo anterior: copiloto multi-app y radar de demanda (2026-11-25)

- Rama `feature/copiloto-radar-latam`, creada desde `feature/realtime-fleet-and-brand`. **`main` no se tocó y no hay PR abierto.**
- Entregado:
  - Radar de demanda local: paquete `intel/` y pestaña Radar.
  - Demanda en la zona de destino dentro de la tarjeta.
  - Lectura de Uber, DiDi, Cabify, inDrive y Bolt (todas salvo Uber en beta).
  - Límite de recogida en km y minutos.
  - Informes con exportación CSV.
  - Copiloto que consulta el radar primero.
  - Vehículo movido a Más.
- Modelo, fuentes y propuesta de servidor: [`RADAR_DEMANDA.md`](RADAR_DEMANDA.md).
- Validación local: `testDebugUnitTest`, `lintDebug` y `assembleDebug` en verde, con OpenJDK 17 y Android SDK 35.
- CI: [run 45682532136, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45682532136). Pasaron compilación, unit tests, lint, APK y emulador API 30. El contrato se omitió y no hubo Release.
  - El primer intento ([run 45680677989](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45680677989)) falló en el emulador: las tarjetas nuevas de Más dejaban Ajustes y Chequeo fuera de pantalla. Se corrigió reordenando las tarjetas.
- Próximos pasos:
  1. Conseguir muestras anonimizadas de ofertas de DiDi, Cabify, inDrive y Bolt, y ajustar el parser con pruebas.
  2. Probar el radar y la línea de destino en un teléfono real.
  3. Calibrar los pesos de `DemandRadar` con el historial.
  4. Diseñar e implementar `driverai-senales` solo con fuentes licenciadas y sin datos del conductor.
  5. Decidir con el usuario si se abre un PR a `main`.

## Estado de trabajo (anterior)

- Repositorio: `AlanGalarzaStanley/driverai-bridge`; app nativa Android en Kotlin y Jetpack Compose.
- Rama con el estado más reciente: `feature/realtime-fleet-and-brand`. El commit de funcionalidad/documentación `c12f718` está subido a `origin`; contiene el ciclo local de diario que venía de `feature/trip-journal-lifecycle` (`444fe07`), el icono alineado a Cockpit y la propuesta de flotas/demanda. `main` no se modificó y no hay PR abierto. La guía de agentes se añade en esta misma rama.
- CI de Android para `c12f718`: [run 45652876845, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45652876845). Pasaron unit tests, lint, APK debug y emulador API 30. El contrato contra Supabase quedó omitido intencionalmente; no se publicó Release.
- [Artefacto APK debug](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45652876845/artifacts/15041348483). El entorno local usado en esa tarea no tenía Android SDK; la validación válida fue la CI.

## Qué existe y qué no

- El icono `app/src/main/res/drawable/ic_launcher.xml` usa los colores `#070B09` y `#62E6A4` del tema Cockpit.
- El diario registra localmente oferta observada → decisión del conductor → completado/cancelado → cobro confirmado. No deriva aceptación ni liquidación de Uber; no duplica cobros.
- `DriverAccessibilityService` observa texto y nodos visibles; no ejecuta gestos. `OfferTextParser` reconoce ofertas nuevas con contexto de solicitud, tarifa, distancia y duración. **No hay clasificador de viaje aceptado ni sincronización de ese estado.** El OCR real solo está verificado en una muestra.
- Historial, billetera, vehículo, odómetro y mantenimiento permanecen local-first en DataStore. El cliente llama las funciones estratégicas existentes de reporte/posición; no hay cuentas multiusuario/tenant, API de flota ni ingestión de observaciones de demanda.
- La estrategia premium de flotas y señal colaborativa está en [`FLEET_AND_REALTIME_STRATEGY.md`](FLEET_AND_REALTIME_STRATEGY.md). Es una propuesta para validar, no una capacidad entregada ni investigación de precios/mercado.

## Próximo paso recomendado

1. Pedir/usar una captura **anonimizada** de la pantalla de Uber Driver justo después de aceptar; ocultar nombre, teléfono, dirección, identificadores y mapa. Sin esa muestra, no inventar patrones de texto ni implementar detección específica.
2. Si se dispone de evidencia, diseñar una detección local conservadora de transición con estados ambiguos/falsos positivos en pruebas. Marcar como “probable” hasta confirmación; nunca tocar la app de viajes.
3. Actualizar `docs/KNOWN_LIMITATIONS.md` y el changelog solo cuando cambie el comportamiento real. Para backend o compartir datos, primero definir consentimiento, autenticación, aislamiento por flota, retención, corrección y eliminación; no enviar datos de producción por adelantado.
4. Validar el problema de flotas con responsables de alquiler antes de implementar sincronización o telemetría. La estrategia existente propone empezar por asignación de vehículos, odómetro y mantenimiento.

## Documentos de referencia

- [`PRODUCT_VISION.md`](PRODUCT_VISION.md): visión, límites y secuencia de producto.
- [`KNOWN_LIMITATIONS.md`](KNOWN_LIMITATIONS.md): funciones verificadas y pendientes.
- [`FLEET_AND_REALTIME_STRATEGY.md`](FLEET_AND_REALTIME_STRATEGY.md): propuesta para flotas y observaciones agregadas.
- [`README.md`](../README.md) y [`CHANGELOG.md`](../CHANGELOG.md): instalación y cambios entregados.

## Pruebas y workflow

Comandos locales: `./gradlew testDebugUnitTest lintDebug assembleDebug`; requieren Android SDK. El workflow manual puede iniciarse en una rama con:

```bash
gh workflow run android.yml --ref <rama> -f run_live_contract=false
```

En `android.yml`, `pull_request` y `push` a `main` sí ejecutan el contrato contra backend real; el Release solo corre en `push` a `main`. Revisa la definición del workflow antes de iniciarlo. Para trabajo documental sin cambios Android, no repitas CI solo por costumbre.

## Trabajo de inteligencia de demanda — 2026-12-08

- Rama: feature/demand-intelligence-fusion, creada desde release/piloto-2026-12-06 (0dc381bf2fa585c271d4210c97b4530f653c0b95); no modifica main ni integra la PR #17.
- Diseño: docs/DEMAND_INTELLIGENCE_FUSION.md.
- Código: AiReport.prompt reforzado para investigar flujos por zona/franja, usar fuentes primarias, distinguir programado/observado/estimado y no convertir aforo o “agotado” en demanda garantizada.
- Frescura: DemandSignal guarda opcionalmente sourceUpdatedAt y validUntil; el Radar descarta señales vencidas/desactualizadas y evita puntuar franjas futuras posteriores a su vencimiento. Los informes IA vencen a las 6 h también en el cálculo, no solo en la etiqueta visual.
- UI: fichas de evento separan hora de consulta, actualización declarada por la fuente y vencimiento.
- Pruebas nuevas/actualizadas: contrato del prompt, metadatos de fuente, señal vencida, señal desactualizada, vencimiento dentro del horizonte y caducidad de informe IA. Estado de CI pendiente hasta ejecutar la nueva rama.
- Límites: no existe acceso API público confirmado al heatmap privado de Uber Driver. El camino seguro propuesto es observación manual/opt-in del conductor con timestamp y caducidad corta; no scraping, no automatización de Uber, no capturas enviadas por defecto.
- Fuentes oficiales y licencias: ver docs/BRIEFING_SOURCE_RESEARCH.md y docs/briefing-research/. No activar nuevas fuentes comerciales sin validar licencia, costo, cobertura y límites.
- Bloqueo de seguridad preexistente: la PR #17 reconoce una migración pendiente para cerrar tablas privadas; no habilitar expansión multiusuario ni sincronización sensible hasta revisar ese riesgo.
