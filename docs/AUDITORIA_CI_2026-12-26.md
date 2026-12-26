# Auditoría de CI — 2026-12-26

Alcance: runs 234 (apk-234, main), 288 (PR #34, estética) y 300 (consolidación #31–#39).

## Estado
- main sigue en `2543ea3`; último release publicado: `apk-234`.
- La rama `perplexity/consolidacion-2026-12-20` contiene main, #31–#34 y #35–#39 (103 archivos, +7,4k/−1k líneas, 335 tests unitarios).
- No cambia workflow, manifest, gradle ni permisos. Sin secretos en el diff fuera de docs.
- Run 300 falló sobre un commit que solo tocó docs (`74c820d`); el run 299 había salido verde. REVIEW_LOG ya documenta fallos intermitentes del emulador con el mismo SHA (runs 149/150). Este commit re-dispara el CI para confirmar.

## Abierto (no bloquea el merge)
1. El escaneo de accesibilidad corre en el hilo principal (hasta 2.500 nodos cada 250–700 ms).
2. El APK es debug, sin minify y con 3 ABI; el rango de tamaño del CI (1–150 MB) es demasiado laxo.
3. Registrar el cobro sigue pidiendo varios pasos; falta notificación con "Cobré $X".
4. La zona del copiloto es manual; al completar un viaje aceptado podría pasar a la zona destino.
5. Las migraciones de `supabase/migrations/20261220_*` no se aplican con el merge: aplicarlas es un paso aparte del propietario.
6. Las lecturas de DiDi/Cabify/inDrive no se validaron con capturas reales.
