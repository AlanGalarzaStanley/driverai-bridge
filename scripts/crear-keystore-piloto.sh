#!/usr/bin/env bash
# Crea la firma estable del piloto EN TU COMPUTADORA y la carga como secretos de GitHub.
# Nada de esto se sube al repositorio ni se pega en un chat.
# Requisitos: keytool (viene con Java 17) y gh (GitHub CLI) con sesión iniciada.
# Uso:  bash scripts/crear-keystore-piloto.sh
set -euo pipefail
REPO="${REPO:-AlanGalarzaStanley/driverai-bridge}"
DIR="${HOME}/driverai-firma"
KS="$DIR/driverai-piloto.jks"
ALIAS="driverai"
mkdir -p "$DIR"; chmod 700 "$DIR"
if [ -f "$KS" ]; then
  echo "Ya existe $KS. No se sobrescribe (perderías la firma). Si querés cargar los secretos de nuevo, usá ese archivo."
else
  read -r -s -p "Contraseña nueva para la firma (mínimo 8 caracteres): " PASS; echo
  read -r -s -p "Repetila: " PASS2; echo
  [ "$PASS" = "$PASS2" ] || { echo "No coinciden."; exit 1; }
  [ ${#PASS} -ge 8 ] || { echo "Muy corta."; exit 1; }
  keytool -genkeypair -keystore "$KS" -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$PASS" -keypass "$PASS" -dname "CN=Driver AI piloto, O=Driver AI, C=AR"
  echo "Firma creada en $KS. Guardá una copia de ese archivo y la contraseña en un lugar seguro."
fi
[ -n "${PASS:-}" ] || { read -r -s -p "Contraseña de la firma: " PASS; echo; }
base64 -w0 "$KS" | gh secret set DRIVERAI_KEYSTORE_BASE64 --repo "$REPO"
printf '%s' "$PASS" | gh secret set DRIVERAI_KEYSTORE_PASSWORD --repo "$REPO"
printf '%s' "$ALIAS" | gh secret set DRIVERAI_KEY_ALIAS --repo "$REPO"
printf '%s' "$PASS" | gh secret set DRIVERAI_KEY_PASSWORD --repo "$REPO"
echo "Listo. Huella de la firma (compará con 'Certificado SHA-256' del resumen de la próxima corrida):"
keytool -list -v -keystore "$KS" -alias "$ALIAS" -storepass "$PASS" | grep -m1 'SHA256'
