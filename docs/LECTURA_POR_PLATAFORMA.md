# Lectura de ofertas por plataforma

**Fecha:** 2026-12-30  
**Estado:** abstracción lista. Uber sigue siendo la única plataforma `verified = true`. DiDi, Cabify, inDrive y Bolt siguen en beta, sin muestras reales.

DriverAI **solo lee**. El servicio de accesibilidad no declara `canPerformGestures` y el código no llama a `performAction`. El conductor acepta o rechaza en la app de viajes.

## Cómo está armado hoy

1. `DriverAccessibilityService` escucha solo los paquetes de `RidePlatform.READABLE`. En Ajustes cada app se puede apagar. En runtime, `packageNames` se recalcula con esas mismas apps (y el simulador en debug).
2. El XML `accessibility_service_config.xml` declara los mismos paquetes. El aviso destacado (`DISCLOSURE_ACCESSIBILITY`) y `a11y_description` nombran Uber Driver, DiDi Conductor, Cabify Driver, inDrive y Bolt Driver.
3. `OfferPipeline` resuelve la app por paquete (accesibilidad) o por texto (OCR) y pide el parseo a `OfferParsers`.
4. DiDi, Cabify e inDrive tienen parser propio en beta, con fixtures **NO VALIDADAS**. Bolt sigue en el parser genérico. inDrive evalúa el precio del pasajero y no toca las contraofertas.
5. La tarjeta flotante ya indica la app (`Leída de Uber · vos decidís en la app`). Ahora muestra la misma procedencia.

## Paquetes verificados en Google Play (2026-12-30)

| App | Paquete | Fuente |
|---|---|---|
| Uber Driver | `com.ubercab.driver` | ficha ya usada por el lector verificado |
| DiDi Conductor | `com.didiglobal.driver` | [Play](https://play.google.com/store/apps/details?id=com.didiglobal.driver) |
| Cabify Driver | `com.cabify.driver` | [Play](https://play.google.com/store/apps/details?id=com.cabify.driver) |
| inDrive | `sinet.startup.inDriver` | [Play](https://play.google.com/store/apps/details?id=sinet.startup.inDriver) |
| Bolt Driver | `ee.mtakso.driver` | ficha pública ya declarada; fuera de este frente |

`<queries>` del manifest ahora lista los mismos paquetes, para visibilidad en Android 11+.

## Puntos «a verificar» (investigación 2026-12-28)

| Punto | Qué se pudo comprobar | Qué sigue abierto |
|---|---|---|
| Nueva pantalla de oferta de Uber | La página oficial [uber.com/ar/es/drive/offer-card](https://www.uber.com/ar/es/drive/offer-card) sigue ofreciendo un diseño nuevo en prueba y permite volver al anterior. | **A verificar** en un teléfono cuál diseño está activo y si el árbol de accesibilidad cambió. |
| Ventana de 15 s en DiDi | La ayuda de [DiDi México](https://web.didiglobal.com/mx/centro-de-ayuda/como-acepto-un-viaje/) confirma 15 segundos y el botón «aceptar» abajo. | **A verificar** para Argentina: el centro de ayuda AR no publica ese plazo. |
| Negociación DiDi | [DiDi Poné Tu Precio](https://web.didiglobal.com/ar/pasajero/didi-pone-tu-precio) existe en Argentina para pasajeros. | **A verificar** cómo lo ve el conductor (¿tarjeta fija o contraoferta?). |
| Mapa de dinámica DiDi | Un tutorial público de DiDi Conductor en Argentina describe un multiplicador tipo `1.2x` en la alerta. | **A verificar** con dump real; no se usa para marcar `verified`. |
| Etiqueta «Viaje largo» de Uber | La ayuda AR [cómo realizar viajes](https://www.uber.com/ar/es/drive/basics/how-to-take-trips/) confirma «Viaje largo» y la duración abajo. | El lector actual no extrae esa etiqueta. **A verificar** en pantalla real. |
| Pantalla Cabify | Ayuda: botón [«Aceptar Viaje»](https://cabifydriver.zendesk.com/hc/es/articles/115005528129). Blog 2019: pago efectivo/app/tarjeta y suplemento de alta demanda. | Textos exactos de tarifa, km y min: **a verificar**. |
| inDrive | Flujo oficial: aceptar o contraofertar; el precio lo propone el pasajero. Prensa 2022: contraofertas +10/+20/+30 %. | Textos actuales en Argentina: **a verificar**. |

Nada de esto es una muestra de accesibilidad. No se usa para poner `verified = true`.

## Guía para juntar muestras reales

Ver [CAPTURAR_MUESTRAS_OFERTAS.md](CAPTURAR_MUESTRAS_OFERTAS.md).
