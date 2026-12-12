# Guía para agentes de DriverAI

Antes de trabajar, lee [`docs/AGENT_HANDOFF.md`](docs/AGENT_HANDOFF.md), confirma `git status --short --branch` y `git log -1 --oneline`. El [blueprint maestro](docs/PRODUCT_BLUEPRINT_MASTER.md) es la fuente de verdad vigente para visión e inventario de evidencia. Los hashes, artefactos y estados de CI son una instantánea: confírmalos antes de actuar.

Lee solo los archivos necesarios. Conserva cualquier cambio local: no uses `reset --hard`, `clean`, rebase destructivo ni force-push. Trabaja en una rama temática y no modifiques ni integres en `main` salvo pedido explícito.

## Límites del producto y los datos

- DriverAI recomienda; el conductor decide. Accesibilidad y OCR solo observan. Nunca automatices toques, aceptación o rechazo de viajes.
- No envíes al backend capturas, texto OCR crudo, nombres, teléfonos, direcciones ni ubicación precisa. No actives telemetría o sincronización nueva sin permisos, autenticación y consentimiento explícito.
- Distingue diseño, implementación, pruebas/CI y validación de campo. Consulta el [blueprint maestro](docs/PRODUCT_BLUEPRINT_MASTER.md) y los [límites conocidos](docs/KNOWN_LIMITATIONS.md); no presentes propuestas como funciones entregadas.
- No llames contratos contra backend productivo, no publiques Releases ni despliegues salvo que la tarea lo requiera expresamente.

## Validación y continuidad

El workflow `.github/workflows/android.yml` corre contrato real en `pull_request` y `push` a `main`; `workflow_dispatch` permite evitarlo con `run_live_contract=false`. Revisa el workflow antes de iniciarlo. Respeta cualquier instrucción vigente del usuario que pause CI o APK.

Al terminar, actualiza [`docs/AGENT_HANDOFF.md`](docs/AGENT_HANDOFF.md) con fecha, rama/commit, cambios, validaciones con enlaces exactos y próximos pasos. Mantén el handoff corto. Actualiza `CHANGELOG.md` solo para cambios reales y nunca registres documentación como cambio de app.
