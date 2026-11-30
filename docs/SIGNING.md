# Firma fija del APK (explicado simple)

## Qué es, en criollo
Android trata cada firma como la "huella" de quien hizo la app.
Si la próxima versión sale con **otra huella**, el teléfono cree que es otra app y te obliga a **desinstalar**.
Al desinstalar se borra historial y billetera.

**Firma fija** = siempre la misma huella → instalás encima y **no perdés datos**.

## Qué tenés que hacer VOS (mínimo)
1. Guardá en un lugar seguro (Drive / carpeta DriverAI):
   - el archivo `driverai-release.jks`
   - la contraseña del keystore
   - el alias (normalmente `driverai`)
2. **Si perdés ese archivo o la contraseña, no se puede recuperar.** Hay que publicar la app como si fuera nueva.

## Secrets de GitHub (para que la CI firme siempre igual)
- `DRIVERAI_KEYSTORE_BASE64`
- `DRIVERAI_KEYSTORE_PASSWORD`
- `DRIVERAI_KEY_ALIAS` (ej. `driverai`)
- `DRIVERAI_KEY_PASSWORD`

Sin secrets, la CI entrega APK debug (puede pedir desinstalar al cambiar de máquina de build).
