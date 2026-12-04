# Driver AI — Copiloto de viaje unificado

**Estado:** especificación de producto y decisión para implementación incremental. No implica que las capacidades futuras estén ya entregadas.
**Mercado inicial:** conductores de apps de transporte en AMBA, Argentina.
**Principio rector:** maximizar el resultado económico sostenible del turno, no el número de viajes aceptados ni el tiempo conectado.

## Decisión ejecutiva

Driver AI debe unir tres momentos que hoy suelen estar separados:

1. **Oferta:** ¿esta solicitud vale mi tiempo y mis kilómetros, considerando recogida, viaje, costos y umbrales personales?
2. **Posicionamiento:** si espero o me muevo, ¿qué zona y ventana ofrecen una oportunidad mejor y qué evidencia lo respalda?
3. **Resultado:** ¿cuánto cobré y gasté realmente, y qué aprendí para la próxima decisión?

El copiloto coordina estas respuestas, pero no las mezcla en un puntaje opaco. El motor económico mantiene autoridad sobre la evaluación de la oferta; el Radar aporta contexto probabilístico/heurístico; el diario de turno aporta resultados confirmados; la IA explica, compara escenarios y organiza información. La IA no puede convertir una señal débil en un hecho ni sustituir datos faltantes.

## Qué tomamos como referencia del mercado

La revisión pública de productos se hizo el 4 de diciembre de 2026. Las funciones publicadas por los proveedores validan categorías de necesidad, no prueban que sus resultados promocionales sean transferibles a Driver AI.

| Referencia | Problema que resuelve | Qué adoptar conceptualmente | Qué no copiar sin validar |
|---|---|---|---|
| Gridwise | Rendimiento por plataforma/horario/zona, ganancias agregadas, tendencias, eventos/aeropuertos, millaje y reportes | Diario económico multifuente, patrones personales, agenda de demanda, resúmenes y exportación | Benchmarks de terceros sin muestra local; dependencia de integraciones que no existan en LATAM |
| Ruta Rentable | Lectura de ofertas y decisión rápida con métricas $/km, $/hora, costos y semáforo | Decisión de oferta inmediata, umbrales personales, bajo consumo, privacidad local | Promesas de aumento de ingresos; suponer que un lector funciona en todas las versiones/apps |
| Viaje Rentable / GigU | Overlay, filtros, rentabilidad, historial, avisos | Interacción breve y accionable encima de la app de trabajo, siempre sin aceptar/rechazar automáticamente | Guardar capturas sensibles por defecto o usar un veredicto sin explicar supuestos |
| Driver AI existente | OCR/accesibilidad, motor determinístico, Radar, plan del día, destino, billetera y copiloto por reglas | Base unificada y local-first; integrar lo ya construido antes de reescribir | Presentar como terminada una función que solo está en una rama o pasó pruebas sintéticas |

Fuentes públicas:
- Gridwise: https://gridwise.io/features y https://help.gridwise.io/hc/en-us/articles/360017606594-What-Is-Gridwise-and-How-It-Helps-You-Work-Smarter
- Ruta Rentable: https://rutarentable.app/ y https://rutarentable.app/privacidad
- Viaje Rentable: https://play.google.com/store/apps/details?hl=es_AR&id=com.viajerentable.app y https://viajerentable.com.ar/
- GigU: https://gigu.app/

## Propuesta de valor

**“Driver AI te ayuda a decidir mejor cada viaje, dónde esperar y cómo cerrar el turno con números reales.”**

La ventaja defendible no es sumar pantallas. Es cerrar el ciclo de aprendizaje:
**señal → decisión → resultado confirmado → calibración personal**.

## El producto en un ciclo operativo

### A. Antes del turno — Planificador
- Meta de ingresos elegida por el conductor, horas disponibles, costos y zona inicial opcional.
- Panorama de clima, eventos, vuelos, cruceros, transporte y horarios habituales solo cuando haya datos pertinentes.
- Plan por ventanas: zona candidata, motivo, cuándo revisar y qué podría invalidar la recomendación.
- Toda señal lleva fuente, hora de consulta, frescura y condición de verificación. Si no hay datos, se dice claramente.

### B. Durante la oferta — Evaluación instantánea
- Lectura por accesibilidad cuando la app de origen expone datos; OCR solo bajo acción explícita si corresponde; ingreso manual como recuperación.
- Tarjeta breve: CONVIENE / NO CONVIENE / REVISAR; tarifa; recogida; distancia/tiempo total; métricas por hora/km; costo variable estimado; margen estimado antes de costos fijos/impuestos; confianza y principal motivo.
- REVISAR si falta un dato decisivo, la lectura tiene baja confianza o los ajustes son inválidos.
- El conductor siempre decide. No tocar botones de Uber/DiDi/Cabify/inDrive/Bolt en su nombre.

### C. Después de la decisión — Diario de viaje
- Diferenciar oferta observada, decisión confirmada, viaje completado y cobro recibido.
- No sumar tarifas ofertadas a ingresos cobrados.
- Confirmar o corregir importe real con el menor número de pasos posible.
- Registrar distancia/tiempo real solo con fuente clara o confirmación; distinguir estimaciones de mediciones.

### D. Entre viajes — Recomendador de posicionamiento
No recomendar “andá a la zona con mayor índice” sin contexto. Comparar:
- oportunidad relativa y confianza por zona/franja;
- costo/tiempo de llegar;
- demanda prevista en destino y costo probable de reposicionamiento;
- señales concretas y patrón general, claramente diferenciados;
- qué sabemos, qué inferimos y cuándo revisar de nuevo.

La salida es una acción pequeña: **quedarse**, **moverse a X**, **esperar hasta Y y reevaluar**, **cambiar de zona por una razón concreta** o **no hay evidencia suficiente**. Un índice del Radar no es probabilidad de conseguir viaje ni promesa de ganancia.

### E. Cierre del turno — Negocio del conductor
- Cobros confirmados, gastos registrados, kilómetros y horas disponibles.
- Bruto, caja y beneficio estimado claramente separados; no llamar “ganancia neta” a una resta incompleta.
- Rendimiento por plataforma, franja y zona solo cuando la muestra alcance.
- Exportación y respaldo local; aprendizaje personal inicialmente en el teléfono.

### F. Copiloto conversacional y por voz
- Preguntas cortas: “¿me conviene?”, “¿por qué?”, “¿me quedo o me muevo?”, “¿cuánto me falta para la meta?”, “¿cómo cerré ayer?”.
- En movimiento: audio breve, sin exigir lectura ni interacción prolongada; alertas optativas y no repetitivas.
- La IA explica datos estructurados y simula escenarios; no inventa eventos, vuelos, tráfico, ingresos o ubicación. Si falla la IA/red, la evaluación económica local sigue funcionando.

## Jerarquía de verdad

Cada dato y cada recomendación deben pertenecer a una clase visible:

1. **Observado:** leído de una oferta, registrado por el usuario o recibido de una fuente identificada.
2. **Confirmado:** corroborado por el conductor o una fuente autoritativa.
3. **Calculado:** resultado reproducible del motor local, con unidades y supuestos.
4. **Estimado:** patrón, pronóstico o inferencia, con confianza y vigencia.
5. **Desconocido:** no se rellena con un número inventado.

Para cada recomendación: acción, motivo principal, factores secundarios, coste de moverse, horizonte de validez, confianza y condiciones que cambiarían la recomendación.

## Crítica de producto por perspectivas independientes

### Economía del conductor
Riesgo: optimizar tarifa bruta y terminar con menos dinero por kilómetros vacíos, espera o costos no incluidos.
Decisión: el motor debe incluir recogida y costos configurados; los costos fijos/impuestos no configurados se declaran fuera del cálculo. Medir resultado real por hora de turno, no solo $/km.

### Operaciones en tiempo real
Riesgo: el mapa distrae y un evento no garantiza pedidos.
Decisión: una acción principal por pantalla, evidencia visible al abrir detalle, alertas con límite y vencimiento; el mapa es apoyo, no fuente de verdad.

### Datos y confiabilidad
Riesgo: un índice heurístico presentado como “demanda en vivo” destruye confianza.
Decisión: separar índice, confianza y origen; medir calibración con datos observados; mostrar “sin señales verificadas” cuando aplique.

### Privacidad y seguridad
Riesgo: convertir el copiloto en vigilancia de pantalla/GPS o distracción.
Decisión: local-first; no enviar capturas, texto crudo, direcciones, nombres ni GPS preciso al servidor por defecto; consentimiento explícito para contribuciones anónimas; no automatizar aceptación/rechazo; voz concisa.

### UX y adopción
Riesgo: una aplicación poderosa pero difícil de configurar no llega a la primera decisión útil.
Decisión: onboarding en tres pasos: definir mínimos/costos, habilitar lectura, revisar datos del turno. Configuración avanzada fuera del camino principal. El veredicto se entiende en menos de tres segundos.

### Negocio y diferenciación
Riesgo: intentar igualar toda la suite de Gridwise antes de tener precisión y uso recurrente.
Decisión: ganar primero en el flujo local de AMBA: lector fiable + economía por oferta + recomendación de zona con evidencia + cierre de turno real. Expandir benchmarks, flotas y monetización después de validar retención y precisión.

## Prioridades de ejecución

### P0 — Confianza antes de escala
1. Probar lector y overlay en teléfono real y en versiones actuales de las apps; fixtures anonimizadas para regresión.
2. Corregir la prueba instrumentada que hoy falla en la tarjeta compacta y garantizar que la suite de emulador sea estable.
3. Verificar coherencia entre oferta, aceptación, viaje completado y cobro.
4. Cada señal del Radar debe mostrar fuente/frescura/estado; no presentar scores no calibrados como demanda medida.
5. Comprobar que el Radar dibuja zonas y eventos y que un evento sin coordenada no desaparece silenciosamente.

### P1 — Copiloto de decisión unificado
6. Un solo “resumen de decisión” que combine evaluación económica, destino, Radar y costo de reposicionamiento, sin alterar el veredicto determinístico.
7. Comparador “quedarme vs moverme”: tiempo/costo de traslado, horizonte, confianza y condición para reevaluar.
8. Cierre rápido de cobro y resumen de turno con cifras confirmadas y estimaciones separadas.
9. Modo voz breve y accesible; alertas limitadas, pausables y seguras.

### P2 — Aprendizaje que aporte valor
10. Calibrar zonas y franjas usando historial propio con muestra mínima, recencia y nivel de incertidumbre.
11. Mostrar aciertos/errores del Radar contra observaciones reales; no entrenar con predicciones como si fueran hechos.
12. Benchmarks agregados opt-in y anónimos solo con volumen suficiente, autorización y política de privacidad clara.

### P3 — Expansión
13. Paquetes por ciudad/país: catálogo, moneda, costos, zona horaria, fuentes y reglas locales.
14. Flotas, sincronización y panel de responsable solo después de autenticación, permisos, retención y seguridad auditados.
15. Servicios asociados o monetización financiera solo tras evidencia de utilidad y revisión legal.

## Métricas de éxito del piloto (no metas inventadas de marketing)

- Lectura correcta por campo: tarifa, recogida, km, minutos y app de origen.
- Latencia p50/p95 desde oferta visible a decisión.
- Porcentaje de REVISAR y causa; tasa de corrección manual.
- Porcentaje de ofertas duplicadas o falsas.
- Tiempo/toques para registrar un cobro real.
- Diferencia entre tarifa ofrecida, cobro confirmado, gastos y resultado estimado.
- Error de calibración del Radar por zona/franja y muestra mínima disponible.
- Decisiones de reposicionamiento seguidas y resultado observado frente a quedarse.
- Consumo de batería, fallos del overlay, estabilidad y alertas por hora.
- Retención semanal y utilidad percibida en entrevistas de 5–10 conductores.

No declarar que “aumenta ganancias” hasta contar con una evaluación piloto honesta, muestra y comparación apropiadas.

## Guardrails de implementación

- Preservar el lector existente; cambios al pipeline requieren pruebas de regresión.
- Motor económico y cálculo de demanda siguen siendo determinísticos y testeables.
- LLM no decide por sí solo si una oferta es rentable ni rellena datos ausentes.
- La evaluación local no depende de red/backend.
- No mostrar “conectado/OK” si solo se comprobó que existe configuración.
- No fusionar ramas de características enteras por nombre: comparar diffs y validar sobre una base común.
- No fusionar en `main` ni publicar una release sin autorización específica y pruebas completas.
- La CI en emulador no reemplaza el piloto en teléfono real.

## Decisión final

El producto que merece construirse no es “Gridwise + semáforo + chat”. Es un **sistema operativo personal del turno** que enlaza microdecisiones y resultado económico. La prioridad inmediata es fiabilidad, trazabilidad y un flujo unificado; las predicciones sofisticadas y la expansión vienen después de demostrar valor con conductores reales.
