# Investigación inicial del público objetivo — Driver AI
Fecha: 2026-12-01
Mercado inicial: conductores de plataformas en Argentina/AMBA; la expansión LATAM requiere validar reglas y costos por país.

## Qué necesita resolver el producto

El usuario no compra «IA»: necesita decidir rápido si una oferta merece su tiempo, reducir la incertidumbre de la jornada y saber cuánto dinero realmente le quedó. Facturación, tarifa ofrecida y cobro no son equivalentes; los costos de combustible, desgaste, mantenimiento, peajes y tiempo sin pasajero afectan el resultado.

## Evidencia pública inicial

- La cobertura periodística argentina sobre ingresos de conductores enfatiza que los costos operativos pueden consumir una parte importante de la facturación y que las cifras varían según horas, vehículo y zona. No debe tratarse una estimación sectorial como una promesa de ingresos individual. Referencia: https://www.infobae.com/economia/2026/08/25/cuanto-cobra-un-conductor-de-aplicacion-por-hora-y-que-porcentaje-se-llevan-los-costos-fijos/
- Los análisis del trabajo en plataformas en Argentina describen perfiles y jornadas heterogéneos; no todos conducen a tiempo completo. Referencia: https://chequeado.com/el-explicador/radiografia-de-los-repartidores-y-conductores-de-apps-en-argentina-quienes-trabajan-cuanto-ganan-y-por-que-crece-el-sector/
- El estudio regional del BID con Uber/Ipsos incluye Argentina y aporta contexto sobre horas e ingresos reportados, pero sus valores no deben trasladarse como ganancias netas actuales de un conductor de AMBA. Referencia: https://publications.iadb.org/publications/english/document/Driving-through-the-Gig-Economy-in-Latin-America--Uber-Drivers-Views-on-Needs-Risks-and-Opportunities.pdf

## Segmentos a diseñar

1. Complemento de ingresos: pocas horas disponibles, necesita puesta en marcha muy sencilla.
2. Jornada completa: necesita resultado por hora, costo por km y registro de cobros/gastos con mínima fricción.
3. Multi-app: necesita consistencia entre ofertas y lectura fiable en cada app.
4. Vehículo alquilado o con costos altos: los mínimos económicos deben reflejar costos propios, sin valores precargados inventados.
5. Conductor con poca conectividad o teléfono modesto: evaluación local, interfaz rápida y tolerancia a fallos de red.

## Hipótesis a comprobar en entrevistas, no hechos confirmados

- El costo de oportunidad más alto es aceptar una oferta de bajo rendimiento o moverse a una zona sin suficiente evidencia.
- El registro de cobros falla por exceso de pasos, especialmente durante el trabajo.
- La confianza depende más de que Driver AI explique un dato dudoso que de mostrar un puntaje aparentemente inteligente.
- Los conductores necesitan que el producto reconozca cuándo es mejor parar o cerrar turno, no solo maximizar horas conectadas.

## Entrevistas mínimas recomendadas

Hablar con 5–8 conductores de AMBA, con perfiles de jornada y vehículos distintos. Pedirles que narren una oferta reciente y cómo decidieron; observar qué datos usan, qué costos recuerdan, qué les haría desconfiar y cómo registran el cobro. No preguntar solamente «¿te gustaría esta función?».

Preguntas:
- ¿Qué campos de una oferta cambian tu decisión y cuáles ignorás?
- ¿Cómo calculás tu mínimo por hora/km y qué costos incluís?
- ¿Qué hacés si una oferta no se lee bien?
- ¿Cómo confirmás cuánto te pagaron realmente?
- ¿Qué evidencia necesitarías para moverte de zona?
- ¿Qué información no aceptarías enviar a un servidor?

## Decisión de producto

Primero confianza, ahorro de tiempo y resultado real por turno; después predicción de demanda. El producto no debe prometer ingresos ni recomendar conducir más cuando la evidencia no alcanza.
