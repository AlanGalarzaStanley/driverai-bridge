# Factor de demanda en la tarjeta (2026-12-26, actualizado 2026-12-27)

Objetivo: que la demanda del destino deje de ser una línea suelta y pase a ser un número en la misma unidad que el resto de la tarjeta (pesos por hora), con rango, con confianza y con una regla explícita de cuándo puede pesar en el veredicto.

Se apoya en lo que ya existe y no lo reemplaza: radar y índice relativo (`DEMANDA_PREDICTIVA_FUSION.md`), informe de IA externa validado (`DEMANDA_PREDICTIVA_IA_EXTERNA.md`), pulso observado y aprendizaje por zona (`ShiftCopilot`). El código está en `app/src/main/java/ar/driverai/bridge/predict/`.

## Idea central

Lo que la demanda cambia en tu bolsillo es **cuánto esperás después de dejar al pasajero**. Entonces el factor es:

- espera esperada al llegar al destino (minutos, con rango 10 %–90 %),
- pesos por hora **con** esa espera: `tarifa / ((minutos del viaje + espera) / 60)`,
- comparado con la misma cuenta usando tu espera típica: `delta %`.

Ejemplo de tarjeta: `Espera al llegar a Palermo: ~22 min (13–33), tu típica ~36 · $6296/h con espera (+25%) · informativo: falta probar que acierta con tus datos`.

## Modelo (jerárquico Gamma–Poisson)

λ = ofertas que CONVIENEN (o que tomaste) por hora disponible, con hora disponible = tiempo entre ofertas sin viaje aceptado.

1. Global: prior débil (1 por hora, peso 1 h) + todo tu historial.
2. Zona: tasa global actualizada con todo lo visto en esa zona (peso del prior: 3 h).
3. Zona × franja (tipo de día × hora, ±1 h): prior = tasa de la zona × multiplicador del radar, actualizado con la evidencia de la celda (peso del prior: 2 h).

La espera esperada integra la incertidumbre de λ (predictiva de Lomax): `60·beta/(alpha−1)` minutos, tope 90. Con poca evidencia la espera es larga y el rango ancho: el modelo no se hace el seguro.

## Cuándo puede pesar en el veredicto

Dos modos:

- **Informativo** (por defecto): se muestra el número y no cambia nada.
- **Activo**: solo si el predictor **demostró acertar fuera de muestra con tus propios datos** (prueba hacia adelante sobre tu historial, ganancia de log-verosimilitud sobre tu tasa global, al menos 30 ventanas y z ≥ 1,64) **y** la confianza del factor es ≥ 0,5.

En modo activo la regla es deliberadamente conservadora: puede **bajar** un CONVIENE a REVISAR si el destino rinde al menos 25 % menos por hora que con tu espera típica. Nunca sube un veredicto ni toca un NO CONVIENE: la economía de la oferta sigue mandando.

El historial guarda siempre el veredicto económico original (`EvalRecord.baseEvaluation`), para que el factor no contamine su propio aprendizaje.

## Calibración del índice del radar (conectada el 2026-12-27)

El índice del radar es relativo (0–100), no una tasa. Para convertirlo en minutos, cada oferta nueva guarda en el historial el índice que el radar daba para tu zona de origen en ese momento (`HistoryEntry.radarIndex`, opcional: los registros viejos no lo tienen). `IndexCalibrator` ajusta una regresión de Poisson con exposición, `log λ = a + pendiente · (índice − 50)/50`, con ridge hacia un prior de 0,5. Hasta juntar 20 ventanas y 8 horas con índice guardado se usa ese prior, que es un supuesto y no una medición.

Simulaciones (40 conductores simulados, relación verdadera 0,9): con 150 ofertas la pendiente aprendida promedia 0,75; con 300, 0,79; con 700, 0,81. Se queda algo por debajo de la verdadera por el prior y por los huecos censurados. Si no hay relación real entre índice y ofertas (pendiente 0), aprende ~0,04 (máximo 0,21): no inventa un efecto que no existe.

Caveat: el radar incluye un patrón personal calculado con tu propio historial de ganancias por hora, así que el índice no es totalmente independiente de lo que se intenta predecir. Con la ganancia por hora, no con la cantidad de ofertas, la fuga debería ser chica, pero no está medida.

## Qué se validó y qué no

Validado con **simulaciones** (no con datos reales de la calle):

- Sin diferencias reales entre zonas/horas, el freno se activó en 0–0,5 % de 200 simulaciones (n = 60, 150, 400 ventanas).
- Con diferencias reales entre zonas, el freno se activó en ~33 % con 60 ventanas, ~77 % con 150 y 100 % con 400.
- Se corrigió un defecto del primer diseño (una zona caliente salía con más espera que una muerta por evidencia demasiado escasa por celda) pasando a la jerarquía de tres niveles.
- Se corrigió un sesgo de la exposición: los huecos de 45 a 90 min ya no se descartan sino que cuentan 45 min de espera sin oferta (dato censurado); los de más de 90 min se descartan.

No validado: que el modelo acierte en tu calle real. Por eso el modo activo exige demostrarlo con tu historial antes de pesar.

## Sesgos y límites conocidos

- Las esperas que terminaron sin oferta (te fuiste) no quedan registradas: la tasa tiende a ser algo optimista.
- Un hueco largo censurado puede incluir un descanso tuyo (entre 45 y 90 min), lo que sesga la tasa algo hacia abajo.
- La zona de cada oferta es la que elegiste a mano (no GPS); si no la actualizás, la evidencia se atribuye mal.
- «Buena» = CONVIENE o tomada: depende de tus mínimos configurados; si los cambiás, el historial viejo se interpreta con los mínimos viejos.
- Hace falta un mínimo de 3 horas disponibles registradas; sin eso no hay factor.
- Hasta que se junten ofertas con índice guardado, el multiplicador del radar usa el prior declarado (pendiente 0,5).

## Pendiente (en orden)

1. **Conectar `EvidenceTrust`** (confianza por tipo de fuente, aciertos y fallos como Beta) a `AiReport`/radar: está implementado y probado, pero no conectado.
2. **Zona automática**: al completar un viaje aceptado, pasar la zona actual a la zona de destino.
3. **Marcador de acierto visible** en Diagnóstico: ventanas evaluadas, z, pendiente aprendida y si el modo activo está habilitado.
4. Revisar el umbral de bajada (−25 %) y el tope de espera con datos reales de la calle.
