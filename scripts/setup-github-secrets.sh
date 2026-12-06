#!/usr/bin/env bash
set -euo pipefail

# Reads local gitignored keystore.properties and uploads the 4 signing secrets
# to the current GitHub repository using the GitHub CLI (gh).
# Usage: ./scripts/setup-github-secrets.sh [owner/repo]

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
PROPS_FILE="${PROJECT_DIR}/keystore.properties"
REPO_ARG="${1:-}"

if ! command -v gh >/dev/null 2>&1; then
  echo "Error: GitHub CLI ('gh') is not installed. Install from https://cli.github.com/" >&2
  exit 1
fi

if [[ ! -f "${PROPS_FILE}" ]]; then
  echo "Error: ${PROPS_FILE} not found. Run ./scripts/generate-keystore.sh first." >&2
  exit 1
fi

get_prop() {
  grep -E "^$1=" "${PROPS_FILE}" | head -n 1 | cut -d'=' -f2-
}

STORE_FILE="$(get_prop storeFile)"
STORE_PASSWORD="$(get_prop storePassword)"
KEY_ALIAS="$(get_prop keyAlias)"
KEY_PASSWORD="$(get_prop keyPassword)"

if [[ "${STORE_FILE}" != /* ]]; then
  STORE_FILE="${PROJECT_DIR}/${STORE_FILE}"
fi

if [[ ! -f "${STORE_FILE}" ]]; then
  echo "Error: Keystore file not found at ${STORE_FILE}." >&2
  exit 1
fi

KEYSTORE_B64="$(base64 < "${STORE_FILE}" | tr -d '\r\n')"

GH_FLAGS=()
if [[ -n "${REPO_ARG}" ]]; then
  GH_FLAGS+=(--repo "${REPO_ARG}")
fi

printf '%s' "${KEYSTORE_B64}" | gh secret set KEYSTORE_BASE64 "${GH_FLAGS[@]}"
printf '%s' "${STORE_PASSWORD}" | gh secret set STORE_PASSWORD "${GH_FLAGS[@]}"
printf '%s' "${KEY_ALIAS}" | gh secret set KEY_ALIAS "${GH_FLAGS[@]}"
printf '%s' "${KEY_PASSWORD}" | gh secret set KEY_PASSWORD "${GH_FLAGS[@]}"

echo "Uploaded KEYSTORE_BASE64, STORE_PASSWORD, KEY_ALIAS, and KEY_PASSWORD to GitHub Actions secrets."
