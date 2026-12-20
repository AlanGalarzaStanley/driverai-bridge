# Driver AI — Motor de decisiones y posicionamiento del conductor

Estado: especificación de producto del PR #24, revisada contra el código el 2026-12-20. La mayor parte **no** está implementada; ver «Estado en el código».

## Estado en el código (2026-12-20)

| Pieza | Estado |
|---|---|
| Modelo puro de excepción estratégica | Implementado: `copilot/StrategicOfferAdvisor.kt` con tests en `StrategicOfferAdvisorTest`. Conserva el veredicto económico sin cambios, compara índice relativo origen/destino en la misma franja y solo sugiere `STRATEGIC_EXCEPTION_TO_CONSIDER` si la recogida supera el límite, la ventaja es ≥ 15 puntos con confianza ≥ 0,45 y el llamador confirma una señal vigente. Sin datos devuelve `INSUFFICIENT_EVIDENCE`. |
| Tarjeta de oferta con dos veredictos | **No conectado.** `StrategicOfferAdvisor` no se usa desde la UI ni el overlay. La tarjeta muestra el veredicto económico y, aparte, una línea de destino (`DestinationOutlook.shortLine`: «oportunidad estimada … índice relativo»). Las etiquetas «CONVIENE POR EL VIAJE» / «PUEDE CONVENIR POR POSICIÓN» no existen en la app. |
| Límite personal de recogida | En `OfferEvaluator` el máximo de minutos/km de recogida superado es una `FALLA` (no conviene). La excepción estratégica solo existe en el modelo puro de arriba. |
| ETA de destino | Implementado: ahora + recogida + duración (`capture/DestinationArrival.kt`). |
| Planificación de GNC/combustible | **No implementada** como restricción. Solo existe como nota (`needsFuelStop`) en el modelo puro y como tarea de mantenimiento manual en Vehículo. |
| Feedback de reposicionamiento por viaje | **No implementado.** Existe feedback del consejo de turno (Voy / Me quedo / Ya estoy) en la bitácora del copiloto, que no es el mismo dato. |
| Ingresos solo cobrados | Vigente: un viaje cuenta como cobrado solo con estado `PAID` (cobro registrado por el conductor). |


## Principio central

Driver AI no debe juzgar cada oferta como una decisión aislada. Debe evaluar dos cosas por separado:

1. **Valor inmediato de la oferta:** cuánto tiempo cuesta llegar al pasajero, distancia de recogida, duración y distancia del viaje, tarifa visible, costo estimado de combustible/peajes y reglas personales del conductor.
2. **Valor estratégico de posicionamiento:** si el viaje acerca al conductor a una zona con señales concretas de actividad futura, reduce tiempo muerto, lo deja cerca de una salida de evento, permite una carga planificada o mejora su siguiente decisión.

El sistema recomienda; el conductor decide. Nunca debe aceptar, rechazar ni navegar automáticamente en aplicaciones de terceros.

## Ejemplo de uso real

Un sábado a las 15:00, Quilmes tiene señales débiles. El conductor recibe una oferta con recogida a 10 minutos, aunque su preferencia configurada sea 8 minutos. La oferta podría ser poco atractiva en aislamiento, pero el destino Retiro puede mejorar la posición desde una zona de baja actividad. Desde allí, otra oferta lo acerca al Polo; más tarde una señal de Boca puede justificar dirigirse a La Boca. En paralelo, el conductor planifica GNC y considera eventos posteriores en La Plata y la salida nocturna del Movistar Arena.

Esto no significa que el sistema deba asumir que esos eventos garantizan viajes. Debe mostrar señales, horarios, fuentes, incertidumbre y la razón del consejo.

## Modelo de decisión

Cada oferta debe mostrar dos veredictos distintos, sin ocultar uno detrás del otro:

- **CONVIENE POR EL VIAJE:** economía y tiempo del viaje en sí.
- **PUEDE CONVENIR POR POSICIÓN:** valor estratégico estimado del destino respecto de la zona actual, las franjas futuras y las tareas operativas.

Posibles conclusiones:
- Conviene por viaje.
- No conviene por viaje, pero mejora la posición.
- Conviene por viaje, aunque aleja de una oportunidad futura.
- No conviene por viaje ni por posición.
- Información insuficiente.

La preferencia del conductor (por ejemplo, máximo de 8 minutos hasta la recogida) es una regla personal visible, no una prohibición absoluta. Si una oferta supera el límite, se marca como excepción y se explica qué evidencia podría justificar considerarla. No se debe rebajar el límite silenciosamente.

## Factores que debe combinar

1. Oferta actual: minutos y kilómetros hasta recoger, distancia y duración estimada, tarifa, peajes si se conocen y rentabilidad estimada con incertidumbre.
2. Zona de origen y destino: nivel relativo, tendencia temporal y confianza de la señal; evitar mostrar una zona como “caliente” solo por patrones genéricos.
3. Eventos: ubicación, hora de inicio y final estimado, capacidad o escala cuando esté verificada, ventana probable de llegada/salida y fuente consultable.
4. Cadena de próximos movimientos: qué zonas podría conectar el viaje y qué oportunidades quedan accesibles después. Nunca presentar una ruta hipotética como viaje asegurado.
5. Operación del vehículo: autonomía de GNC/combustible si el conductor la registra, ubicación/horario de carga, costo y desvío estimado.
6. Preferencias y contexto del conductor: máximo de recogida, rentabilidad mínima, zonas que acepta evitar, hora límite de trabajo y tolerancia a reposicionarse.
7. Historial confirmado: solo ingresos cobrados y datos que el conductor haya confirmado. No convertir tarifas ofrecidas en ingresos reales.

## Explicabilidad y datos

Cada consejo debe responder en pocas líneas:
- **Por qué:** la señal principal y la zona/franja involucrada.
- **Qué se sacrifica:** minutos extra, distancia, costo o riesgo.
- **Qué tan seguro es:** alta/media/baja, basada en fuente, vigencia y confianza; no en una probabilidad inventada.
- **Cuándo revisar:** una hora concreta o cuando cambie una condición relevante.

Separar claramente:
- Hecho verificado por fuente y hora de actualización.
- Observación manual del conductor.
- Patrón histórico/general.
- Estimación del motor.
- Informe importado de IA todavía no verificado.

Si no hay evidencia vigente, decirlo. No inventar asistentes, aforo, viajes, tarifa, demanda ni probabilidad de ganancia.

## Interacción en 15 segundos

La tarjeta de oferta debe priorizar:
1. Veredicto inmediato del viaje.
2. Tiempo hasta recoger y comparación con el límite personal.
3. Veredicto de posicionamiento, si hay datos suficientes.
4. Motivo principal y próximo evento/zona relevante.
5. Acción opcional: “considerar excepción”, “ver señales” o “recordar carga”.

La pantalla de Radar debe facilitar la cadena de zonas y franjas; no ser solo un mapa de colores. Debe distinguir demanda observada de demanda inferida y permitir volver al resumen sin interrumpir la conducción.

## Aprendizaje seguro

Después de un viaje, preguntar de forma opcional si el reposicionamiento resultó útil. Guardar zona/hora, consejo mostrado, elección voluntaria del conductor y resultado que este confirme. No inferir ingresos ni afirmar causalidad a partir de un único caso. El conductor puede corregir o desactivar estas observaciones.

## Criterios de aceptación

- [ ] Una oferta que supera el máximo personal de recogida conserva el aviso, pero puede mostrar una razón estratégica separada.
- [ ] La tarjeta nunca confunde “viaje rentable” con “buen posicionamiento”.
- [ ] El motivo estratégico cita una señal concreta con zona, franja, fuente y vigencia.
- [ ] La ausencia de señales suficientes produce “información insuficiente”, no un puntaje de falsa precisión.
- [ ] Eventos simultáneos en zonas distintas pueden ordenar una secuencia temporal, pero no garantizar demanda.
- [ ] El conductor puede registrar una parada de GNC y verla como restricción/objetivo operativo.
- [ ] Los ingresos solo se suman al balance después de confirmarse como cobrados.
- [x] Hay pruebas unitarias del motor para límites personales, excepciones estratégicas, datos vencidos y ausencia de señales (`StrategicOfferAdvisorTest`; «datos vencidos» lo decide el llamador vía `destinationSignalFresh`).
- [ ] Las recomendaciones no activan acciones en Uber, DiDi, Cabify ni inDrive.
- [ ] Validar con conductores reales antes de afirmar que el motor mejora ganancias.

## Orden de implementación recomendado

1. Definir modelos puros y tests del motor de decisión (sin depender de UI ni red). **Hecho** (`StrategicOfferAdvisor`).
2. Conectar la tarjeta de oferta a dos veredictos: economía inmediata y posicionamiento.
3. Mostrar en Radar las razones concretas y la secuencia temporal por zona.
4. Incorporar preferencias personales editables y excepciones explícitas.
5. Añadir planificación manual de combustible/GNC.
6. Registrar feedback voluntario y resultados confirmados.
7. Ejecutar CI, instalar el mismo APK que se prueba y validar en teléfono real; hacer prueba de campo antes de declarar el piloto listo.
