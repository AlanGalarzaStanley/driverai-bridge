# CI: el job del emulador es intermitente (2026-12-27)

Registro de lo observado, para decidir con datos si hace falta tocar el workflow.

| Run | Qué era | Emulador |
|---|---|---|
| 300 | consolidación, commit solo de docs | falló |
| 301 | mismo contenido + un doc | pasó |
| 303 | merge de la consolidación a main | pasó |
| 304 | PR del factor de demanda | pasó |
| 306 | merge del factor de demanda a main | falló |

En los dos fallos, compilación, tests unitarios y contrato con Supabase pasaron; solo falló el job de pruebas instrumentadas con «The process '/usr/bin/sh' failed with exit code 1», y el código era el mismo que ya había pasado el emulador en otro run. Como el release se publica solo si todo pasa, un fallo así bloquea el APK aunque el código esté bien.

La causa exacta no es visible sin iniciar sesión en GitHub (los logs no son públicos), así que esto es una inferencia por patrón, no un diagnóstico.

Opciones, de menor a mayor cambio (ninguna aplicada):

1. Reintentar una vez el paso del emulador dentro del job si falla.
2. Que la publicación del APK dependa de compilación y tests, y que el emulador sea un aviso aparte.
3. Subir el timeout de arranque del emulador.

Se re-disparó el CI de main con este commit de documentación.
