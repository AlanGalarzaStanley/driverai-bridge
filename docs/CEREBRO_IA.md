# Cerebro de DriverAI — propuesta (2026-12-17)

**Estado:** propuesta. Nada de esto está desplegado. Hoy el modelo (Groq `openai/gpt-oss-120b`, vía la Edge Function `driverai-copiloto`) solo responde la pantalla **Preguntar** (ver `COPILOTO_IA.md`). Desplegar cambios en Supabase es producción: requiere autorización explícita del dueño.

## La idea en una frase
Que DriverAI tenga tres niveles de pensamiento, como un chofer con experiencia: **reflejos** (instantáneos, en el teléfono), **criterio** (un modelo chico que razona cuando hace falta) y **consulta experta** (modelos más potentes, para premium).

## Nivel 1 — Reflejos (en el teléfono, < 100 ms)
- Veredicto de cada oferta, $/km, $/h, mínimos, mapa por patrón. Ya existe.
- Regla dura: **el modelo nunca está en el camino de una oferta**. Una oferta dura segundos; una llamada al modelo tarda 1,3–2,1 s medidos y puede fallar sin señal. El veredicto siempre sale del motor local.

## Nivel 2 — Criterio (Groq, por eventos, no en continuo)
Se despierta solo en momentos con sentido, con tope diario:
- inicio de turno (plan del turno),
- zona seca (sin ofertas en N minutos),
- pico o evento próximo en otra zona,
- pregunta del conductor.

**Cómo razona: herramientas locales.** Groq permite *local tool calling*: el modelo pide una herramienta, la app la ejecuta y devuelve el resultado, y el modelo sigue razonando ([Groq, local tool calling](https://console.groq.com/docs/tool-use/local-tool-calling)). `gpt-oss-120b` soporta herramientas locales y propias de Groq ([Groq, tool use](https://console.groq.com/docs/tool-use/overview)). Herramientas propuestas (todas devuelven agregados, nunca texto de pantalla):
- `pronostico_zona(zona, franja)` — índice relativo y su procedencia.
- `comparar_zonas(a, b, franja)` — diferencia de índice y traslado estimado.
- `historial(franja, app)` — $/h y ofertas por hora del propio conductor.
- `pulso_turno()` — ofertas/hora, minutos sin oferta, $/h del turno.
- `eventos(desde, hasta)` — eventos con fuente y horario.

Eso es la "cadena de acciones" que imaginabas: el modelo no adivina, **pregunta a los datos y encadena pasos**. Con `reasoning_effort` bajo y temperatura 0,2 alcanza para este tipo de decisión.

**Eventos sin copiar y pegar.** `gpt-oss-120b` en Groq tiene búsqueda web integrada (`browser_search`) ([Groq, built-in tools](https://console.groq.com/docs/tool-use/built-in-tools)). Podría reemplazar el paso "copiá el prompt a tu IA" de hoy: el servidor busca partidos, shows y paros de AMBA y devuelve cada evento con su fuente. Se valida con el mismo esquema y cuarentena que el informe predictivo actual; si no trae fuente, no entra al mapa.

**Costo.** Del orden de US$0,15 por millón de tokens de entrada y US$0,60 de salida ([DeepInfra, comparativa de proveedores](https://deepinfra.com/blog/inference-providers-reliable-tool-calling-structured-outputs)). Con 6–10 despertares por turno, el costo por chofer es de centavos por día. El plan gratuito tiene límites bajos (del orden de 30 pedidos por minuto y 1.000 por día) ([foro Hugging Face](https://discuss.huggingface.co/t/looking-for-an-open-source-llm-to-replace-llama-3-3-70b-versatile/178871/2)): para un piloto con varios choferes conviene plan pago. Los límites diarios del servidor (`COPILOTO_LIMITE_CLIENTE`, `COPILOTO_LIMITE_TOTAL`) ya acotan el gasto.

## Nivel 3 — Consulta experta (premium)
Mismo contrato, otro modelo. La función ya permite cambiar de proveedor con `COPILOTO_PROVIDER` y `COPILOTO_MODEL` sin tocar la app. Casos: plan semanal, análisis de rentabilidad por app y por hora, revisión del historial de un mes, flotas. El router decide por tipo de pedido y plan del usuario; si el experto falla, responde el nivel 2; si falla el nivel 2, el nivel 1.

## Sobre el "prompt encriptado"
La intuición es correcta (una instrucción fija que guíe al modelo), pero **no puede vivir dentro del APK**: cualquier APK se descompila y lo que esté adentro se lee, encriptado o no, porque la clave para desencriptarlo también viaja en el APK. Lo correcto, y lo que ya hacemos, es que la instrucción y la clave de Groq vivan en el servidor (Supabase). La app manda datos agregados; el servidor agrega la instrucción y habla con el modelo.

## "Que la app despierte": qué puede observar en vivo
Ya leemos la tarjeta de oferta, la calificación del pasajero, el extra incluido y las etiquetas de dinámica que la app muestra como texto («+$230», «1,4x»), y con eso ya existe un pulso del turno local (`copilot/OfferPulse.kt`: ofertas en 30 min, zona caliente o seca). Ampliando esa lectura, **en el teléfono** y sin guardar texto, se pueden derivar más señales:
- ritmo de ofertas por hora y minutos sin ofertas (zona seca),
- qué app está activa y en qué estado: buscando, yendo a buscar, en viaje,
- tiempo ocioso real vs. tiempo con pasajero,
- tarifa dinámica cuando la app la muestra como texto en la tarjeta,
- aceptaciones confirmadas por el conductor.

Reglas que no se negocian:
- Al servidor y al modelo solo llegan **agregados** (por ejemplo "14 ofertas/h, 9 min sin ofertas, $/h 11.200"). Nunca capturas, texto crudo, direcciones, nombres ni GPS preciso.
- **No leemos el mapa de calor de Uber, DiDi ni Cabify como mapa.** Los colores son imagen, no texto, y ubicarlos sería frágil y riesgoso con sus términos. Solo tomamos el número de dinámica cuando aparece como texto, sin ubicarlo, y lo que efectivamente pasa (ofertas por zona elegida y hora).
- DriverAI no toca las apps de viajes: solo lee y sugiere.
- Google Play revisa con lupa el uso de Accesibilidad; la lectura continua tiene que estar declarada, ser opcional y cuidar la batería (muestreo por eventos de ventana, no por cuadro).

## Próximo paso mínimo
1. Mostrar el pulso del turno que ya calcula la app (ofertas por hora, minutos sin oferta) como tarjeta visible en Ahora, y exponerlo como herramienta `pulso_turno`. Sin servidor.
2. Con autorización: versión 2 de la función con herramientas locales y despertar por "zona seca", detrás de una bandera, probada primero con 2–3 choferes.
