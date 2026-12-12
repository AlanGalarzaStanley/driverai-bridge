# Handoff de DriverAI — 12 de diciembre de 2026

## Estado actual

- **Prioridad vigente del usuario:** pausar APK e implementación y preparar el blueprint maestro. No iniciar CI ni generar APK hasta nueva indicación.
- **Rama local:** `manus/driverai-latam-demand-copilot-2026-12-09`. La base de código revisada antes de esta actualización documental es `6ff416745fc302e59d71810eafc345a5742f3181`, compartida con `origin/feature/cockpit-simbolico-turno-2026-12-08`. `main` no se modificó.
- **Fuente de verdad de producto e inventario:** [`PRODUCT_BLUEPRINT_MASTER.md`](PRODUCT_BLUEPRINT_MASTER.md). Distingue diseño, implementación en base, tests/CI, campo, PR #21 y WIP local.
- **WIP que hay que preservar:** 24 rutas de código modificadas/nuevas, sin commit ni validación Android. Incluye cambios locales al prompt/copiloto, Radar/destino, símbolos, registro del cobro y proyección de costos del vehículo. Ver el inventario exacto en el blueprint. No presentarlo como APK ni mezclarlo con la PR #21.
- **PR #21:** [abierta](https://github.com/AlanGalarzaStanley/driverai-bridge/pull/21), `claude/demanda-simbolos` → `release/piloto-2026-12-06`. El [run #49009637163](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/49009637163) pasó compilación, tests, lint, contrato backend y emulador para esa PR. Release omitido. Sus módulos son aislados; la CI no valida el WIP local.
- El HEAD `6ff4167` no tiene checks ni PR propia al corte. El sandbox no tiene Android SDK. No hay prueba de campo completa registrada; existe un reporte histórico de una lectura OCR puntual en el APK `713f1fe`.

## Reglas para continuar

1. Leer `AGENTS.md`, este handoff y el blueprint; comprobar `git status --short --branch` antes de editar.
2. Preservar los 24 archivos locales. No usar reset, clean, rebase destructivo ni force-push.
3. No tocar `main`. El usuario pidió pausar APK y código; no iniciar CI hasta nueva instrucción.
4. Mantener al conductor como única autoridad para aceptar/rechazar viajes. Una oferta o aceptación no es cobro real.
5. No transmitir capturas, OCR crudo, direcciones, datos personales ni GPS preciso.
6. Para cambios futuros, actualizar este handoff y registrar evidencia exacta en el blueprint. Los documentos antiguos se enlazan como antecedentes, no como inventario vigente.

## Documentos de apoyo

- [`PRODUCT_VISION.md`](PRODUCT_VISION.md): visión previa.
- [`KNOWN_LIMITATIONS.md`](KNOWN_LIMITATIONS.md): límites por función; contiene estados históricos que deben contextualizarse con el blueprint.
- [`DEMAND_INTELLIGENCE_FUSION.md`](DEMAND_INTELLIGENCE_FUSION.md) y [`BRIEFING_SOURCE_RESEARCH.md`](BRIEFING_SOURCE_RESEARCH.md): diseño e investigación de señales.
- [`FLEET_AND_REALTIME_STRATEGY.md`](FLEET_AND_REALTIME_STRATEGY.md): propuesta de producto para flotas.
