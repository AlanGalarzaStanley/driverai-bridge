# Driver AI — auditoría de producto y oportunidades
Fecha: 2026-12-01
Estado: auditoría inicial basada en el repositorio; hipótesis de producto por validar con conductores. No implica que las propuestas estén implementadas.

## Decisión de producto

Driver AI no debería competir como "otra IA que recomienda cosas". Debe ser el copiloto que reduce incertidumbre económica durante un turno: ayuda a decidir qué oferta aceptar, hace visible cuánto cuesta realmente trabajar, y aprende de lo que efectivamente ocurrió. La ventaja defendible no es el chat: es combinar lectura de ofertas + reglas transparentes + contexto confiable + resultados reales del propio conductor.

Principio rector: **menos decisiones dudosas, menos tiempo perdido y más claridad sobre el neto real por hora**, sin distraer ni tomar decisiones por el conductor.

## Lo que el repositorio demuestra hoy

- App Android nativa Kotlin/Jetpack Compose con navegación Inicio, Oferta, Billetera, Vehículo y Más.
- Motor local determinístico con umbrales configurables y veredictos CONVIENE / NO CONVIENE / REVISAR.
- Captura de oferta por Accesibilidad y OCR bajo demanda; la documentación registra una lectura OCR real exitosa, pero la lectura automática de Uber real todavía necesita revalidación.
- Tarjeta flotante y alternativa por notificación.
- Historial, billetera, registros del vehículo, voz y briefing parcial.
- La interfaz ya tiene un lenguaje visual oscuro tipo cockpit en Theme.kt; por eso el siguiente paso visual no debería ser simplemente cambiar colores o redondear tarjetas. Debe priorizar jerarquía, comprensión instantánea, configuración inicial y estados operativos.
- El contexto de demanda del backend heredado no tiene fuente/vigencia por señal y tiene antecedentes de inconsistencias. La aplicación documenta correctamente que esos resultados son estimaciones no verificadas.
- El historial actual está limitado a 100 evaluaciones y "La tomé" no demuestra que el viaje se completó ni que el ingreso se cobró.
- La documentación reconoce que todavía faltan feeds verificados de eventos, vuelos, cruceros y demanda por franja; tampoco hay sincronización completa de la billetera con otros productos.
- La CI ha validado build, tests, lint y emulador en ejecuciones anteriores. Eso no sustituye la prueba con una oferta real en el teléfono y la versión actual de Uber.

## Problemas de usuario que conviene resolver primero

### 1. "No sé si Driver AI está listo para ayudarme"
**Señal del producto:** para evaluar correctamente hacen falta umbrales configurados; sin ellos una oferta puede terminar en REVISAR. Los permisos de Accesibilidad/OCR también tienen pasos técnicos.

**Oportunidad:** crear una puesta en marcha guiada y breve:
1. Elegir un modo de configuración: básico o detallado.
2. Configurar únicamente los datos imprescindibles, explicando cada uno en lenguaje de conductor.
3. Ejecutar una oferta de ejemplo claramente etiquetada como demo.
4. Verificar permisos y lectura con estados concretos: listo, falta permiso, no se pudo leer, falta dato.
5. No afirmar "estás protegido" ni "funciona" hasta comprobar la ruta real.

No inventar valores económicos ni obligar a completar toda la configuración avanzada antes de probar.

### 2. "¿Puedo confiar en que leyó bien la oferta?"
**Riesgo:** un importe o tiempo mal interpretado puede llevar a una mala decisión. La lectura real está documentada como parcial y la ruta automática necesita validación física actual.

**Oportunidad:** hacer de la confianza un componente visible y accionable:
- Separar cada dato detectado de cada dato inferido o ausente.
- Explicar brevemente el motivo de REVISAR.
- Dar un fallback de un toque: corregir/ingresar manualmente solo el dato que falta.
- Distinguir "no llegó ninguna oferta" de "llegó una oferta que no pude interpretar".
- Instrumentar métricas locales minimizadas de éxito/fallo por fuente sin registrar nombres, direcciones ni texto crudo.
- Probar diseños distintos de Uber y formatos de moneda en un set de regresión.

### 3. "La tarifa parece buena, pero ¿cuánto me deja realmente?"
**Oportunidad:** el resultado principal no debería ser solo un semáforo o puntaje. La evaluación debe explicar, cuando los datos lo permitan:
- bruto de la oferta;
- tiempo y distancia de recogida + viaje;
- costo variable estimado y supuestos usados;
- rendimiento bruto/neto estimado por hora;
- costo de regreso vacío si el conductor lo configuró;
- qué dato faltante podría cambiar el veredicto.

No presentar un neto exacto si faltan costos, y no mezclar la tarifa ofrecida con el dinero finalmente cobrado.

### 4. "Trabajo muchas horas, pero no sé si el turno rindió"
**Oportunidad de alto valor:** separar el ciclo de vida de los datos:
- oferta observada;
- aceptada o rechazada (confirmación del conductor);
- viaje completado;
- ingreso liquidado;
- gasto real.
Luego calcular resultados por turno con horas, kilómetros, gastos y correcciones visibles. Las estimaciones no deben confundirse con contabilidad real. El historial de ofertas no debe ser la única fuente para el resultado del turno.

### 5. "¿Me quedo o me muevo?"
**Oportunidad:** una recomendación de movimiento solo es útil si responde: qué alternativa, cuánto cuesta llegar, qué evidencia la respalda y qué tan vigente es. No recomendar moverse solo porque un LLM asignó un score más alto.
- Separar demanda observada, señal de evento, patrón histórico y estimación.
- Mostrar fuente y hora de actualización por señal.
- Si no hay señales confiables, decirlo y ofrecer un plan conservador basado en hora/zona elegida y experiencia propia, claramente etiquetado como heurística.
- Considerar costo/tiempo de traslado y el riesgo de abandonar la zona actual.

## Oportunidades de pensamiento lateral

1. **"Modo semáforo" durante conducción:** la tarjeta flotante debe permitir una lectura periférica en un vistazo: veredicto, confianza, razón principal y dato crítico faltante. Detalle y ajustes quedan para cuando el vehículo esté detenido. Nunca leer párrafos largos en movimiento.
2. **Presupuesto de incertidumbre:** mostrar cuándo la recomendación depende de un dato dudoso. Por ejemplo, si la recogida no se detectó, no esconderlo detrás de un score global. El usuario puede corregirlo o elegir REVISAR.
3. **Aprender de decisiones, no de pantallas:** pedir una confirmación mínima después de un viaje cuando sea oportuno, y comparar oferta estimada contra resultado real. No enviar contenido de pantalla a la nube para hacer esto.
4. **"¿Qué me falta para llegar a mi objetivo?"** vista de turno que calcule brecha contra objetivo usando únicamente ingresos/gastos confirmados y proyecciones etiquetadas aparte.
5. **Modo baja conectividad:** la decisión económica central debe funcionar offline. El contexto remoto se añade si está disponible y nunca bloquea la evaluación.
6. **Perfil económico por vehículo:** separar costo/km y configuración por vehículo, con explicación de los datos que cambian la decisión. No inferir consumos ni precios de combustible sin confirmación.
7. **Confianza ganada, no decorativa:** mostrar el porcentaje solo si está calibrado con pruebas; en caso contrario usar estados explicables como alta/media/baja según campos presentes y calidad de lectura.
8. **Privacidad como ventaja de producto:** comunicar con claridad qué se procesa localmente, qué se guarda, qué se transmite y cómo borrar el historial. Minimizar datos por defecto.
9. **Diseño para el mundo real:** pantallas compactas, texto grande, targets táctiles generosos, contraste fuerte, carga rápida, estados vacíos útiles y recuperación clara de errores. Premium significa calma y claridad, no adornos.

## Priorización propuesta

### P0 — confianza y primera utilidad
1. Prueba física actual de lectura automática/OCR en un teléfono y varias ofertas reales; registrar solo métricas reducidas.
2. Onboarding guiado para umbrales mínimos y permisos, con modo demo sin valores económicos ficticios.
3. Estados de lectura y REVISAR que digan exactamente qué se detectó, qué falta y cómo resolverlo.
4. Auditoría visual por tarea: Inicio → configurar → detectar oferta → entender veredicto. Reducir elementos que no ayudan a completar ese recorrido.
5. Revisar la tarjeta flotante bajo el criterio "se entiende en un vistazo", preservando que nunca toque ni acepte/rechace viajes.

### P1 — utilidad económica diaria
6. Ciclo de vida explícito de oferta/viaje/ingreso/gasto.
7. Resultado de turno basado en datos confirmados, con diferencia clara entre real y estimado.
8. Prueba de regresión del parser con ofertas reales anonimizadas y diseños/formatos variados.
9. Estado de fuentes y frescura en briefing; ninguna señal no verificada presentada como hecho.

### P2 — ventaja acumulativa
10. Contexto de eventos, clima y movilidad solo desde fuentes permitidas, con atribución, timestamp y confianza.
11. Recomendación de zona que incluya costo de traslado y alternativa de quedarse, cuando haya datos suficientes.
12. Tendencias personales de rendimiento por hora/zona/franja, con consentimiento y datos mínimos.
13. Sincronización multi-dispositivo o con producto web solo después de definir contrato, privacidad y fuente de verdad.

## Qué no haría todavía

- No añadiría un chat LLM genérico como centro de la app: añade coste y latencia sin resolver por sí mismo la precisión de lectura ni la rentabilidad.
- No publicaría un índice de demanda 0–100 hasta tener fuentes y calibración. Un número preciso sin evidencia da falsa confianza.
- No cambiaría a una reescritura tecnológica completa: la base Kotlin/Compose permite evolucionar la experiencia nativa sin perder Accesibilidad/OCR.
- No agregaría más paneles al Inicio antes de definir cuál es la decisión más importante en cada estado.
- No modificaría producción/Supabase ni publicaría una nueva release hasta validar contrato, permisos y pruebas pertinentes.

## Métricas para saber si mejora

- Tiempo desde instalación hasta primera evaluación útil.
- Porcentaje de ofertas que se leen con los campos críticos correctos.
- Porcentaje de ofertas que terminan en REVISAR y motivos principales.
- Tiempo para entender una recomendación en prueba de usabilidad.
- Errores de lectura detectados y corregidos por el usuario.
- Diferencia entre estimación y resultado real, cuando haya datos confirmados.
- Retención de turnos y porcentaje de turnos con ingresos/gastos conciliados.
- Consumo de batería, latencia y fallos de overlay.
- Incidentes de privacidad: objetivo cero transmisión de texto crudo o datos personales de oferta.

## Próxima ejecución recomendada

Primero completar una auditoría de flujo de pantallas y permisos, después hacer una primera mejora pequeña pero visible y verificable en una rama aislada. Ejecutar CI; no fusionar automáticamente. La validación de lectura en un teléfono real sigue necesitando una prueba humana con Uber abierto, pero la revisión de código, la compilación y las pruebas automatizadas sí pueden avanzar sin bloquearse por esa prueba física.
