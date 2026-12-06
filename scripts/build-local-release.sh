#!/usr/bin/env bash
set -euo pipefail

# Builds a signed release APK locally inside this repository without committing
# keystores or APK artifacts (outputs go to ./dist/, which is gitignored).

APP_NAME="CutWise"
APP_SLUG="cutwise"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
DIST_DIR="${PROJECT_DIR}/dist"
RUN_TESTS="${RUN_TESTS:-true}"

cd "${PROJECT_DIR}"

if [[ ! -f "${PROJECT_DIR}/keystore.properties" && -z "${KEYSTORE_PATH:-}" ]]; then
  echo "Error: No signing configuration found." >&2
  echo "Run ./scripts/generate-keystore.sh first, or set KEYSTORE_PATH/STORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD." >&2
  exit 1
fi

chmod +x ./gradlew

if [[ "${RUN_TESTS}" == "true" ]]; then
  echo "==> Running unit tests for ${APP_NAME}..."
  ./gradlew testDebugUnitTest
fi

echo "==> Building signed release APK for ${APP_NAME}..."
./gradlew assembleRelease

APK_SRC="$(find "${PROJECT_DIR}/app/build/outputs/apk/release" -maxdepth 1 -name "*-release.apk" | head -n 1)"
if [[ -z "${APK_SRC}" || ! -f "${APK_SRC}" ]]; then
  echo "Error: Signed release APK not found in app/build/outputs/apk/release/." >&2
  echo "Check that your keystore.properties or signing environment variables are valid." >&2
  exit 1
fi

mkdir -p "${DIST_DIR}"
APK_NAME="$(basename "${APK_SRC}")"
APK_DST="${DIST_DIR}/${APK_NAME}"
cp -f "${APK_SRC}" "${APK_DST}"

if command -v sha256sum >/dev/null 2>&1; then
  (cd "${DIST_DIR}" && sha256sum "${APK_NAME}" > "${APK_NAME}.sha256")
elif command -v shasum >/dev/null 2>&1; then
  (cd "${DIST_DIR}" && shasum -a 256 "${APK_NAME}" > "${APK_NAME}.sha256")
fi

APK_SIZE_BYTES="$(wc -c < "${APK_DST}")"
APK_SIZE_MB="$(awk "BEGIN {printf \"%.2f\", ${APK_SIZE_BYTES}/1048576}")"

echo
echo "=== Local release APK ready (gitignored) ==="
echo "  APK      : ${APK_DST}"
echo "  Size     : ${APK_SIZE_MB} MB (target: <= 30 MB)"
if [[ -f "${APK_DST}.sha256" ]]; then
  echo "  SHA-256  : $(cat "${APK_DST}.sha256")"
fi

BUILD_TOOLS_DIR=""
if [[ -n "${ANDROID_HOME:-}" ]]; then
  BUILD_TOOLS_DIR="$(ls -d "${ANDROID_HOME}"/build-tools/* 2>/dev/null | sort -V | tail -n 1 || true)"
fi
APKSIGNER_BIN="$(command -v apksigner || true)"
if [[ -z "${APKSIGNER_BIN}" && -n "${BUILD_TOOLS_DIR}" && -x "${BUILD_TOOLS_DIR}/apksigner" ]]; then
  APKSIGNER_BIN="${BUILD_TOOLS_DIR}/apksigner"
fi
if [[ -n "${APKSIGNER_BIN}" ]]; then
  echo "==> Verifying APK signature..."
  "${APKSIGNER_BIN}" verify --print-certs "${APK_DST}"
fi

AAPT2_BIN="$(command -v aapt2 || true)"
if [[ -z "${AAPT2_BIN}" && -n "${BUILD_TOOLS_DIR}" && -x "${BUILD_TOOLS_DIR}/aapt2" ]]; then
  AAPT2_BIN="${BUILD_TOOLS_DIR}/aapt2"
fi
if [[ -n "${AAPT2_BIN}" ]]; then
  echo "==> Checking APK manifest compliance (zero INTERNET, non-debuggable, non-testOnly)..."
  BADGING="$("${AAPT2_BIN}" dump badging "${APK_DST}")"
  if echo "${BADGING}" | grep -q "android.permission.INTERNET"; then
    echo "Error: APK unexpectedly requests INTERNET permission!" >&2
    exit 1
  fi
  if echo "${BADGING}" | grep -q "application-debuggable"; then
    echo "Error: APK has android:debuggable=true!" >&2
    exit 1
  fi
  if echo "${BADGING}" | grep -q "testOnly"; then
    echo "Error: APK has android:testOnly=true!" >&2
    exit 1
  fi
fi
