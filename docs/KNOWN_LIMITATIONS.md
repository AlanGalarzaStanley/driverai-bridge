# Limitaciones conocidas y funciones no verificadas

## Clasificación
| Función | Implementada | Probada en dispositivo | Viable distribución privada | Depende de revisión Google Play |
|---|---|---|---|---|
| Motor económico y umbrales | Sí | Unitarias + emulador | Sí | No |
| Evaluación manual / demo | Sí | Emulador | Sí | No |
| Funciones estratégicas Supabase (reporte/posición; sin diario/Billetera) | Sí | Unitarias + contrato en vivo anterior | Sí | No |
| Clima Open-Meteo de CABA Centro (debug privado) | Sí | CI pendiente; no validado en teléfono | Solo prueba personal; release desactivado hasta plan/fuente autorizados | No |
| Lectura por accesibilidad (simulador) | Sí | Emulador | Sí | Sí (declaración) |
| **Lectura de ofertas de Uber Driver (accesibilidad/OCR)** | Sí | **Confirmada por el conductor en Uber**; falta una matriz de pruebas con distintas versiones y formatos | Sí, dentro de Uber y con consentimiento/permisos del usuario | Sí (declaración de accesibilidad/captura según ruta) |
| Lectura por captura + OCR | Sí | Una oferta real anterior leída con APK `713f1fe`; parser probado con fixtures OCR sintéticas. **Formato de lista actualizado aún pendiente de probar en teléfono** | Sí, si Uber no bloquea la captura | Revisión de foreground service |
| Tarjeta flotante | Sí | Emulador | Sí | No |
| Voz (TTS) / dictado | Sí | **No** en teléfono. Hay disparo desde Ahora y desde la notificación del turno; falta el botón en la tarjeta flotante y la prueba en el auto | Sí | No |
| Copiloto por reglas | Sí | Unitarias | Sí | No |
| Briefing de turno | Parcial en `manus/briefing-end-to-end` | Pruebas de código pendientes | Solo con el reporte heredado | No |
| Diario de viaje observado → decisión → completado → cobro vinculado, con estimación pendiente separada en Billetera | Sí, local-first | Unitarias, lint, APK y emulador API 30 pasaron en CI (2026-11-26); CTA compacto añadido en esta rama, CI y teléfono real pendientes | Sí, registros solo en el dispositivo | No |
| Detección automática de viaje aceptado | No | No | No | No |
| Radar de demanda local (patrón + feriados + fixtures + manual + historial) | Sí | Unitarias; mapa WebView pendiente de teléfono real | Sí, piloto privado | No |
| Mapa visual del Radar (OpenStreetMap + Leaflet, círculos por zona y pines de eventos) | Implementado en rama de mejora; CI pendiente | No validado en teléfono real; necesita Internet | Sí, con atribución y proveedor de teselas adecuado a la escala | Revisar políticas de proveedor y Google Play antes de distribución amplia |
| Informe IA externo (pegar o compartir respuesta) | Sí | Unitarias + emulador (CI); falta probar con IAs reales en teléfono | Sí | No |
| Alertas de pico (notificación/voz) | Sí | Unitarias; falta teléfono real (Android 13+ pide permiso de notificaciones) | Sí | No |
| Resumen semanal para flota | Sí, manual (compartir) | Unitarias | Sí | No |
| Partidos TheSportsDB | Sí | Unitarias con MockWebServer; consulta real verificada manualmente | Clave de prueba solo en debug; en release, clave propia | No |
| Lectura de DiDi, Cabify, inDrive y Bolt | Exploratoria/beta | **No verificada**: DiDi y Cabify tienen parser propio con fixtures sintéticas **NO VALIDADAS**; inDrive/Bolt siguen genéricos. El soporte confirmado es Uber | No anunciar como compatible hasta validar cada app | Sí (declaración) |
| Demanda en zona de destino | Sí | Unitarias | Sí | No |
| Informes y exportación CSV | Sí | Unitarias | Sí | No |
| Cuentas de flota, sincronización de vehículos e ingestión de observaciones | No | No | No | No |

## Limitaciones
1. **Compatibilidad confirmada solo con Uber Driver.** El conductor confirma que la lectura de ofertas funciona en Uber. No extender esa afirmación a DiDi, Cabify, inDrive ni Bolt: esas aplicaciones siguen sin validación real. La compatibilidad puede variar por versión de Android/Uber y por el formato de tarjeta. Mantener OCR y accesibilidad como rutas separadas en las pruebas, sin asumir que una prueba de emulador demuestra funcionamiento físico.
2. El parser solo declara una oferta entendida cuando detecta una señal textual de solicitud entrante y tarifa, kilómetros y minutos del viaje; no completa valores faltantes. Esto reduce falsos positivos de historiales, pero puede dejar sin reconocer una tarjeta que no exponga esas señales. El resumen compacto sin detalle puede quedar con baja confianza y REVISAR. El diseño de Uber puede cambiar; no se afirma compatibilidad general.
   - En la revisión del 2026-11-26 se añadieron dos reintentos breves y un fallback al texto del evento cuando la ventana activa reportada por Android pertenece a otro paquete. La lista con botón “Me interesa” ahora cuenta como contexto, pero solo junto con tarifa y métricas suficientes. Una fixture sin direcciones verifica que bonos y ARS/km no se sumen a la tarifa base, y que el resumen 29 min/7,3 km no sustituya el detalle etiquetado (recogida 7 min/1,1 km y viaje 22 min/6,2 km). CI [run 45768434221](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45768434221) pasó. Se probó el parser con líneas sintéticas bajo fuente OCR, no ML Kit sobre la imagen real; la lectura en teléfono y el árbol que Uber expone a Accesibilidad siguen pendientes. La captura informa por separado si no reconoció texto o si lo reconoció pero no clasificó una oferta.
3. Si Uber usa `FLAG_SECURE`, el OCR verá la pantalla negra; si no expone texto por accesibilidad, solo quedará OCR o manual.
4. La tarifa leída es la que muestra Uber (normalmente ya neta de comisión). Si tu cuenta muestra otra cosa, ajustá los umbrales.
5. El bruto por hora del turno suma tarifas ofrecidas de viajes aceptados manualmente y es una estimación, no un cobro. Billetera los muestra en una sección separada; no los agrega a ingresos ni al balance.
5b. La tarjeta y la evaluación muestran neto estimado por km y por hora cuando hay combustible y/o desgaste cargados. El neto no descuenta comisión de plataforma, impuestos ni costos fijos (seguro, patente). Con costos, el veredicto compara el neto contra un mínimo neto derivado de tus mínimos brutos. Sin costos, todo sigue en bruto. Si en Vehículo cargás costos de la reserva y km mensuales, ese desgaste real reemplaza el costo por km de Ajustes; si no, sigue el estimado.
5c. Los precios y consumos iniciales de nafta/GNC son estimados redondeados de AMBA (fines de diciembre 2026), no precios oficiales ni de un surtidor. El chofer tiene que ajustarlos. Una instalación que ya tenía ajustes guardados sin costos sigue sin neto hasta que cargue esos valores.
6. La zona actual se elige a mano (no se usa GPS, por privacidad).
7. Los textos del backend son generados por IA y tienen inconsistencias (ver `INITIAL_AUDIT.md`); se muestran como estimaciones.
8. El primer briefing consulta el endpoint estratégico existente y guarda un resumen local mínimo. El backend no devuelve fuente ni hora de actualización por señal, y el snapshot solo marca cuándo se recibió la respuesta. Sus scores/textos se tratan como estimaciones. No existe todavía un índice de demanda calibrado ni feeds verificados de eventos, vuelos, barcos o patrones por día/hora.
9. Cada runner de CI puede firmar con distinta clave debug → a veces hay que desinstalar antes de actualizar. No hay keystore en el repo. No se pudo guardar uno en los secretos de Actions: la integración respondió HTTP 403 (`actions/secrets` no accesible).
10. Sin sincronización con la web: los ajustes viven solo en el teléfono.
11. Chequeo muestra fragmentos reducidos de tarifa, tiempo, distancia y rating etiquetado explícitamente, más confianza y veredicto. El texto libre no se conserva; el registro es temporal en memoria y solo se copia si el usuario toca el botón. No incluye nombres/direcciones ni se envía al backend. El rating no se añade al historial persistente.
12. El clima de referencia es una estimación modelada de Open-Meteo, habilitada solo en la build privada de depuración para un punto fijo de CABA Centro; no usa GPS ni representa necesariamente la zona seleccionada. La precipitación se presenta como acumulado informado y su intervalo, no como observación instantánea. Incluye atribución y enlace CC BY 4.0. El endpoint gratuito no se habilita en release; una distribución comercial necesita un plan comercial autorizado y una arquitectura de servidor/proxy. El dato meteorológico no equivale a alerta del SMN ni demanda.
13. El radar integra partidos (TheSportsDB) y feriados (ArgentinaDatos). La clave de prueba gratuita de TheSportsDB devuelve pocos eventos por liga, así que la cobertura es parcial sin clave propia. Vuelos, cruceros, recitales y paros todavía se cargan a mano: no hay feeds gratuitos con licencia clara. El índice es una heurística explicable, no está calibrado con viajes reales y no es demanda medida.
14. La web y el backend productivo no se modificaron.
15. El historial local conserva normalmente hasta 100 evaluaciones; aceptaciones y viajes completados sin cobro quedan retenidos para no perder la estimación pendiente, por lo que el total puede superar 100 mientras haya viajes sin resolver. El cálculo del turno todavía se limita a las entradas retenidas y no debe interpretarse como contabilidad completa.
16. Los estados del diario y los importes asociados son confirmaciones manuales del conductor; DriverAI no observa si Uber aceptó, terminó o liquidó un viaje. Aceptar en DriverAI muestra la tarifa ofrecida como estimación pendiente, nunca como ingreso; para sumar el cobro hay que marcar el viaje completado y confirmar lo recibido. Los km/minutos reales son opcionales y no se estiman a partir del GPS.
17. DataStore usa el almacenamiento privado de la app, pero todavía no cifra los registros localmente. La billetera, el historial y los datos del vehículo requieren protección adicional si el dispositivo está comprometido o se comparte.
18. La app no detecta automáticamente si el conductor aceptó un viaje: el botón de la tarjeta y el diario requieren confirmación manual. La lectura de una pantalla posterior a la aceptación debe validarse con una muestra real y anonimizada antes de agregar reglas.
19. No existe todavía backend multiusuario/tenant para flotas ni una API para sincronizar vehículos, mantenimiento o señales colaborativas de demanda. El memo `FLEET_AND_REALTIME_STRATEGY.md` es una propuesta, no una capacidad desplegada.
20. Los package names de DiDi, Cabify, inDrive y Bolt salen de sus fichas públicas (reconfirmados en Google Play el 2026-12-30). Su diseño de pantalla no se probó con ofertas reales: pueden no leerse o leerse parcialmente. En ese caso, usá Oferta manual. Guía de muestras: `docs/CAPTURAR_MUESTRAS_OFERTAS.md`.
21. La zona de destino se infiere del texto visible con un catálogo de barrios del AMBA. Si la oferta no muestra el barrio, o lo abrevia, no hay pronóstico de destino. Con una sola mención se marca como "zona dudosa".
22. No hay registro automático de kilometraje por GPS (por privacidad). Para el monotributo no hay deducción por kilómetro, a diferencia del modelo de Gridwise en EE.UU.; se usa el odómetro manual.
23. El catálogo de ciudades incluye solo el AMBA. Otras ciudades de LATAM requieren su propio paquete de zonas y recintos.
24. El APK se conecta por HTTPS a `driverai-reporte` y `driverai-posicion`, pero no usa Supabase Auth/PostgREST ni sincroniza diario, Billetera u ofertas. La revisión de seguridad del proyecto productivo identificó bloqueos para ampliar esa integración; no enviar capturas, texto OCR ni datos personales ni invocar funciones de OCR/registro hasta completar autenticación, autorización por conductor/tenant, RLS y revisión de retención con consentimiento.

## Informe IA y piloto (2026-11-25)
- Las señales del Informe IA **no están verificadas**: dependen de la IA que use el conductor y de que cite fuentes reales. La app limita su confianza (máx. 0,55) y exige fuente, pero no puede confirmar que el evento exista.
- La calidad del informe varía según la IA y si tiene navegación web; sin navegación puede inventar eventos.
- Las alertas de pico requieren el permiso de notificaciones y que la app no esté restringida por el ahorro de batería.
- El resumen de flota es manual: no hay panel central ni sincronización. Consolidar 50 autos implica juntar los mensajes en una planilla.


## Nueva interfaz visual del Radar

- Los círculos del mapa representan el índice relativo 0–100 del motor existente; no son mediciones de demanda en tiempo real ni probabilidades de conseguir viajes.
- Las coordenadas de barrios son aproximadas. Algunos recintos principales tienen un punto específico; las demás señales se sitúan en el centro aproximado de su zona.
- El mapa depende de conexión a Internet, Leaflet desde CDN y teselas de OpenStreetMap. Si no carga la red, la aplicación mantiene el resto de la pantalla pero el mapa puede quedar vacío. Antes de escalar, validar las políticas y límites de teselas y evaluar un proveedor de mapas con condiciones apropiadas.
- La selección temporal filtra señales por su ventana de impacto estimada. La exactitud de la predicción aún requiere validación con resultados reales de conductores.

- (2026-12-17) Billetera: los resúmenes importados reemplazan cobros individuales de la misma plataforma en su período, pero los ingresos manuales sin plataforma no se concilian automáticamente; la app solo avisa. No hay filtro por plataforma ni por turno todavía.
- (2026-12-17) Radar: eventos de recintos fuera del catálogo sin zona quedan en cuarentena visible y no suman a ninguna zona. La app no tiene adaptador propio de agendas de recintos/federaciones; depende del informe externo para descubrirlos.

## Copiloto de turno (2026-12-17)

- El traslado entre zonas se estima con la distancia entre centros de zona × 1,35 y velocidades medias supuestas (18 km/h hora pico laboral, 24 km/h resto, 32 km/h noche). No es tránsito en vivo ni navegación.
- La ventaja "+N % de oportunidad" compara índices relativos ponderados por minutos productivos; no es ganancia en pesos ni cantidad de viajes. Umbrales (90 min de horizonte, +15 % neto, +8 puntos, confianza ≥ 0,45) son heurísticos y no están calibrados con datos reales de calle.
- El costo del traslado solo entra si están configurados costo por km/combustible y $/h mínimo; sin eso se descuenta solo el tiempo vacío.
- La zona actual la elige el conductor; no se usa GPS.
- El pulso observado solo ve las ofertas que llegan a este teléfono y que el lector pudo leer; una lectura apagada parece una zona "seca". Pesos (+25 % caliente, −30 % seca, 20 min) son heurísticos.
- El aprendizaje por zona depende de que el conductor mantenga actualizada la zona elegida; si no la cambia, las ofertas se atribuyen a la zona equivocada.
- La bitácora mide ofertas que llegaron después de cada recomendación, no ingresos; no prueba causalidad (muestra chica, sin grupo de control).

## Dinámica y calificación (2026-12-17)

1. DriverAI no lee el mapa de calor de Uber, DiDi ni Cabify: es una imagen. Solo puede ver etiquetas de texto cortas («+$230», «1,4x») si el lector de pantalla u OCR las expone, y no sabe en qué punto del mapa está cada una. El formato es supuesto y no se validó con capturas reales.
2. La dinámica visible se atribuye a la zona que elegiste (no GPS), vive solo en memoria y vence a los 12 min.
3. La calificación del pasajero sin etiqueta se lee solo con el formato de Uber «4,92 (348)» dentro de una solicitud. DiDi y Cabify no están validados. La calificación no se guarda en el historial.
4. «+X ARS incluido» puede ser dinámica, promoción o bono de inicio: la app no los distingue y no lo suma a la tarifa.

## Candidata de integridad y procedencia (2026-12-18; CI verde, teléfono pendiente)

- Billetera rechaza resúmenes importados de la misma plataforma que se superponen en fechas. Los resúmenes históricos solapados se excluyen del total para evitar sumarlos doble, pero pueden quedar ingresos no asignados hasta que el conductor elimine/corrija registros; ingresos manuales sin plataforma todavía no se concilian.
- El OCR de billetera sigue siendo una propuesta para revisión: la casilla nueva es una confirmación del conductor de que el dinero ya fue recibido/liquidado, no una verificación bancaria ni una lectura automática del estado de Uber.
- Las señales importadas por IA se muestran como estimadas/no verificadas aunque incluyan una URL. DriverAI no verifica automáticamente su contenido, y la apertura de fuente no garantiza que el sitio sea oficial.
- El Radar descarta señales vencidas/desactualizadas de mapa y detalle. Para vuelos solo puntúan arribos con dirección explícita; las partidas y los vuelos sin dirección no tienen todavía modelo de flujo terrestre.
- La previsión de zona de destino requiere tanto minutos de recogida como de viaje; si falta alguno, se omite en vez de asumir una llegada más temprana.
- CI [run 50405990550](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50405990550), sobre SHA `4ff2f431992486d051ba2b19d39f2ad56c71e475`: unit tests, lint, APK debug y 22 pruebas instrumentadas en emulador API 30 pasaron; el contrato Supabase se omitió. APK [artefacto 17275391300](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50405990550/artifacts/17275391300), SHA-256 `7a7e1ece3b66b9daa62691d417acce384f3b45f896e9106ee24db080f0d2c032`.
- El sandbox local carece de Android SDK, por lo que Gradle no pudo arrancar localmente. La CI validó el build; aun así, no se ha probado el APK en teléfono ni en campo.
