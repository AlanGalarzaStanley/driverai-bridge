# Kit de validación física del lector (≈ 2 minutos por app)

Este kit es la **única** forma de pasar una app de “probado en emulador” a “probado en teléfono real”.
Las pruebas de CI usan el simulador interno de Driver AI: **no prueban Uber, DiDi, Cabify ni inDrive reales**.
Mientras no haya hojas de resultado completas, ninguna app se declara validada.

## Antes de empezar (una vez por teléfono, 3 min)
1. Instalar el APK identificado (nombre y SHA-256 en el resumen de la corrida de CI).
2. En Driver AI: **Inicio › Primeros pasos** → cargar mínimos y elegir lectura (captura/OCR o automática).
3. Paso **Probá el lector** con la oferta de prueba: debe aparecer la tarjeta. Si no aparece, no seguir: exportar el diagnóstico (abajo).
4. Anotar: modelo del teléfono, versión de Android, versión de la app de viajes (Ajustes › Apps), modo de lectura.

## Prueba por app (≈ 2 min, con la app de viajes en línea y SIN aceptar nada por Driver AI)
| Paso | Qué hacer | Qué anotar |
|---|---|---|
| 1 | Esperar o provocar una oferta real. | Hora (HH:mm). |
| 2 | Mirar si aparece la tarjeta de Driver AI. | Sí / No / Tardó (segundos aprox.). |
| 3 | Comparar los números de la tarjeta con los de la oferta. | Precio ✔/✘, km recogida ✔/✘, min recogida ✔/✘, km viaje ✔/✘, min viaje ✔/✘. |
| 4 | Si la tarjeta dice **Revisar**: ¿faltaba de verdad algún dato en pantalla? | Revisar correcto / Revisar de más. |
| 5 | Dejar que la oferta desaparezca (aceptarla o rechazarla **vos, en la app de viajes**). | ¿La tarjeta se ocultó? ¿Apareció dos veces? |
| 6 | Abrir pantallas que **no** son ofertas: Ganancias, Historial/Actividad, Mapa. | ¿Apareció alguna tarjeta falsa? |
| 7 | **Más › Chequeo y permisos › Diagnóstico del lector › Compartir**. | Adjuntar el texto. |

Repetir 3 ofertas por app si es posible (mínimo 1). Driver AI nunca toca la app de viajes: aceptar o rechazar lo hace siempre el conductor.

## Qué contiene el diagnóstico exportado (y qué no)
- Sí: app y versión de Driver AI, permisos (accesibilidad, superposición, captura), latencia p50/p95, motivo de cada lectura
  (oferta / incompleta / no es oferta), regla del parser, campos encontrados y faltantes, si se usó OCR y por qué,
  duplicados suprimidos, errores.
- No: capturas, texto de pantalla, direcciones, nombres, teléfonos ni ubicación.

## Hoja de resultado (copiar una por app y teléfono)
```
App: Uber | DiDi | Cabify | inDrive      Versión app: ____     Teléfono/Android: ____
Modo de lectura: automática | captura    APK SHA-256 (8 primeros): ____   Fecha: ____
Oferta 1: tarjeta Sí/No · tiempo __ s · precio ✔/✘ · rec km ✔/✘ · rec min ✔/✘ · viaje km ✔/✘ · viaje min ✔/✘ · Revisar correcto/de más · se ocultó Sí/No · duplicada Sí/No
Oferta 2: ...
Oferta 3: ...
Pantallas que no son ofertas (Ganancias/Historial/Mapa): tarjeta falsa Sí/No
Diagnóstico adjunto: Sí/No
```

## Criterio para marcar “probado en teléfono real”
- Al menos 3 ofertas reales de esa app en al menos 1 teléfono, con hoja completa y diagnóstico adjunto.
- Tarjeta en ≥ 2 de 3 ofertas, precio correcto en todas las que mostró tarjeta, 0 tarjetas falsas en pantallas que no son ofertas.
- Si falla, se registra igual: el resultado negativo también es evidencia y guía la corrección del parser.

## Registro
Guardar cada hoja en `docs/evidencia-fisica/AAAA-MM-DD-<app>-<telefono>.md` (sin capturas con datos personales).
Actualizar la tabla de estado por capacidad en `docs/AGENT_HANDOFF.md` solo con hojas existentes.

## Voz y manos libres — pasos nuevos (2026-12-30)
Nada de esto está probado en teléfono ni en la calle. Anotar OK / falla / no probado.
1. Con música y GPS andando, pedir por voz «¿conviene?»: la música baja un momento y vuelve. En una llamada, DriverAI no habla.
2. En Diagnóstico, anotar idioma y nombre de la voz. ¿Suena rioplatense?
3. Con datos móviles malos o avión, preguntar: tiene que contestar al toque con la respuesta local.
4. Dictar sin red si el teléfono tiene reconocimiento offline.
5. Iniciar turno: tiene que aparecer la notificación con Preguntar. Usarla sin abrir el chat. Probar también «Preguntar por voz» en Ahora.
6. Decir «la tomé» y «cobré 5400»: no tiene que marcar el viaje ni anotar el cobro.
7. En Ahora, la pregunta del veredicto hablado: dejarlo apagado o encenderlo a propósito. El default sigue apagado.


## PR #31 — pasos nuevos (2026-12-17)
1. Oferta real con el lector activo: la tarjeta compacta debe mostrar veredicto, motivo y bruto/hora y bruto/km; con límite de recogida configurado, también «Recogida». Anotar si se entiende en menos de 2 segundos.
2. Tocar «La acepté»: debe aparecer «Aceptada · estimación» con **Deshacer**. Tocar Deshacer y verificar en Billetera que la estimación desapareció y que no se creó ningún ingreso.
3. Importar una captura (anonimizada) de un resumen semanal: revisar importe y fechas; si ya había cobros de esa plataforma en la semana, debe verse el aviso de conciliación y el acumulado semanal no debe duplicarlos.
4. Repetir la importación con otra captura del mismo resumen: debe avisar que ya estaba importado.
Registrar resultado real por paso (OK / falla / no probado); no completar con supuestos.

## Copiloto de turno — pasos nuevos (2026-12-17)

1. Abrir la pestaña **Turno**, elegir la zona real en "Estoy en" y anotar la acción mostrada (QUEDATE / MOVETE / PREPARATE / sin señal fuerte) con hora.
2. Si dice MOVETE o PREPARATE, anotar destino, minutos estimados y hora de salida sugerida; comparar con el tiempo real del traslado en la app de mapas (sin seguir la sugerencia si no conviene).
3. Durante 2 h, cada 30 min, anotar si la acción cambió y si el cambio tenía motivo visible.
4. Criterio: la recomendación nunca afirma viajes ni ganancias; los tiempos estimados quedan dentro de ±50 % del real en al menos 3 de 4 traslados.
5. Pulso: con la lectura activa, anotar si "Observado: N ofertas" coincide con lo que viste en la app de viajes en esos 30 min.
6. Al final del turno, compartir la Bitácora del piloto (CSV) junto con la hoja de resultado.

## Dinámica y calificación — pasos nuevos (2026-12-17)
1. Con una oferta de Uber que muestre «4,92 (N)», la tarjeta debe mostrar "Calificación del pasajero: 4,92/5". Anotar si alguna vez tomó la calificación del conductor.
2. Con una oferta con «+X ARS incluido», la tarjeta debe decir "Incluye +$ X…" y la tarifa no debe cambiar.
3. Con la pantalla del mapa mostrando dinámica, en Turno debe aparecer "Observado: Uber marca dinámica de hasta +$X…" en menos de 1 min. Anotar si no aparece (el lector no ve las etiquetas) y repetir en modo captura/OCR.
4. Repetir 1-3 en DiDi y Cabify y mandar capturas anonimizadas para calibrar.

