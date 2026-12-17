# Driver AI — auditoría autónoma de producto
Fecha: 2026-12-01. Base revisada: `feature/v2-necesaria`.

## Decisión ejecutiva
La prioridad no es sumar más IA ni pantallas: es que el conductor configure sus mínimos, pueda confiar en la lectura de una oferta y cierre el turno sabiendo qué cobró y gastó realmente. El Radar es una ventaja potencial solo si muestra evidencia, vigencia e incertidumbre en vez de aparentar demanda en vivo.

## Estado del producto V2
- Android nativo Kotlin/Jetpack Compose; navegación Inicio / Radar / Billetera / Más.
- Lectura prevista para Uber Driver, DiDi Conductor, Cabify Driver, inDrive y Bolt Driver; la validación en teléfono real y por app sigue siendo parcial.
- Motor económico determinístico y criterios personales; si faltan datos o mínimos, debe preferir REVISAR.
- Inicio ya tiene onboarding de tres pasos, estado de lectura, turno, última oferta e ingresos anotados.
- Radar combina señales; contexto de eventos, horarios importados y patrones no equivalen a pedidos observados por las apps.
- Informe IA es una consulta externa que el conductor importa. No es un feed en vivo; la vigencia debe mostrarse y aplicarse coherentemente.
- Billetera separa cobros anotados de tarifas ofrecidas. Preservar esta distinción.
- Hay ramas y PRs paralelos; revisar base, CI y solapamientos antes de integrar.

## Prioridades

### P0 — confianza y datos
1. Proteger datos locales ante JSON corrupto para que una escritura no los destruya silenciosamente. PR #1 ya integrado en V2.
2. Distinguir oferta no detectada, lectura fallida y datos incompletos; explicar qué falta y permitir corrección manual.
3. Validar lector y tarjeta flotante en dispositivo real y varias apps. El emulador no demuestra compatibilidad con todas las versiones de Uber/DiDi/Cabify/inDrive/Bolt.
4. Mantener la frescura del informe externo coherente entre onboarding, inicio de turno y Radar. El informe vence a las seis horas y una fecha futura o ausente no debe contarse como fresco.
5. Separar tarifa ofrecida, viaje completado, cobro confirmado y gastos reales; no etiquetar caja como ganancia neta.

### P1 — resultado diario y fricción
6. Reducir pasos para confirmar cobro real con importe precargado y confirmación explícita.
7. Resumen de turno con horas, km, gastos y cobros confirmados; estimaciones visualmente separadas.
8. Parser de regresión con formatos reales anonimizados; no guardar texto crudo de pantalla innecesario.
9. Mostrar fuente, hora de consulta y antigüedad por señal del Radar; dejar claro cuándo es estimación externa.
10. Revisar consumo de batería, overlay, notificaciones, accesibilidad y OCR en teléfono real.

### P2 — diferenciación
11. Plan del día con lugar, horario, fin estimado claramente marcado, fuente y confianza. PR #2 integrado en V2.
12. Recomendación de zona que compare quedarse contra moverse e incluya costo de traslado, no solo índice.
13. Aprendizaje personal con resultados confirmados, local-first y consentimiento explícito.
14. Flotas/sincronización solo tras definir autenticación, autorización, retención y privacidad.

## Trabajo paralelo que requiere revisión
- PR #1 integridad de datos: integrado en la base V2 tras CI verde.
- PR #2 Plan del día y mejoras de lectura: integrado en la base V2 tras CI verde.
- Las ramas de ciclo de vida de viaje, briefing y cockpit visual pueden aportar valor, pero no se deben fusionar completas sin comparar diffs y validar contra la base V2.

## Qué no hacer
- No convertir un chat LLM genérico en el centro del producto.
- No mostrar índices de demanda como hechos sin calibración.
- No enviar capturas, texto crudo de pantalla, nombres, teléfonos, direcciones ni GPS preciso al backend.
- No automatizar aceptación/rechazo de viajes.
- No fusionar en `main` ni publicar Release sin autorización específica y validación completa.

## Métricas
- % de usuarios que configuran mínimos y completan primera evaluación.
- Lecturas correctas de tarifa, recogida, distancia y tiempo.
- % de REVISAR por causa y correcciones manuales.
- Tiempo/toques para registrar un cobro confirmado.
- Diferencia entre tarifa ofrecida, cobro confirmado y gastos.
- Turnos con datos suficientes para calcular un resultado fiable.
- Fallos de OCR/overlay y consumo de batería.
