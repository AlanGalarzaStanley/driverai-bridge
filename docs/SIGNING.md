# Firma del APK (explicado simple + técnico)

## Qué es, en criollo
Android trata cada firma como la "huella" de quien hizo la app.
Si la próxima versión sale con **otra huella**, el teléfono cree que es otra app y te obliga a **desinstalar**.
Al desinstalar se borra historial y billetera.

**Firma fija** = siempre la misma huella → instalás encima y **no perdés datos**.

## Qué tenés que hacer VOS (mínimo)
1. Guardá en un lugar seguro (Drive / carpeta DriverAI):
   - el archivo del keystore del piloto (lo genera `scripts/crear-keystore-piloto.sh`)
   - la contraseña del keystore
   - el alias
2. **Si perdés ese archivo o la contraseña, no se puede recuperar.** Hay que publicar la app como si fuera nueva.

## Secrets de GitHub (CI firma siempre igual)
- `DRIVERAI_KEYSTORE_BASE64`
- `DRIVERAI_KEYSTORE_PASSWORD`
- `DRIVERAI_KEY_ALIAS`
- `DRIVERAI_KEY_PASSWORD`

Sin secrets, la CI entrega APK debug (puede pedir desinstalar al cambiar de máquina de build).

## Cómo se comprueba
En el resumen de cada corrida de CI aparecen `Firma: estable` o `Firma: debug` y `Certificado SHA-256:`.
Si dos corridas muestran el mismo certificado, se puede instalar una encima de la otra.

## Activar la firma estable (una sola vez, en una PC)
1. Instalar Java 17 y GitHub CLI (`gh auth login`).
2. En el repo: `bash scripts/crear-keystore-piloto.sh`.
3. El script crea el `.jks`, pide contraseña y carga los secretos en GitHub.
4. Guardar copia del `.jks` y la contraseña fuera de la PC. **Si se pierden, no se recuperan.**
5. Volver a correr la CI y comprobar `Firma: estable`.

Nunca pegues la clave, el `.jks` ni la contraseña en un chat, un issue o un commit.

## Cambio debug → estable
La primera instalación con firma estable **sí** pide desinstalar la versión debug anterior.
Antes: exportar copia de seguridad desde la app y reimportar después.

## Versión
- `versionName` = `0.2.0-piloto-<sha corto>`.
- `versionCode` = número de corrida de CI (`GITHUB_RUN_NUMBER`).
