## Build candidata para piloto (2026-12-01)

- **APK:** [driverai-debug-apk-123](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/46783273950/artifacts/15557364004) (artefacto de GitHub; requiere acceso al repositorio).
- **Versión:** `0.1.0-f870eed`, versionCode `123`, paquete `ar.driverai.bridge`, Android mínimo 8.0 (API 26).
- **SHA-256 del APK:** `8956e589a84a8046351d75c31eb36dd9e4fd5b61420aaeef5cec6e67a769849e`.
- **CI run 123, intento 2:** compilación, pruebas unitarias, lint, contrato backend y 17 pruebas instrumentadas en emulador pasaron. El primer intento tuvo un timeout aislado en una prueba de tarjeta compacta; el reintento pasó. La validación automatizada no sustituye una prueba de Uber en teléfono físico.
- **Mejora incluida:** Radar visual con mapa geográfico, zonas coloreadas según el índice relativo, selector temporal y eventos consultables. El índice no es demanda medida ni garantía de viajes; barrios aproximados y conexión requerida para cargar el mapa.
- **Estado:** candidato para piloto controlado, no release de producción. Firma debug; una build firmada con otra clave puede requerir desinstalar la anterior y perder los datos locales.
- **Límite de despliegue:** empezar con 1–2 conductores, consentimiento informado y ofertas observadas; no ampliar a 5–10 hasta validar lectura real, falsos positivos, batería, permisos y carga del mapa. No compartir capturas con datos personales ni habilitar sincronización de diarios.
# Piloto con flota (hasta 50 autos)

**Objetivo:** probar DriverAI como MVP con conductores reales, medir si mejora el $/hora aceptado y juntar evidencia para calibrar el radar y la lectura multi-app. **Sin backend nuevo ni sincronización:** cada teléfono guarda sus datos y el conductor comparte un resumen semanal por decisión propia.

## Claves, permisos y distribución del piloto

- Para el motor económico local, el OCR local y el flujo actual de Radar con informe externo copiado/pegado **no hace falta cargar una API key de Groq, OpenAI ni otra IA**. El copiloto conversacional actual responde con reglas locales; todavía no invoca un LLM.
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
> "Vas a usar DriverAI en modo piloto. La app lee las ofertas que aparecen en tu pantalla solo para recomendarte; **no acepta ni rechaza nada** y no envía capturas, nombres, teléfonos ni direcciones. Tus datos quedan en tu teléfono. Una vez por semana te pedimos que compartas el resumen desde Informes; podés revisar el texto antes de enviarlo y dejar de participar cuando quieras."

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
