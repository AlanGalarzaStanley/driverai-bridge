# Copiloto con IA — estado y operación

**Estado (2026-12-06):** desplegado en Supabase (`driverai-copiloto`, proyecto `bzjvfexqqxeccmbxwipe`) y probado contra el modelo real **Groq `openai/gpt-oss-120b`** con consultas HTTP reales y con la prueba de contrato en vivo `LiveBackendContractTest.copilotoReal_cumpleContrato` (CI, job "Contrato con backend real"). **Activado por defecto en la app**, con respaldo local: si la IA no responde, contesta el copiloto por reglas. No probado todavía en un teléfono real ni en campo.

Nivel por capacidad: 2 (probado en CI contra el servidor real; la pantalla se prueba en emulador con la IA apagada para no depender de la red).

## Cómo funciona
App → `POST {BACKEND_BASE_URL}/driverai-copiloto` → la función lee `GROQ_API_KEY` de `system_config` (tabla con RLS y sin políticas: no la lee la clave pública) → Groq. La app no tiene ninguna clave.

Proveedor intercambiable sin tocar la app, con secretos de la función: `COPILOTO_PROVIDER` (`groq` | `openai`), `COPILOTO_MODEL`, `COPILOTO_API_KEY` (si existe, tiene prioridad sobre `system_config`).

## Qué se envía
Pregunta (máx. 300 caracteres), zona elegida, tarifa/km y veredicto de la última oferta, ingresos y gastos anotados hoy, objetivo diario, 3 primeras zonas del Radar y la respuesta local. Cabecera `X-DriverAI-Install`: un UUID aleatorio de la instalación, solo para el límite de uso (el servidor guarda un hash). Nunca capturas, texto de pantalla, datos de pasajeros, nombre, teléfono ni GPS.

## Contrato de respuesta (v1)
`{ok, proveedor, modelo, respuesta:{observados[], calculos[], inferencias[], recomendacion, confianza: alta|media|baja, fuentes[]}}`. La función valida el formato antes de responder; la app vuelve a validar y si falla usa la respuesta local. La app siempre cierra con "Driver AI recomienda; vos decidís".

## Límites de uso (costo)
Tabla `driverai_copiloto_uso` + función `driverai_copiloto_contar` (solo `service_role`). Por defecto 80 consultas por día por instalación y 1500 por día en total (variables `COPILOTO_LIMITE_CLIENTE`, `COPILOTO_LIMITE_TOTAL`). Al superarlo responde `ok:false` y la app usa el copiloto local.

## Pruebas reales registradas (2026-12-06, 22:5x ART)
Cuatro consultas por `curl` (Palermo vs. Recoleta, "cómo voy hoy" dos veces, oferta de $5.200 por 9,5 km): las cuatro `ok:true`, confianza "media", entre 1,3 y 2,1 s. La primera versión respondía "alta demanda" con confianza alta sobre el Radar; se corrigió el prompt (el índice es relativo) y se volvió a probar. Una consulta inicial falló al proveedor (motivo no registrado); se agregó un reintento sin modo JSON estricto y registro del error en los logs del servidor.

## Riesgos conocidos
- El modelo puede equivocarse o redondear: los datos y supuestos se muestran separados de la recomendación.
- La función es pública (como las demás `driverai-*`); el límite diario acota el costo, no autentica al conductor.
