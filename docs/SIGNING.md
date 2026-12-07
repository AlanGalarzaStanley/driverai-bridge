# Firma del APK del piloto

## Por qué importa
Android identifica a una app por su firma. Si la próxima versión viene con otra firma, el teléfono obliga a
desinstalar, y al desinstalar se borran historial y billetera. Con una **firma estable** se instala encima y no se pierde nada.

## Estado actual
- **Activada el 2026-12-06.** Secretos `DRIVERAI_KEYSTORE_BASE64`, `DRIVERAI_KEYSTORE_PASSWORD`, `DRIVERAI_KEY_ALIAS` (`driverai`) y `DRIVERAI_KEY_PASSWORD` cargados en GitHub.
- Certificado SHA-256 de la firma del piloto: `f0ef2221dce58ce343865043d5c83534ee8ab156000fa7a89a545b6464c03ede`. Toda build que no muestre esta huella no es del piloto.
- El propietario tiene la copia de respaldo (archivo `.jks` + contraseña). Si se pierde, no se pueden publicar actualizaciones que se instalen encima: habría que desinstalar en cada teléfono.
- Sin secretos (por ejemplo, en forks), la CI firma con la clave **debug del runner**, que puede cambiar entre corridas.
- El resumen de cada corrida (pestaña *Summary* de Actions) muestra `Firma:` y `Certificado SHA-256:`. Si dos
  corridas muestran el mismo certificado, se puede instalar una encima de la otra.

## Activar la firma estable (lo hace el propietario, en su computadora, una sola vez)
1. Instalar Java 17 y GitHub CLI (`gh auth login`).
2. En una copia local del repo: `bash scripts/crear-keystore-piloto.sh`.
3. El script crea `~/driverai-firma/driverai-piloto.jks`, pide una contraseña y carga estos secretos en GitHub:
   `DRIVERAI_KEYSTORE_BASE64`, `DRIVERAI_KEYSTORE_PASSWORD`, `DRIVERAI_KEY_ALIAS`, `DRIVERAI_KEY_PASSWORD`.
4. Guardar una copia del `.jks` y la contraseña fuera de la computadora. **Si se pierden, no se recuperan.**
5. Volver a correr la CI y comprobar en el resumen: `Firma: estable` y anotar el certificado SHA-256.

Nunca pegues la clave, el `.jks` ni la contraseña en un chat, un issue o un commit. La CI los usa solo desde
secretos (`.github/workflows/android.yml`, paso “Firma estable del piloto”) y `app/build.gradle.kts`
(`signingConfigs.pilot`, se activa solo si existe `DRIVERAI_KEYSTORE_FILE`).

## Cambio de firma debug → estable
La primera instalación con firma estable **sí** pide desinstalar la versión debug anterior. Antes: exportar la copia
de seguridad desde la app (Más › Ajustes y umbrales › Copia de seguridad › Exportar) y volver a importarla después.

## Versión
- `versionName` = `0.2.0-piloto-<sha corto del commit>`.
- `versionCode` = número de corrida de CI (`GITHUB_RUN_NUMBER`), siempre creciente en este repo.
