# Motor de demanda predictiva fusionada — Driver AI

**Estado:** port del PR #30 (`feature/demand-fusion-engine-2026-12-08`) a la consolidación del 2026-12-20, corregido contra el código actual. El diseño amplio (capas, flujo de pasajeros, ventanas de calibración) está en [DEMAND_INTELLIGENCE_FUSION.md](DEMAND_INTELLIGENCE_FUSION.md); este documento fija **qué reglas de fusión están implementadas hoy y con qué nombres**. No afirma que todas las fuentes estén conectadas ni que el índice esté calibrado con demanda real.

## La distinción crítica

- **Capacidad del recinto (catálogo DriverAI)** = escala de referencia del lugar (`DemandSignal.capacity` / `Venue.capacity`). No es asistencia.
- **Aforo publicado por la fuente** = lo que declara la fuente (`reportedCapacity`). Se muestra en una línea propia; no reemplaza ni se mezcla con la del catálogo.
- **Entradas agotadas** (`ticketStatus`) = señal de convocatoria, solo si la fuente lo dice explícitamente. No es asistencia observada.
- **Asistencia reportada / esperada** (`reportedAttendance` / `expectedAttendance`) = campos separados; nunca se deducen del aforo.
- **Demanda de viajes** = no se mide. Ninguno de los campos anteriores se convierte en cantidad de pasajeros ni de pedidos.
- **Índice 0–100** = prioridad relativa entre zonas de Driver AI, no probabilidad de recibir un viaje ni de ganar dinero.
- Vuelo programado ≠ aterrizado ≠ pasajeros que piden viaje. Crucero planificado ≠ atraque ≠ pasajeros. Alerta meteorológica ≠ viajes. Heatmap de una app = señal de esa plataforma, no demanda total.

## Reglas implementadas

| Regla | Dónde | Test |
|---|---|---|
| Señales con `validUntil` pasado no contribuyen; tampoco en franjas posteriores a su vencimiento | `DemandRadar.isStale`, `signalPoints` | `IntelTest.senalVencidaNoAportaAlRadar`, `senalDejaDeInfluirEnFranjasPosterioresASuVencimiento` |
| Señales públicas sin `validUntil` caducan por antigüedad según tipo (IA 6 h, clima 90 min, vuelos 2 h, crucero 24 h, paro 6 h, eventos 48 h, feriado 7 d), medida desde `sourceUpdatedAt` o, si falta, `fetchedAt` | `DemandRadar.isStale` | `senalPublicaDesactualizadaNoAportaAlRadar` |
| Informe IA con más de 6 h desde su importación no entra al Radar | `IntelRepository.allSignals` | `informeIAcaducadoNoAportaAlRadar` |
| El mismo evento repetido (tipo + recinto/zona + título normalizado + bloque de 30 min) se cuenta una sola vez; se conserva el registro con mejor evidencia (API confirmada > conductor observado > API > conductor > IA) y no se suman puntajes ni confianza | `DemandRadar.deduplicateSignals` | `senalesDuplicadasNoInflanElIndice` (compara índice y confianza en toda la ventana de impacto) |
| Informe IA: se rechaza señal vencida, con actualización de fuente en el futuro o fechas ilegibles; sin `actualizado_fuente` o sin vigencia la confianza queda ≤ 0,40; tope general 0,55 (0,35 sin URL) | `AiReport.parse` | `AiReportAndPilotTest.parse_*` |
| Ficha de evento y lista de señales: capacidad del catálogo y aforo publicado en líneas separadas, con aviso de que no es asistencia ni viajes | `RadarSheetText.capacityLines` | `RadarMapLayoutTest.fichaDeEventoSeparaCapacidadDelCatalogoDelAforoPublicado` |
| Ficha de evento: tipo de dato declarado, origen, hora de consulta, hora de actualización de la fuente (o “no informa”), vigencia | `RadarMapCard.EventSheet`, `RadarScreen.SignalRow` | — (UI) |
| Destino de la oferta: “oportunidad estimada … (índice, índice relativo)”, “confianza baja” y “zona aproximada” cuando corresponde | `DestinationOutlook.shortLine` | `IntelTest.zonaDeDestino_combinaConElRadar` |
| ETA de destino = ahora + minutos de recogida + minutos de viaje; sin alguno de los dos, no hay pronóstico de destino | `estimateDestinationArrivalAt` | `DestinationArrivalTest` |

Límite conocido de la deduplicación: es conservadora. Dos títulos distintos para el mismo show, o horarios que caen en bloques de 30 min distintos, **no** se unen. Además conserva una sola fuente (la mejor); todavía no guarda la lista de fuentes corroborantes.

## Contrato del informe IA externo

El prompt actual (`AiReport.prompt`) pide estos campos por señal. Los nombres del esquema del PR #30 se aceptan como alias para no perder datos de informes generados con la versión anterior:

| Campo actual | Alias aceptado | Destino en `DemandSignal` |
|---|---|---|
| `actualizado_fuente` | `sourceUpdatedAt` | `sourceUpdatedAt` |
| `valido_hasta` | `vigencia_hasta`, `validUntil` | `validUntil` |
| `estado_evidencia` | `tipo_dato` | `factType` |
| `aforo_reportado` | `aforo_publicado` | `reportedCapacity` |
| `asistencia_confirmada` | `asistencia_reportada` | `reportedAttendance` |
| `asistencia_esperada` | — | `expectedAttendance` |
| `entradas_agotadas` (true/false) | `estado_entradas` (`agotadas_confirmadas`, `venta_activa`) | `ticketStatus` (otros textos se descartan) |
| `modos_afectados`, `nota_impacto` | — | `affectedModes`, `impactNote` |

`factType` admite: observado (conductor), confirmado por fuente, programado, estimado, pronóstico, histórico y no verificado. Toda señal importada conserva `origin = IA_EXTERNA`: la clasificación declarada por la IA no se convierte en verificación de Driver AI, y la ficha lo dice explícitamente.

## Fuentes: orden y disponibilidad

| Señal | Fuente primaria / estrategia | Estado que se debe mostrar |
|---|---|---|
| Eventos deportivos | Liga, club, estadio u organizador oficial | Programado hasta que haya evidencia del inicio/final real |
| Shows y recitales | Web oficial del recinto, organizador y ticketera autorizada | Programado; “agotado” solo con fuente explícita |
| Tránsito y cortes CABA | API oficial de Buenos Aires, verificando términos | Observado/actualizado según el feed |
| Paros | Comunicados de operador, sindicato y autoridad | Anunciado, confirmado, en negociación o desmentido |
| Alertas meteorológicas | SMN | Alerta oficial con zona y vigencia |
| Pronóstico horario | Open-Meteo hoy (revisar licencia antes de uso comercial) | Pronóstico, nunca observación |
| AEP / EZE | Aeropuertos Argentina; proveedores solo con licencia | Programado, estimado, aterrizado, cancelado |
| Cruceros | Agenda de la Administración General de Puertos | Planificado hasta confirmar atraque |
| Heatmap Uber | Observación manual del conductor (`platformHeatmapObservation`); no hay API pública autorizada | Observación tuya, con hora y zona |

Referencias para verificar antes de conectar:
- BA Data/API: https://buenosaires.gob.ar/innovacionytransformaciondigital/datos-abiertos-de-buenos-aires/apis
- API de Transporte CABA: https://datosabiertos-apis.buenosaires.gob.ar/BA_Root/Documentacion?schema_name=Transporte_3
- Alertas SMN: https://www.smn.gob.ar/alertas
- Vuelos Aeropuertos Argentina: https://www.aeropuertosargentina.com/es/vuelos
- Cruceros AGP: https://www.argentina.gob.ar/economia/administracion-general-de-puertos-sau/puertos/buques/informes-de-cruceros-por-temporada

Una página visible no implica permiso para extraer ni redistribuir sus datos: revisar términos antes de automatizar.

## Qué no se portó del documento original

- **“Economía visual universal”** (✓/✕/! y colores): lo reemplaza el rediseño vigente en [LENGUAJE_VISUAL.md](LENGUAJE_VISUAL.md); la app evita emojis y no depende solo del color.
- **“Economía integral del vehículo”**: implementado en `VehicleWear` (reservas estimadas, sin precios precargados) y cubierto por `VehicleWearTest` y `DemandSymbolsWearTest`.
- **“Conservar todas las fuentes corroborantes” al deduplicar**: el código conserva solo la mejor; queda como pendiente, no como hecho.

## Pendiente

1. Guardar fuentes corroborantes al deduplicar y mostrarlas en la ficha, sin subir la confianza por copias del mismo comunicado.
2. Conectar fuentes oficiales de a una, después de verificar licencia, cobertura y estabilidad.
3. Calibrar pesos y ventanas con observaciones reales y consentimiento; hasta entonces, el índice es heurístico.
