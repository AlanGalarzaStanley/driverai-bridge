# Factor de demanda en la tarjeta (2026-12-26)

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

## Qué se validó y qué no

Validado con **simulaciones** (no con datos reales de la calle):

- Sin diferencias reales entre zonas/horas, el freno se activó en 0–0,5 % de 200 simulaciones (n = 60, 150, 400 ventanas).
- Con diferencias reales entre zonas, el freno se activó en ~33 % con 60 ventanas, ~77 % con 150 y 100 % con 400.
- El calibrador del índice del radar recupera la pendiente verdadera (error medio 0,08 con 400 ventanas) y, con pocos datos, se queda en el prior en vez de inventar.
- Se corrigió un defecto del primer diseño (una zona caliente salía con más espera que una muerta por evidencia demasiado escasa por celda) pasando a la jerarquía de tres niveles.

No validado: que el modelo acierte en tu calle real. Por eso el modo activo exige demostrarlo con tu historial antes de pesar.

## Sesgos y límites conocidos

- Las esperas que terminaron sin oferta (te fuiste) no quedan registradas: la tasa tiende a ser algo optimista.
- La zona de cada oferta es la que elegiste a mano (no GPS); si no la actualizás, la evidencia se atribuye mal.
- «Buena» = CONVIENE o tomada: depende de tus mínimos configurados; si los cambiás, el historial viejo se interpreta con los mínimos viejos.
- Hace falta un mínimo de 3 horas disponibles registradas; sin eso no hay factor.
- El multiplicador del radar usa hoy un prior declarado (pendiente 0,5), no uno aprendido.

## Pendiente (en orden)

1. **Guardar el índice del radar al momento de cada oferta** (campo opcional nuevo en `HistoryEntry`) para que `IndexCalibrator` aprenda la pendiente real con tus datos. El calibrador ya está implementado y probado; falta alimentarlo.
2. **Conectar `EvidenceTrust`** (confianza por tipo de fuente, aciertos y fallos como Beta) a `AiReport`/radar: hoy está implementado y probado, pero no conectado.
3. **Zona automática**: al completar un viaje aceptado, pasar la zona actual a la zona de destino.
4. **Marcador de acierto visible** en Diagnóstico: ventanas evaluadas, z y si el modo activo está habilitado.
5. Revisar el umbral de bajada (−25 %) y el tope de espera con datos reales de la calle.
