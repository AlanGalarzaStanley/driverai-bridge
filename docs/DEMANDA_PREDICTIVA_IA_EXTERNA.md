# Radar predictivo de Driver AI: IA externa + datos estructurados

## Decisión de producto

Driver AI NO debe intentar reemplazar a GPT, Gemini o Claude construyendo un agregador enorme de APIs. El Radar se alimenta de un informe predictivo estructurado, generado por una IA externa mediante un prompt/skill de investigación denso y versionado. La app valida el contrato, normaliza la información y la representa en el mapa y en la tarjeta de oferta.

La app conserva responsabilidades propias: validar esquema, ventanas temporales, zonas, duplicados, vigencia, procedencia y confianza; calcular métricas económicas; combinar la señal predictiva con la evaluación del viaje. La IA externa investiga y sintetiza; la app no inventa datos ni delega su aritmética económica al LLM.

## Por qué predicción antes que demanda en vivo

La pregunta principal no es «¿dónde parece haber demanda ahora?», sino «¿qué zonas podrían generar oportunidades durante la ventana en que yo pueda llegar y moverme allí?». Un conductor que sale de Quilmes puede tardar bastante en llegar al centro. Una señal actual puede estar vencida a su llegada; una salida de estadio, concierto, teatro, vuelo o crucero programada dentro de esa ventana puede ser más útil para decidir anticipadamente.

Cada señal debe tener zona concreta; hora local de inicio y fin con zona horaria America/Argentina/Buenos_Aires; fase (preparación, ingreso, evento en curso, salida/dispersión, impacto posterior); hora de generación del informe y límite de vigencia; evidencia y fuente/URL; tipo de evidencia (confirmado oficialmente, fuente secundaria, patrón histórico o inferencia de IA); confianza categórica; explicación breve; efecto esperado sin convertir aforo o asistentes en viajes garantizados; y restricciones/riesgos de tránsito.

## Contrato de datos

La salida debe ser JSON válido, sin Markdown ni texto fuera del objeto. Es un informe por ventana temporal; el integrador rechaza o pone en cuarentena entradas inválidas, pasadas o sin procedencia. Los campos desconocidos quedan como null o listas vacías, nunca se rellenan inventando.

Esquema conceptual mínimo:
- schema_version: versión del contrato.
- generated_at, valid_from, valid_until: ISO-8601 con offset.
- area: AMBA, con foco en CABA/GBA y zonas del catálogo interno.
- summary: resumen operacional breve.
- zone_forecasts[]: zone_id (si coincide con catálogo), zone_name, window_start, window_end, level (muy_baja/baja/media/alta/muy_alta), relative_index (0–100 o null), confidence (baja/media/alta), expected_direction (sube/estable/baja/desconocida), why y arrival_phase.
- signals[]: id, kind, title, zone_ids[], start_at, end_at, expected_impact_window_start, expected_impact_window_end, phase, status, attendance_estimate, capacity, source_type, sources[], confidence, reasoning_summary y uncertainties[].
- sources[]: title, publisher, url, published_at, checked_at y supports.
- caveats[]: falta de datos, posibles cancelaciones, cortes o incertidumbres.
- no_data_zones[]: zonas/franjas sin evidencia suficiente.

El índice es una escala relativa de oportunidad potencial, NO cantidad de pedidos, probabilidad matemática calibrada, tarifa ni promesa de ingresos. El aforo es capacidad máxima, no asistencia. La asistencia no equivale a viajes de app.

## Prompt maestro de investigación para ejecutar fuera de la app

Actuá como analista operativo de demanda potencial para un conductor de apps de viajes en AMBA, Argentina. Investigá exclusivamente la ventana horaria solicitada y devolvé datos utilizables para anticipar en qué zonas podría haber oportunidades cuando el conductor llegue, no una descripción turística ni una lista genérica de eventos.

PARÁMETROS DE ENTRADA:
- window_start y window_end: fecha/hora ISO-8601 con zona horaria de Buenos Aires.
- current_zone y travel_time_minutes, opcionales.
- zone_catalog: identificadores y nombres de zonas admitidos por la app.
- previous_report, opcional: informe previo para comparar cambios, sin copiar señales vencidas.

INVESTIGACIÓN OBLIGATORIA:
1. Agenda oficial de estadios, fútbol y otros deportes; recinto, inicio/final, aforo y asistencia publicada si existe; distinguir evento confirmado de rumor.
2. Conciertos, teatros, festivales, centros culturales, exposiciones y eventos masivos; horarios de salida/dispersión y duración probable solo si hay evidencia.
3. Calendarios oficiales y páginas de organizadores/recintos. Usar fuentes secundarias para contrastar, no para fingir confirmación oficial.
4. Vuelos de AEP/EZE y llegadas concentradas únicamente si se encuentran horarios vigentes; no aplicar promedios históricos como si fueran vuelos reales.
5. Cruceros y terminales solo con escalas/arribos vigentes verificables.
6. Paros, cortes, obras y desvíos de transporte o calles; registrar zona, horario, alcance y fuente.
7. Clima/alertas oficiales que puedan cambiar la movilidad o hacer insegura la conducción.
8. Señales que se solapan por zona y hora; explicar si se refuerzan o contrarrestan.
9. Para cada evento, estimar fases de preparación, llegada, salida y cola posterior solo cuando sea razonable y dejar explícita la incertidumbre. Nunca asumir que todos los asistentes usan aplicaciones.
10. Revisar cancelaciones, cambios de horario y actualidad de las páginas. Registrar checked_at y published_at.

MÉTODO:
- Priorizar señales futuras dentro de la ventana, especialmente las que coinciden con el tiempo estimado de llegada del conductor.
- Comparar zonas y franjas, no prometer volúmenes absolutos.
- Asignar nivel e índice relativo solo si hay evidencia suficiente; explicar las variables determinantes.
- Distinguir explícitamente: CONFIRMADO, FUENTE SECUNDARIA, PATRÓN HISTÓRICO, INFERENCIA DE IA y SIN DATOS.
- No inventar eventos, horarios, asistencia, vuelos, cortes, links, demanda ni ganancias.
- Si la búsqueda no encuentra evidencia, devolver no_data_zones y baja confianza; no completar con conocimiento desactualizado.
- No recomendar circular hacia una zona con alerta de riesgo grave sin indicar el riesgo.

SALIDA:
Devolvé únicamente un JSON válido que cumpla el contrato de datos de Driver AI. No agregues Markdown, comentarios ni texto fuera del JSON. Usá horas ISO-8601 con offset de Buenos Aires. Toda señal concreta debe incluir fuente/URL si se pudo encontrar, fecha de verificación, estado y nivel de confianza. El índice 0–100 es relativo y no es una predicción de pedidos ni de ingresos.

## Cómo compone el Radar la app

1. Validar JSON y versión del esquema.
2. Rechazar fechas malformadas, zonas desconocidas sin correspondencia, señales vencidas y duplicados.
3. Conservar fuente, tipo de evidencia, hora de verificación, incertidumbre y ventana de impacto en cada señal.
4. Agrupar señales por zona y franja temporal; separar impacto de llegada, evento en curso y salida.
5. Mostrar mapa con leyenda legible y niveles diferenciados; evitar pintar todo de verde. Si no hay evidencia, mostrar «sin datos», no un valor neutro presentado como medición.
6. Permitir elegir «Ahora», «Al llegar», «Próxima hora» y «Más tarde» con hora concreta.
7. Calcular el pronóstico de destino en la hora estimada de llegada; si queda fuera de vigencia, no mostrarlo como vigente.
8. Pasar un único parámetro compacto a la evaluación de oferta: ventaja estratégica del destino con dirección, confianza, frescura y motivo. No debe reemplazar ni ocultar los números económicos.
9. No usar el nivel del Radar como sustituto de tarifa, km, minutos, coste o rentabilidad.

## La tarjeta de oferta: economía primero, Radar como parámetro

La tarjeta debe mostrar con prioridad:
- tarifa ofrecida;
- kilómetros de recogida, kilómetros del viaje y kilómetros totales estimados (incluido retorno vacío si corresponde);
- PESOS BRUTOS POR KILÓMETRO TOTAL;
- minutos de recogida, minutos del viaje y minutos totales estimados;
- PESOS BRUTOS POR HORA TOTAL;
- costes disponibles (combustible/GNC, coste por km, reserva de desgaste), margen estimado y advertencias de datos faltantes;
- veredicto económico: CONVIENE / NO CONVIENE / REVISAR, con motivo.

Después, como un parámetro adicional claramente separado:
- destino y hora estimada de llegada;
- pronóstico relativo para esa zona/franja;
- ventaja o desventaja estratégica, fuente/confianza/vigencia;
- advertencia si el límite personal de recogida se supera;
- posible excepción estratégica solo si la evidencia lo justifica.

La señal estratégica puede matizar la decisión, nunca maquillar un mal rendimiento económico ni cambiar silenciosamente el veredicto. El conductor conserva la decisión final.

## Límites y aceptación

- Sin APIs masivas obligatorias para eventos: el flujo principal puede ser un informe generado externamente y cargado/importado como JSON.
- Una futura automatización del prompt puede facilitar la actualización, pero la app debe poder consumir un informe estructurado sin depender de un proveedor específico.
- Proveedores intercambiables: GPT, Gemini, Claude u otro; no codificar el producto alrededor de una sola IA.
- Si no hay informe vigente, Radar debe decirlo claramente y la tarjeta decide con sus parámetros económicos disponibles.
- No presentar estimaciones como hechos, no garantizar viajes y no automatizar aceptación de ofertas en apps de terceros.
- Para declarar listo el producto: validar importación/actualización de informes, manejo de JSON inválido y vencido, render del mapa por zonas/franjas, cálculo económico con km y pesos/hora, y pruebas reales de la tarjeta. La prueba en calle debe confirmar utilidad, no fingir exactitud estadística sin datos.
