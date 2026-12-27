# CI: el job del emulador falla de forma intermitente (2026-12-27)

Registro de lo observado, para decidir con datos si hace falta tocar el workflow.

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

En los fallos de 300, 306 y 307, compilación, tests unitarios y contrato con Supabase pasaron; solo falló el job de pruebas instrumentadas con «The process '/usr/bin/sh' failed with exit code 1». Como el release se publica solo si todo pasa, un fallo así bloquea el APK aunque el código esté bien.

Que el mismo commit haya pasado el emulador en la PR (304 y 305) y fallado en main (306 y 307) apunta a intermitencia del emulador, pero dos fallos seguidos en main no lo prueban. La causa exacta no es visible sin iniciar sesión en GitHub (los logs no son públicos): esto es inferencia por patrón, no diagnóstico. Si el run siguiente también falla, hay que mirar el log del paso del emulador y `emulator-artifacts/instrument.txt` (logcat) antes de seguir.

Opciones, de menor a mayor cambio (ninguna aplicada):

1. Reintentar una vez el paso del emulador dentro del job si falla.
2. Que la publicación del APK dependa de compilación y tests, y que el emulador sea un aviso aparte.
3. Subir el timeout de arranque del emulador.
