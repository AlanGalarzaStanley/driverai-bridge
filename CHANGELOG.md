# Changelog

## Paleta de marca (2026-12-30)

- Superficies en asfalto nocturno `#0E1210`, texto en blanco roto `#F3F6F1`, acento en ámbar `#F0B429`.
- El botón de acción («La acepté») va relleno en ámbar de marca. La píldora REVISAR sigue `#FFC266`, con borde y tinte, no relleno.
- Verde / rojo del veredicto y violeta de oportunidad se mantienen.
- Contraste WCAG AA verificado en tests. El ícono de launcher no entra en esta entrega.

## Lectura inDrive en beta (2026-12-30)

- Parser propio `IndriveOfferParser`: toma el precio propuesto por el pasajero, anota contraofertas visibles y no las toca. Una lista con varios pedidos queda en Revisar.
- Fixtures sintéticas **NO VALIDADAS**. inDrive sigue apagable y en beta.

## Lectura Cabify en beta (2026-12-30)

- Parser propio `CabifyOfferParser`: reconoce «Aceptar Viaje», punto de recogida y medio de pago. Una reserva sin datos de viaje queda en Revisar.
- Fixtures sintéticas **NO VALIDADAS**. Cabify sigue apagable y en beta.

## Lectura DiDi en beta (2026-12-30)

- Parser propio `DidiOfferParser`: rótulos públicos (punto de encuentro, alerta de viaje), ignora el multiplicador `1.2x` y, si hay «Poné tu precio» con varios importes, deja la oferta en Revisar.
- Fixtures sintéticas marcadas **NO VALIDADAS**. `verified` sigue en false. Ajustes ya permitía apagar DiDi; Ahora muestra «DiDi · beta».
- Sigue siendo solo lectura.

## Lectura por plataforma: abstracción (2026-12-30)

- El pipeline elige un parser según la app (`OfferParsers`). Uber sigue usando las mismas reglas de siempre; el resultado no cambia.
- El manifest declara visibilidad (`<queries>`) de DiDi, Cabify, inDrive y Bolt, alineada con el servicio de accesibilidad.
- Guía para capturar muestras reales: `docs/CAPTURAR_MUESTRAS_OFERTAS.md`. DiDi, Cabify e inDrive siguen en beta.

## Desgaste real del vehículo en el evaluador (2026-12-30)

- Verificado: la pantalla Vehículo **no** calculaba `VehicleWear`. Ahora permite cargar costos de la reserva y km/mes (o estimarlos con el odómetro).
- Si hay al menos un costo real y km mensuales, el evaluador usa ese $/km de desgaste en lugar del estimado 2× combustible. El combustible no se duplica.
- Sin datos reales, sigue el costo por km de Ajustes.
- Depende de #51, #65→#66→#68 y de la PR del veredicto neto.

## Veredicto sobre ganancia neta (2026-12-30)

- Si hay costos cargados, CONVIENE / NO CONVIENE / REVISAR y el motivo de la tarjeta comparan el **neto** $/km y $/h.
- Los mínimos del chofer siguen cargándose como bruto. Con costos, se derivan a neto (mínimo bruto − costo por km) para no cambiar en silencio el resultado de quien ya los tenía.
- Sin costos, el veredicto y el motivo siguen en bruto, como hasta ahora.
- Ajustes explica la diferencia. Depende de #51 y de #65→#66→#68.

## Tarjeta y evaluación: neto estimado a la vista (2026-12-30)

- El número héroe de la tarjeta, Ahora y Cargar oferta pasa a ser el neto $/h (o $/km) cuando hay costos de combustible y/o desgaste.
- Sin costos, se sigue mostrando el bruto y el aviso de que no descuenta nafta ni desgaste.
- El detalle de la evaluación muestra neto, combustible y desgaste. La jerarquía de la tarjeta (veredicto grande, mínimo 14 sp, alto ~48 %) no cambia. No se tocó la paleta.
- Depende de #51, del motor de neto y de los estimados editables.

## Costos estimados de nafta, GNC y desgaste (2026-12-30)

- Primera instalación: consumo, precio de combustible y desgaste vienen precargados como **estimados editables**, no como precios oficiales.
- Nafta: 10 l/100 km y $2.200/litro. GNC: 10 m³/100 km y $850/m³. Desgaste estimado: el doble del combustible por km (misma regla que los mínimos rápidos).
- Ajustes permite elegir nafta o GNC y cambiar todos los números. Ajustes ya guardados sin costos no se rellenan solos.
- Depende de la PR #51 y de la PR del motor de neto.

## Motor: neto estimado por km y por hora (2026-12-30)

- El evaluador calcula ganancia neta estimada por km y por hora: tarifa menos combustible y desgaste, sobre km y minutos totales (recogida + viaje + retorno vacío).
- El desglose separa costo de combustible y costo de desgaste. Sin costos configurados no hay neto: sigue el aviso de ingreso bruto.
- Esta entrega es solo el cálculo. La tarjeta y la pantalla de evaluación todavía muestran el bruto; el neto visible va en una entrega siguiente.
- Depende de la PR #51 (legibilidad nocturna de la tarjeta). No integra a `main`.

## Tarjeta flotante: legibilidad nocturna (2026-12-30)

- El veredicto (CONVIENE / REVISAR / NO CONVIENE) pasa a 22–24 sp y el número clave ($/h o $/km) a 28–32 sp, para leerlo de un vistazo manejando.
- El texto secundario de la tarjeta no baja de 14 sp; las etiquetas usan el gris claro de lectura, no el de pie de página.
- Botones de cerrar y ampliar: 48 dp; «La acepté» y «Deshacer»: 52 dp.
- La tarjeta de una oferta ya no se oculta a los 25 s: sigue visible mientras la oferta puede estar en pantalla y se oculta 8 s después de que desaparece. El tope de 60 s queda de respaldo (sobre todo para lectura por captura). Los mensajes siguen a 25 s.
- La tarifa va en su propia línea (ya no se corta a `$…`). La tarjeta no supera ~48 % del alto de pantalla, para no tapar «Aceptar».
- La paleta de marca no cambia en esta entrega.

## Voz: gramática corta y nada se guarda sin confirmación (2026-12-30)

- Entiende «¿conviene?», «¿dónde me paro?» y «¿cuánto llevo?».
- «La tomé» y «cobré 5400» no guardan nada: piden confirmar en la tarjeta o en Plata.
- Lo que se habla es una sola idea corta.

## Onboarding: preguntar si decir el veredicto en voz alta (2026-12-30)

- El veredicto hablado sigue apagado por defecto. En Ahora se pregunta una vez si el conductor quiere oírlo.
- Recién después de esa respuesta, o desde Ajustes, se puede encender. No se activa solo.

## Voz: preguntar sin abrir Preguntar (2026-12-30)

- En Ahora hay «Preguntar por voz»: dicta, responde por reglas y habla, sin pasar por el chat.
- Con el turno activo aparece una notificación fija con la acción Preguntar.
- No hay palabra de activación permanente. El botón de la tarjeta flotante queda para el frente de overlay.

## Dictado: pedir reconocimiento offline en es-AR (2026-12-30)

- El botón Voz pide reconocimiento offline y español argentino. Si el teléfono no tiene el paquete offline, Android puede seguir usando red: es una preferencia, no una garantía.
- Sigue sin permiso de micrófono propio.

## Copiloto: respuesta local al toque si la IA tarda (2026-12-30)

- Al preguntar, DriverAI muestra y dice la respuesta local de inmediato. La IA remota tiene 4 segundos; si no llega, queda la local.
- El cliente ya no espera hasta 18 segundos antes de caer a reglas.
- El contrato en vivo del servidor sigue pudiendo esperar un poco más; el camino del conductor no.

## En desarrollo · Alertas de radar con caducidad (2026-12-30)

- Los avisos de pico caducan, respetan un presupuesto anti-spam y no suenan de madrugada, en silencio ni con una oferta en pantalla. El texto dice qué hacer, dónde esperar, la fuente y cuándo vence.

## En desarrollo · Vuelos y cruceros con fuentes citadas (2026-12-30)

- El Radar cita Aeropuertos Argentina, ANAC y AGP. Los conteos de llegadas, partidas y pasajeros solo aparecen si la fuente los publica; si faltan, se muestra «no disponible». El feed automático queda apagado hasta que haya clave o licencia.

## En desarrollo · Ranking de eventos del Radar (2026-12-30)

- El listado de eventos vigentes se ordena por impacto probable: hora de salida, aforo o asistencia publicada, cercanía a tu zona y confianza. El aforo no se presenta como asistencia. El consejo de espera es aproximado por tipo de sede.

## Voz: elegir la mejor voz en español argentino (2026-12-30)

- El motor de voz elige la mejor voz es-AR disponible; si no hay, usa es-419 u otra voz en español. Prefiere voces instaladas en el teléfono.
- Diagnóstico muestra el idioma y el nombre de la voz elegida. El registro no incluye texto hablado.
- La calidad real de la voz depende del motor instalado y no se oyó en un teléfono.

## Voz: foco de audio y no hablar en llamada (2026-12-30)

- Al hablar, DriverAI pide foco de audio transitorio con atenuación y usa atributos de guía de navegación, para bajar un momento la música o el GPS y devolverlos al terminar.
- Si hay una llamada o el teléfono está sonando, no habla.
- Sigue sin probarse en teléfono real ni en la calle.

## CI del emulador (2026-12-30)

- El job de pruebas instrumentadas reintenta una vez si la primera pasada falla. El test de vehículo espera el guardado y lee «Pendiente» aunque Compose fusione el nodo. El release sigue exigiendo emulador en verde.

## Candidata de integridad y procedencia (2026-12-18; CI verde)

- Billetera: bloquea nuevos resúmenes OCR del mismo servicio con períodos superpuestos, excluye los resúmenes históricos ambiguos de los totales y exige confirmar que el importe ya fue recibido/liquidado. Aceptación y tarifa ofrecida siguen separadas de cobro.
- Radar: las señales de IA se identifican como estimaciones no verificadas y permiten abrir la URL HTTPS de origen; el mapa y detalle omiten señales vencidas/desactualizadas. Solo arribos aéreos explícitos puntúan por ahora; partidas o dirección desconocida no se convierten en demanda de llegadas.
- Destino: la estimación de llegada requiere minutos de recogida y de viaje; no sustituye un dato ausente por cero.
- Pruebas de regresión añadidas para períodos superpuestos, dirección de vuelos, tiempos de llegada incompletos e overflow. [CI 50405990550](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50405990550): unit tests, lint, APK debug y 22 pruebas instrumentadas en emulador API 30 pasaron; contrato Supabase y Release se omitieron. [APK de candidata, artefacto 17275391300](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50405990550/artifacts/17275391300), creado desde `4ff2f431992486d051ba2b19d39f2ad56c71e475`, SHA-256 `7a7e1ece3b66b9daa62691d417acce384f3b45f896e9106ee24db080f0d2c032`. Sin prueba en teléfono ni campo.

## En desarrollo · Estética (2026-12-17)

- Tipografía propia Manrope con cifras tabulares en toda la app, el mapa y la tarjeta flotante.
- Íconos dibujados para DriverAI (pestañas, procedencia, Más) en lugar de símbolos genéricos.
- Tarjetas con profundidad sutil: degradé, borde fino y un halo del color del veredicto; veredicto en píldora y número principal más grande.
- Encabezado con la marca y un punto que late cuando el copiloto está leyendo; métricas del turno en una sola pieza.
- Barra inferior nueva, ícono de la app nuevo (con versión monocromo para íconos temáticos).
- Cargar oferta muestra el resultado con la misma tarjeta que Ahora; se corrigieron textos cortados en la ficha de evento, el selector de zona, el aviso de eventos y la tarjeta flotante.

## En desarrollo · Lenguaje visual y comunicacional (2026-12-17)

- Un solo lenguaje en toda la app (especificación en `docs/LENGUAJE_VISUAL.md`): cada tarjeta responde qué hacer, cuánto (un número), por qué (un motivo) y qué hago (un botón).
- Pestañas renombradas por pregunta: **Ahora**, **Mapa**, **Plata** y **Más**. El turno se inicia y termina en la barra de estado de Ahora; la bitácora y el diagnóstico pasan a Más › Avanzado.
- Colores con un significado cada uno: verde, ámbar y rojo solo para ofertas contra tus mínimos; violeta para la oportunidad de zona (mapa y ranking); celeste para acciones. Texto mínimo de 13 sp.
- Procedencia con cuatro palabras fijas (Observado, Programado, Histórico, Estimado) y confianza alta/media/baja, sin porcentajes en la vista principal.
- Tarjeta flotante: veredicto en bloque, tarifa, $/h y $/km (antes "BRUTO / HORA"), un motivo y "La acepté"; mensajes en el vocabulario nuevo ("por cobrar", "Historial").
- Mapa: escala violeta, eventos como cuadrados claros, fichas cortas con el detalle detrás de "Ver fuente", estados sin rojo.
- Glosario aplicado: "evento" en lugar de "señal", "cobrado" en lugar de "ingreso real", "mínimos" en lugar de "umbrales", "Diagnóstico" en lugar de "Chequeo", "Historial de ofertas" en lugar de "Registro".

## En desarrollo · Dinámica, calificación y auditoría (2026-12-17)

- La tarjeta lee la calificación del pasajero con el formato de Uber «4,92 (348)» (solo dentro de una solicitud) y muestra aparte el extra «+X ARS incluido» sin sumarlo a la tarifa.
- El copiloto usa como señal observada las ofertas con extra incluido en tu zona y la dinámica visible en el mapa de la app («+$230», «1,4x»), solo el número, en memoria y por 12 min. No ubica la dinámica en el mapa y lo aclara.
- Correcciones de la auditoría: zona "seca" falsa al llegar a una zona o durante un viaje, "Salí ya" con trabajo entrando, zona de casa usada como ubicación, avisos repetidos (enfriamiento de 20 min), pregunta a la IA remota saneada de teléfonos y direcciones, posible cierre al leer la bitácora, etiquetas $/h y cobrado más precisas. Detalle en `docs/AUDITORIA_2026-12-17.md`.

## En desarrollo · Copiloto de turno (2026-12-17)

- Radar y Plan del día se unifican en la pestaña **Turno**: una sola recomendación en tiempo real (QUEDATE, MOVETE, PREPARATE, o "sin señal fuerte") con hasta tres motivos, confianza y procedencia.
- La recomendación se decide por eficiencia: compara la oportunidad relativa de los próximos 90 minutos en tu zona contra otras, descontando el viaje vacío y, si configuraste costo por km y $/h mínimo, el costo del traslado. Ante un pico concreto que se viene indica a qué hora salir.
- Selector de zona actual sin GPS, franja de rendimiento del turno ($/h de ofertas aceptadas contra tu referencia, cobrado hoy contra la meta) y línea "Lo que viene" con eventos con fuente y huecos por patrón.
- Pulso observado: el copiloto usa las ofertas que realmente llegan al teléfono en tu zona. Si está entrando trabajo, te dice que te quedes; si llevás 20 min o más sin ofertas, baja la vara para sugerirte una zona cercana.
- Aprende de tu historial: en cada zona y franja horaria compara cuántas ofertas te convinieron contra tu promedio (mínimo 6 ofertas) y corrige el pronóstico de forma acotada.
- Aviso durante el turno (notificación y voz si está activa) cuando conviene moverse o es hora de salir hacia un pico.
- Respuesta Voy / Me quedo y Bitácora del piloto con resultados a 30 min y exportación CSV sin datos personales.
- Inicio muestra la misma recomendación en versión compacta. El índice sigue siendo relativo: no es cantidad de viajes ni ganancia asegurada.

## En desarrollo · PR #31 (2026-12-17)

- La tarjeta flotante muestra veredicto, motivo y dos métricas económicas; la recogida se ve en la vista compacta cuando el conductor fijó un límite. Tras «La acepté» se puede **deshacer** en un toque; el doble toque no duplica ni da error.
- Billetera: acumulados semanal y mensual, importación de resúmenes por captura con OCR local, revisión manual, deduplicación y conciliación: el resumen de una plataforma reemplaza en los totales a los cobros individuales de esa plataforma en su período.
- Radar: un evento sin zona resoluble ya no suma puntos a todas las zonas; queda en cuarentena visible con su título.

## En desarrollo · Radar visual (2026-12-01)

- El mapa interactivo de OpenStreetMap pasa a ser la vista principal del Radar, con círculos por zona coloreados según el índice relativo de oportunidad y franjas temporales seleccionables.
- Los puntos de eventos muestran fichas con tipo, ventana de impacto estimada, volumen disponible y confianza; los recintos principales usan coordenadas específicas cuando están catalogados.
- Las listas de zonas, picos y el plan textual del día quedan detrás de «Ver señales, fuentes y clima» para reducir la carga de lectura.
- La intensidad visual representa un índice heurístico explicable, no demanda observada ni probabilidad de viaje. El mapa necesita conexión y el proveedor de teselas debe revisarse antes de escalar el uso.


## En desarrollo · Radar priorizado (2026-12-01)

- Las señales de Radar se ordenan por prioridad operativa explicable: tipo, intensidad, confianza y escala del recinto cuando hay capacidad conocida.
- La capacidad del teatro/arena modula el peso del evento en el índice; se muestra como aforo potencial, no como asistencia confirmada.
- El informe externo solicita conteos de llegadas y partidas de vuelos por franja y arribos/partidas de cruceros; importa y muestra el detalle de volumen sin convertir datos ausentes en cero.
- Las alertas de pico ahora incluyen confianza y una recomendación prudente de evaluar el reposicionamiento según tránsito y tiempo de viaje.
- Añadida prueba unitaria de jerarquía por capacidad y de importación del detalle de vuelos.

## En desarrollo
### Protección ante borrado accidental del historial (2026-12-01; CI pendiente)
- El botón para borrar el historial ahora pide confirmación, explica que la acción no se puede deshacer y aclara que los cobros ya registrados en Billetera no se modifican.
- Se añadió una prueba instrumentada para verificar que cancelar conserva el historial y confirmar lo elimina. Falta CI.

## En desarrollo
### Vigencia de informes externos y confianza del Radar (2026-12-01; CI verde)
- La auditoría de product owner prioriza integridad de datos, confianza de lectura, rentabilidad real por turno y contexto de demanda con fuente/antigüedad explícitas.
- Investigación inicial del público objetivo y preguntas para entrevistas: `docs/DRIVER_RESEARCH.md`.
- La frescura del informe externo de IA se evalúa de forma centralizada: el onboarding no lo marca como vigente para siempre y el turno ofrece actualizarlo si venció. PR #6 integrado en `feature/v2-necesaria`; CI [run 46699677151, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46699677151), incluyendo contrato backend y pruebas instrumentadas en emulador. La prueba en teléfono sigue pendiente.

## En desarrollo
### Confirmación compacta y estimaciones pendientes (2026-11-27, CI verde; prueba en teléfono pendiente)
- La tarjeta compacta muestra un CTA accesible “La acepté” con objetivo táctil de 50 dp; al guardarse correctamente, confirma que la tarifa quedó como estimación pendiente en Billetera, no como ingreso real. Si el historial está desactivado, explica cómo habilitarlo; errores y transiciones inválidas no se presentan como éxito.
- `markTaken` devuelve el resultado del diario. La aceptación es de un solo paso válido: una segunda confirmación no duplica el viaje ni el movimiento de dinero.
- La retención normal sigue limitada a 100 evaluaciones, pero las aceptadas o completadas sin cobro permanecen hasta resolverse, aunque temporalmente excedan ese límite; los cobros vinculados siguen separándose correctamente si una entrada liquidada sale del historial.
- Se agregaron pruebas unitarias de doble confirmación, no encontrado y retención, además de una prueba instrumentada del botón compacto y su reflejo en Billetera. La compilación local requiere Android SDK, ausente en este sandbox.
- La CI inicial [run 45943464271](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45943464271) falló solo porque el test buscaba una etiqueta exacta, aunque Billetera agrega la tarifa en el mismo texto. El test ahora busca esa etiqueta como subcadena. CI [run 45944488905, verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45944488905) pasó unit tests, lint, APK debug y las 16 pruebas instrumentadas en emulador API 30; se omitió el contrato contra Supabase y no hubo Release. [APK debug, artefacto 15174048009 (retención de 30 días)](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45944488905/artifacts/15174048009). SHA-256: `095ca90b99960ec54b2c99bf8738e6ca3b588b66a6b5b43bc3595e1bf0796034`.
- No se cambió la lectura automática: el código ya acumula eventos durante un debounce y combina texto de eventos/árbol solo del mismo paquete. Una revisión técnica concluyó que más acumulación sin evidencia de una oferta real podría mezclar tarjetas; falta revalidar Uber en teléfono con una muestra anonimizada.

### Lectura automática y tarjeta de oferta (2026-11-26, CI verde; prueba en teléfono pendiente)
- Accesibilidad vuelve a escanear el árbol visible hasta dos veces cuando los textos iniciales aún no forman una oferta; puede usar texto del evento si Android pone otra ventana al frente, pero nunca combina árboles de paquetes distintos.
- La tarjeta prioriza CONVIENE (verde), NO CONVIENE (rojo) o REVISAR (ámbar), tarifa y cuatro métricas: bruto/hora, bruto/km, distancia y minutos hasta el pasajero. Los colores comparan únicamente umbrales configurados; valores estimados se marcan como aproximados y ámbar, y datos sin umbral quedan neutrales.
- El modo compacto es ahora el predeterminado para ajustes nuevos; el modo expandido conserva explicación, contexto y controles manuales.
- Se añadieron pruebas del selector de textos por paquete, de los colores de umbral, una aserción instrumentada de la tarjeta y una fixture anonimizada del formato Comfort visible en la captura (sin direcciones). El parser distingue recogida, viaje y resumen total; la lectura automática en Uber real sigue sin validarse en teléfono.
- El parser reconoce también “Me interesa” como contexto de una oferta listada, sin relajar la exigencia de tarifa y métricas ni automatizar acciones en Uber. Una fixture sintética anonimizada comprueba que la tarifa base (7.575 ARS) no absorbe bonos ni ARS/km, y que el resumen (29 min/7,3 km) no reemplaza el detalle (22 min/6,2 km; recogida 7 min/1,1 km). El mensaje de captura ahora diferencia texto OCR vacío de texto que no se clasificó como oferta.
- CI [run 45768434221](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45768434221) pasó pruebas unitarias, lint, APK debug y emulador API 30; el contrato productivo se omitió. [APK debug, artefacto 15093361424](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45768434221/artifacts/15093361424). La fixture ejecuta el parser con fuente OCR simulada: todavía falta confirmar ML Kit sobre la pantalla real y qué expone Uber a Accesibilidad en el teléfono.

### Billetera y contraste (2026-11-26, CI verde)
- Billetera muestra viajes aceptados o completados sin cobro vinculado en una sección aparte, calculada desde el diario; la tarifa ofrecida es una estimación, no se escribe como movimiento ni entra en ingresos o balance. Incluye acceso a Registro para confirmar el cobro real.
- Los totales ahora se llaman “Balance anotado hoy”, “Ingresos anotados” y “Gastos anotados”. Inicio diferencia las tarifas ofrecidas estimadas de los cobros de viajes vinculados.
- Se corrigió el color de contenido heredado del Scaffold en tema oscuro y se reemplazó el gris fijo por el color de texto atenuado de la paleta.
- CI [run 45760031369](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/45760031369) pasó unit tests, lint, APK y pruebas instrumentadas en emulador API 30; el contrato productivo se omitió y no hubo Release.

### MVP para piloto (2026-11-25)
- **Inicio simplificado**: cuatro tarjetas (Ahora, Turno, Última oferta, Hoy), primeros pasos guiados que se pueden ocultar y cuatro pestañas (Inicio, Radar, Billetera, Más). Evaluar a mano y el copiloto se abren desde Inicio.
- **Actualizar con IA**: pedido listo para copiar o compartir a una IA externa; la respuesta se pega o se comparte a DriverAI, se valida localmente y se carga al radar con la confianza acotada.
- **Alertas de pico**: notificación (y voz con el turno activo) 40 minutos antes de un pico con un motivo concreto.
- **Mínimos rápidos**: sugiere el mínimo $/km a partir del combustible, el consumo y la meta por hora.
- **Resumen para tu flota** en Informes: texto y fila CSV para compartir por WhatsApp, sin servidor.
- Ajustes con "Opciones avanzadas"; el Radar mueve fuentes, contexto del servidor y carga manual a "Ver detalles".
- Documentos: `docs/PILOTO_FLOTA.md`, brief del MVP en `PRODUCT_VISION.md` y la sección Informe IA en `RADAR_DEMANDA.md`.

### Agregado
- **Radar de demanda** (nueva pestaña). Calcula un índice 0–100 por zona del AMBA y franja de 30 minutos para las próximas 6 horas, con la confianza por separado y los motivos explicados.
  - Combina el patrón por perfil de zona y tipo de día, los feriados de ArgentinaDatos, los partidos de TheSportsDB, la lluvia (en la build privada) y tu propio historial.
  - Admite señales cargadas por el conductor: paros de colectivos, subte o trenes; partidos, recitales, vuelos EZE/AEP, cruceros y lluvia.
  - Modela la ventana real de impacto de cada señal: la salida del público, el arribo más el tiempo de equipaje y el desembarco escalonado.
- **Demanda en el destino**: la tarjeta flotante muestra el nivel previsto en la zona de destino a la hora estimada de llegada. Solo se guarda el id de zona, nunca la dirección.
- **Lectura multi-app**: Uber (verificado) y, en beta, DiDi, Cabify, inDrive y Bolt. Cada app se activa o desactiva en Ajustes, y el historial guarda la app de origen.
- **Límite de recogida**: máximo de km y de minutos hasta el pasajero. Si se excede, el resultado es NO CONVIENE y no se sugiere una tarifa alternativa. Si el dato no se lee, el resultado es REVISAR.
- **Informes**: métricas por app (ofertas, aceptación, $/km, $/h, % de ofertas convenientes), por hora del día, tus mejores horas y la billetera por semana. Exportación CSV del historial y la billetera, con protección contra fórmulas.
- Copiloto: "¿dónde espero?" y "¿qué eventos hay?" responden primero con el radar local; el servidor queda como dato secundario y no verificado. Nuevas preguntas: "¿hay paro?" y "¿cuál es mi mejor hora?".
- Tarjeta de radar en Inicio y `docs/RADAR_DEMANDA.md`, que documenta el modelo, las fuentes y la propuesta del servidor `driverai-senales` (sin desplegar).

### Cambiado
- Navegación: Inicio · Radar · Oferta · Billetera · Más. Vehículo pasa a Más, junto con Informes.
- El parser reconoce el contexto de solicitud de otras apps ("Ofrecé tu tarifa", "Nuevo pedido") y sus productos (DiDi Express, Cabify Lite, etc.).
- **Diario de viaje de punta a punta** en Historial: oferta observada → aceptada/rechazada → completada/cancelada → cobro confirmado por el conductor.
- Los viajes completados admiten kilómetros y minutos reales opcionales; el cobro se vincula a Billetera en una transacción local y se puede corregir o deshacer sin duplicarlo.
- Los cobros vinculados no se pueden borrar por separado en Billetera; se corrigen o revierten desde Actividad de ofertas para mantener ambos registros alineados.
- Si una oferta pagada sale del historial acotado, su ingreso se conserva y se desvincula para que siga siendo editable en Billetera; una aceptación errónea también se puede devolver a oferta observada.
- Copiloto de turno diferencia tarifas de ofertas aceptadas de ingresos cobrados y vinculados, sin llamar ganancia neta a la diferencia.
- Cliente **Open-Meteo** en el teléfono (sin API key) para clima real de BA.
- Sección **Clima (verificado)** en Inicio, separada del reporte del servidor.
- `docs/TRUTH_LAYER.md`: contrato de hechos vs estimaciones.
- **Design system Cockpit** centralizado en `Theme.kt`: `DriverColors`, `ScreenScaffold`, `Section`, `MetricTile`, `PrimaryCta`, `GhostCta`, `StatusPill`, `VerdictBanner`, `CockpitField`.

### Mejorado
- Migración local transparente: registros antiguos marcados “La tomé” pasan a “Aceptada por vos”, sin asumir que el viaje terminó o se cobró.
- Borrar el historial de ofertas conserva los movimientos reales de Billetera y los desvincula antes de eliminar sus ofertas.
- **Rediseño visual integral (Cockpit)** en todas las pantallas:
  - Inicio, Evaluar, Historial, Ajustes y Chequeo usan el mismo lenguaje visual.
  - Fondo void/hull, acentos cyan/go, tipografía mono-sans, métricas en tiles, CTAs consistentes.
  - Ajustes y Chequeo dejan de usar Material genérico suelto (botones, campos y grises planos).
- Contexto del servidor etiquetado como **no verificado**; no se presenta la demanda inventada como dato.
- Copiloto: sin eventos verificados dice la verdad en lugar de rellenar.
- Chequeo conserva y copia únicamente métricas de oferta y etiquetas permitidas; nombres, direcciones y texto libre se descartan en el dispositivo.
- El registro de diagnóstico incluye veredicto y campos detectados, se borra al desactivar el diagnóstico y no se transmite al backend.
- Inicio de turno consulta el reporte estratégico solo por acción explícita y guarda un snapshot local mínimo; el panel aclara que la hora es de recepción y que el endpoint no informa fuente, vigencia ni confianza por señal.
- La respuesta distingue una lista de eventos ausente de una lista explícitamente vacía; se documentaron fuentes posibles y brechas de licencia/cobertura para AMBA.

## 0.1.0 — 2026-10-17
### Agregado
- App Android nativa (Kotlin + Compose, minSdk 26, target 35).
- Motor económico determinístico: tarifa mínima, $/km, $/h, costo por km, combustible, margen, recogida por defecto, retorno vacío, tolerancia a incertidumbre; veredictos CONVIENE / NO CONVIENE / REVISAR con motivos.
- Parser de ofertas independiente de la fuente con confianza por dato (es/en, km/mi/m, correcciones OCR).
- Servicio de accesibilidad limitado a Uber Driver, con divulgación destacada y sin acciones automáticas.
- Lectura por captura (MediaProjection) bajo demanda + OCR local ML Kit.
- Tarjeta flotante movible, cerrable, compacta y con auto-ocultamiento; alternativa por notificación.
- Integración con `driverai-reporte` y `driverai-posicion` con timeouts y modo desactualizado.
- Copiloto por reglas con voz es-AR y dictado bajo demanda.
- Ajustes, historial numérico, turno, diagnóstico y simulador de oferta (debug).
- CI: escaneo de secretos, unit tests, lint, APK verificado como artefacto, contrato en vivo, emulador Android 11 (API 30, AOSP).
- Publicación: GitHub Release `v0.1.0-cc64438` y tag móvil `latest-debug`.
- Documentación en `docs/`.
### Corregido
- Reemplazo de regex con `$` literal en la corrección OCR (detectado por test).
- CI y emulador estabilizados en API 30 AOSP.
### Mejorado
- Accesibilidad: escaneos espaciados a 900 ms cuando no hay oferta en pantalla.
- OCR: la tarjeta flotante se oculta antes de capturar.
