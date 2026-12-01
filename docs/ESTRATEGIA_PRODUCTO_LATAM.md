# Driver AI — Estrategia de producto, validación y expansión LATAM

**Estado del documento:** estrategia de producto y plan de ejecución; no implica que todas las capacidades descritas estén implementadas.  
**Producto:** Driver AI  
**Tesis:** combinar la decisión rentable por oferta de Ruta Rentable/GigU, la gestión económica y el análisis de mercado de Gridwise, y una futura IA copiloto que razone sobre datos verificables sin reemplazar ni ocultar las reglas determinísticas.

## 1. Resumen ejecutivo

Driver AI debe construirse como una plataforma de inteligencia operativa y financiera para conductores de plataformas, comenzando por conductores de transporte en Argentina y expandiéndose luego por país y tipo de trabajo.

La ventaja no será «tener más funciones» ni añadir un chat de IA. La ventaja debe ser un circuito completo y medible:

1. **Observar:** leer la oferta y el contexto permitido del conductor.
2. **Calcular:** estimar ingresos, tiempos, kilómetros y costos con reglas determinísticas transparentes.
3. **Contextualizar:** ponderar señales locales de demanda con fuente, hora de actualización, cobertura y confianza.
4. **Recomendar:** explicar la acción sugerida, el beneficio esperado y la incertidumbre.
5. **Aprender de resultados:** comparar predicción con viaje y turno reales, corregir los modelos y mostrar evidencia.
6. **Administrar el negocio:** consolidar ingresos, costos, kilómetros, horas y objetivos.
7. **Asistir mediante IA:** permitir consultas y razonamiento en lenguaje natural, con datos estructurados como fuente de verdad y sin inventar datos ausentes.

## 2. Qué validan los competidores y qué no

Los productos existentes demuestran que hay una necesidad real y que conductores están dispuestos a utilizar herramientas de análisis de ofertas, seguimiento de ingresos y planificación. Sus funciones públicas son un excelente parámetro de producto.

- **Ruta Rentable:** referencia para lectura de ofertas en pantalla, clasificación sencilla, métricas por kilómetro/hora, costos, historial y privacidad local.
- **Gridwise:** referencia para consolidación de ingresos, seguimiento de kilómetros, tendencias, comparativas, eventos, aeropuertos y reportes económicos/fiscales.
- **GigU:** referencia adicional para análisis rápido de ofertas, beneficio neto, historial y notificaciones útiles durante la conducción.

**Límite importante:** el éxito de un competidor valida la categoría y reduce el riesgo de demanda; no valida automáticamente el código, la precisión, la compatibilidad, el cumplimiento normativo ni el resultado económico de Driver AI. Las cifras promocionales de aumento de ganancias deben tratarse como afirmaciones del proveedor, no como una garantía transferible. Driver AI debe producir evidencia propia en el piloto.

## 3. Posicionamiento

**Propuesta de valor:** «Driver AI convierte cada oferta, cada turno y cada señal de la ciudad en decisiones económicas más claras para el conductor».

**Orden de prioridades:**
1. Fiabilidad y velocidad del lector automático.
2. Cálculo rentable por oferta y explicación clara.
3. Contexto operativo del Radar y recomendaciones de posicionamiento.
4. Registro fiel del resultado real y rentabilidad del turno.
5. Copiloto de IA sobre datos verificados.
6. Comparativas agregadas y servicios financieros, solo cuando exista escala, calidad de datos y marco legal apropiado.

No lanzar como «fintech» antes de tener un producto confiable de gestión económica. La fintech es una posible evolución de negocio, no una etiqueta para la primera versión.

## 4. Arquitectura de decisión: determinística primero, IA después

### Capa A — Datos observados
Cada observación debe guardar, cuando corresponda:
- valor y unidad;
- fuente y método de captura;
- timestamp del evento y timestamp de captura;
- ciudad/zona y zona horaria;
- estado de verificación;
- antigüedad (staleness);
- cobertura o campos faltantes;
- versión del parser o de la fuente.

No tratar una estimación como observación confirmada. No rellenar ausencias con números inventados.

### Capa B — Motor determinístico de oferta
Usar funciones puras, testeables y versionadas para calcular:
- pago ofertado y moneda;
- distancia al punto de recogida;
- distancia y duración del viaje;
- tiempo total esperado, incluyendo llegada, viaje y, cuando haya evidencia, reposicionamiento;
- ingreso bruto por hora y kilómetro;
- costos variables configurables (combustible/energía, mantenimiento y otros costos por km);
- margen estimado y rango de incertidumbre;
- comparación contra mínimos configurables por el conductor.

La salida no debe ser solo verde/amarillo/rojo. Debe incluir **por qué**: por ejemplo, «margen por debajo de tu mínimo», «recogida demasiado lejos» o «dato de duración incompleto». Los umbrales deben ser configurables y el cálculo reproducible.

### Capa C — Motor de señales de demanda
Cada señal del Radar debe incluir:
- tipo (evento, aeropuerto, puerto/crucero, clima, corte, transporte público u otra fuente);
- ubicación y ventana temporal;
- volumen explícito cuando la fuente lo publique (p. ej. vuelos de llegada/salida, movimientos de cruceros, capacidad del recinto);
- fuente, fecha de consulta y frescura;
- confianza/calidad de fuente;
- impacto esperado y razones;
- posibles efectos adversos (cortes, congestión, espera, saturación de conductores);
- estado: confirmado, estimado o no verificado.

La capacidad de un recinto es un indicador de escala, no asistencia confirmada. La cantidad de vuelos no equivale a pasajeros que pedirán un auto. Las señales deben competir por prioridad según magnitud plausible, proximidad, coincidencia temporal, confianza, frescura y coste de oportunidad. Evitar falsa precisión: mostrar rangos o categorías cuando no haya base para una cifra exacta.

### Capa D — Recomendador operativo
Combinar métricas de oferta y señales de demanda sin confundir correlación con causalidad. Cada recomendación debe exponer:
- acción sugerida (quedarse, moverse, esperar, revisar zona u oferta);
- motivo principal y factores secundarios;
- horizonte de validez;
- nivel de confianza;
- costes/riesgos de moverse;
- condiciones que harían cambiar la recomendación.

Si la información es débil o contradictoria, recomendar prudencia o indicar que no hay evidencia suficiente. Nunca presentar una zona como «garantizada».

### Capa E — Copiloto de IA
La IA interpreta preguntas, explica resultados y ayuda a comparar escenarios. Debe consumir datos estructurados producidos por las capas anteriores; no calcular de memoria datos operativos ni inventar eventos, vuelos, precios o ubicación.

Contrato de respuesta recomendado:
- **Datos observados**
- **Cálculos determinísticos**
- **Inferencias**
- **Recomendación**
- **Confianza y limitaciones**
- **Hora de actualización y fuentes**

La IA no puede modificar silenciosamente umbrales, borrar registros ni activar acciones de alto impacto. Las acciones sensibles requieren confirmación explícita. Si el servicio de IA falla, el análisis de oferta debe seguir funcionando localmente cuando sea técnicamente posible.

## 5. Producto mínimo que merece ser lanzado

### Prioridad P0 — Fiabilidad de lectura
- Probar múltiples versiones y marcas de Android, densidades de pantalla, tamaños de fuente, idioma y notificaciones.
- Evitar duplicados, lecturas parciales, alertas repetidas y ofertas fantasma.
- Registrar motivos de fallo sin almacenar capturas sensibles por defecto.
- Medir latencia desde que aparece la oferta hasta que se muestra la decisión.
- Mantener una vía clara de recuperación cuando el servicio de accesibilidad o la captura de pantalla se detengan.
- No cambiar el lector que ya funciona sin pruebas de regresión.

### Prioridad P0 — Decisión económica
- Configuración simple de mínimos por hora/km y costos por km.
- Mostrar supuestos, unidades y moneda.
- Diferenciar bruto, costos estimados y neto estimado.
- Registrar la oferta analizada y, si el conductor lo confirma, si fue aceptada y cuál fue el resultado.
- Permitir corregir una lectura errónea.

### Prioridad P1 — Radar verificable
- Prioridad ponderada por volumen plausible, distancia, ventana horaria, frescura y confianza.
- Conteos de vuelos de llegada y salida por intervalo cuando exista fuente adecuada; movimientos de cruceros cuando estén publicados.
- Separar fuente oficial, proveedor secundario e inferencia.
- Alertar sobre información vieja y datos ausentes.
- Medir precisión de las predicciones contra lo que ocurrió.

### Prioridad P1 — Diario y rentabilidad del turno
- Ingresos por plataforma, efectivo y ajustes manuales.
- Horas online, horas ocupadas y tiempo sin viaje.
- Kilómetros con pasajero y sin pasajero cuando puedan medirse razonablemente.
- Combustible/energía, peajes, mantenimiento y otros costos configurables.
- Resumen por turno, día y semana; exportación y copia de seguridad.
- Diferenciar dato ingresado, importado y estimado.

### Prioridad P2 — Copiloto contextual
- Preguntas en lenguaje natural sobre turno actual e historial.
- Comparación de escenarios: «si espero 15 minutos», «si me muevo 3 km», «si acepto esta oferta».
- Respuestas breves y aptas para audio; no incentivar interacción visual mientras el vehículo está en movimiento.
- La IA no debe dar instrucciones distractoras ni exigir lectura prolongada durante la conducción.

### Prioridad P3 — Red y servicios financieros
- Benchmarks agregados solo con consentimiento, volumen mínimo y anonimización.
- No vender ubicación precisa ni historiales individuales.
- Evaluar seguros, mantenimiento, combustible, financiación o pagos mediante socios habilitados y revisión legal/regulatoria.
- No custodiar fondos, conceder crédito ni prometer resultados financieros sin evaluación legal y operativa específica.

## 6. Plan de validación con 5–10 conductores

El piloto no es una campaña de marketing; es un proceso para encontrar fallos antes de escalar.

### Fase 1 — Seguridad y compatibilidad
- Confirmar instalación, permisos y funcionamiento de segundo plano.
- Verificar lectura con ofertas reales de cada plataforma autorizada por el conductor.
- Probar pérdida de permisos, batería baja, desconexión, cambio de orientación y reanudación.
- Comprobar que no interfiere con navegación ni oculta información crítica.
- No considerar una prueba de emulador como sustituto de una prueba en teléfono real.

### Fase 2 — Calidad de lectura
Etiquetar manualmente una muestra de ofertas y comparar con el resultado de Driver AI:
- precisión de detección;
- campos correctos (tarifa, distancia, tiempo, recogida/destino cuando disponible);
- tasa de ofertas perdidas;
- duplicados por oferta;
- latencia p50 y p95;
- tasa de fallos por app/dispositivo.

### Fase 3 — Utilidad económica
Comparar periodos o turnos comparables y registrar:
- ingreso neto estimado por hora online;
- ingreso neto por km total;
- proporción de km sin pasajero;
- tiempo de espera;
- aceptación/rechazo y resultado real;
- correcciones hechas por el conductor;
- utilidad percibida y confianza en cada recomendación.

No afirmar causalidad con una muestra pequeña ni comparar turnos con condiciones muy diferentes. Reportar tamaño de muestra, periodo, variabilidad y limitaciones.

### Criterios iniciales de salida (objetivos a validar, no resultados actuales)
- Lectura de campos críticos ≥ 98% en el conjunto de prueba etiquetado.
- Ofertas duplicadas ≤ 1%.
- p95 de lectura y recomendación ≤ 1,5 s en dispositivos objetivo, si las mediciones reales lo permiten.
- Cero bloqueos críticos o pérdida de datos conocida durante los turnos piloto.
- Cada señal del Radar muestra origen, hora y estado de verificación.
- Todo resultado económico puede reproducirse a partir de datos y configuración registrados.

Si no se alcanza una métrica, corregir y repetir; no rebajar el umbral para declarar éxito.

## 7. Datos, privacidad, seguridad y confianza

- Solicitar solo permisos necesarios, explicando su función.
- Mantener el procesamiento local cuando sea viable y minimizar los datos enviados a servicios externos.
- No enviar capturas completas, datos personales de pasajeros ni ubicación precisa a modelos externos sin necesidad, base legal y consentimiento adecuados.
- Definir retención, borrado, exportación, control de acceso y respuesta ante incidentes.
- Guardar claves de proveedores en backend/secret manager; nunca incrustar secretos privados en APK ni pedir al usuario final que pegue claves técnicas.
- Documentar qué procesa localmente, qué sale del dispositivo y por qué.
- Revisar las políticas vigentes de Android, Google Play y las plataformas de transporte antes de publicar.
- Presentar Driver AI como herramienta independiente, sin sugerir afiliación oficial con Uber, DiDi, Cabify o inDrive.

## 8. Métricas de producto y negocio

**Calidad técnica**
- tasa de detección, exactitud por campo, duplicados, latencia p50/p95, fallos por dispositivo, consumo de batería y sesiones sin interrupción.

**Valor para el conductor**
- turnos registrados por semana, proporción de ofertas corregidas, utilidad percibida, confianza, retención D7/D30, y evolución de rentabilidad en periodos comparables.

**Calidad del Radar**
- porcentaje de señales verificadas y frescas, precisión por categoría, alertas útiles frente a falsas alarmas, error entre volumen previsto y publicado/observado, utilidad de recomendaciones por zona y franja.

**Negocio**
- activación, conversión a pago, cancelaciones, coste de soporte por usuario, coste de servicios por conductor activo y margen bruto.

No optimizar solo descargas. La señal central es que el conductor vuelva porque confía en la ayuda y percibe valor real.

## 9. Monetización recomendada

- **Gratis:** lectura limitada o demo, cálculos esenciales y una muestra útil del diario, sin engaños ni funciones de seguridad bloqueadas.
- **Pro:** análisis ilimitado, configuración avanzada, historial, economía del turno y exportaciones.
- **Radar/IA premium:** alertas avanzadas y copiloto con límites transparentes de uso y coste.
- **Servicios asociados:** acuerdos claramente identificados y no invasivos, sin sesgar recomendaciones por comisión sin declararlo.

Validar disposición a pagar con el piloto antes de fijar precios. No añadir costes de IA a cada decisión básica: el cálculo crítico debe ser determinístico y barato.

## 10. Riesgos principales y mitigaciones

| Riesgo | Mitigación |
|---|---|
| OCR/lector falla en un dispositivo real | Matriz de dispositivos, pruebas etiquetadas, recuperación y regresión. |
| Radar recomienda una zona que no genera demanda | Medir resultados, mostrar confianza, incluir coste de reposicionamiento y recalibrar. |
| Fuentes públicas incompletas o tardías | Frescura, procedencia, fallback y etiquetas de incertidumbre. |
| IA inventa datos o da falsa seguridad | Respuestas fundamentadas en datos estructurados, citas/fuentes, esquema de salida y abstención. |
| Cálculo de beneficio engañoso | Separar bruto/neto estimado, supuestos visibles y configuración local. |
| Privacidad o permisos mal explicados | Minimización, consentimiento, documentación y revisión de políticas. |
| Exceso de alcance antes de validar | Congelar funciones no esenciales hasta cumplir los objetivos P0. |
| Dependencia de proveedores caros | Motor local/determinístico, límites de uso, caché y control de costos. |
| Comparativas sesgadas por pocos usuarios | Umbral mínimo de muestra, anonimización y mostrar limitaciones. |

## 11. Roadmap orientativo

- **Etapa 0 — Estabilizar (ahora):** lectura real, cálculos y permisos; prueba con conductores; corregir bloqueos y errores críticos.
- **Etapa 1 — Medir:** diario real, resultados de ofertas, calidad del Radar y tablero de métricas.
- **Etapa 2 — Mejorar decisiones:** recomendador determinístico con razones, confianza y costes de reposicionamiento.
- **Etapa 3 — Copiloto IA:** conversación contextual sobre los datos del conductor; pruebas de alucinación, latencia, privacidad y costos.
- **Etapa 4 — Escalar Argentina:** mejorar cobertura de fuentes y soporte; confirmar retención y disposición a pagar.
- **Etapa 5 — Expansión LATAM:** adaptación por país, moneda, combustible, normativas, plataformas y fuentes; no traducir sin localizar.
- **Etapa 6 — Ecosistema fintech:** explorar socios y servicios regulados una vez probados uso recurrente, confianza y calidad de datos.

## 12. Reglas de gobierno del proyecto

1. Mantener separado lo implementado, lo probado en emulador, lo probado en dispositivo real y lo validado comercialmente.
2. No afirmar que una función funciona en tiempo real hasta demostrarlo con una fuente y mediciones.
3. No integrar secretos en el cliente ni usar indicadores ficticios de conexión.
4. Toda mejora del lector debe acompañarse de pruebas de regresión.
5. Toda recomendación nueva debe incluir explicación, manejo de datos faltantes y pruebas unitarias.
6. Mantener cambios en ramas/PR, ejecutar CI y no desplegar en producción sin revisión de riesgos.
7. Registrar decisiones de producto y métricas antes de expandir el alcance.

## 13. Fuentes de referencia del análisis competitivo

Consultadas el 1 de diciembre de 2026:
- Ruta Rentable, sitio oficial: https://rutarentable.app/
- Ruta Rentable, ficha Google Play: https://play.google.com/store/apps/details?id=com.wsb.dalehelperdriver
- Gridwise, funcionalidades oficiales: https://gridwise.io/features
- Gridwise, guía oficial de planes y funciones: https://help.gridwise.io/hc/en-us/articles/360061691773-How-Much-Does-Gridwise-Cost
- GigU, sitio oficial: https://gigu.app/
- GigU, ficha Google Play: https://play.google.com/store/apps/details?id=co.gigu.app

Las páginas de los proveedores describen sus propias capacidades y cifras; no constituyen una auditoría independiente de sus resultados. Las cifras de mercado y las funcionalidades pueden cambiar.

## Decisión recomendada

**No perseguir paridad de marketing; perseguir paridad funcional comprobada y superioridad medible en la decisión local.** Primero, el conductor debe poder confiar en la lectura y el cálculo. Después, debe confiar en el Radar. Finalmente, la IA puede unir esos datos en un copiloto que explique, compare y aprenda de resultados reales. Esa secuencia ofrece una ruta más creíble hacia un producto líder en Latinoamérica que construir módulos sin validación.
