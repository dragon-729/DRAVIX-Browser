# Installing DRAVIX Browser on Android

## From a GitHub Release (once a release exists)
1. Download `DRAVIX-Browser-<version>.apk` and `SHA256SUMS.txt` from the Release page.
2. Check the file: `sha256sum DRAVIX-Browser-<version>.apk` must match the line in `SHA256SUMS.txt`.
3. Open the APK on the phone and allow installing from this source when asked. Requires Android 8.0 (API 26) or newer and an up-to-date Android System WebView. Private tabs need a recent WebView with multi-profile support.

## Build from source
Needs JDK 17 and the Android SDK (API 35).

    cd android
    gradle wrapper --gradle-version 8.9     # once; commit the wrapper
    ./gradlew :app:testDebugUnitTest :app:assembleDebug

The debug APK is in `android/app/build/outputs/apk/debug/`.

## Signing a release yourself
Create a keystore (`keytool -genkeypair ...`), keep it **outside** the repository, and set `DRAVIX_KEYSTORE_PATH`, `DRAVIX_KEYSTORE_PASSWORD`, `DRAVIX_KEY_ALIAS`, `DRAVIX_KEY_PASSWORD` before `./gradlew :app:assembleRelease :app:bundleRelease`. For GitHub releases, store the keystore as base64 in the repository secret `DRAVIX_KEYSTORE_BASE64` plus the three other secrets, then push a tag like `v0.5.0`. Losing the keystore means updates can no longer be installed over existing installs: back it up.
