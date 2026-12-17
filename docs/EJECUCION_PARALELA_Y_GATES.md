# Driver AI — ejecución paralela por frentes

**Fecha de corte:** 4 de diciembre de 2026  
**Rama de trabajo:** `product/copiloto-unificado-2026-12-04`  
**Guardrail:** no fusionar a `main` ni declarar el producto terminado por pasar CI. El piloto físico sigue siendo una puerta obligatoria.

## Objetivo de producto

Construir un copiloto para conductores de apps en AMBA que combine la evaluación económica de cada oferta, el contexto del Radar, la decisión de posicionamiento y el resultado real del turno. La métrica norte es mejorar la calidad de las decisiones y la economía sostenible del turno, no maximizar viajes aceptados.

## Frentes simultáneos

| Frente | Trabajo en curso | Criterio de salida |
|---|---|---|
| A. Decisión y economía | Motor unificado que conserva el veredicto determinístico de la oferta y compara zonas sin convertir el índice en ingresos previstos | Casos de borde cubiertos; ningún dato ausente se rellena; cálculo reproducible |
| B. Radar y mapa | Mapa esquemático Compose offline, zonas, eventos, franjas horarias y aviso explícito de señales sin ubicación | Captura instrumentada con contenido dibujado; prueba de cobertura de catálogo; tocar evento muestra detalle |
| C. Diario y calidad de datos | Separar oferta observada, aceptación, viaje completado y cobro confirmado; proteger vínculos del historial con la billetera | Transiciones válidas; nunca contar oferta como ingreso cobrado; totales contrastables |
| D. UX y uso seguro | Una decisión principal por pantalla, razones cortas, etiquetas de certeza, voz breve y sin aceptación automática | Pruebas de accesibilidad/flujo; tarea principal entendible sin abrir varias pantallas; no requiere interacción prolongada al conducir |
| E. Backend y privacidad | Contrato Supabase, comportamiento degradado sin red y datos personales minimizados | Contrato CI verde; sin claves en el repo; ninguna captura/dirección/GPS preciso enviado por defecto |
| F. Validación de campo | Piloto con 5–10 conductores, registro de errores y resultados observados | Checklist por dispositivo/app, consentimiento, muestra y resultados; no publicitar aumentos de ingresos sin evidencia |

## Qué ya está implementado en esta rama

- Capa `UnifiedCopilotEngine`: conserva el veredicto del motor de oferta, detecta destino dudoso y evita ordenar un reposicionamiento cuando faltan confianza, tiempo o costo.
- Integración del contexto de posicionamiento en la respuesta del copiloto a «¿dónde esperar?», cuando el conductor tiene una zona actual definida.
- Sustitución del WebView del Radar por Canvas nativo, para evitar el mapa en blanco y no depender de Leaflet/tile servers para ver la vista esquemática.
- Prueba instrumentada de captura del mapa y pruebas unitarias de la lógica de decisión.
- Pruebas de geometría para comprobar cobertura de las zonas/recintos del catálogo AMBA y que las coordenadas caigan dentro del encuadre.

## Dependencias y riesgos abiertos

1. El mapa es **esquemático**, no navegación ni cartografía vial en vivo. No mostrarlo como si tuviera calles reales.
2. El índice de zona es relativo y heurístico; no es probabilidad de recibir un pedido ni predicción de ganancia.
3. El comparador económico real de «quedarme vs. moverme» requiere una fuente de ruta/tiempo/costo y resultados personales suficientes. Hasta entonces solo presenta una candidata para comparar.
4. El copiloto usa reglas locales; la conversación no invoca un LLM directamente desde Android. La IA externa aporta contexto solo cuando el usuario la solicita y lo revisa/carga.
5. La CI de emulador no prueba el lector sobre una oferta real de Uber/DiDi/Cabify/inDrive en un teléfono físico. No declarar esa integración validada.
6. Los contratos del backend pueden pasar aunque la calidad de una fuente externa sea mala; cada señal necesita fuente, hora, vigencia y confianza visibles.

## Secuencia de puertas de calidad

- **G1 — CI:** unit tests, lint, APK debug verificable, contrato backend y pruebas instrumentadas en verde.
- **G2 — evidencia visual:** inspeccionar captura de Inicio, evaluación, Radar y copiloto. No aceptar tests que solo detecten que existe un contenedor.
- **G3 — coherencia de datos:** verificar una oferta de prueba de extremo a extremo y demostrar que solo el cobro confirmado entra en ingresos reales.
- **G4 — teléfono físico:** revisar permiso de accesibilidad/overlay, lectura con cada app soportada, tamaño de texto, batería, orientación y recuperación de fallos.
- **G5 — piloto:** probar con conductores voluntarios, medir errores y resultados reales, priorizar correcciones por impacto.

## Métricas del piloto

Registrar sin inventar objetivos de marketing: lectura correcta por campo; latencia p50/p95; proporción de «Revisar» y correcciones manuales; ofertas duplicadas; tiempo para registrar cobro; diferencia entre tarifa ofertada, cobro y gastos; error del Radar por zona/franja con tamaño de muestra; decisiones de reposicionamiento y resultado observado; consumo de batería; fallos de overlay; retención y utilidad percibida.

## Política de entrega

Cada cambio funcional debe quedar en una rama/PR y tener un resultado de CI verificable. La entrega de APK debug significa únicamente «compila y pasó las pruebas automatizadas declaradas». No significa versión de producción ni validación en el teléfono del conductor. Mantener `main` intacta hasta la revisión de integración y las puertas de calidad acordadas.
