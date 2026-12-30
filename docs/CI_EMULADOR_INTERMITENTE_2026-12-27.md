# CI: el job del emulador falla de forma intermitente (2026-12-27, verificado 2026-12-30)

Registro de lo observado y de lo que se verificó después contra los logs.

| Run | Qué era | Emulador |
|---|---|---|
| 291 | PR del pulso del turno | falló |
| 300 | consolidación, commit solo de docs | falló |
| 301 | mismo contenido + un doc | pasó |
| 303 | merge de la consolidación a main | pasó |
| 304 | PR del factor de demanda | pasó |
| 305 | PR de integración del factor a main (mismo commit que 304) | pasó |
| 306 | push a main del merge del factor de demanda | falló |
| 307 | push a main, solo docs | falló |
| 308–314 | docs e integraciones posteriores a main | pasaron |

En los fallos de 300, 306 y 307, compilación, tests unitarios y contrato con Supabase pasaron. El mensaje visible del job era «The process '/usr/bin/sh' failed with exit code 1». Ese mensaje es solo el envoltorio: el emulador **sí arrancó** en los tres casos.

## Qué mostraron los logs (2026-12-30)

- Run 300 ([job del emulador](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/50688742853)): `vehiculo_guardaKilometrosYRecordatorio` falló porque no apareció «Guardado en este teléfono.» a tiempo.
- Run 306 ([job del emulador](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52061156848)): el proceso de la app se cayó en `historial_completaViajeYRegistraCobroVinculadoEnBilletera` con `IllegalStateException: Must run runDetachLifecycle() once after runAttachLifecycle()`.
- Run 307 ([job del emulador](https://github.com/AlanGalarzaStanley/driverai-bridge/actions/runs/52061949310)): `vehiculo_guardaKilometrosYRecordatorio` falló en `assertExists` de «Pendiente». El nodo existía en el árbol semántico sin fusionar (`useUnmergedTree`).

En 306 y 307 el arranque tardó unos 27 s. El timeout de arranque del workflow ya era 900 s.

## Propuestas originales, contrastadas con código y logs

1. **Reintentar una vez el paso del emulador si falla.** Aplica: los tres fallos revisados ocurrieron después del arranque y no se repitieron en las corridas siguientes del mismo código.
2. **Publicar el APK aunque falle el emulador.** No se aplica: bajaría la puerta de release. El emulador sigue siendo requisito para publicar.
3. **Subir el timeout de arranque.** No aplica: el timeout ya era 900 s y el emulador arrancó.

## Qué se cambió

- `scripts/emulator-tests.sh` espera `sys.boot_completed`, trata un crash de proceso como fallo y reintenta **una** vez la instrumentación si la primera pasada falla. El reintento queda registrado en `emulator-artifacts/retry.txt`.
- `vehiculo_guardaKilometrosYRecordatorio` espera el texto de guardado y busca «Pendiente» en el árbol sin fusionar, que es lo que el log de 307 pedía.

El job de emulador sigue bloqueando el release. Un fallo real de producto sigue fallando las dos pasadas.
