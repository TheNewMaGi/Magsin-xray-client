#!/usr/bin/env bash
# Creates the release signing key OUTSIDE the repository (L:\keys) and writes
# an env file that tools/build-android.sh sources. The keystore and its
# password must never be committed: losing the key means users cannot update
# the app in place any more.
#
# Usage: bash tools/make-keystore.sh
set -uo pipefail

KEY_DIR="${MAGSIN_KEY_DIR:-/l/keys}"
KEYSTORE="$KEY_DIR/magsin-release.jks"
ENV_FILE="$KEY_DIR/magsin-keys.env"

export JAVA_HOME="/c/Program Files/RedHat/java-21-openjdk-21.0.5.0.11-1"
KEYTOOL="$JAVA_HOME/bin/keytool"

mkdir -p "$KEY_DIR"

if [ -f "$KEYSTORE" ]; then
  echo "keystore already exists: $KEYSTORE"
  echo "(delete it only if you accept that published updates can no longer be installed)"
  exit 0
fi

# 32 characters, alphanumeric only: no quoting problems in the env file.
PASSWORD="$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 32)"

"$KEYTOOL" -genkeypair \
  -keystore "$KEYSTORE" \
  -storetype PKCS12 \
  -alias magsin \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass "$PASSWORD" \
  -keypass "$PASSWORD" \
  -dname "CN=Magsin VPN, O=Magsin, C=IR"

cat >"$ENV_FILE" <<EOF
export MAGSIN_KEYSTORE="$KEYSTORE"
export MAGSIN_KEY_ALIAS=magsin
export MAGSIN_KEYSTORE_PASSWORD="$PASSWORD"
export MAGSIN_KEY_PASSWORD="$PASSWORD"
EOF

chmod 600 "$ENV_FILE"
echo "created $KEYSTORE"
echo "credentials written to $ENV_FILE (never commit this file)"
