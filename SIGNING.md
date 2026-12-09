# Signing Status Vault for release

## Short answer

No, a signed release APK cannot be built yet.

The signing wiring now exists in `android/app/build.gradle` and is guarded, so builds keep working without it. No `android/keystore.properties` file means an unsigned release. An incomplete file fails the build fast. The release build only uses signing when `android/keystore.properties` exists and has all four keys filled in.

Still missing:

- A release keystore file.
- Its passwords and key alias, filled in locally in `RELEASE-SECRETS.md`.
- `android/keystore.properties` with those values; this is the file Gradle reads at build time.
- A Play Console decision: direct APK install, or publishing to Play.

`RELEASE-SECRETS.md` is the gitignored local worksheet where you type your actual values. It is never committed. `android/keystore.properties` is also gitignored and holds the four values Gradle needs at build time; copy them there from `RELEASE-SECRETS.md`. This committed file holds instructions only, with blank guidance below.

## Fill these in

Fill your actual values in `RELEASE-SECRETS.md`, not in this file. `RELEASE-SECRETS.md` is gitignored, so it does not exist on a fresh clone. Create it locally first, copying these fields, then fill in your values there. Suggested keystore path in the table below is repo-relative, `android/release.keystore`, or a backed up location outside the repo. Commands in this file run from the repo root.

| Field (in RELEASE-SECRETS.md) | Value |
|---|---|
| storeFile | |
| storePassword | |
| keyAlias | |
| keyPassword | |
| Key validity years (keytool `-validity`) | |
| dname CN (owner name) | |
| dname OU (organisational unit) | |
| dname O (organisation) | |
| dname L (city) | |
| dname ST (state) | |
| dname C (country code) | |

NEVER put real passwords in this file or anywhere committed to git. Passwords go only in the gitignored local files `RELEASE-SECRETS.md` (your worksheet) and `android/keystore.properties` (what Gradle reads).

## Generate the keystore

Replace every placeholder with the values you filled in `RELEASE-SECRETS.md`.

Run this from the repo root:

```sh
keytool -genkeypair -v -keystore android/release.keystore -alias <KEY_ALIAS> -keyalg RSA -keysize 2048 -validity <KEY_VALIDITY_YEARS> -dname "CN=<OWNER_NAME>, OU=<ORGANISATIONAL_UNIT>, O=<ORGANISATION>, L=<CITY>, ST=<STATE>, C=<COUNTRY_CODE>"
```

Keytool will prompt for the key store password and the key password. Use strong passwords and keep them somewhere safe and offline.

## Create android/keystore.properties

Create the file `android/keystore.properties` with this template, copying the four signing values from `RELEASE-SECRETS.md`. The file is already gitignored. The `storeFile` value `../release.keystore` is relative to `android/app/`, so it assumes the keystore sits in `android/`.

```properties
storeFile=../release.keystore
storePassword=<KEY_STORE_PASSWORD>
keyAlias=<KEY_ALIAS>
keyPassword=<KEY_PASSWORD>
```

## Restrict file permissions

Run this from the repo root after creating the files above. Adjust the keystore path if yours is elsewhere.

```sh
chmod 600 RELEASE-SECRETS.md android/keystore.properties android/release.keystore
```

## Build and verify

```sh
bun run build
bunx cap sync android
cd android && ./gradlew assembleRelease
cd android && ./gradlew bundleRelease
apksigner verify --print-certs android/app/build/outputs/apk/release/app-release.apk
adb install android/app/build/outputs/apk/release/app-release.apk
```

Run `bundleRelease` instead of, or as well as, `assembleRelease` if publishing to Play. The Play bundle lands at `android/app/build/outputs/bundle/release/app-release.aab`.

## Warnings

- An incomplete `android/keystore.properties` now fails the build fast with an explanatory error. Complete all four keys, or remove the file to build unsigned.
- `versionName` is derived from `package.json` automatically. `versionCode` in `android/app/build.gradle` is bumped manually per release.
- The debug keystore at `~/.android/debug.keystore` is not for release. Never ship a release signed with it.
- Losing the keystore or its passwords means you can never update the app again with the same signing key. Back the keystore and the passwords up somewhere safe and offline.
- If publishing to Play, Play manages the app signing key and the keystore above is your upload key. Keep it for every future upload.

## Checklist

- [ ] Decide the keystore location. Create `RELEASE-SECRETS.md` locally if it does not exist yet (it is gitignored, so a fresh clone will not have it), copy the fields into it, and fill in your actual values there, without writing real passwords in this committed file.
- [ ] Generate the keystore with the `keytool` command above.
- [ ] Back up the keystore file and both passwords somewhere safe and offline.
- [ ] Create `android/keystore.properties` from the template above, copying the values from `RELEASE-SECRETS.md`.
- [ ] Run `chmod 600 RELEASE-SECRETS.md android/keystore.properties android/release.keystore` from the repo root.
- [ ] Decide whether this is a direct APK install or a Play Console upload.
- [ ] Run `bun run build` and `bunx cap sync android`.
- [ ] Run `./gradlew assembleRelease` (and `bundleRelease` for Play).
- [ ] Verify the APK with `apksigner verify --print-certs`.
- [ ] Install and test on a device with `adb install`.
