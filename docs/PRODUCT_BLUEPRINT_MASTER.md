# Blueprint maestro de producto — DriverAI

**Corte de inventario:** 12 de diciembre de 2026.
**Repositorio:** `AlanGalarzaStanley/driverai-bridge`.
**Base de código revisada:** commit `6ff416745fc302e59d71810eafc345a5742f3181` (`manus/driverai-latam-demand-copilot-2026-12-09`, seguimiento local de `origin/feature/cockpit-simbolico-turno-2026-12-08`).
**Alcance de esta edición:** documento y continuidad. No se modificó la app, no se generó APK y no se inició CI.

Este documento es la fuente de verdad del producto y del inventario de evidencia a la fecha de corte. Distingue el código versionado en el checkout, la PR #21 y los cambios locales sin commit. Un estado de diseño, una prueba de código, un APK de otra rama y una prueba con un conductor son evidencias distintas.

## La promesa: ayudar a decidir la jornada completa

DriverAI organiza la jornada alrededor de decisiones concretas: **dónde esperar, si conviene aceptar una oferta, qué contexto habrá al llegar, qué ocurrió realmente con el viaje y cómo cerró el turno**. La app debe convertir cada señal en una recomendación breve, explicable y útil para el conductor.

La evaluación económica es determinística y depende de los valores que configura el conductor. El Radar aporta contexto, no reemplaza ese cálculo. La IA puede resumir señales y explicar resultados; no inventa datos faltantes, no decide por el conductor y no crea ingresos.

El alcance operativo configurado hoy es **AMBA**. La estructura de paquetes de ciudad permite pensar una expansión, pero el catálogo de ciudades contiene únicamente AMBA. No hay cobertura regional operativa que permita presentar DriverAI como producto LATAM desplegado.

## El flujo de decisiones de una jornada

1. **Preparar el turno.** El conductor define meta, costos, horario y zona aproximada. DriverAI presenta contexto del día con fuente, ventana, antigüedad y nivel de confianza cuando esos datos existen.
2. **Elegir dónde esperar.** El Radar compara zonas y franjas con señales disponibles. El índice es relativo y heurístico mientras no se calibre contra resultados suficientes. Una señal programada no equivale a actividad observada.
3. **Evaluar una oferta.** Accesibilidad, OCR bajo acción explícita o ingreso manual extraen métricas disponibles. El motor calcula el resultado contra los mínimos del conductor y señala datos incompletos.
4. **Decidir y registrar.** El conductor acepta o rechaza en la app de viajes. DriverAI solo registra la decisión que confirma el conductor. No automatiza toques ni acepta viajes.
5. **Cerrar el viaje y el dinero.** El conductor confirma fin de viaje y luego el cobro real. La tarifa de la oferta queda como estimación; nunca se suma como ingreso al aceptar.
6. **Revisar el turno y el vehículo.** La billetera distingue cobros confirmados, gastos y estimaciones pendientes. El historial puede aportar contexto al siguiente turno. Odómetro y mantenimiento son registros locales; una proyección no validada no debe confundirse con gasto pagado.

## Contratos de producto que no se negocian

- **El conductor conserva el control.** DriverAI observa y recomienda. El conductor decide en la plataforma de viajes y confirma los cambios de estado en DriverAI.
- **Oferta, aceptación, finalización y cobro son hechos distintos.** Una tarifa ofrecida no es ingreso. Una aceptación no prueba que el viaje terminó. Solo un importe confirmado por el conductor entra como cobro real.
- **Veredicto e incertidumbre se separan.** Verde y ✓ indican que cumple los criterios configurados; rojo y ✕ que no los cumple; ámbar y ? que falta información o hay incertidumbre. El color nunca es el único canal.
- **Cada señal conserva su procedencia.** Mostrar fuente, tipo de evidencia, zona, ventana temporal y tiempos de consulta/actualización/vencimiento cuando estén disponibles. Un error de fuente no equivale a cero eventos.
- **Un evento no garantiza viajes.** Aforo describe escala, no asistencia real. “Agotado” tampoco prueba cuántos asistentes pedirán viajes. La agenda de cruceros no confirma atraque o desembarque. Un vuelo publicado no determina cuántos pasajeros solicitarán un auto.
- **Privacidad primero.** No enviar capturas, OCR crudo, nombres, teléfonos, direcciones, identificadores de viaje ni GPS preciso al backend o a un modelo externo. Una señal compartida futura debe ser voluntaria, minimizada, agregada y revocable.
- **No simular acceso a plataformas.** No se ha verificado un API público autorizado del mapa privado de demanda de Uber Driver. La observación voluntaria del conductor es otra señal y debe etiquetarse como tal.
- **Los paquetes regionales requieren evidencia propia.** Cada ciudad necesita zonas, moneda, fuentes permitidas, límites de licencia, pruebas y métricas de calibración.

## Inventario verificable al 12 de diciembre de 2026

### Cómo leer los estados

| Dimensión | Qué significa |
|---|---|
| **Diseño** | La intención, regla o flujo está descrito en documentación o código de diseño. No demuestra que esté completo en la app. |
| **Implementación en base** | El comportamiento está en el árbol versionado del checkout `6ff4167`. No significa que ese commit esté distribuido en el teléfono del usuario. |
| **Pruebas / CI** | Hay pruebas o corridas identificables. Se especifica si son unitarias, sintéticas, emulador o CI y a qué commit/PR corresponden. Sin corrida vinculada al commit, la existencia de un test no se declara CI verde. |
| **Campo** | Hay evidencia de uso con Uber/otra app o con conductores en teléfono real. Emulador y fixtures no cuentan como campo. |

“Parcial” significa que existe una parte del flujo, pero falta una condición necesaria para llamarlo completo. “Sin evidencia” significa que no hay resultado verificable en el material revisado al corte.

### Funciones y evidencia

| Función | Diseño | Implementado en la base `6ff4167` | Pruebas y CI verificables | Prueba de campo |
|---|---|---|---|---|
| Lectura de ofertas por Accesibilidad y OCR local | Sí: separar tarifa, recogida, tramo de viaje y datos incompletos. | Sí: servicio de observación, parser y OCR local existen en la base. Accesibilidad no ejecuta acciones. | Hay pruebas unitarias del parser y regresiones con texto sintético. **No hay check-runs para `6ff4167`**; estas pruebas no verifican el reconocimiento de píxeles ni el árbol real de Uber. | **Parcial e histórico:** el usuario informó una lectura OCR exitosa en el APK antiguo `713f1fe`. No demuestra funcionamiento de la versión actual ni lectura automática estable. Accesibilidad en Uber real sigue sin validación registrada. |
| Evaluación económica y semáforo de oferta | Sí: umbrales editables, costos y resultado CONVIENE / NO CONVIENE / REVISAR. | Sí: motor local determinístico y tarjeta de oferta. | Existen pruebas unitarias del evaluador y UI instrumentada en historial de CI; no hay corrida asociada al HEAD revisado. | Sin prueba de campo cuantificada para la precisión del veredicto actual. |
| Aceptar, completar y cobrar un viaje | Sí: estados separados y confirmación manual; el pago real se registra aparte. | Sí: diario local, acción manual para aceptar, finalización y cobro vinculado a billetera. La aceptación no crea un ingreso. | El repositorio contiene pruebas para transiciones, duplicados y ledger; históricamente CI/emulador probó flujos de versiones anteriores. HEAD no tiene checks propios. | El usuario usa la app, pero no hay registro de observación que valide en campo todo el ciclo o la liquidación. No se detecta automáticamente la aceptación. |
| Billetera, gastos y resumen de turno | Sí: distinguir estimación, ingreso y gasto; no llamar “neto” a un resultado incompleto. | Sí, local-first; los cobros vinculados se separan de las tarifas ofrecidas. | Tests de diario y repositorio presentes. No hay CI vinculada al HEAD actual. | Sin validación de campo documentada sobre integridad contable de un turno completo. |
| Radar por zona y franja | Sí: combinar señales con procedencia, frescura y confianza; explicar motivos. | Sí, parcialmente: motor heurístico, zonas AMBA, franjas, mapa visual y señales locales. El índice no está calibrado contra una muestra de viajes reales. | Hay tests unitarios de Radar/mapa en el árbol y resultados históricos de CI para commits anteriores. No hay corrida del HEAD `6ff4167`. | Sin evaluación prospectiva con métricas de acierto registradas. El mapa no mide la demanda privada de apps. |
| Contexto en destino de una oferta | Sí: cruzar zona aproximada y ventana de llegada con señales vigentes, separado del veredicto económico. | Parcial: el código base tiene una perspectiva de destino; el destino depende del texto disponible y de un catálogo de zonas. | Hay tests en el árbol; no hay CI vinculada al HEAD actual ni validación con viajes reales. | Sin medición de si la oportunidad prevista en el destino se materializó. |
| Fuentes externas de eventos, clima, vuelos, transporte y cruceros | Sí: diseño de fusión, vigencia, evidencia y licencias. | Parcial: el producto tiene señales conectadas y vías de carga/importación; no hay un feed autorizado y completo, automatizado y operativo para todas las categorías. | Hay pruebas de código para parsers, vigencia y señales; la investigación de fuentes no equivale a un test de integración en producción. | Sin estudio de campo que atribuya resultados a una fuente. |
| Lenguaje visual simbólico | Sí: semántica consistente para el veredicto, nivel de oportunidad, tipo de señal y confianza. | Parcial en la base: `SymbolLanguage.kt`, colores y elementos del Radar están versionados. La integración transversal no tiene verificación de usabilidad. | La PR #21 añade además `Symbols.kt` como módulo aislado; la CI de esa PR prueba su propio commit, no demuestra integración de extremo a extremo en la base. | Sin prueba de comprensión con conductores ni ensayo de errores de interpretación. |
| Copiloto y briefing externo | Sí: pedir fuentes primarias, fechas, distinciones y respuesta estructurada; IA subordinada a datos determinísticos. | Parcial: copiloto local/remoto y flujo de informe externo existen. La respuesta importada puede ser no verificada y depende de la herramienta externa. | Tests de prompt e importación existen en el árbol. No hay CI del HEAD ni medición comparativa de exactitud de informes. | No hay validación de informes con fuentes y resultados de turno documentada. |
| Vehículo y mantenimiento | Sí: historial de odómetro, tareas y recordatorios; producto de flotas como propuesta. | La base contiene funciones locales de vehículo. La proyección mensual/anual de costo por uso pertenece al WIP local y no forma parte del commit `6ff4167`. | Hay pruebas históricas de componentes existentes. `VehicleCostForecast.kt` y su test locales no están validados ni incluidos en CI. | Sin prueba de campo de predicción de mantenimiento o de reducción de vehículos fuera de servicio. |
| Operación multiusuario para flotas | Sí: roles, asignaciones, auditoría, consentimiento y aislamiento están propuestos. | No: no hay producto de flotas multi-tenant ni sincronización completa de vehículos, diario o billetera. | No aplica a una función no implementada. La prueba de contrato del run #49009637163 no prueba ese producto. | Sin piloto operativo documentado con flotas. |
| Cobertura LATAM fuera de AMBA | Sí: expansión regional descrita como dirección futura. | No: `Cities.ALL` solo contiene AMBA. | No hay pruebas de otros paquetes de ciudad. | No hay prueba de campo fuera de AMBA. |

### Qué valida exactamente la PR #21

La [PR #21](https://github.com/AlanGalarzaStanley/driverai-bridge/pull/21) permanece abierta desde `claude/demanda-simbolos` hacia `release/piloto-2026-12-06`. Añade seis archivos: los módulos puros `DemandBoost.kt`, `DestinationEvents.kt`, `Symbols.kt` y `VehicleWear.kt`, un test agregado y una nota de continuidad. Estos módulos están aislados y **no están conectados a las pantallas ni al flujo de decisión en esa PR**.

El [run CI #49009637163](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/49009637163) corresponde al SHA `0345e6d3472f166701640f6506a4407f1adcf83f` de esa PR. Pasó compilación, unit tests, lint, contrato backend, verificación de APK y emulador. El job de Release quedó omitido. Ese resultado valida el commit de la PR, no el checkout local ni los archivos WIP sin commit descritos abajo.

### Corridas previas y alcance de su evidencia

| Corrida | Qué valida | Qué no valida |
|---|---|---|
| [CI #45768434221](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45768434221) | Pruebas de parser con fixture textual anonimizada del formato de oferta; unit tests, lint, APK debug y emulador API 30 en un commit anterior. | No ejecuta ML Kit sobre una captura real ni valida el árbol de Uber en un teléfono. El contrato backend se omitió. |
| [CI #45944488905](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45944488905) | Flujo del CTA compacto y estimación pendiente; unit tests, lint, APK debug y 16 pruebas instrumentadas en emulador en una versión anterior. | No valida cobros reales de una plataforma ni esta base actual. Contrato backend omitido. |
| [CI #46783273950](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46783273950) | Integración anterior del Radar visual, unit tests, lint, contrato y emulador. | No mide demanda observada ni precisión en campo. No corresponde al HEAD `6ff4167`. |
| [CI #49009637163](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/49009637163) | SHA `0345e6d` de PR #21: módulos aislados, compilación, tests, lint, contrato backend y emulador. | No conecta esos módulos al flujo visual ni valida los cambios locales sin commit. Release omitido. |

Estas corridas son evidencia de versiones distintas y sirven para identificar qué se probó. Ninguna reemplaza CI del HEAD actual ni una prueba en teléfono real del WIP.

### Qué queda en el árbol local sin validar

Hay **24 archivos de código modificados o nuevos** respecto de `6ff4167`: 22 rutas con cambios rastreados (incluido un archivo borrado) y dos archivos nuevos. No tienen commit propio, no tienen CI ni prueba Android sobre este árbol. `git diff --check` pasa al cierre de esta edición documental. Ese chequeo valida formato del diff, no compilación ni comportamiento de la app.

El WIP intenta integrar cambios del prompt y del copiloto, procedencia/frescura y fusión de señales del Radar, conexión del destino a eventos, símbolos en pantallas, cobro al completar el viaje y una proyección local de reserva de costos del vehículo. Debe permanecer identificado como experimento local. No debe atribuirse al APK distribuido, a la PR #21 o a la base `6ff4167`.

Rutas del WIP, para que el siguiente agente no las descarte ni las cuente dos veces:

- `app/src/androidTest/java/ar/driverai/bridge/AppInstrumentedTest.kt`
- `app/src/main/java/ar/driverai/bridge/copilot/CopilotEngine.kt`
- `app/src/main/java/ar/driverai/bridge/copilot/ExternalBriefingPrompt.kt` — eliminado localmente
- `app/src/main/java/ar/driverai/bridge/data/Repositories.kt`
- `app/src/main/java/ar/driverai/bridge/data/VehicleCostForecast.kt` — nuevo
- `app/src/main/java/ar/driverai/bridge/intel/AiReport.kt`
- `app/src/main/java/ar/driverai/bridge/intel/DemandRadar.kt`
- `app/src/main/java/ar/driverai/bridge/intel/DemandSignals.kt`
- `app/src/main/java/ar/driverai/bridge/intel/DestinationOutlook.kt`
- `app/src/main/java/ar/driverai/bridge/intel/IntelRepository.kt`
- `app/src/main/java/ar/driverai/bridge/overlay/OverlayManager.kt`
- `app/src/main/java/ar/driverai/bridge/ui/AiUpdateScreen.kt`
- `app/src/main/java/ar/driverai/bridge/ui/CopilotScreen.kt`
- `app/src/main/java/ar/driverai/bridge/ui/EvaluateScreen.kt`
- `app/src/main/java/ar/driverai/bridge/ui/HistoryScreen.kt`
- `app/src/main/java/ar/driverai/bridge/ui/HomeScreen.kt`
- `app/src/main/java/ar/driverai/bridge/ui/RadarScreen.kt`
- `app/src/main/java/ar/driverai/bridge/ui/SymbolLanguage.kt`
- `app/src/main/java/ar/driverai/bridge/ui/VehicleScreen.kt`
- `app/src/test/java/ar/driverai/bridge/AiReportAndPilotTest.kt`
- `app/src/test/java/ar/driverai/bridge/DataAndCopilotTest.kt`
- `app/src/test/java/ar/driverai/bridge/DestinationOutlookTest.kt`
- `app/src/test/java/ar/driverai/bridge/IntelTest.kt`
- `app/src/test/java/ar/driverai/bridge/VehicleCostForecastTest.kt` — nuevo

## Evidencia de fuentes y alcance geográfico

La base de zonas y recintos contiene un solo paquete operativo, AMBA. La arquitectura para varios paquetes no cambia ese hecho. La ficha del repositorio es [`CityCatalog.kt`](../app/src/main/java/ar/driverai/bridge/intel/CityCatalog.kt).

El briefing oficial de fuentes documenta los límites por familia. Para el clima, Open-Meteo requiere uso comercial autorizado en el producto y la fuente meteorológica no es por sí misma una señal de demanda [1]. Buenos Aires Data ofrece catálogos y datos de eventos con alcance y actualización concretos; no hay un calendario público único que cubra todos los eventos del AMBA [2]. ANAC publica movimientos procesados con periodicidad mensual, no un FIDS live [3]. AGP publica agenda programada de cruceros; la agenda no certifica atraque o desembarque observado [4]. La investigación local registra que la API de transporte de CABA aparece suspendida y que la disponibilidad de un API público autorizado para el heatmap privado de Uber no quedó confirmada [5] [6].

Por tanto, el Radar debe nombrar su resultado **oportunidad relativa**, separar señales observadas, programadas, históricas y estimadas, y mostrar “sin dato” cuando un feed no esté disponible. No debe convertir aforo, entradas agotadas, un vuelo o una interrupción de transporte en demanda garantizada.

## Puertas de aceptación antes de llamar “producto probado”

1. **Oferta:** en teléfono real y con muestras anonimizadas, informar tasa de lectura completa, datos faltantes, duplicados y falsos positivos por plataforma y método. Separar resultados OCR de Accesibilidad.
2. **Decisión:** verificar que faltantes o baja confianza produzcan REVISAR y que el resultado determinístico respete la configuración individual.
3. **Control humano:** comprobar que ninguna pantalla, servicio o integración acepta/rechaza viajes o registra por sí sola un estado que requiere confirmación.
4. **Billetera:** probar idempotencia, corrección y reversión; aceptar una oferta nunca altera cobros ni balance.
5. **Radar:** ejecutar un piloto prospectivo por zona/franja; guardar versión del cálculo, fuente, vigencia y tamaño de muestra. Comparar pronóstico con ofertas/actividad observada, no con impresiones generales.
6. **Fuentes:** verificar endpoint, cobertura, frecuencia, licencia, atribución, caché, continuidad y manejo de errores antes de habilitar cada adaptador de producción.
7. **Interfaz:** probar comprensión de símbolos, color, confianza y estados con conductores; medir errores de interpretación y carga visual.
8. **Flotas y datos compartidos:** resolver autenticación, autorización por tenant, consentimiento, retención, corrección y eliminación antes de sincronizar información sensible.
9. **Expansión regional:** incorporar otra ciudad solo con catálogo, monedas, fuentes, pruebas y validación local independientes.
10. **Distribución:** cada APK debe identificar commit, versión, firma, SHA-256 y corrida que validó ese mismo binario. Un APK debug de otra rama no cubre esa puerta.

## Secuencia de trabajo recomendada

1. **Congelar y clasificar el WIP.** Preservar la rama y decidir cada cambio por separado. No mezclar cambios locales, PR #21 y base sin revisión de diferencias.
2. **Priorizar el ciclo de oferta a cobro.** Probar en teléfono la lectura automática real y el estado posterior a aceptación; reducir el registro del cobro sin confundirlo con una tarifa ofrecida.
3. **Cerrar un briefing defendible de AMBA.** Empezar por feeds permitidos y señalización manual curada. No activar una fuente solo porque su página sea visible.
4. **Validar el destino y el Radar en campo.** Medir error por zona, horizonte y familia de señal antes de ajustar pesos o anunciar precisión.
5. **Probar el valor de vehículo para flotas sin telemetría.** Entrevistar responsables y pilotear odómetro, asignación y mantenimiento local antes de crear cuentas compartidas.
6. **Diseñar sincronización solo tras cerrar seguridad y consentimiento.** La capa de señales colaborativas viene después de autenticación, aislamiento, agregación y bajas verificables.
7. **Expandir ciudades al final.** No comercializar “LATAM” como cobertura hasta tener paquetes regionales y evidencia de operación.

## Estado operativo y continuidad

- No se inició CI ni se generó un APK para esta tarea.
- `6ff4167` no tiene checks de GitHub asociados y no tiene una PR abierta propia al corte.
- La PR #21 y su CI son evidencia independiente y están descritas arriba.
- La compilación local no está disponible en este sandbox porque no hay Android SDK (`ANDROID_HOME` está vacío).
- La próxima intervención debe comenzar por leer [`AGENT_HANDOFF.md`](AGENT_HANDOFF.md), comprobar `git status --short --branch` y preservar los 24 archivos WIP.
- Rama actual: `manus/driverai-latam-demand-copilot-2026-12-09`; `main` no se modificó.

## Evidencia interna del repositorio

- [`PRODUCT_VISION.md`](PRODUCT_VISION.md): intención del producto y flujos propuestos.
- [`KNOWN_LIMITATIONS.md`](KNOWN_LIMITATIONS.md): límites técnicos previos; su tabla contiene capturas históricas que deben leerse con el corte de este documento.
- [`DEMAND_INTELLIGENCE_FUSION.md`](DEMAND_INTELLIGENCE_FUSION.md): modelo de señales, frescura, cruce con la oferta y semántica del Radar.
- [`BRIEFING_SOURCE_RESEARCH.md`](BRIEFING_SOURCE_RESEARCH.md) y [`briefing-research/`](briefing-research/): revisión de fuentes, alcance, condiciones de reutilización y brechas.
- [`FLEET_AND_REALTIME_STRATEGY.md`](FLEET_AND_REALTIME_STRATEGY.md): hipótesis de producto para flotas y señales colaborativas.
- [`Repositories.kt`](../app/src/main/java/ar/driverai/bridge/data/Repositories.kt): diario local, estados y vínculos de cobro en la base versionada.
- [`TRUTH_LAYER.md`](TRUTH_LAYER.md): reglas previas de dato verificado frente a estimación.

## Referencias

[1]: https://open-meteo.com/en/terms "Términos de Open-Meteo"
[2]: https://data.buenosaires.gob.ar/api/3/action/package_search "Catálogo de datos abiertos de Buenos Aires"
[3]: https://datos.transporte.gob.ar/dataset/aterrizajes-y-despegues-procesados-por-la-administracion-nacional-de-aviacion-civil-anac/archivo/7b6d0103-0a69-4c67-aed9-33cb58ae12f5 "Dataset de aterrizajes y despegues procesados por ANAC"
[4]: https://www.argentina.gob.ar/economia/administracion-general-de-puertos-sau/puertos/buques/informes-de-cruceros-por-temporada "Informes de cruceros por temporada de AGP"
[5]: https://buenosaires.gob.ar/movilidad-e-infraestructura/movilidad/api-transporte "API Transporte de Buenos Aires"
[6]: https://help.uber.com/driving-and-delivering/article/not-getting-trip-requests?nodeId=3f3488ee-5b48-4dc1-8112-16f62f018e6a "Ayuda de Uber sobre el mapa de demanda para conductores"
