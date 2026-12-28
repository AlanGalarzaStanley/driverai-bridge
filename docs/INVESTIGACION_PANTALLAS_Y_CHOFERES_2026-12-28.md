# Investigación en internet: pantallas de las apps y opinión de choferes (2026-12-28)

Complemento de `BLUEPRINT_SENAL_UBICACION_LECTURAS.md`. Se buscó en la web qué hay publicado sobre las pantallas de DiDi, Cabify, inDrive y Uber para conductores, y qué dicen los choferes. **Nada de esto es una muestra real de pantalla**: sirve para orientar hipótesis, no para marcar una plataforma como verificada.

## Qué se pudo y qué no

| Pedido | Resultado |
|---|---|
| Capturas reales con el texto exacto de cada pantalla | **No se consiguieron.** Hay capturas en las tiendas de apps y en notas, pero son imágenes de una versión, un país y un idioma que no se pueden confirmar, y el texto que leería la accesibilidad en un teléfono real puede diferir. No sirven como fixtures. |
| Opiniones de foros de choferes | **Solo prensa y voceros.** Los grupos de Facebook y WhatsApp no se pueden consultar y no aparecieron hilos de foros en los resultados. Hay declaraciones de agrupaciones de choferes publicadas en medios (sobreoferta de conductores, choferes nuevos que aceptan sin saber qué les conviene, uso de dos o tres apps a la vez). |
| Descripción oficial del flujo | **Sí**, en páginas de ayuda de las propias apps. Sirve para saber qué escenarios existen. |
| Lógica del sistema por razonamiento propio | **Sí**, ya aplicada en el factor de demanda y el blueprint, pero como hipótesis que se valida con simulación y después con datos reales. |

## Hallazgos que cambian el blueprint

1. **Uber está probando una pantalla nueva de información de viaje.** La página oficial de Uber para conductores en Argentina dice que la nueva pantalla se lanzará para todos después de recibir comentarios, y que mientras tanto se puede volver al estilo anterior desde la configuración de la app. El lector de ofertas de Uber (la única plataforma verificada) se hizo con el diseño anterior: **riesgo real de que deje de leer cuando se active el nuevo para todos**. Acciones: juntar una muestra de texto del diseño nuevo y otra del viejo; que el lector falle seguro (a REVISAR) y que Diagnóstico avise «no entendí la oferta» en vez de quedarse mudo; agregar a los tests una muestra de cada diseño. **A verificar** en un teléfono con el diseño nuevo.
2. **Hay ventana de tiempo para aceptar.** La ayuda de DiDi (página de Costa Rica, **a verificar para Argentina**) indica 15 segundos para aceptar con el botón de la parte inferior de la pantalla. Si en Argentina es parecido, la tarjeta tiene que aparecer en pocos segundos; `LatencyStats` ya mide eso y hay que vigilarlo por plataforma.
3. **La negociación de tarifa no es solo de inDrive.** DiDi tiene «Pon tu precio» y la prensa describe contraofertas del conductor en esas apps. El escenario NEGOCIACION del blueprint aplica a inDrive y probablemente a DiDi; revisar con muestras antes de asumirlo.
4. **DiDi tiene mapas propios de tarifa dinámica y de alta demanda** para conductores. El escenario MAPA_DINAMICA del blueprint tiene que contemplarlos; `readVisibleSurge` hoy fue pensado con Uber.
5. **Uber muestra una etiqueta de viaje largo con el tiempo estimado** en la parte inferior (página de ayuda). Es un dato que la solicitud puede traer y que hoy no se lee. **A verificar** en pantalla real.
6. **Multi-app es lo normal.** La prensa económica y los voceros describen choferes y pasajeros con dos o tres apps abiertas a la vez y sobreoferta de conductores. Esto refuerza que el tiempo disponible entre viajes es la variable central y que el aprendizaje por zona y hora le sirve al conductor más que cualquier regla fija. No prueba nada sobre el predictor: es contexto.

## Palabras candidatas para el clasificador (hipótesis, sin verificar)

Solo como pistas adicionales con peso bajo, **nunca** para marcar una plataforma como verificada ni para decidir un veredicto: «Aceptar», «Viaje largo», «Contraoferta», «Pon tu precio», «Iniciar», «Cerrar sesión» o «Desconectarte» (el texto cambia por país y versión). Cada una se confirma o se descarta con muestras reales.

## Qué sigue haciendo falta de verdad

- **Muestras de texto de teléfonos reales** de DiDi, Cabify, inDrive y del diseño nuevo de Uber, con el modo muestra del blueprint. No hay atajo equivalente.
- Si el conductor pega acá hilos o mensajes de sus grupos de choferes, se pueden sintetizar (qué zonas y horarios mencionan, qué tarifas consideran mínimas, qué señales usan) y contrastar con el radar.

## Fuentes consultadas

- Uber, página oficial para conductores de Argentina, nueva pantalla de información de viaje: https://www.uber.com/ar/es/drive/offer-card
- Uber, ayuda para conductores, cómo recibir solicitudes: https://www.uber.com/uy/es/drive/basics/how-to-take-trips
- DiDi, centro de ayuda (Costa Rica): https://web.didiglobal.com/cr/centro-de-ayuda
- DiDi Argentina, «Pon tu precio»: https://web.didiglobal.com/ar/pasajero/didi-pone-tu-precio
- Infobae, cómo decide un conductor si acepta un viaje: https://www.infobae.com/america/inhouse/2026/12/16/como-decide-un-conductor-si-acepta-un-viaje-la-tecnologia-detras-de-la-tarifa-de-las-apps-de-movilidad/
- iProfesional, herramientas de DiDi para conductores: https://www.iprofesional.com/management/429921-cuanto-puede-ganar-un-chofer-de-didi-en-argentina-en-2025
- iProfesional, multihoming y apps de viajes: https://www.iprofesional.com/impuestos/463877-uber-didi-o-cabify-que-app-de-viaje-elegir-en-cada-ocasion
- Perfil, agrupación de choferes sobre sobreoferta: https://www.perfil.com/noticias/nea/chofer-de-aplicaciones-hoy-tenemos-una-sobre-oferta-de-conductores.phtml
- El Día, apps saturadas: http://www.eldia.com/la-ciudad/apps-saturadas-miles-de-choferes-para-pocos-viajes-la-ciudad_1781589083
