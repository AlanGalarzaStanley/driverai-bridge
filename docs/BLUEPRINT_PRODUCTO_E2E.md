# Blueprint de producto de punta a punta (2026-12-29)

Documento maestro para el agente que trabaja en DriverAI. Integra, ordena y prioriza lo que ya está escrito en `BLUEPRINT_SENAL_UBICACION_LECTURAS.md`, `DEMANDA_FACTOR.md`, `INVESTIGACION_PANTALLAS_Y_CHOFERES_2026-12-28.md` y `CI_EMULADOR_INTERMITENTE_2026-12-27.md`, más las propuestas de UX del agente (voz, legibilidad, red, audio, marca, radar). Todo lo que dice «hoy» fue verificado contra `main` el 2026-12-29; lo demás dice **a verificar**.

## 0. Qué es «perfecto»

No existe un producto perfecto; existe uno **que se puede medir**. Meta de norte: **decidir en menos de 3 segundos si un viaje conviene, mirando el teléfono lo mínimo, con datos que no mienten.** Cada fase de este documento termina en una puerta con criterios medibles (sección 11). Si una mejora no mueve ninguna de esas métricas, no entra.

## 1. Estado real verificado (2026-12-29)

- `main` compila y pasa los tests unitarios en CI; el último release es `apk-311` y hubo docs posteriores.
- Tarjeta flotante: textos de 12 sp (etiquetas), 13 sp (cuerpo) y 18 sp (valores); se oculta sola a los 25 s (`OverlayManager.AUTO_HIDE_MS`).
- Voz: `voiceEnabled = true`, pero `speakVerdicts = false` por defecto. **No hay manejo de foco de audio** en todo el código.
- Lecturas: solo la solicitud de Uber está verificada. DiDi, Cabify, inDrive y Bolt: sin muestras reales. Uber está probando una pantalla de oferta nueva (ver investigación).
- Seguridad: la migración que cerró las tablas privadas **ya fue aplicada en producción el 2026-12-20** (`AUDITORIA_SEGURIDAD.md`, SEC-01), y verificada con la clave pública. **Corrección:** en mensajes anteriores se dijo que seguía pendiente; no era así. Lo que sí sigue pendiente es que **el propietario rote `GROQ_API_KEY`, `SERPER_API_KEY` y `FOURSQUARE_API_KEY`**, que se consideran expuestas.
- Orden del repo: 16 PRs abiertos; la gran mayoría de las ramas ya están contenidas en `main`. Siguen sin estar en `main`: `claude/integridad-datos`, `claude/plan-del-dia`, `docs/estrategia-producto-latam`, `feature/android-ci-runtime-apk-identity-2026-12-16` y `feature/android-ci-runtime-validation-2026-12-16` (puede haber más).
- Timeout del copiloto remoto de 18 s, paleta de `Theme.kt`: dichos por el agente, **a verificar** en el código antes de tocar.

## 2. Principios no negociables

1. **La economía manda.** El veredicto sale de $/h, $/km y recogida. La demanda solo puede bajar un CONVIENE a REVISAR, y solo en modo activo.
2. **Verdad antes que belleza.** Una lectura mal hecha vale más en contra que una tarjeta fea. Ninguna plataforma es `verified` sin muestras reales.
3. **Seguridad al volante.** Nada de lo que se agregue puede exigir leer texto chico ni tocar varias veces en marcha. La voz y la tarjeta se diseñan para un vistazo de un segundo.
4. **Privacidad dura.** Sin direcciones, nombres, coordenadas ni texto crudo en almacenamiento, logs, exportaciones ni payloads de IA.
5. **Fallar seguro.** Ante duda: REVISAR, «no entendí la oferta», o selector manual. Nunca adivinar.
6. **Nada se afirma sin evidencia.** Todo número que muestre la app tiene un origen declarado y, si es una estimación, un rango.

## 3. Fase 0: seguridad y orden (primero, antes que cualquier función)

Acciones del **propietario** (un agente no puede hacerlas): rotar las tres claves en los paneles de Groq, Serper y Foursquare y cargarlas de nuevo en `system_config` desde el panel. Evaluar si el repo debe pasar a **privado** (hoy es público y muestra identificadores del proyecto).

Acciones del **agente**:

1. Confirmar con una búsqueda en todo el historial de git que no haya claves ni tokens (el CI ya tiene un escáner en el árbol actual; falta el historial).
2. Cerrar con un comentario las PRs abiertas cuyas ramas ya estén en `main`. **No borrar ramas** sin confirmar.
3. Revisar una por una las ramas que no están en `main`: integrar, rehacer o descartar con justificación escrita.
4. Reducir la intermitencia del job del emulador (reintento controlado) para que el release deje de depender de la suerte. Ver `CI_EMULADOR_INTERMITENTE_2026-12-27.md`.

**Puerta 0:** claves rotadas (confirmado por el propietario), cero PRs abiertas con ramas ya integradas, CI de `main` en verde en 5 corridas seguidas.

## 4. Fase 1: lo que se nota en el auto (bajo riesgo, alto impacto)

Propuestas del agente, con ajustes:

1. **Legibilidad nocturna.** Subir el mínimo de texto secundario a 14 sp y los valores a 20 sp o más; respetar la escala de fuente del sistema; contraste alto; atenuación automática de noche; ajuste de tamaño en Ajustes. **La tarjeta no se oculta mientras la oferta siga en pantalla**; el tope de 25 s pasa a ser un respaldo (hoy ya existe un ocultado 8 s después de que la oferta desaparece). Probar a la distancia real del soporte.
2. **Red mala.** El camino de la tarjeta **nunca espera a la red**: se muestra el resultado local de inmediato y, si el copiloto remoto responde, se mejora después sin bloquear. Timeout corto (3–4 s) para cualquier cosa que afecte la tarjeta; el resto puede tardar. Cache del último radar para uso sin conexión. Verificar el 18 s citado.
3. **Audio.** Pedir foco de audio transitorio con atenuación (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) al hablar, soltarlo al terminar, y no hablar si hay una llamada. Probar con música y con el GPS.
3b. **Rendimiento del lector** (de la auditoría anterior): mover el recorrido de accesibilidad a un hilo de fondo y cortar el recorrido al encontrar el botón de aceptar. Medir latencia p95 por plataforma.

**Puerta 1:** pruebas en teléfono real, de noche y de día, con música y GPS; latencia de la tarjeta p95 menor a 1,5 s; ninguna regresión de lectura en Uber.

## 5. Fase 2: datos verdaderos (lecturas, ubicación y señal)

Es el contenido de `BLUEPRINT_SENAL_UBICACION_LECTURAS.md`, en este orden:

1. Indicador «Demanda xx/100» en la tarjeta (usa `DemandLevel`, sin umbrales nuevos, nunca dice «probabilidad»).
2. `ZoneResolver` puro y verificación de cobertura en Quilmes y GBA Sur.
3. Ubicación automática opcional con servicio en primer plano; coordenadas descartadas en el acto.
4. `ScreenKind` + modo muestra. **Primero, muestra del diseño nuevo de Uber** (riesgo de dejar de leer cuando se active para todos).
5. Pasos automáticos con confirmación de un toque: turno, aceptado, cobro precargado, zona.
6. Parsers de DiDi, Cabify, inDrive y Bolt, **solo con muestras reales**.

**Puerta 2:** precisión de lectura medida sobre muestras reales por plataforma (meta: 98 % de campos correctos en las muestras de esa plataforma; hasta lograrlo, `verified = false`); cero coordenadas en cualquier salida (test automatizado).

## 6. Fase 3: manos libres de verdad

Hoy: para preguntar por voz hay que abrir la app y tocar «Voz». Diseño:

1. **Disparo sin abrir la app:** botón «Voz» en la propia tarjeta flotante y acceso desde la notificación fija del turno. Sin palabra de activación permanente (batería y privacidad).
2. **Gramática corta y cerrada**, no conversación libre en marcha: «¿conviene?», «la tomé», «cobré 5400», «¿dónde me paro?», «¿cuánto llevo?». Todo lo que cambie un dato se confirma por voz antes de guardarse.
3. **Respuestas de menos de 6 segundos y con una sola idea.** El veredicto hablado de cada oferta (hoy apagado) se activa **después** de probarlo en la calle, con un asistente inicial que lo pregunta; no se enciende solo.
4. Funciona sin red con las reglas locales; la IA remota solo mejora la respuesta cuando llega a tiempo.
5. Ningún flujo de voz exige mirar la pantalla.

**Puerta 3:** pruebas en auto real con ruido de calle: tasa de comandos entendidos y de falsos disparos medida (meta: 90 % de comprensión y cero acciones guardadas sin confirmación).

## 7. Fase 4: radar útil sin spam (issue #10)

1. **Ranking de eventos por impacto:** hora de fin + aforo estimado + cercanía a tu zona. Ya están los aforos en `CityCatalog`; falta la esquina de espera con salida rápida por sede y la hora de fin.
2. **Presupuesto de alertas:** como máximo 1 cada 20 minutos y 3 por hora; no repetir la misma zona; solo si la mejor zona cambia de forma material y está a distancia razonable; modo silencio y horario de no molestar; nunca durante una oferta en pantalla.
3. Cada alerta dice qué hacer, a qué hora y dónde pararse, y de dónde sale el dato.
4. Conectar `EvidenceTrust` (aciertos y fallos por tipo de fuente) para que las fuentes que fallan pesen menos.

**Puerta 4:** en una semana de uso real, menos de 8 alertas por turno y al menos la mitad marcadas como útiles por el conductor (botón de un toque).

## 8. Fase 5: marca y release

1. **Paleta de marca (asfalto, ámbar y blanco).** `Theme.kt` es el único lugar a cambiar. **Ojo:** el ámbar de la marca no puede ser el ámbar de REVISAR. Definir tokens separados (marca vs. estado) y mantener verde/ámbar/rojo del veredicto exactamente como hoy, con contraste verificado. Es cosmético: va después de las fases 1 a 4.
2. Build de release firmado con minify y solo arm64 y armv7; techo de tamaño en el CI.
3. Reporte de fallos local y opcional, sin datos personales.
4. Banderas de función para activar o desactivar cada novedad sin otro APK.

## 9. Fase 6: validación en la calle y modo activo

- Protocolo de campo: 3 turnos completos con APK instalado, cada uno con planilla simple (hora, zona, oferta, decisión, resultado real).
- El predictor pasa de informativo a activo **solo** si su prueba de acierto sobre tu historial lo demuestra (ya implementado) y el conductor lo habilita.
- Revisión de umbrales (bajada de 25 %, tope de espera de 90 min, prior de pendiente 0,5) con datos reales.

## 10. Reglas de trabajo del agente

- Una PR por entregable, chica, con CI en verde; la intermitencia del emulador se maneja según el documento dedicado.
- Cada función nueva es pura y tiene tests; cada afirmación del PR tiene evidencia o dice **a verificar**.
- No cambiar la regla del veredicto, los textos de privacidad ni los tests de privacidad sin consultar.
- Lo que solo puede hacer el propietario (rotar claves, permisos del teléfono, capturas reales, pruebas en el auto) se lista aparte y no se da por hecho.
- Textos en español rioplatense, cortos y accionables.
- Al terminar cada PR: qué cambió, qué se probó, qué **no** se pudo probar.

## 11. Métricas y puertas (resumen)

| Métrica | Meta |
|---|---|
| Latencia de la tarjeta (p95) | menor a 1,5 s |
| Precisión de lectura por plataforma | 98 % en muestras reales; si no, `verified = false` |
| Coordenadas en cualquier salida | cero (test automatizado) |
| Comprensión de voz en marcha | 90 %, cero acciones sin confirmar |
| Alertas del radar | menos de 8 por turno, la mitad útiles |
| Predictor | z ≥ 1,64 en tu historial para pasar a activo |
| CI de `main` | 5 corridas verdes seguidas antes de cada release |
| Batería con turno activo | medida por hora; sin meta fija hasta tener la primera medición |

## 12. Qué revisa Claude después

Que ninguna fase se salte su puerta; que la economía siga mandando; que no haya coordenadas ni claves en ningún lado; que cada parser nuevo falle seguro; que la voz no guarde nada sin confirmación; que los colores de marca no se confundan con los de estado; y que cada métrica de la sección 11 tenga una medición real, no una estimación.
