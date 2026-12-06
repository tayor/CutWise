#!/usr/bin/env bash
set -euo pipefail

# Generates a release signing keystore for CutWise inside ./signing/ (gitignored),
# writes ./keystore.properties (gitignored), and prints the GitHub Actions secrets.

APP_NAME="CutWise"
APP_SLUG="cutwise"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
SIGNING_DIR="${PROJECT_DIR}/signing"
KEYSTORE_REL="signing/${APP_SLUG}-release.jks"
KEYSTORE_FILE="${PROJECT_DIR}/${KEYSTORE_REL}"
PROPS_FILE="${PROJECT_DIR}/keystore.properties"
KEY_ALIAS="${KEY_ALIAS:-${APP_SLUG}}"
DNAME="${KEY_DNAME:-CN=${APP_NAME}, OU=Release, O=Independent, L=Unknown, ST=Unknown, C=US}"

if ! command -v keytool >/dev/null 2>&1; then
  echo "Error: 'keytool' not found. Install JDK 17+ and ensure keytool is on PATH." >&2
  exit 1
fi

if [[ -f "${KEYSTORE_FILE}" ]]; then
  echo "Error: Keystore already exists at ${KEYSTORE_FILE}." >&2
  echo "Refusing to overwrite an existing signing key (losing/changing a key breaks future app updates)." >&2
  exit 1
fi

mkdir -p "${SIGNING_DIR}"

if [[ -z "${STORE_PASSWORD:-}" ]]; then
  read -r -s -p "Enter new keystore password (min 6 chars): " STORE_PASSWORD
  echo
  read -r -s -p "Confirm keystore password: " STORE_PASSWORD_CONFIRM
  echo
  if [[ "${STORE_PASSWORD}" != "${STORE_PASSWORD_CONFIRM}" ]]; then
    echo "Error: Passwords do not match." >&2
    exit 1
  fi
fi

if [[ "${#STORE_PASSWORD}" -lt 6 ]]; then
  echo "Error: Password must be at least 6 characters." >&2
  exit 1
fi

KEY_PASSWORD="${KEY_PASSWORD:-${STORE_PASSWORD}}"

keytool -genkeypair -v \
  -keystore "${KEYSTORE_FILE}" \
  -storetype PKCS12 \
  -alias "${KEY_ALIAS}" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass "${STORE_PASSWORD}" \
  -keypass "${KEY_PASSWORD}" \
  -dname "${DNAME}"

chmod 600 "${KEYSTORE_FILE}"

cat > "${PROPS_FILE}" <<PROPS_EOF
storeFile=${KEYSTORE_REL}
storePassword=${STORE_PASSWORD}
keyAlias=${KEY_ALIAS}
keyPassword=${KEY_PASSWORD}
PROPS_EOF
chmod 600 "${PROPS_FILE}"

echo
echo "=== Keystore created successfully ==="
echo "  Keystore file : ${KEYSTORE_FILE} (gitignored)"
echo "  Properties    : ${PROPS_FILE} (gitignored)"
echo "  Key alias     : ${KEY_ALIAS}"
echo
echo "CRITICAL: Back up ${KEYSTORE_FILE} and its passwords in a password manager."
echo "If you lose this key, users cannot upgrade the app without uninstalling."
echo
echo "=== SHA-256 Signing Certificate Fingerprint ==="
keytool -list -v -keystore "${KEYSTORE_FILE}" -alias "${KEY_ALIAS}" -storepass "${STORE_PASSWORD}" | grep -E "SHA256:|SHA1:" || true
echo
echo "=== GitHub Actions Secrets to configure in your ${APP_NAME} repo ==="
echo "  KEY_ALIAS       = ${KEY_ALIAS}"
echo "  STORE_PASSWORD  = <the keystore password you entered>"
echo "  KEY_PASSWORD    = <the key password you entered>"
echo "  KEYSTORE_BASE64 = (run: base64 -w 0 '${KEYSTORE_FILE}' on Linux or 'base64 -i ${KEYSTORE_FILE} | tr -d \\n' on macOS)"
echo
echo "Or run ./scripts/setup-github-secrets.sh to upload all 4 secrets via GitHub CLI (gh)."
