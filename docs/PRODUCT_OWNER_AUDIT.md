# Driver AI — auditoría autónoma de producto
Fecha: 2026-12-01
Base revisada: `feature/v2-necesaria` (no `main`, que está atrasada respecto de esta línea de trabajo).

## Decisión ejecutiva

La prioridad no es agregar más IA ni pantallas. Es convertir el copiloto en una herramienta confiable en tres momentos: **configurar bien los mínimos, interpretar una oferta sin inventar datos y cerrar el turno con resultados reales**. La inteligencia de zonas viene después de tener señales verificables y resultados de conductor suficientes para calibrarla.

## Estado del producto en la base V2

- App Android nativa Kotlin/Jetpack Compose, navegación Inicio / Radar / Billetera / Más.
- Lector multi-app planteado para Uber Driver, DiDi Conductor, Cabify Driver, inDrive y Bolt Driver; la validación real sigue necesitando más combinaciones de apps, teléfonos y ofertas.
- Motor económico determinístico con umbrales personales; la ausencia de umbrales debe llevar a REVISAR, no a una recomendación afirmativa.
- Inicio tiene una tarjeta «Primeros pasos» (mínimos, lectura, actualización de contexto con IA), estado del lector, turno, última oferta e ingresos anotados.
- Radar incorpora señales y un modelo de demanda; las señales no equivalen automáticamente a demanda observada de las apps. Hay que mostrar fuente, antigüedad, alcance geográfico y grado de incertidumbre.
- El informe externo se actualiza mediante una IA elegida por el usuario y luego se importa. Por eso su vigencia depende de la consulta y de la fecha de actualización, no debe presentarse como un feed en vivo.
- La app distingue tarifas ofrecidas de cobros anotados; esa distinción es una ventaja de confianza que hay que preservar.
- Hay trabajo paralelo en ramas y PRs. No deben integrarse solo porque existan: cada uno requiere revisar base, CI, solapamientos y regresiones.

## Hallazgo concreto corregido en esta rama

El onboarding marcaba el paso «Actualizá el radar con IA» como completado para siempre después de importar un informe, aunque ese informe tiene una ventana de frescura de seis horas. Ahora el paso se considera completo solo si la marca temporal existe, no está en el futuro y sigue dentro de esa ventana. La regla vive en `AiReport.isFresh` y tiene pruebas de límites.

La lógica del permiso de superposición se conserva intencionalmente: cuando el servicio de Accesibilidad está activo puede usar `TYPE_ACCESSIBILITY_OVERLAY` sin el permiso general de superposición. No se debe forzar ese permiso en ese caso; el permiso general se ofrece como alternativa cuando corresponde.

## Riesgos y problemas por prioridad

### P0 — no perder datos y no dar falsa confianza
1. **Integridad local:** si un JSON persistido se corrompe, ninguna escritura posterior debe sobrescribir silenciosamente los datos originales. Revisar el PR existente de respaldo de datos, su CI y los casos de restauración.
2. **Permisos independientes:** Accesibilidad, captura OCR y superposición son capacidades distintas. Mostrar cada estado real por separado y ofrecer una salida alternativa.
3. **Lectura con campos dudosos:** distinguir entre «no apareció oferta», «no se leyó» y «faltan datos». No ocultar incertidumbre detrás del veredicto.
4. **Resultados económicos honestos:** nunca llamar ganancia neta a caja ni a ganancia estimada antes de costos fijos/impuestos. Separar oferta, aceptado, completado y cobrado.
5. **Contexto temporal:** una señal importada manualmente debe tener fecha de consulta y caducidad visible; los datos viejos no pueden seguir pareciendo actuales.

### P1 — que el conductor pueda terminar el turno con información útil
6. Hacer que registrar un cobro sea de pocos toques, con tarifa precargada pero confirmación explícita del conductor.
7. Cerrar el ciclo de vida de viaje: oferta observada → decisión → viaje realizado → cobro confirmado → gastos reales.
8. Resumen de turno con horas, kilómetros, gastos, cobros confirmados y diferencia contra objetivo; estimaciones separadas visualmente de cifras reales.
9. Pruebas de regresión para varios formatos de oferta y apps, sin almacenar nombres, direcciones ni texto de pantalla innecesario.
10. Verificar en dispositivo real el comportamiento de Accesibilidad, overlay, OCR, notificaciones, batería y rotación.

### P2 — ventaja competitiva
11. Plan del día con ubicación, horarios, duración estimada marcada como tal, fuente y confianza por evento.
12. Recomendación de zona que compare quedarse contra moverse e incluya costo/tiempo de traslado, no solo un índice.
13. Aprendizaje personal basado en resultados confirmados y consentimiento, con procesamiento local por defecto.
14. Multi-conductor/flota y sincronización solo cuando estén definidos el modelo de privacidad, autorización, fuente de verdad y costos.

## Revisión de trabajo paralelo

- PR #1 «Integridad de datos»: potencialmente P0; revisar implementación y CI antes de integrar.
- PR #2 «Radar: Plan del día»: aporta valor, pero no debe tratar horarios inferidos como hechos y necesita pruebas del plan extendido.
- Las ramas de ciclo de vida de viaje, cockpit visual y briefing pueden contener trabajo útil; hay que comparar sus bases y diffs antes de elegir una línea de integración. No se deben fusionar ramas enteras a ciegas.

## Qué evitar

- No hacer del chat genérico el centro de la app.
- No publicar índices de demanda aparentemente precisos sin calibración.
- No agregar permisos ni transmitir contenido de pantalla para resolver problemas de UX.
- No hacer un rediseño cosmético sin mejorar comprensión, accesibilidad táctil y recuperación de errores.
- No fusionar ni publicar una nueva APK sin CI verde y sin revisar el diff real contra la base V2.

## Métricas de producto

- % de primeras sesiones que configuran mínimos y completan una evaluación.
- % de ofertas con tarifa, recogida, distancia y tiempo leídos correctamente.
- % de REVISAR por causa y frecuencia de corrección manual.
- Tiempo para comprender el veredicto en una prueba breve.
- Tiempo y cantidad de toques para registrar un cobro real.
- Diferencia entre tarifa estimada, cobro confirmado y gastos registrados.
- Turnos con datos suficientes para calcular un resultado fiable.
- Errores de overlay/Accesibilidad/OCR, batería y cierres inesperados.

## Siguiente secuencia de trabajo

1. Validar CI de la corrección de permisos y revisar PR #1 y #2.
2. Resolver integridad y fiabilidad de lectura antes de agregar funciones de demanda.
3. Consolidar el ciclo de vida de viajes y cobros.
4. Recién después, unificar el rediseño premium con la línea V2 y probarlo en emulador/dispositivo.
