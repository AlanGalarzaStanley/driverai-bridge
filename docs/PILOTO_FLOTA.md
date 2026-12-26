# Piloto con flota — candidata `release/piloto-2026-12-06`

## Build candidata (2026-12-06)
- **Descarga para conductores (sin cuenta de GitHub):** pre-release vigente [`piloto-2026-12-20`](https://github.com/AlanGalarzaStanley/driverai-bridge/releases/tag/piloto-2026-12-20), archivo `DriverAI-piloto-2026-12-20-v299.apk` (SHA-256 `f844e31f…b0c0`; misma firma, se instala encima de la anterior). La anterior `piloto-2026-12-06` queda como respaldo. Compartir el enlace solo con los conductores del piloto.
- **APK:** artefacto `driverai-debug-apk-<run>` de la última corrida verde de la [PR #17](https://github.com/AlanGalarzaStanley/driverai-bridge/pull/17). La descripción de la PR tiene el enlace, commit, número de corrida, tamaño y SHA-256 exactos (un documento no puede contener la huella del commit que lo incluye).
- **Versión:** `0.2.0-piloto-<sha7>`; versionCode = número de corrida de CI. Firma estable del piloto (huella en [`SIGNING.md`](SIGNING.md)): las próximas versiones se instalan encima sin perder datos.
- Cada APK trae `build-info.txt` con commit, corrida, versión, permisos y SHA-256; el job del emulador prueba ese mismo archivo (mismo SHA-256).
- **Estado:** candidata para piloto controlado. **No** es release de producción. Probada en CI y emulador; **no probada todavía en teléfono real ni en la calle.**
- Con firma debug, instalar una build futura firmada con la clave del piloto obliga a desinstalar: exportá antes la copia de seguridad (Más › Ajustes y umbrales › Copia de seguridad).

## Instalación en 5 líneas
1. Abrí el enlace del APK en el teléfono y descargalo (Android pide permitir "orígenes desconocidos").
2. Abrí DriverAI y seguí **Primeros pasos**: cargá tus mínimos.
3. Elegí **Lectura por captura** y aceptá el permiso de pantalla.
4. Tocá **Probá el lector**: tiene que aparecer la tarjeta sobre la oferta de prueba.
5. Salí a trabajar: DriverAI solo recomienda; vos aceptás o rechazás en la app de viajes.

## Antes de entregar a 5–10 conductores
- [ ] Kit de [`VALIDACION_FISICA.md`](VALIDACION_FISICA.md) completo en al menos 1 teléfono con Uber (y DiDi/Cabify/inDrive si se usan).
- [x] Firma estable activada ([`SIGNING.md`](SIGNING.md)), para actualizar sin perder datos.
- [ ] Consentimiento leído y aceptado por cada conductor (texto abajo).
- [ ] Canal de soporte definido.

## Soporte
- Un solo canal (grupo de WhatsApp del piloto o correo del responsable). Respuesta objetivo: mismo día.
- Ante "no aparece la tarjeta": pedir el **diagnóstico** (Más › Chequeo y permisos › Diagnóstico del lector › Compartir). Ya sale sin nombres, teléfonos, direcciones ni importes exactos de pasajeros; igual revisalo antes de enviar.
- Ante cierre de la app o batería: anotar modelo de teléfono, versión de Android y hora.

## Métricas del piloto (cómo se obtienen)
| Métrica | Fuente | Nota |
|---|---|---|
| Reconocimiento por campo (tarifa, km, min, recogida) | Diagnóstico del lector | % de lecturas con cada campo |
| Latencia p50 / p95 | Diagnóstico del lector (LatencyStats) | desde el primer evento hasta la tarjeta |
| % "Revisar" | Historial / resumen semanal | ofertas con datos faltantes |
| Correcciones manuales | Historial (ediciones) | indica lectura errónea |
| Duplicados | Diagnóstico + historial | debería ser 0 |
| Tiempo para registrar un cobro | Observación en la prueba física | objetivo < 10 s |
| Calidad del Radar | Ofertas observadas por zona/franja vs índice | informar siempre tamaño de muestra |
| Batería | Ajustes de Android › Batería, % de DriverAI por turno | |
| Fallos de la tarjeta flotante | Reporte del conductor + diagnóstico | |
| Retención | Conductores activos en semana 2 y 3 | |
| Utilidad percibida | Encuesta corta semanal (1–5) | |

Ningún número de esta tabla existe todavía: se miden durante el piloto.

---

## Build anterior (2026-12-01, superada)

- **APK:** [driverai-debug-apk-123](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46783273950/artifacts/15557364004) (artefacto de GitHub; requiere acceso al repositorio).
- **Versión:** `0.1.0-f870eed`, versionCode `123`, paquete `ar.driverai.bridge`, Android mínimo 8.0 (API 26).
- **SHA-256 del APK:** `8956e589a84a8046351d75c31eb36dd9e4fd5b61420aaeef5cec6e67a769849e`.
- **CI run 123, intento 2:** compilación, pruebas unitarias, lint, contrato backend y 17 pruebas instrumentadas en emulador pasaron. El primer intento tuvo un timeout aislado en una prueba de tarjeta compacta; el reintento pasó. La validación automatizada no sustituye una prueba de Uber en teléfono físico.
- **Mejora incluida:** Radar visual con mapa geográfico, zonas coloreadas según el índice relativo, selector temporal y eventos consultables. El índice no es demanda medida ni garantía de viajes; barrios aproximados y conexión requerida para cargar el mapa.
- **Estado:** candidato para piloto controlado, no release de producción. Firma estable del piloto desde la corrida posterior a 156; quien tenga una build anterior (firma debug) debe desinstalarla una vez, exportando antes la copia de seguridad.
- **Límite de despliegue:** empezar con 1–2 conductores, consentimiento informado y ofertas observadas; no ampliar a 5–10 hasta validar lectura real, falsos positivos, batería, permisos y carga del mapa. No compartir capturas con datos personales ni habilitar sincronización de diarios.
# Piloto con flota (hasta 50 autos)

**Objetivo:** probar DriverAI como MVP con conductores reales, medir si mejora el $/hora aceptado y juntar evidencia para calibrar el radar y la lectura multi-app. **Sin backend nuevo ni sincronización:** cada teléfono guarda sus datos y el conductor comparte un resumen semanal por decisión propia.

## Claves, permisos y distribución del piloto

- El copiloto con IA usa Groq desde el servidor (ver [`COPILOTO_IA.md`](COPILOTO_IA.md)); el conductor no carga ninguna clave. Si la IA no responde, contesta el copiloto local. Se apaga en Ajustes avanzados.
- La app tiene configurada la URL pública de las funciones existentes de Supabase. El cliente actual no usa una clave privada en el APK; la prueba de contrato confirma que los endpoints actuales responden sin autorización. Eso no equivale a una arquitectura privada para datos de flota: no enviar datos personales ni habilitar sincronización de diarios hasta diseñar autenticación, autorización, límites de uso y retención.
- No agregar nunca una clave de administrador/service-role, token secreto de proveedor o clave privada dentro del código, APK o Ajustes. Un secreto incluido en una app Android puede extraerse. Si se incorpora un LLM más adelante, la clave debe quedar en un backend protegido y la app debe llamar a ese backend con controles de acceso y cuotas.
- La lectura automática por Accesibilidad es opcional. Para empezar el piloto, usar OCR por captura si la configuración avanzada de Android resulta engorrosa. Confirmar en cada teléfono que el permiso de captura fue aceptado y que el botón flotante aparece.
- El APK de CI es de depuración y no tiene firma de producción. Compartir solo una build identificada y validada; instalar una versión firmada con otra clave puede exigir desinstalar la anterior y perder los datos locales.
- Antes de entregar a los 5–10 conductores, validar la build exacta, explicar el consentimiento del piloto y pedir que prueben primero una oferta real sin aceptarla automáticamente. Registrar fallos con capturas anonimizadas: ocultar nombre, teléfono, direcciones, mapa y cualquier dato de pasajero.

## Fases
| Fase | Autos | Duración | Qué se valida | Pasa a la siguiente si… |
|---|---|---|---|---|
| 0 · Interna | 1–2 (vos) | 3–5 días | Instalación, lectura de Uber (accesibilidad u OCR), tarjeta flotante, alertas de pico | La tarjeta aparece en ≥ 8 de cada 10 ofertas y no hay cierres de la app |
| 1 · Piloto chico | 5 | 2 semanas | Comprensión del semáforo, umbrales, Informe IA, resumen semanal | ≥ 4 de 5 conductores lo usan ≥ 3 turnos por semana |
| 2 · Ampliación | 15 | 2–3 semanas | Diferencias por app (DiDi, Cabify, inDrive), zonas, horarios | Adhesión ≥ 60 % y sin quejas de batería o privacidad sin resolver |
| 3 · Flota completa | 50 | continuo | Comparación entre conductores, ahorro en mantenimiento | Decisión de pagar backend de flota con consentimiento |

## Checklist de instalación por conductor (10 minutos)
1. Instalar el APK (ver [`BUILD_AND_INSTALL.md`](BUILD_AND_INSTALL.md)). Android pide permitir "orígenes desconocidos".
2. Abrir DriverAI. En **Primeros pasos**:
   - **Tus mínimos**: precio del litro/m³, consumo cada 100 km y $/hora deseado. La app sugiere el mínimo $/km (3 × costo de combustible por km, redondeado).
   - **Lectura**: empezar por Lectura por captura (OCR), que requiere consentimiento de captura por sesión. La lectura automática por Accesibilidad es opcional/avanzada; si se activa en Android 13+, puede ser necesario permitir la configuración restringida.
   - **Datos con IA**: probar una vez el flujo de "Actualizar con IA".
3. **Más › Ajustes › Opciones avanzadas › Flota**: nombre de la flota, alias del conductor (sin nombre real) y alias del auto (por ejemplo, la patente parcial "AB-12").
4. Conceder permiso de notificaciones para las alertas de pico.
5. Hacer una oferta de prueba con **Inicio › Probar una oferta a mano**.

## Consentimiento (texto sugerido)
> "Vas a usar DriverAI en modo piloto. La app lee las ofertas que aparecen en tu pantalla solo para recomendarte; **no acepta ni rechaza nada** y no envía capturas, nombres, teléfonos ni direcciones. Tus datos quedan en tu teléfono. Si le preguntás algo al Copiloto, se envía tu pregunta con un resumen (zona, última oferta, lo que anotaste hoy y el Radar) a un servidor con IA; podés apagarlo en Ajustes. Una vez por semana te pedimos que compartas el resumen desde Informes; podés revisar el texto antes de enviarlo y dejar de participar cuando quieras."

## Resumen semanal (sin servidor)
- En **Más › Informes › Resumen para tu flota**, el conductor toca **Compartir** (semana actual o "Semana pasada") y lo envía por WhatsApp o correo al responsable.
- El mensaje incluye: ofertas vistas, aceptadas, adhesión a la recomendación, $/km y $/h de las aceptadas, ingresos de billetera, km recorridos, cómo se leyó cada oferta (automática/OCR/manual) y mantenimiento próximo (500 km o 7 días).
- Al final trae una **fila CSV** con encabezado fijo. Pegá las filas en una Google Sheet (Datos › Dividir texto en columnas) para comparar conductores y semanas. Las celdas están protegidas contra fórmulas.

## KPIs del piloto
| KPI | Cómo se mide | Meta orientativa |
|---|---|---|
| Adhesión | % de ofertas aceptadas que DriverAI marcó CONVIENE | ≥ 60 % |
| $/h aceptado | Del resumen semanal, contra la semana 0 sin la app | +10 % |
| Lectura automática | % de ofertas leídas sin OCR ni carga manual | ≥ 80 % en Uber |
| Uso del radar | Conductores que cargaron un Informe IA en la semana | ≥ 50 % |
| Retención | Conductores activos en la semana 3 | ≥ 70 % |

## Bucle de mejora
1. Recolectar **capturas anonimizadas** (nombre, teléfono, direcciones y mapa tapados) de ofertas de DiDi, Cabify, inDrive y Bolt donde la tarjeta no apareció. Con eso se ajusta el parser y se agregan pruebas.
2. Comparar el pico previsto por el radar con las ofertas observadas en el historial de cada conductor.
3. Reunión de 15 minutos por semana con 2–3 conductores: qué alerta sirvió, qué sobró y qué pantalla no se entendió.

## Lo que NO hace el piloto
- No hay panel de flota en tiempo real ni envío automático de datos. Eso requiere un diseño de consentimiento, autenticación y aislamiento por flota (ver [`FLEET_AND_REALTIME_STRATEGY.md`](FLEET_AND_REALTIME_STRATEGY.md)).
- No automatiza toques ni acepta viajes.
