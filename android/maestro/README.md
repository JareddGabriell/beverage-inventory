# Maestro flows

End-to-end flows that drive the installed debug app on an emulator or a phone. Today there is one: `smoke.yaml` launches the app from a clean state and checks that the first screen shows up. The nightly workflow runs it on an Android 17 (API 37) emulator (`android-e2e` job in `.github/workflows/nightly.yml`).

## Install Maestro

Use the version that CI pins (`MAESTRO_VERSION` in `nightly.yml`), from the official GitHub release, and check the archive against `checksums_sha256.txt` of the same release:

```bash
version=2.13.0
mkdir -p ~/.local/opt/maestro-$version && cd ~/.local/opt/maestro-$version
gh release download cli-$version -R mobile-dev-inc/maestro -p maestro.zip -p checksums_sha256.txt
sha256sum --check checksums_sha256.txt
unzip -q maestro.zip
export PATH="$HOME/.local/opt/maestro-$version/maestro/bin:$PATH"   # add to your shell profile
maestro --version
```

Maestro needs Java 17 or later on the `PATH` (the JDK 25 of the project works). Set `MAESTRO_CLI_NO_ANALYTICS=1` to turn off its usage analytics.

## Run the smoke flow on an emulator

From `android/`, with the Android SDK in `~/Android/Sdk` and an AVD created in Android Studio (Device Manager). The AVD used so far is a Medium Phone on API 37.

```bash
~/Android/Sdk/emulator/emulator -list-avds
~/Android/Sdk/emulator/emulator -avd Medium_Phone_API_37.0 -no-snapshot-save &   # add -no-window to run it headless
adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
./gradlew installDebug
maestro test maestro/smoke.yaml
```

The emulator needs read and write access to `/dev/kvm` (see `docs/dev-environment.md`). A real phone with USB debugging works the same way: `adb devices` must list it, and `./gradlew installDebug` installs on it.

A passing run ends with every step `COMPLETED`. When a step fails, Maestro prints the failed step and saves screenshots and logs under `~/.maestro/tests/`.

## Writing flows

- One flow per user journey, named after it (`count-offline.yaml`, for example).
- Assert what the user sees. User-facing text is pt-BR and lives in `res/values/strings.xml`; a flow that asserts on a text must change with that string.
- Start from a known state (`launchApp` with `clearState: true`), and never depend on real restaurant data or on a real server.
