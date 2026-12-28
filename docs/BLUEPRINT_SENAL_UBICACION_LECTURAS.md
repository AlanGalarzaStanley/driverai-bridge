# Blueprint: señal de demanda en la tarjeta, ubicación y lecturas de pantalla (2026-12-28)

Documento para que **otro agente implemente** y para que Claude lo revise después. Todo lo que dice «hoy» está verificado contra el código de `main` (apk-311). Lo que no se pudo verificar está marcado como **a verificar**.

## 0. Cómo funciona hoy, en simple

1. La app **lee la oferta** en pantalla (accesibilidad, y OCR de respaldo) y calcula la economía: $/h, $/km, recogida. Eso es lo que decide CONVIENE / REVISAR / NO CONVIENE.
2. Aparte, el **radar** arma para cada zona y franja horaria un **índice de demanda de 0 a 100** (eventos, clima, vuelos, patrón histórico, informe de IA externa validado). Es un ranking **relativo**: 70 significa «más caliente que lo normal para esa zona y hora», no «70 % de probabilidad».
3. El **factor de demanda** (`predict/`, PRs #41–#44) toma tu historial y convierte el índice en algo concreto: minutos de espera esperados al llegar y $/h con esa espera. **Hoy ese resultado aparece como texto en el detalle de la tarjeta, no como un indicador visible junto a $/h y $/km.** Eso es lo que hay que cambiar.
4. **Dónde estás** hoy lo decide el conductor: elige la zona a mano (`DriverSettings.currentZone`) y vence a las 4 horas (`ShiftBriefSource.ZONE_TTL_MS`). No hay GPS.
5. La app **entiende una sola pantalla bien**: la solicitud de viaje de Uber (la única plataforma con `verified = true`). Para DiDi, Cabify, inDrive y Bolt hay reglas pero ninguna lectura real confirmada. Fuera de la solicitud solo lee la «dinámica visible» en el mapa.

## 1. Objetivos (palabras del conductor)

- **A.** Que la predicción termine en **una señal en la tarjeta**, como un dato más (por ejemplo «Demanda 30/100»), procesada desde el radar.
- **B.** Que la app tome la **ubicación del dispositivo** en el momento, o se la pida al conductor, para **no especular**.
- **C.** Que las **lecturas de pantalla** cubran los escenarios necesarios para aportar datos de valor, automatizar pasos y darle a una IA **parámetros concretos** con los que razonar y actuar como copiloto.

## 2. Entregable A: indicador «Demanda» en la tarjeta

**Hoy:** `OverlayManager.metricTiles` arma dos indicadores fijos ($/h y $/km) y, si el conductor fijó un límite, uno de Recogida. La demanda del destino llega como `DestinationOutlook.shortLine` y `factorLine`, dentro del cuerpo.

**Qué hacer**

1. Agregar un indicador `MetricTile(«Demanda», «62/100», color)` a la fila principal cuando la oferta tiene destino reconocido. Valor = `DestinationOutlook.index` (el índice del radar para la zona de destino a la hora estimada de llegada).
2. Color: reutilizar `DemandLevel` (ya hay umbrales: ≥ 80 muy alta, ≥ 60 alta, etc.). Alta o muy alta = verde, media = ámbar, baja o muy baja = rojo. **No definir umbrales nuevos.**
3. Honestidad de la señal: anteponer «≈» si `matchConfidence < 0,7` (zona de destino dudosa) o `confidence < 0,45`; mostrar «—» si no hay pronóstico. El texto nunca dice «probabilidad»: es un índice.
4. Extra en modo ampliado: debajo, la línea de espera ya existente (`factorLine`) y el motivo principal (`reason`).
5. Opcional, si hay ubicación confiable (entregable B): segundo indicador «Aquí» con el índice de la zona actual, para comparar «¿me conviene quedarme o ir?».
6. La lógica va en una función pura (`DemandTile.of(destination)`) con tests; `OverlayManager` solo la dibuja. Debe verse bien en modo compacto y con fuente grande.

**No cambia** el veredicto: la regla del factor (solo baja un CONVIENE a REVISAR, y solo en modo activo) queda como está.

**Aceptación:** con destino conocido aparece el indicador con el color correcto; sin destino aparece «—»; tests de umbrales y de «≈»; el APK compila y pasa el CI.

## 3. Entregable B: ubicación del dispositivo

**Hoy:** no hay permiso de ubicación en el manifest. Las zonas del catálogo (`CityZone`) no tienen coordenadas, pero `RadarMapGeo.zoneGeo` ya tiene un punto por zona. El historial guarda solo `originZoneId`, nunca coordenadas.

**Decisión de producto (documentar en `docs/DECISIONS.md`):** la ubicación pasa a ser **opcional y explícita**, y se usa **solo para elegir zona**. Reglas duras:

- Las coordenadas **no se guardan, no se registran, no se exportan y no se envían** (ni al backend ni a ninguna IA). Se convierten en `zoneId` en el momento y se descartan. Agregar tests que lo comprueben (exportación, diagnóstico y payload de IA sin coordenadas).
- Si el conductor no da permiso, la app sigue como hoy: selector manual de zona.

**Diseño**

1. `ZoneResolver.resolve(lat, lon, accuracyM, city): ZoneFix?` **función pura**: zona del catálogo cuyo centro (`RadarMapGeo.zoneGeo`) está más cerca, con distancia máxima (propuesta: 4 km, ajustar) y confianza que baja con la imprecisión y cuando dos zonas quedan casi a la misma distancia. Fuera del encuadre o sobre el agua: `null`.
2. **Verificar la cobertura del catálogo en la zona real del conductor (Quilmes y GBA Sur)**. Si faltan zonas, agregarlas con su punto en `RadarMapGeo` antes de seguir. **A verificar.**
3. `LocationProvider` (interfaz) con una implementación sobre `android.location.LocationManager`, sin dependencia nueva salvo que haga falta. Frecuencia: cada 60–90 s, prioridad de batería balanceada, solo con el turno activo.
4. Actualizar `DriverSettings.currentZone` y `currentZoneSetAt` automáticamente, con **histeresis** (cambiar de zona solo tras dos lecturas seguidas en la zona nueva) y **la elección manual gana durante 30 minutos**. Así no cambia el contrato de `ShiftBriefSource`, del pulso ni del aprendizaje.
5. Permisos: `ACCESS_FINE_LOCATION` y `ACCESS_COARSE_LOCATION`, pedidos con una explicación propia dentro de Ajustes («Ubicación automática»). Si el conductor concede solo la aproximada (Android 12 o más), aceptarla con menor confianza.
6. Segundo plano: **recomendado** un servicio en primer plano de tipo `location` (`FOREGROUND_SERVICE_LOCATION`) con notificación visible, iniciado desde «Iniciar turno» con la app a la vista (en Android 12 o más no puede arrancar desde segundo plano) y detenido al terminar el turno. Evitar `ACCESS_BACKGROUND_LOCATION`. **A verificar en dispositivo real** si el servicio de accesibilidad puede leer la última ubicación conocida mientras corre ese servicio.
7. Con ubicación confiable, `originZoneId` del historial pasa a ser automático: mejora directamente la exposición de `DemandLearning`. Guardar también si fue automático o manual (campo opcional, por defecto `null`) para poder comparar la calidad de ambos.
8. Si la ubicación está vencida o sin señal: volver al selector manual con atajos de un toque («¿Dónde estás?»), nunca especular.

**Aceptación:** tests de `ZoneResolver` con coordenadas conocidas (Obelisco, Aeroparque, Palermo, Retiro, Quilmes), de histeresis y de la regla «manual gana 30 min»; ruta de permiso denegado; ningún archivo de exportación ni diagnóstico contiene coordenadas.

## 4. Entregable C: lecturas de pantalla y datos para la IA

**Hoy:** `OfferTextParser.parse` reconoce OFERTA / INCOMPLETA / NO_ES_OFERTA y `readVisibleSurge` lee la dinámica del mapa. El servicio de accesibilidad escucha Uber, DiDi, Cabify, inDrive y Bolt. No existe el concepto de «qué pantalla es esta».

**Idea central:** agregar un clasificador `ScreenKind` y emitir un `ScreenEvent` cuando cambia de pantalla (con debounce). Todo el parseo en funciones puras con muestras de prueba, y todo texto pasa por `DiagnosticTextSanitizer`.

| ScreenKind | Qué extrae | Para qué sirve |
|---|---|---|
| SOLICITUD | tarifa, km, min, recogida, calificación, extra incluido | economía (ya existe; verificada solo en Uber) |
| ESPERANDO | está en línea, sin viaje | iniciar turno y contar tiempo disponible exacto para `DemandLearning` |
| FUERA_DE_LINEA | está desconectado | cerrar o pausar el turno |
| YENDO_A_RECOGER | minutos y km restantes | marcar el viaje como aceptado sin tocar «La tomé» |
| VIAJE_EN_CURSO | minutos restantes, destino (zona aproximada) | tramo ocupado real, destino real |
| RESUMEN_DE_VIAJE | monto cobrado, extras | precargar el cobro y dejarlo en 1 toque (hoy son 6–7 pasos) |
| GANANCIAS | total del día o semana, cantidad de viajes | cruzar con la billetera y detectar faltantes |
| MAPA_DINAMICA | multiplicadores o zonas calientes visibles | ya existe; etiquetar con la zona de la ubicación |
| CANCELACION | viaje cancelado o rechazado | estado correcto en el historial |
| NEGOCIACION (inDrive) | tarifa ofrecida y contraofertas | parser propio, el flujo es distinto |

**Reglas**

1. **No inventar formatos.** Las reglas de cada plataforma salen de muestras reales. Agregar un **modo muestra**: guarda texto ya sanitizado, solo texto, etiquetado por `ScreenKind`, para exportar con el menú de compartir. El conductor junta 3–5 muestras por escenario y por app; esas muestras se convierten en fixtures de test. Una plataforma pasa a `verified = true` solo con muestras.
2. **No tocar la otra app**: sin gestos ni clics. Las acciones automatizadas son propuestas dentro de la propia tarjeta, con confirmación de un toque.
3. Pasos a automatizar, en orden de valor: iniciar y cerrar turno solo, marcar aceptado, precargar el cobro, zona automática.
4. No guardar texto crudo: solo el resultado estructurado (tipo de pantalla, números, zona).

**Paquete para la IA (`CopilotSnapshot`)**

Objeto serializable, versionado y anonimizado, construido a partir de lo que ya calcula la app. Lo consumen `RemoteCopilot`, `ExternalBriefingPrompt` y `UnifiedCopilotEngine` (hoy parten de `CopilotContext`). Campos propuestos, todos numéricos o de catálogo:

- turno: activo, minutos desde el inicio, minutos disponibles sin viaje, viajes y bruto del día;
- lugar: `zoneId` y su origen (automático o manual) y antigüedad;
- última oferta: $/h, $/km, veredicto económico, minutos de viaje;
- demanda: índice y nivel en la zona actual y en el destino, espera esperada con rango, confianza, modo (informativo o activo) y si la calibración está aprendida;
- próximas 2 horas: las 3 mejores zonas y el motivo principal, eventos y clima resumidos;
- estado de pantalla: último `ScreenKind`.

Nunca incluye direcciones, nombres, coordenadas ni texto crudo de pantalla. Presupuesto de tamaño declarado y test que lo verifica.

## 5. Orden de trabajo (PRs chicas, cada una con CI en verde)

1. **PR-1:** indicador «Demanda» (A). No depende de nada.
2. **PR-2:** `ZoneResolver` puro y su cobertura de catálogo, solo con tests.
3. **PR-3:** permiso, `LocationProvider`, servicio en primer plano, ajuste «Ubicación automática» y fallback manual (B).
4. **PR-4:** `ScreenKind` + `ScreenEvent` + modo muestra (C), sin cambiar el comportamiento de lectura de ofertas.
5. **PR-5:** pasos automáticos (turno, aceptado, cobro precargado, zona).
6. **PR-6:** `CopilotSnapshot` conectado a la IA.
7. **PR-7:** parsers de DiDi, Cabify, inDrive y Bolt, **solo cuando haya muestras**.

## 6. Reglas de trabajo para el agente

- Una PR por entregable. No mergear con CI en rojo. El job del emulador falla a veces (ver `CI_EMULADOR_INTERMITENTE_2026-12-27.md`): si falla solo ese y compilación, tests y contrato pasaron, reintentar antes de tocar código.
- Toda lógica nueva en funciones puras con tests. Los tests nuevos van en `app/src/test`.
- No cambiar la regla del veredicto (solo baja, solo en modo activo) sin consultar.
- No debilitar tests de privacidad. No agregar dependencias de Maven sin necesidad.
- Textos de usuario en español rioplatense, cortos y accionables.
- Marcar siempre lo no verificado como «**a verificar**», y no declarar `verified = true` sin muestras reales.
- Actualizar `DEMANDA_FACTOR.md` y `DECISIONS.md` en cada PR.

## 7. Qué va a revisar Claude después

- Que el indicador use `DemandLevel` y no invente umbrales, y que nunca diga «probabilidad».
- Que no haya coordenadas en ningún almacenamiento, log, exportación ni payload de IA.
- Que el modo manual siga funcionando sin permisos.
- Que cada parser nuevo tenga fixtures de muestras reales y falle seguro (a REVISAR) cuando algo no coincide.
- Que el factor de demanda siga sin subir veredictos y que el historial guarde el veredicto económico original.
- Consumo de batería con el turno activo.

## 8. Preguntas abiertas para el conductor

1. ¿Aceptás un permiso de ubicación y una notificación fija durante el turno?
2. ¿Querés ver también la demanda de la zona donde estás ahora, junto a la del destino?
3. ¿Podés juntar 3–5 capturas de texto por escenario en DiDi, Cabify e inDrive con el modo muestra?
