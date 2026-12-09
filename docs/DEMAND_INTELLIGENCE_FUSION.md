# Driver AI — Motor de inteligencia de demanda y fusión de señales

**Estado:** diseño operativo y primera mejora de frescura implementándose en `feature/demand-intelligence-fusion`. No es un feed de demanda en vivo ni una predicción calibrada. La rama parte de la candidata de piloto `release/piloto-2026-12-06`; no modifica `main` ni integra la PR #17.

## 1. El producto que queremos construir

El Radar no debe ser una colección de eventos ni un mapa que colorea zonas por intuición. Debe contestar, por zona y franja:

1. ¿Qué actividad está confirmada, programada, observada o solo estimada?
2. ¿Cuándo podría producirse un flujo de pasajeros y en qué dirección/zona?
3. ¿Qué evidencia apoya esa hipótesis y qué tan fresca es?
4. ¿Hay señales independientes que coinciden?
5. ¿Qué observación en vivo contradice o confirma el pronóstico?
6. ¿Cómo cambia la recomendación para una oferta concreta al considerar el destino y la hora de llegada?
7. ¿Qué resultado real se observó después, sin inventar viajes ni ingresos?

**Regla central:** un evento confirmado o agotado no garantiza que genere viajes de app. Puede aumentar el potencial de movimiento, pero la demanda final también depende de asistencia efectiva, modo de transporte, clima, cortes, tráfico, oferta de conductores y comportamiento de pasajeros. El aforo es escala del lugar, no asistencia.

## 2. Separar tres capas

### A. Contexto externo (qué podría mover personas)
- Eventos deportivos y espectáculos: sede, inicio, finalización, entradas agotadas si la fuente lo confirma, aforo oficial, asistencia publicada si existe, accesos y ventana probable de salida.
- Aeropuertos AEP/EZE: llegadas y partidas por ventana; separar programado, estimado y operado/observado; retrasos solo con fuente actual.
- Puerto/cruceros: escala programada, atraque observado solo con fuente autorizada, terminal y pasajeros solo cuando el dato sea publicado.
- Transporte: paro/medida confirmada, operador o líneas afectados, alcance geográfico y vigencia.
- Clima: precipitación, tormenta, viento, calor y alertas por zona/horario.
- Calendario, patrones históricos y actividad habitual: contexto de menor confianza, nunca demanda de Uber medida.

### B. Observación de plataforma (qué muestra la app en vivo)
La observación del mapa de calor de Uber Driver es una señal distinta del calendario de eventos. Uber documenta que su mapa del conductor muestra intensidad de demanda/surge y que los colores pueden representar niveles relativos; eso no significa que Driver AI tenga acceso a un API público de ese mapa.

Primera versión segura (registrador manual incorporado en esta rama; CI pendiente):
- Desde Radar > Cargar señal, el conductor puede elegir “Heatmap Uber observado”, una zona del catálogo y Normal/Alta/Surge. Se guarda localmente como señal del conductor, con confianza moderada y vencimiento a los 15 minutos.
- El conductor puede registrar una observación manual rápida: plataforma, zona/hexágono aproximado, hora, categoría visual (normal/alta/surge) y multiplicador si la propia app lo muestra.
- La captura/OCR, si se incorpora, debe ser iniciada por el conductor, procesada localmente y reducirse a esa observación estructurada. No guardar ni subir capturas, nombres, direcciones, datos de pasajeros ni GPS preciso.
- No automatizar navegación, lectura encubierta, aceptación/rechazo de viajes ni acceder a endpoints privados. No extraer datos de una cuenta o app mediante scraping no autorizado.
- Registrar que es una observación del conductor, no un feed oficial de Driver AI. Incluir hora de observación y vencimiento corto; la señal de Uber puede cambiar aproximadamente cada 10 minutos según su ayuda, así que una observación vieja pierde valor rápidamente.
- En el futuro, integrar datos de plataforma únicamente si existe API/documentación y permiso contractual explícitos.

Una observación de heatmap puede subir la confianza de un pronóstico cercano, pero no convierte automáticamente el pronóstico en certeza ni valida otras plataformas.

### C. Resultado del turno (qué ocurrió realmente)
Con consentimiento, guardar únicamente datos mínimos por zona y franja: ofertas observadas, decisión, viaje confirmado por el conductor, cobro confirmado, tiempo y resultado económico. Nunca inferir ingresos de una solicitud detectada ni registrar como cobrado un viaje que solo fue aceptado.

El aprendizaje debe comparar pronóstico y resultado con muestras suficientes, indicar tamaño de muestra y evitar perfilar ubicaciones precisas de conductores.

## 3. Motor por ventanas, no un único puntaje mágico

Usar ventanas de 30 minutos para las próximas 6–12 horas, con horizonte configurable. Cada zona debe tener:

- **Índice relativo 0–100**, calculado de forma determinística y explicable.
- **Confianza separada**, que mide calidad/frescura/cobertura de la evidencia, no probabilidad de recibir un viaje.
- **Estado de datos:** suficiente, parcial, antiguo o sin señales concretas.
- **Contribuciones visibles:** patrón horario, evento, aeropuerto, crucero, clima, paro, observación de plataforma e historial propio.
- **Fuente y tiempos:** enlace, hora de consulta, hora de actualización de la fuente si existe y vencimiento.
- **Separación por dirección del flujo:** salida de recinto, llegada al aeropuerto, partida hacia aeropuerto, desembarque, desvío por paro. No asumir que todo el flujo genera recogidas en la misma ubicación.

No sumar dos veces la misma noticia copiada por varios medios. Deduplicar por evento/lugar/horario y conservar la fuente primaria preferida.

### Ventanas iniciales para calibrar (hipótesis, no hechos)

- Estadio/show: la ventana importante es la salida y el transporte posterior; la duración del evento debe venir de la fuente o estar marcada como estimada.
- Llegada de vuelo: una ventana de pasajeros posterior al aterrizaje puede ser útil, pero cambia por equipaje, migraciones, demora y terminal. Separar llegada programada de aterrizaje observado.
- Partida de vuelo: la ventana de traslados hacia AEP/EZE suele ser anterior a la salida, no posterior.
- Crucero: el desembarque puede ser escalonado durante varias horas; el horario programado no confirma atraque ni pasajeros.
- Paro: el impacto puede desplazar viajes a apps, pero también reducir movilidad total o aumentar tiempos de viaje. No asumir siempre efecto positivo.
- Lluvia/tormenta: afecta tanto disposición a viajar como velocidad, seguridad y costo del conductor. No tratar el clima como multiplicador garantizado.

Los valores iniciales deben estar documentados como heurísticas y calibrarse con observaciones reales; no presentar umbrales como ciencia validada.

## 4. Fusión de evidencia y frescura

Cada señal debe distinguir:
- `fetchedAt`: cuándo Driver AI obtuvo/importó el dato.
- `sourceUpdatedAt`: cuándo la fuente dice haberlo actualizado, si lo declara.
- `validUntil`: hasta cuándo Driver AI considera utilizable la señal.
- `sourceUrl`: fuente directa.
- `origin`: API pública, informe IA externo, conductor, patrón general o historial.

No convertir la hora de consulta en la hora de actualización de la fuente.

Política inicial:
- Informe IA externo: caduca a las 6 horas; además, cada señal debe estar dentro de su ventana temporal.
- Observación de mapa de calor: vencimiento corto (10–15 minutos, a validar).
- Clima: usar vigencia explícita de la fuente; si falta, no usarlo como alerta actual después de una caducidad conservadora.
- Vuelos y operaciones portuarias: separar horario programado de estado observado; descartar señales vencidas.
- Eventos programados: el calendario puede consultarse con antelación, pero si no se conoce la actualización de la fuente, no afirmar que está recién confirmado. Revalidar en una ventana cercana al evento.
- Paros/cortes: solo mantener como vigentes durante el intervalo publicado; si no hay fin oficial, mostrar “vigencia no confirmada” y limitar la confianza.

Si una fuente falla, conservar el último dato bueno solo mientras siga vigente y mostrar su antigüedad. Nunca convertir un error de fuente en “cero vuelos”, “sin paro” o “sin eventos”.

## 5. Fuentes y jerarquía

Prioridad de fuente:
1. Organismo público, operador, club, recinto o ticketera responsable del evento.
2. Fuente estructurada y licenciada de proveedor especializado.
3. Medio periodístico fiable que cite a la fuente primaria.
4. Informe IA con enlace directo, siempre marcado como no verificado por Driver AI.
5. Patrón histórico o hipótesis local.

No scrapear portales que no permitan reutilización ni eludir controles de acceso.

### Matriz de fuentes a mantener en el repositorio

| Señal | Fuente primaria candidata | Lo que sí prueba | Lo que NO prueba |
|---|---|---|---|
| Clima/alertas | SMN y avisos oficiales; proveedor meteorológico con licencia comercial | Pronóstico/alerta publicada para área y hora | Demanda de viajes ni que lloverá exactamente en cada barrio |
| Eventos | Club/organizador/recinto/ticketera oficial | Evento, lugar, horario y agotado si se publica | Asistencia real, viajes ni hora exacta de salida |
| Vuelos | Aeropuertos Argentina, aerolínea o proveedor de vuelos con licencia comercial | Horario publicado/estado de vuelo según el feed | Número de pasajeros que pedirán auto |
| Cruceros | Autoridad portuaria/AGP y proveedor AIS autorizado | Agenda programada o posición/escala según fuente | Desembarque, pasajeros o viajes sin dato explícito |
| Paros/cortes | Operador, autoridad de transporte, sindicato/comunicado oficial | Servicio/área y vigencia anunciada | Que todos los usuarios cambien a apps |
| Heatmap Uber | Observación manual del propio conductor en Uber Driver | Lo que esa cuenta veía en esa zona y hora | Feed API público, demanda de DiDi/Cabify/inDrive ni disponibilidad futura |
| Patrones | Historial local y datos abiertos con licencia comprobada | Tendencias históricas en su granularidad real | Demanda actual de plataformas si no la mide |

No incorporar a producción una fuente hasta verificar endpoint/archivo, cobertura, licencia, atribución, frecuencia, cuotas, política de caché y continuidad. Datos SUBE pueden describir transporte público, no pedidos de aplicaciones; un dataset por hora/zona sin licencia clara queda fuera hasta resolver derechos.

## 6. El cruce con la tarjeta de oferta

Para cada oferta reconocida:
1. Calcular la hora de llegada estimada = ahora + recogida + viaje. Si la recogida o duración falta, no fingir precisión.
2. Identificar la zona de destino con confianza explícita; si el texto solo menciona una avenida o un barrio dudoso, mostrar “destino aproximado” o no cruzar.
3. Consultar el pronóstico de la zona de destino en la ventana de llegada y la ventana posterior relevante.
4. Mostrar una línea breve: nivel relativo, índice, confianza, motivo principal, hora de la señal y dato que falta.
5. Mantener el veredicto económico determinístico separado: la demanda futura no compensa automáticamente una oferta que no cumple el mínimo configurado.
6. Si el viaje termina cerca de un evento, AEP/EZE o terminal, indicar la oportunidad potencial después de la llegada solo si hay señal vigente y la zona está identificada con suficiente confianza.
7. No recomendar “ir al aeropuerto/estadio” sin estimar el costo/tiempo de traslado y comparar con la zona actual.
8. No confundir destino del viaje con punto de recogida ni con zona del evento.

Ejemplo de explicación aceptable:
“CONVIENE por tu mínimo de $/h. Llegarías a Palermo cerca de las 21:20; hay un evento programado que podría generar salida entre 22:00 y 23:00. Confianza media; no hay datos de pedidos en vivo. No incluí el regreso vacío.”

Ejemplo que se debe prohibir:
“Evento agotado: seguro habrá viajes y vas a ganar más.”

## 7. Prompt del informe externo

El prompt de `AiReport.prompt` debe pedir al agente externo una búsqueda estratégica, no un resumen de noticias. Debe:
- Usar la fecha/hora exacta y zona horaria de AMBA.
- Priorizar fuentes primarias y enlazar cada señal.
- Contar vuelos por ventana únicamente si los registros se pudieron contar; distinguir llegadas, partidas, programados, retrasados y operados.
- Para eventos, priorizar asistencia esperada con evidencia, agotado confirmado, aforo como escala, finalización y salida; no deducir asistencia del aforo.
- Para cruceros, distinguir agenda de atraque observado, y buques de pasajeros.
- Para paros, declarar operador, líneas afectadas, área y vigencia.
- Para clima, identificar alertas oficiales, área y ventana.
- Señalar coincidencias de eventos solo cuando sus ventanas y zonas se solapan.
- Devolver vigencia y hora de actualización de fuente cuando exista.
- Marcar los datos que no pudo verificar; no convertir ausencias en cero.
- Declarar que no puede ver el heatmap privado de Uber del conductor ni leer la app en vivo. Esa observación se registra por separado dentro de Driver AI.
- Devolver JSON compatible con el importador actual, más campos opcionales de frescura/evidencia que Driver AI valide antes de usarlos.

## 8. Lenguaje visual universal del Radar

Semántica consistente en toda la app:
- Verde + ✓: cumple los criterios económicos configurados / resultado favorable.
- Rojo + ✕: no cumple los criterios económicos.
- Ámbar + ?: falta información o hay incertidumbre; “REVISAR”.
- Azul + reloj: señal programada o temporal.
- Rombo con icono: evento.
- Avión: actividad aeroportuaria.
- Barco: crucero/puerto.
- Nube/gota: clima.
- Tren/colectivo con alerta: interrupción de transporte.
- Ojo/onda: observación en vivo de plataforma.
- Línea punteada o etiqueta “estimado”: hipótesis, nunca hecho confirmado.

El color no puede ser el único canal: agregar símbolo, texto breve y estado de confianza. No pintar de verde todas las zonas por defecto. En el mapa, un índice relativo alto no equivale al semáforo económico de una oferta.

## 9. Privacidad, seguridad y costos

- No enviar direcciones, GPS preciso, capturas, texto OCR ni datos personales al chatbot externo.
- No incluir claves de proveedores en el APK.
- No permitir que el LLM cambie el veredicto determinístico de la oferta ni escriba ingresos.
- Las observaciones de heatmap deben ser voluntarias y agregadas con consentimiento antes de cualquier aprendizaje compartido.
- Aplicar cuotas, límites de frecuencia, timeout y caché a feeds externos.
- No activar el nuevo backend de señales mientras existan tablas privadas expuestas o sin autorización adecuada. La migración de seguridad pendiente de la PR #17 es un bloqueo independiente que debe resolverse antes de ampliar el piloto.

## 10. Puertas de aceptación

1. Cada señal tiene fuente, zona, ventana, origen y hora de consulta; si la fuente publica actualización/vigencia, se conserva.
2. Las señales vencidas no influyen en el índice.
3. Un informe IA con más de 6 horas no influye en el Radar aunque sus eventos todavía estén guardados.
4. Una fuente caída no borra el último dato válido ni se interpreta como ausencia del evento.
5. Aforo, agotado y asistencia son campos semánticamente distintos.
6. Un evento que termina después de la hora de llegada no se muestra como oportunidad inmediata; sí puede mostrarse su ventana futura.
7. El viaje conserva veredicto económico independiente del índice.
8. La observación manual del heatmap tiene origen “cargada por vos”, timestamp y vencimiento; el formulario no captura la pantalla ni consulta APIs privadas.
9. Se evalúa en tests el mismo caso con señal fresca, vencida, sin URL, con hora de fuente ausente y con origen IA.
10. Toda afirmación de precisión se acompaña de muestra y resultado medido; hasta entonces, el índice se denomina “oportunidad relativa”.

## Fuentes de referencia

- API oficiales de BA Data (tránsito en tiempo real y cortes): https://buenosaires.gob.ar/innovacionytransformaciondigital/datos-abiertos-de-buenos-aires/apis
- API Transporte CABA: https://buenosaires.gob.ar/movilidad-e-infraestructura/movilidad/api-transporte
- La API Transporte requiere token y su propia documentación advierte que algunos datos pueden estar desactualizados o ser imprecisos; cada adaptador debe mostrar su actualización y cobertura en vez de asumir precisión absoluta.
- Ayuda oficial de Uber sobre zonas y tendencias de demanda: https://help.uber.com/en/driving-and-delivering/article/what-are-the-steps-to-sign-up?nodeId=d88f5fd2-59a1-4d84-a2ed-609d05b058d2
- Uber Help indica que el mapa usa datos de los últimos 28 días para mostrar zonas de demanda/espera y que el Earnings Heatmap se actualiza aproximadamente cada 10 minutos; tratarlo como señal útil de la plataforma, no como conteo exacto de viajes en tiempo real: https://help.uber.com/am/driving-and-delivering/article/not-getting-trip-requests?nodeId=3f3488ee-5b48-4dc1-8112-16f62f018e6a y https://help.uber.com/driving-and-delivering/article/feedback-about-prices?nodeId=a7bce862-ed89-4ac3-92c7-90dd16767861
- Marcadores de recintos en Uber Driver: https://help.uber.com/so/driving-and-delivering/article/understanding-venue-markers-in-the-driver-app?nodeId=fd47bf2a-95f2-4338-bd57-801c73dc31b0
- Alertas oficiales del SMN: https://www.smn.gob.ar/alertas
- Agenda de cruceros de Puerto Buenos Aires: https://www.argentina.gob.ar/economia/agencia-nacional-de-puertos-y-navegacion/puertos/puerto-buenos-aires/buques/cruceros
- Noticias oficiales de Transporte: https://www.argentina.gob.ar/transporte/noticias
- Fuentes y condiciones de reutilización detalladas en `docs/BRIEFING_SOURCE_RESEARCH.md` y `docs/briefing-research/`.

## Contrato estructurado y deduplicación (incremento de procedencia)

Cada señal ahora puede conservar, además del origen y la vigencia:

- clasificación declarada de evidencia (confirmado, programado, estimado, pronóstico, histórico o no verificado);
- aforo publicado por la fuente separado de la capacidad de referencia del catálogo;
- asistencia confirmada y asistencia esperada en campos distintos;
- estado de entradas, modos afectados, flujo probable explícitamente marcado como hipótesis y nota del mecanismo de impacto;
- hora de actualización de la fuente separada de la hora en que DriverAI consultó/importó el dato.

Una respuesta importada desde IA conserva siempre el origen **IA externa · verificar**. La clasificación que la IA escriba no se convierte en verificación independiente. Si la fuente no informa hora de actualización, se limita la confianza; si la vigencia venció o la fecha declarada es ilegible/futura, la señal se rechaza.

El motor consolida duplicados exactos de forma conservadora usando tipo, recinto/zona, título normalizado y bloque temporal de 30 minutos. Si dos fuentes describen un mismo evento, no se suman dos veces los puntos. Esto no resuelve todavía todas las variantes semánticas de títulos; las coincidencias ambiguas deben seguir siendo revisables y no se deben fusionar automáticamente.

La ficha del evento distingue capacidad de catálogo, aforo reportado, asistencia reportada y asistencia estimada. Si un dato no fue publicado, no se sustituye por cero. La ficha también distingue hora de actualización de la fuente, hora de consulta de DriverAI y vencimiento declarado.
