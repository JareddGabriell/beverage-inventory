# Maestro flows

End-to-end flows that drive the installed debug app on an emulator or a phone:

- `smoke.yaml` launches the app from a clean state and checks that the first screen, the login, shows up.
- `sign-in.yaml` signs in on the dev server, restarts the app in airplane mode and checks that it opens with the cached session. It is the check of the Keystore cipher that encrypts the session, which the JVM tests replace with a fake (#53).
- `count-offline.yaml` creates a supplier with two products, finds them with the search of the count, counts one of them in airplane mode, restarts the app and checks that the count is still there and is sent once the connection is back (#65, #119).

They run locally only: a CI job on an emulator never passed on the hosted runners (issue #25). Run them before a release.

## Install Maestro

Use the version the project was checked with, from the official GitHub release, and check the archive against `checksums_sha256.txt` of the same release:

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

## Run the sign-in flow

It needs the server in dev mode on the development machine (the debug build calls `http://10.0.2.2:8080/`, see `docs/dev-environment.md`) and a user to sign in as. On a fresh database, create the manager in the app ("Criar conta de gerente"): the install code is in the server log at startup, and the email code in Mailpit (`docs/dev-environment.md`, "Email in dev mode"). Then pass the credentials to Maestro, never in the flow file:

```bash
maestro test -e USERNAME=<username> -e PASSWORD=<password> maestro/sign-in.yaml
```

The flow turns airplane mode on and back off at the end. If it fails in between, turn it off by hand (`adb shell cmd connectivity airplane-mode disable`).

## Run the offline count flow

It needs the same server as the sign-in flow, and the manager's credentials, because it creates its own supplier. Each run leaves one more supplier, named `Maestro` and a number, on the dev server:

```bash
maestro test -e USERNAME=<username> -e PASSWORD=<password> maestro/count-offline.yaml
```

It turns airplane mode on and off too, so the same applies if it fails in between.

## Writing flows

- One flow per user journey, named after it (`count-offline.yaml`, for example).
- Assert what the user sees. User-facing text is pt-BR and lives in `res/values/strings.xml`; a flow that asserts on a text must change with that string.
- Start from a known state (`launchApp` with `clearState: true`), and never depend on real restaurant data or on a real server. A flow that needs the dev server says so, and takes its credentials as `-e` parameters.
