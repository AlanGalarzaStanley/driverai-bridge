# Driver AI — investigación inicial del público objetivo
Fecha de consulta: 2026-12-01
Alcance: evidencia pública sobre conductores de plataformas en Argentina y América Latina. No reemplaza entrevistas con usuarios ni valida cada cifra para AMBA.

## Hallazgos relevantes

### 1. La métrica útil no es facturación: es rendimiento después de costos
Una nota de Infobae publicada el 25 de agosto de 2026 recoge testimonios y estimaciones sectoriales según las cuales los costos operativos pueden representar cerca del 50% de lo facturado, y destaca que comparar ingresos por hora es más útil que comparar ingresos semanales sin contexto. Es una señal periodística/sectorial, no una tasa universal para cada conductor.
Fuente: https://www.infobae.com/economia/2026/08/25/cuanto-cobra-un-conductor-de-aplicacion-por-hora-y-que-porcentaje-se-llevan-los-costos-fijos/

**Implicación:** Driver AI debería priorizar neto estimado por hora y por km, mostrar los costos incluidos y permitir que el conductor los corrija. No usar una cifra de ganancias promedio como promesa.

### 2. El público es heterogéneo; no todos manejan a tiempo completo
La síntesis de Chequeado sobre trabajo en plataformas en Argentina (16 de abril de 2026) cita estudios donde una proporción importante de conductores tiene otro trabajo, y presenta diversidad de jornadas y situaciones económicas.
Fuente: https://chequeado.com/el-explicador/radiografia-de-los-repartidores-y-conductores-de-apps-en-argentina-quienes-trabajan-cuanto-ganan-y-por-que-crece-el-sector/

El informe del BID, elaborado con Uber e Ipsos, incluye a Argentina en la muestra de 2024 y muestra que la actividad y las horas conectadas varían ampliamente; su ingreso horario reportado es anterior a costos operativos.
Fuente: https://publications.iadb.org/publications/english/document/Driving-through-the-Gig-Economy-in-Latin-America--Uber-Drivers-Views-on-Needs-Risks-and-Opportunities.pdf

**Implicación:** ofrecer perfiles de uso (complemento, media jornada, jornada completa) y objetivos personales; no asumir una jornada fija ni que el conductor tenga tiempo para registrar todo.

### 3. La incertidumbre y la fatiga también son problemas del producto
Las fuentes públicas apuntan a costos altos, variación de ingresos y presión por cumplir objetivos. Una herramienta que solo empuja a conectarse más horas puede empeorar el problema.

**Implicación:** Driver AI debe ayudar a detectar cuándo un turno rinde por debajo del objetivo y presentar una proyección honesta, pero también facilitar pausas y cierre de turno. No gamificar horas conectadas ni tratar más conducción como la solución por defecto.

## Hipótesis de producto a validar con conductores reales

1. ¿Qué dato cambia más la decisión de aceptar una oferta: tarifa, recogida, duración, destino, costo de regreso, seguridad percibida o demanda prevista?
2. ¿Qué costos incluye hoy cada conductor en su cálculo mental? Combustible, mantenimiento, depreciación, seguro, alquiler, peajes, estacionamiento.
3. ¿Cuántas veces por turno el conductor puede mirar el teléfono de forma segura y cuánto tarda en entender una recomendación?
4. ¿Qué hace cuando una oferta no se puede leer o faltan datos? ¿Prefiere corregir un campo o ingresar la oferta manualmente?
5. ¿Qué significa "terminé el viaje" en su rutina y cómo contrasta el dinero ofrecido con el dinero efectivamente liquidado?
6. ¿Cuándo confía en una recomendación para moverse de zona? ¿Qué evidencia necesita para aceptar el costo de trasladarse?
7. ¿Qué datos aceptaría guardar localmente y cuáles nunca querría enviar a un servidor?

## Traducción de la evidencia a decisiones

- Métrica principal propuesta: mejorar la calidad de las decisiones económicas por turno, medida con precisión de lectura, uso de REVISAR, correcciones y comparación estimación/resultado confirmado.
- No prometer ingresos ni "demanda alta" sin evidencia; exponer supuestos y frescura.
- Diseñar primero para el conductor que necesita tomar decisiones rápidas y tiene poco tiempo para configurar o registrar datos.
- Entrevistar al menos a 5–8 conductores de AMBA con perfiles distintos antes de atribuir prevalencia a cualquier hipótesis.
- Mantener separadas las cifras de fuentes periodísticas, encuestas regionales y datos personales observados dentro de la app.
