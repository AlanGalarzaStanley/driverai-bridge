# Cómo capturar muestras reales de ofertas (DiDi, Cabify, inDrive, Uber)

DriverAI **no acepta ni rechaza** viajes. Esta guía es para que el propietario junte texto anonimizado y se calibren los parsers. Las fixtures sintéticas del repo **no** reemplazan estas muestras.

## Qué hace falta por app

Por cada app (DiDi Conductor, Cabify Driver, inDrive, y Uber si aparece el diseño nuevo):

1. **3 a 5 ofertas reales** con la tarjeta de solicitud visible.
2. **2 pantallas que no son oferta:** mapa / en línea, ganancias o historial.
3. En inDrive: **1 pedido con botones de contraoferta** y, si aparece, **1 lista de pedidos**.
4. En DiDi: si ves «Poné tu precio» o contraoferta, **1 muestra de esa pantalla**.
5. Anotar versión de Android, versión de la app de viajes y si la lectura fue accesibilidad u OCR.

No hace falta aceptar el viaje. Dejá pasar o rechazá **vos, en la app de viajes**.

## Qué ocultar siempre

Antes de compartir, tapá o recortá:

- nombre, foto, teléfono o patente
- dirección exacta, calle o número
- mapa con ubicación precisa
- cualquier identificador de viaje o de usuario

Dejá visibles: tarifa, km, minutos, método de pago si está, botones («Aceptar», «Aceptar Viaje», contraofertas) y el nombre del producto (DiDi Express, Cabify Lite, etc.).

## Opción A — dump de accesibilidad (preferida)

Con DriverAI instalado y la lectura automática activa:

1. Abrí la app de viajes y esperá una oferta. **No toques DriverAI.**
2. En DriverAI: **Más › Diagnóstico**. Activá el diagnóstico, volvé a la oferta y copiá el diagnóstico. Ese texto ya sale recortado: no incluye direcciones ni nombres.
3. Si el diagnóstico dice que faltan campos, anotá qué veías vos en pantalla (tarifa, recogida, viaje, pago) sin copiar direcciones.
4. Exportá también **Más › Chequeo › Compartir** si está disponible.

El diagnóstico **no** guarda el texto crudo. Sirve para saber si el parser entendió. Para calibrar reglas nuevas hace falta además la opción B o C.

## Opción B — captura de pantalla anonimizada

1. Con la oferta en pantalla, sacá captura.
2. En el editor del teléfono, tapá direcciones, nombres y el mapa.
3. Mandá la imagen junto con la hoja de [VALIDACION_FISICA.md](VALIDACION_FISICA.md).

Si la app usa `FLAG_SECURE`, la captura sale negra. En ese caso usá la opción C.

## Opción C — Accessibility Scanner o `uiautomator dump`

En una PC con el teléfono en depuración USB (solo si el propietario lo autoriza):

```bash
adb shell uiautomator dump /sdcard/window_dump.xml
adb pull /sdcard/window_dump.xml
```

Después, en el XML, **borrá** `text` y `content-desc` que tengan direcciones, nombres o teléfonos. Conservá nodos con importes, km, min, botones y método de pago.

También sirve [Accessibility Scanner](https://play.google.com/store/apps/details?id=com.google.android.apps.accessibility.auditor) para ver qué texto expone cada nodo.

## Opción D — OCR de respaldo

Si la accesibilidad no ve la tarjeta:

1. En DriverAI, autorizá captura y tocá **Leer oferta**.
2. Anotá si la tarjeta de DriverAI apareció y si los números coinciden.
3. Mandá captura anonimizada (opción B). El OCR corre en el teléfono; no se envía la imagen.

## Hoja mínima por muestra

```
App: DiDi | Cabify | inDrive | Uber (diseño nuevo/viejo)
Versión app: ____  Android: ____  Fecha: ____
Tipo: oferta | lista de pedidos | contraoferta | ganancias | mapa
Lectura DriverAI: tarjeta Sí/No · tarifa ✔/✘ · rec km ✔/✘ · rec min ✔/✘ · viaje km ✔/✘ · viaje min ✔/✘
Pago visible: efectivo | tarjeta | app | no se ve
inDrive: precio pasajero ____ · contraofertas visibles ____
Archivo: dump / captura / diagnóstico
Datos personales ocultos: Sí
```

Cuando haya 3 ofertas reales bien leídas y 0 falsos positivos en ganancias/mapa, esa plataforma puede pasar a `verified = true`. Hasta entonces queda **beta**.
