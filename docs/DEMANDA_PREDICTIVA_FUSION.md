# Motor de demanda predictiva fusionada — Driver AI

**Estado:** especificación de producto y arquitectura. No afirma que todas las fuentes estén conectadas ni que el índice esté calibrado con demanda real.

## Objetivo

Convertir señales públicas y observaciones del conductor en una estimación explicable de **dónde y cuándo podría haber mejores oportunidades de viaje**, y cruzarla con la hora estimada de llegada de cada oferta. No predecir ingresos garantizados.

El ciclo del producto es:

1. **Detectar:** recopilar señales con origen, tipo de dato, hora de actualización, vigencia y cobertura.
2. **Normalizar:** convertir cada fuente a una señal común, sin confundir horario planificado con hecho observado.
3. **Predecir:** calcular por zona y franja de 30 minutos un índice relativo y una confianza independiente.
4. **Aplicar al viaje:** calcular la hora de llegada estimada y consultar la zona de destino para ese instante.
5. **Recomendar:** explicar rentabilidad inmediata, oportunidad contextual y límites en una tarjeta breve.
6. **Aprender:** registrar solo resultados confirmados por el conductor y observaciones voluntarias; evaluar errores por zona/franja.

## La distinción crítica

- **Aforo** = capacidad máxima del recinto, no cantidad de asistentes.
- **Entradas agotadas** = señal de convocatoria, no asistencia observada ni demanda garantizada.
- **Evento programado** = agenda, no prueba de que se realice según horario.
- **Vuelo programado** ≠ vuelo aterrizado; vuelo aterrizado ≠ pasajeros que pidan un viaje.
- **Crucero planificado** ≠ atraque confirmado; buque ≠ cantidad conocida de pasajeros que usarán apps.
- **Alerta meteorológica** ≠ cantidad de viajes.
- **Heatmap de una app** = señal de esa plataforma, no demanda total de todas las aplicaciones.
- **Índice 0–100** = prioridad relativa de Driver AI, no probabilidad de recibir un viaje ni de ganar dinero.

## Arquitectura recomendada

### Capa A — Registro de fuentes

Cada adaptador de fuente debe declarar:

- source_id, nombre y URL directa.
- responsable y licencia/condiciones de reutilización.
- tipo de dato: observado, programado, pronostico, historico o no_verificado.
- hora del hecho y zona horaria.
- source_updated_at: actualización declarada por la fuente, si existe.
- fetched_at: cuándo Driver AI consultó/importó el dato.
- valid_until: cuándo deja de ser válido.
- zona geográfica real y resolución de cobertura.
- método de obtención: API, descarga autorizada, curaduría manual o observación del conductor.
- confianza de la fuente y motivo.
- estado: disponible, parcial, vencida, error, sin cobertura o sin autorización.

No inventar una hora de actualización. Si la fuente no la publica, dejarla ausente y reducir la confianza.

### Capa B — Adaptadores de señales

Mantener cada fuente desacoplada. Un fallo en vuelos no debe borrar clima o eventos; un proveedor nuevo no debe exigir cambios en la interfaz de la app. Los secretos de proveedores se mantienen en backend.

Los adaptadores deben ser idempotentes: el mismo evento importado por dos fuentes no puede sumarse dos veces como si fueran dos eventos independientes. La deduplicación usa identidad de evento, recinto, hora y similitud de título, conservando todas las fuentes corroborantes.

### Capa C — Motor determinístico

Calcular cada zona por intervalos de 30 minutos para las próximas 6 horas y un horizonte extendido para el plan del día.

El índice actual de Driver AI es una base heurística. Para mejorarlo:

1. Mantener el patrón horario general como prior de baja confianza.
2. Añadir contribuciones de señales según tipo, tiempo de impacto, distancia al área, intensidad y calidad de evidencia.
3. Reducir peso por antigüedad, cobertura parcial o ubicación aproximada.
4. Evitar sumar varias veces reportes de la misma fuente sobre el mismo hecho.
5. Permitir corroboración independiente, pero no elevar la confianza solo porque muchas páginas copian el mismo comunicado.
6. Calcular confianza por separado del índice.
7. Si faltan señales, mostrar patrón horario o “Sin datos suficientes”; no mostrar un cero que parezca ausencia real de demanda.
8. Guardar la explicación de cada aporte para que el conductor pueda entender por qué cambió el índice.

No fijar pesos como “verdad científica”. Los pesos iniciales son hipótesis configurables y deben calibrarse con observaciones reales.

### Capa D — Contexto de destino de una oferta

Para una oferta con recogida estimada en T_pickup y duración de viaje T_trip:

**ETA_destino = hora_actual + T_pickup + T_trip**

Consultar el pronóstico de la zona de destino en esa ETA. Si la zona detectada es dudosa, mostrar “Destino aproximado” y no usarlo como un dato exacto.

La tarjeta debe separar dos decisiones:

- **Rentabilidad del viaje:** dinero, distancia, tiempo y costos. No se manipula por un índice del Radar.
- **Ventaja estratégica potencial:** si el destino queda cerca de una señal relevante a la hora de llegada, mostrarla como información adicional.

Ejemplo de mensaje: “Destino: Villa Crespo · llegada estimada 23:10. Señal: salida prevista de un show entre 23:00 y 00:10. Oportunidad potencial; demanda no confirmada.”

Una oportunidad futura no debe convertir automáticamente una oferta no rentable en “Conviene”. Si se desarrolla un modelo de retorno, debe calcularse aparte, incluir el posible kilometraje vacío, probabilidad calibrada y tiempo adicional, y mostrarse como estimación separada.

## Fuentes: orden y disponibilidad

| Señal | Fuente primaria / estrategia | Estado que se debe mostrar |
|---|---|---|
| Eventos deportivos | Liga, club, estadio u organizador oficial; proveedor deportivo autorizado como complemento | Programado hasta que exista evidencia del inicio/final real |
| Shows y recitales | Web oficial del recinto, organizador y ticketera autorizada | Programado; “agotado” solo con fuente explícita |
| Tránsito y cortes en CABA | API oficial de Buenos Aires, endpoints de tránsito/cortes/eventos, verificando términos y disponibilidad | Observado/actualizado según el feed |
| Transporte público CABA | API oficial de Transporte, GTFS y alertas de servicio donde estén disponibles | Feed observado con hora de actualización |
| Paros y medidas de fuerza | Comunicados oficiales de operador, sindicato y autoridad competente; corroboración entre partes | Anunciado, confirmado, en negociación o desmentido |
| Alertas meteorológicas | Servicio Meteorológico Nacional (SMN) | Alerta oficial con zona y vigencia |
| Pronóstico horario | Proveedor meteorológico con condiciones de uso comercial compatibles; Open-Meteo requiere revisar plan/licencia antes de producción comercial | Pronóstico, nunca observación |
| Aeroparque / Ezeiza | Tablero oficial de Aeropuertos Argentina; proveedor como FlightAware AeroAPI solo con licencia/contrato apropiado | Programado, estimado, aterrizado, cancelado según fuente |
| Cruceros | Informes/agenda oficial de Administración General de Puertos y autoridad portuaria | Planificado hasta confirmar atraque/desembarque |
| Heatmap Uber | Función visible en Uber Driver, consultada por el conductor; no se identificó una API pública autorizada para importar ese heatmap | Observación manual del conductor, con hora y zona |
| Heatmap de otras apps | Solo si la plataforma ofrece una fuente o función autorizada; si no, observación manual | No extrapolar de una plataforma a las demás |
| Historial propio | Datos locales de ofertas evaluadas y viajes/cobros confirmados | Muestra personal, con tamaño de muestra |
| Datos colaborativos | Solo con consentimiento, minimización, agregación y controles anti-reidentificación | Muestra agregada; no publicar ubicaciones individuales |

Referencias oficiales para verificar antes de conectar:
- BA Data/API y endpoints de movilidad: https://buenosaires.gob.ar/innovacionytransformaciondigital/datos-abiertos-de-buenos-aires/apis
- API de Transporte CABA: https://datosabiertos-apis.buenosaires.gob.ar/BA_Root/Documentacion?schema_name=Transporte_3
- Alertas SMN: https://www.smn.gob.ar/alertas
- Vuelos Aeropuertos Argentina: https://www.aeropuertosargentina.com/es/vuelos
- Movimientos estadísticos ANAC: https://datos.transporte.gob.ar/
- Cruceros AGP: https://www.argentina.gob.ar/economia/administracion-general-de-puertos-sau/puertos/buques/informes-de-cruceros-por-temporada
- Uber Driver: información de heatmap y tendencias horarias: https://help.uber.com/driving-and-delivering/article/not-getting-trip-requests?nodeId=3f3488ee-5b48-4dc1-8112-16f62f018e6a
- Uber Earnings Heatmap: https://help.uber.com/driving-and-delivering/article/feedback-about-prices?nodeId=a7bce862-ed89-4ac3-92c7-90dd16767861

**Importante:** una página web visible no implica permiso para hacer scraping ni redistribuir sus datos. Revisar los términos vigentes y el contrato de cada proveedor antes de automatizar o almacenar datos.

## Uber Heatmap: usarlo para corroborar, sin inventar una integración

La ayuda oficial de Uber describe el heatmap de Driver como una comparación de áreas de demanda y la función de tendencias horarias; otra página de ayuda describe señales de heatmap que se refrescan aproximadamente cada 10 minutos. Esto no demuestra que exista una API pública para extraerlas.

Primera versión segura:

1. El conductor mira el mapa dentro de su app oficial.
2. En Driver AI pulsa “Registrar observación”.
3. Selecciona zona, hora, nivel visual observado y multiplicador si la app lo muestra.
4. Opcionalmente indica plataforma y una nota breve; no se exige captura.
5. Driver AI etiqueta el registro “Observación del conductor · no verificada por API”, conserva hora y permite corregirlo o borrarlo.
6. El algoritmo compara esta observación con su propio pronóstico en la misma zona/franja.

No hacer scraping de la app, no eludir autenticación y no presentar una observación manual como feed en vivo. Una futura integración automatizada requiere una interfaz autorizada y revisión de términos.

## Regla para eventos masivos

La prioridad de un evento depende de más que la capacidad:

- probabilidad de que se realice;
- asistencia publicada o señal explícita de entradas agotadas;
- hora y duración;
- distribución temporal de salida;
- accesos, transporte, cortes y clima;
- distancia de la zona y tiempo de desplazamiento;
- coincidencia con otros eventos;
- evidencia histórica de viajes observados en ese contexto.

La capacidad sirve como prior de escala del recinto, nunca como asistencia ni cantidad de pasajeros. Si no hay asistencia publicada, el modelo debe decir “asistencia desconocida”.

## Contrato del informe IA externo

La IA externa debe buscar y devolver señales estructuradas, no una narración libre que el conductor deba interpretar. Cada señal debe incluir:

- tipo y título;
- lugar, zona y coordenadas solo si provienen de fuente confiable;
- inicio, fin y zona horaria;
- tipo_dato;
- fuente y URL directa;
- actualizado_fuente y vigencia_hasta;
- conteos por franja para vuelos/cruceros, con cobertura;
- aforo, entradas agotadas, asistencia esperada y asistencia observada en campos separados;
- modos de transporte afectados y vigencia para paros;
- nota_impacto con el mecanismo causal y su incertidumbre.

La aplicación valida formato, zona, fechas, URL HTTPS y vigencia. Toda señal importada desde IA externa conserva origen IA_EXTERNA; su clasificación declarada no se convierte en verificación independiente. Sin timestamp de actualización, la confianza se reduce. Una señal vencida se rechaza y se informa al usuario.

## Economía visual universal

### Evaluación de viaje
- Verde + ✓ + “CONVIENE”.
- Rojo + ✕ + “NO CONVIENE”.
- Ámbar + ! + “REVISAR”.
- Mostrar debajo máximo tres motivos concretos: $/km, $/h, kilometraje vacío, datos faltantes.
- No depender solo del color; siempre usar icono y texto.

### Radar
- Azul neutro: patrón horario / datos insuficientes.
- Amarillo: oportunidad media.
- Naranja: oportunidad alta.
- Rojo: oportunidad relativa muy alta.
- Rombo o icono distinto para eventos.
- Anillo para la zona del conductor.
- Etiquetas breves: zona, índice y franja.
- Insignias de procedencia: “Oficial”, “Programado”, “Pronóstico”, “Observación tuya”, “IA · verificar”.
- Mostrar antigüedad de la señal cuando importe.
- “Sin datos” no es “demanda baja”.

### Tarjeta ↔ Radar
La tarjeta y el Radar deben compartir la misma fuente de pronóstico y zona. Al reconocer una oferta:
- mostrar rentabilidad inmediata;
- calcular ETA al destino;
- mostrar una señal relevante si coincide espacial y temporalmente;
- permitir abrir el detalle de esa señal;
- nunca confundir la oportunidad futura con ingreso garantizado.

## Economía integral del vehículo

Separar cuatro capas:

1. Ingresos brutos de viajes.
2. Ingresos cobrados y confirmados.
3. Gastos reales: combustible, comisión, peajes, lavado, estacionamiento, etc.
4. Reservas estimadas: aceite, filtros, frenos, cubiertas, reparaciones, seguro, patente y depreciación.

Las reservas se calculan a partir de kilometraje, costos configurados y frecuencia de mantenimiento, y se muestran como estimación. No restarlas como gasto real ya pagado. La pantalla debe distinguir “Disponible”, “Gastos registrados” y “Reserva recomendada para el auto”.

## Calibración y métricas

No entrenar un modelo predictivo de demanda antes de disponer de resultados observados. Durante el piloto, registrar con consentimiento:
- zona/franja pronosticada;
- señales usadas y su frescura;
- índice y confianza antes del turno;
- observación manual del heatmap cuando el conductor quiera;
- ofertas recibidas y resultados confirmados, con datos mínimos;
- viajes tomados/terminados/cobrados por separado.

Evaluar por zona, franja y tipo de señal: error de ranking, precisión de picos, tasa de falsas alarmas, calibración de confianza y muestra disponible. No presentar “precisión” con pocas observaciones. Evitar almacenar direcciones exactas o capturas por defecto.

## Secuencia de implementación

**P0 — Veracidad de señales**
1. Aplicar el contrato de procedencia y vigencia.
2. Añadir tests para señales vencidas, duplicadas, sin actualización y de ubicación imprecisa.
3. Mostrar claramente fuente, estado y frescura.
4. Corregir el prompt externo y validar el JSON importado.

**P1 — Cruce con oferta**
1. Confirmar que ETA destino usa minutos de recogida + duración del viaje.
2. Añadir el módulo “oportunidad potencial al llegar”.
3. No modificar el veredicto económico por el índice.
4. Pruebas de horarios, zonas ambiguas y ausencia de datos.

**P2 — Observación Uber**
1. Crear registro manual de heatmap por zona/hora/plataforma.
2. Comparar observación contra pronóstico.
3. Revisar permisos y políticas antes de considerar cualquier automatización.

**P3 — Fuentes oficiales**
Conectar una por vez después de verificar licencia, disponibilidad, actualización, cobertura y estabilidad. Priorizar primero BA Data (tránsito/transporte), SMN (alertas) y calendarios oficiales de recintos/clubes; luego evaluar vuelos y cruceros con autorización.

**P4 — Calibración real**
Calibrar pesos y ventanas usando datos observados y consentimiento. Hasta entonces, describir el índice como heurístico.

## Criterios de aceptación

- Cada señal tiene fuente, hora de consulta, actualización si está disponible y vigencia.
- Las señales vencidas no contribuyen al pronóstico.
- Los datos programados, observados, pronosticados e importados desde IA se distinguen.
- Eventos duplicados no suman como corroboración independiente.
- La ficha no confunde aforo, venta agotada, asistencia y demanda.
- La oferta muestra ETA de destino y oportunidad futura por separado de su rentabilidad.
- El usuario puede registrar manualmente una observación del heatmap de Uber sin scraping.
- Si no hay una fuente autorizada, el dato aparece como no disponible, no como cero.
- Los resultados se evalúan contra observaciones reales; no se promete precisión antes de medirla.
