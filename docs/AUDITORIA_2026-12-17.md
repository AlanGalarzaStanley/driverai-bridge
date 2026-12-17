# Auditoría del copiloto de turno (2026-12-17)

Una revisión independiente (otro agente que solo leyó el código, sin editar) cubrió la rama `perplexity/copiloto-turno-2026-12-17` contra `b6030bd`, más los flujos de lectura, evaluación, tarjeta flotante, historial, copiloto y radar. Sin Android SDK local: todo se valida en la CI (build, unit, lint, APK, emulador). **Nada de esto está probado en la calle.**

## Hallazgos y estado

| # | Prioridad | Hallazgo | Estado |
|---|---|---|---|
| 1 | P0 | `CopilotFeedback.valueOf` podía cerrar la app con un valor guardado inválido | Corregido (búsqueda tolerante) |
| 2 | P0/P1 | La pregunta libre a la IA remota (opcional) salía sin sanear: podía llevar teléfonos o direcciones dictadas | Corregido: `RemoteCopilotContract.redact` tapa teléfonos, mails y formas de dirección; test |
| 3 | P1 | Zona "seca" falsa al cambiar de zona o durante un viaje aceptado → aviso "Movete" erróneo | Corregido: cuenta desde que elegiste la zona (`currentZoneSetAt`) y desde el fin estimado del viaje aceptado; test |
| 4 | P1 | Con trabajo entrando, un pico cercano podía devolver "Salí ya hacia X" | Corregido: con pulso caliente no se recomienda irse; el pico queda como motivo; test |
| 5 | P1 | La zona de casa se usaba como ubicación actual y etiquetaba ofertas; la zona de ayer seguía vigente | Corregido: solo zona elegida y vigente (vence a las 4 h); la de casa ya no etiqueta ofertas |
| 6 | P1 | Historial de 100 ofertas contra "aprendizaje de 60 días"; estadísticas sesgadas por historial recortado | Corregido: tope 500 y recomendaciones sin historial completo excluidas de las estadísticas |
| 7 | P1 | Recalculo del copiloto en cada escritura de DataStore y en el hilo principal; reloj distinto al de la pantalla | Corregido: `distinctUntilChanged` en historial, cálculo en `Dispatchers.Default` con `conflate`, reloj propio de 1 min |
| 8 | P1 | Avisos repetidos si la recomendación oscila o al reiniciar | Corregido: `AlertGate` con enfriamiento de 20 min por destino, sembrado desde la bitácora al reiniciar; test |
| 9 | P1 | "Anotado: Voy" de otro día; botones Voy/Me quedo en "Quedate: se viene un pico" | Corregido |
| 10 | P1 | "$/H" y "COBRADO" mezclaban estimado con cobrado | Corregido: "$/H ACEPT." (estimado) y "ANOTADO HOY" |
| 11, 14, 15 | P1/P2 | Textos que sugerían ganancia o empujaban a aceptar | Corregidos: "índice … mayor, no es ganancia asegurada", "seguí atento a las ofertas", "pasó tus umbrales" |
| 12 | P2 | `learningFactors` con NaN o con una sola zona | Corregido; test |
| 16, 17, 20 | P2 | Meta 0 → "999 %"; billetera no cambiaba a medianoche; bitácora no cerraba ventanas con el tiempo | Corregidos |
| 18 | P2 | `ZoneId.of` sin guarda | Corregido en Turno; queda `RadarController` (zona fija del catálogo, riesgo bajo) |
| 21 | P2 | Bitácora contaba "Quedate: pico" como movimiento | Corregido; queda medir "Voy" desde la hora de salida |
| 22 | P2 | CSV decía "sin datos personales" pero incluye el alias de flota | Corregido: el texto avisa del alias |
| 23 | P2 | `runCatching` sobre suspend tragaba la cancelación | Corregido |
| 13 | P2 | Si la zona actual no tiene pronóstico nunca evalúa moverse | Pendiente (todas las zonas del catálogo tienen pronóstico hoy) |
| 19 | P2 | Horas mostradas con la zona horaria del teléfono | Pendiente: solo afecta si el teléfono no está en hora de Argentina |

## Lectura de dinámica y calificación (nuevo en este tramo)

- **Calificación del pasajero:** además de la etiqueta explícita, se lee el formato de tarjeta de Uber «4,92 (348)», verificado con las dos capturas reales anonimizadas que ya estaban en las pruebas. Solo dentro de una solicitud con tarifa (en la pantalla principal la calificación visible es la del conductor). Confianza 0,85. Si hay dos distintas, no se elige ninguna. DiDi y Cabify: sin capturas, sin validar.
- **Extra incluido en la tarjeta:** «+430,00 ARS incluido» se informa aparte ("Incluye +$ 430 de dinámica o promoción") y nunca se suma a la tarifa. Si 2 o más ofertas de los últimos 30 min en tu zona traen extra, el copiloto lo toma como señal observada de que la plataforma está pagando más ahí.
- **Dinámica visible en el mapa:** si la app de viajes muestra etiquetas cortas «+$230», «+ARS 5.800» o «1,4x» en una pantalla que no es solicitud, se guarda en memoria solo el valor más alto, la app, la hora y la zona que elegiste. Vence a los 12 min. **DriverAI no sabe en qué punto del mapa está cada etiqueta** y no lee el mapa de calor (son imágenes, no texto): lo dice así en la recomendación. Formato supuesto, sin validar con capturas reales; depende de que el lector de pantalla u OCR vea esas etiquetas.
