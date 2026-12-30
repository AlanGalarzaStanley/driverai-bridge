# DriverAI Bridge — copiloto Android para conductores

App Android nativa (Kotlin + Jetpack Compose) que funciona como copiloto en tiempo real para conductores de apps en LATAM. Evalúa ofertas de Uber, DiDi, Cabify, inDrive y Bolt con reglas económicas configurables por el conductor, predice dónde y cuándo conviene estar con un radar de demanda local (partidos, feriados, paros, vuelos, cruceros, lluvia y el propio historial), muestra la demanda prevista en el destino de cada oferta y lleva los informes de ingresos. También muestra una tarjeta flotante con la recomendación (CONVIENE / NO CONVIENE / REVISAR) y suma el contexto estratégico del backend existente de DriverAI (Supabase).

**DriverAI recomienda; el conductor decide.** La app no toca la pantalla, no acepta ni rechaza viajes.

## Estado
| | |
|---|---|
| Compila en la nube y genera APK | Sí — [CI verde](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52660425264) en `main` (run 314). APK: [latest-debug](https://github.com/AlanGalarzaStanley/driverai-bridge/releases/tag/latest-debug) |
| Pruebas unitarias / lint | En verde en CI (run `314`) |
| Contrato con backend real | En verde en el mismo run de `main` (push y pull request lo ejecutan) |
| Emulador Android 11 | En verde en run `314` (API 30) |
| Uber real en teléfono real | **OCR leyó una oferta real** (run 17 / APK `713f1fe`); revalidar accesibilidad automática y más formatos |
| Briefing de turno | Parcial: consulta explícita al reporte heredado y guarda un snapshot local; aún sin feeds verificados ni índice calibrado |
| Flotas y demanda colaborativa | Propuesta documentada; sin backend multiusuario ni ingestión de observaciones |

## Documentación
- [Auditoría inicial](docs/INITIAL_AUDIT.md) — repos, web, backend y hallazgos.
- [Arquitectura](docs/ARCHITECTURE.md)
- [Radar de demanda y multi-app](docs/RADAR_DEMANDA.md): modelo del índice, fuentes, privacidad y propuesta de servidor.
- [Visión, brief del MVP y hoja de ruta](docs/PRODUCT_VISION.md)
- [Piloto con flota](docs/PILOTO_FLOTA.md): fases de 5 a 50 autos, instalación, consentimiento y KPIs.
- [Investigación de fuentes para el briefing](docs/BRIEFING_SOURCE_RESEARCH.md) — cobertura, vigencia, permisos y brechas de producción.
- [Permisos y políticas](docs/ANDROID_PERMISSIONS.md)
- [Plan y resultados de pruebas](docs/TEST_PLAN.md)
- [Compilar, descargar e instalar](docs/BUILD_AND_INSTALL.md)
- [Limitaciones conocidas](docs/KNOWN_LIMITATIONS.md)
- [Changelog](CHANGELOG.md)
- [Instrucciones para agentes](AGENTS.md) y [handoff actualizado](docs/AGENT_HANDOFF.md) — estado, límites y cómo continuar sin repetir auditorías.

## Uso rápido
1. Descargá el APK desde Actions (ver guía de instalación) e instalalo.
2. **Inicio › Primeros pasos › Tus mínimos**: con el precio del combustible, el consumo y la meta por hora, la app sugiere tu mínimo $/km.
3. **Inicio › Actualizar con IA**: copiá el pedido, pegalo en tu IA de confianza y cargá la respuesta para que el radar sume partidos, recitales, vuelos y paros de hoy.
4. **Inicio › Probar una oferta a mano** (modo demo).
5. **Inicio → Activar lectura automática**: leé la divulgación, aceptá y activá "DriverAI – lectura de ofertas" en Accesibilidad.
6. Abrí Uber Driver. Cuando llegue una oferta, debería aparecer la tarjeta. Si no aparece, probá **Activar lectura por captura (OCR)** y el botón "Leer oferta".
7. **Chequeo**: estado de cada permiso y módulo, prueba del backend y registro reducido (métricas y etiquetas permitidas, sin nombres ni direcciones) para calibrar.
