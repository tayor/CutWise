# CutWise

Offline 1D linear and 2D sheet-goods cut-list optimizer for workshops.

**Package ID:** `app.cutwise.android` · **License:** `GPL-3.0-or-later` · **100% Offline & FOSS**

## Features

- 1D linear cutting optimizer for boards, trim, extrusions, and pipe stock
- 2D guillotine/sheet-goods nesting optimizer for plywood, MDF, acrylic, and sheet metal
- Configurable blade kerf width, edge trim allowance, and grain direction constraints
- Stock inventory library and reusable project templates
- Interactive cut diagrams with waste percentage and offcut tracking
- Printable workshop cut-sheet PDF export and CSV/JSON project backup and import
- Requires zero Android runtime permissions
- Zero network access: INTERNET and ACCESS_NETWORK_STATE permissions are explicitly removed at build time
- All optimization math runs locally on your device with no ads or tracking

## Privacy & Permissions

- **Zero permissions required**: No camera, storage, location, or network permissions.
- `INTERNET` and `ACCESS_NETWORK_STATE` are explicitly stripped at build time.

- `dependenciesInfo` is disabled (`includeInApk = false`, `includeInBundle = false`) so no encrypted Google Play dependency metadata block is embedded in release APKs.
- Zero Google Play Services, Firebase, analytics, ads, or proprietary SDKs.

## Local Development & Signed APK Build

> Neither signing keystores nor built APKs are ever tracked by git (protected by `.gitignore`).

1. **Generate a release keystore (one-time per app):**
   ```bash
   ./scripts/generate-keystore.sh
   ```
   This creates `signing/cutwise-release.jks` and `keystore.properties` locally (both gitignored) and prints your SHA-256 certificate fingerprint. Back up the `.jks` file and passwords safely.

2. **Build a signed release APK locally:**
   ```bash
   ./scripts/build-local-release.sh
   ```
   The verified APK and `.sha256` checksum are written to `./dist/` (gitignored).

3. **Run unit tests or debug build (no keystore required):**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```

## Automated GitHub Actions Release

1. Push this app directory as its own GitHub repository.
2. Add the 4 signing secrets to **Settings → Secrets and variables → Actions** (or run `./scripts/setup-github-secrets.sh`):
   - `KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 signing/cutwise-release.jks`)
   - `STORE_PASSWORD`: Keystore password
   - `KEY_ALIAS`: Signing key alias (default: `cutwise`)
   - `KEY_PASSWORD`: Key password
3. Tag and push a release:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
   `.github/workflows/release.yml` runs unit tests, builds and signs the release APK, verifies the signature and zero-`INTERNET` manifest policy, and publishes `cutwise-v1.0.0.apk` + `.sha256` on GitHub Releases.

## Store & Fastlane Metadata

Fastlane metadata is ready at `fastlane/metadata/android/en-US/`:
- `title.txt`, `short_description.txt`, `full_description.txt`
- `changelogs/1.txt` (add `<versionCode>.txt` on future releases)
- `images/icon.png` (512×512 PNG) and `images/featureGraphic.png` (1024×500 PNG)
- `images/phoneScreenshots/` — **add 2–8 PNG/JPG screenshots here** (e.g., `1.png`, `2.png`, ...) after installing your built APK, then delete `.gitkeep`.

> **Ready to publish:** `applicationId`, `namespace`, and all source packages are already unified as `app.cutwise.android` with zero manual code changes required. Once published, never change `app.cutwise.android` or your signing key.

## Documentation

- [Privacy Policy](PRIVACY.md) — zero-network guarantee and permission breakdown
- [Changelog](CHANGELOG.md) — release history

## License

This project is licensed under `GPL-3.0-or-later`. See [LICENSE](LICENSE) for the full text.
