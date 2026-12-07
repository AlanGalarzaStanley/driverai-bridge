# Copiloto con IA (P3) — estado y activación

**Estado:** implementado el cliente Android (detrás de la opción “Usar IA en el servidor”, apagada por defecto) y el código de la función `supabase/functions/driverai-copiloto`. **No está desplegada ni probada contra un modelo real.** Las pruebas (`RemoteCopilotTest`) usan un servidor de prueba local, no un modelo.

Con la opción apagada, o si la función no responde, contesta el copiloto local por reglas (como hasta ahora).

## Qué se envía
Pregunta (máx. 300 caracteres), zona actual elegida, tarifa/km de la última oferta y su veredicto, ingresos y gastos anotados hoy, objetivo diario, 3 primeras zonas del Radar y la respuesta local. Nunca capturas, texto de pantalla, datos de pasajeros ni ubicación GPS.

## Contrato de respuesta
`{ok, proveedor, modelo, respuesta:{observados[], calculos[], inferencias[], recomendacion, confianza: alta|media|baja, fuentes[]}}`. Si falta la recomendación o la confianza es otra, la app la descarta y usa la local.

## Activación en 5 pasos (propietario)
1. Instalá la CLI de Supabase y ejecutá `supabase login` y `supabase link --project-ref bzjvfexqqxeccmbxwipe`.
2. Cargá los secretos en el servidor (no en el repo ni en el chat): `supabase secrets set COPILOTO_PROVIDER=openai COPILOTO_MODEL=<modelo> COPILOTO_API_KEY=<tu clave>` (o `anthropic`).
3. Desplegá: `supabase functions deploy driverai-copiloto --no-verify-jwt` (igual que las otras funciones públicas; evaluá limitar uso por costo).
4. Probá: `curl -X POST https://bzjvfexqqxeccmbxwipe.supabase.co/functions/v1/driverai-copiloto -H 'Content-Type: application/json' -d '{"pregunta":"¿dónde espero?"}'` debe devolver `ok:true` con `recomendacion`.
5. En la app: Más › Ajustes y umbrales › Ajustes avanzados › Copiloto con IA › encender. Preguntá algo en Copiloto y verificá que la respuesta diga “(confianza …)”.

## Riesgos
- Costo por uso y abuso: la función es pública; agregar límite por IP/día antes de abrirla a la flota.
- El modelo puede equivocarse: la app muestra “Supuestos” separados y siempre cierra con “vos decidís”.
