# Bus Donostia · Badator!

Find your stop, see when the bus is due, and set a one-time arrival alert. Badator! is an independent, open-source app for Donostia / San Sebastián with no official affiliation with Dbus. It runs on Android 8.0 or later and is available in Basque, Spanish and English.

[Español](README.es.md) · [Using Badator!](#using-badator) · [Build from source](#build-from-source) · [Contribute](#contribute)

**Google Play** is the intended distribution channel. The project records v1.2.0 in **closed testing (alpha)** for enrolled testers. The next Android iteration is unreleased.

**Historical APK.** The [v1.1.0 GitHub release](https://github.com/IkerGoni/bus-dbus/releases/tag/v1.1.0) is kept for reference. If you installed that APK, uninstall it before switching to Google Play because the builds use different signing keys. Uninstalling clears local favorites and alerts.

## Using Badator!

<p>
  <a href="docs/readme/nearby-stops.png"><img src="docs/readme/nearby-stops.png" width="192" alt="Stops screen with search, favorite stars and walking times to nearby stops"></a>
  <a href="docs/readme/stop-detail.png"><img src="docs/readme/stop-detail.png" width="192" alt="Boulevard 19 stop detail showing the next line 16 bus to Igeldo and an alert button"></a>
</p>

**Find your stop and check arrivals.** Search the built-in stop and line catalog offline, or use your location to find nearby stops. Save the stops and lines you use most. The app fetches arrival times from Dbus over the internet and distinguishes live GPS estimates from timetable times.

<p>
  <a href="docs/readme/new-alert.png"><img src="docs/readme/new-alert.png" width="192" alt="New alert form for Boulevard 19 with five minutes of advance notice selected"></a>
  <a href="docs/readme/my-alerts.png"><img src="docs/readme/my-alerts.png" width="192" alt="My alerts screen showing an active alert for line 16 with edit, delete and pause controls"></a>
</p>

**Set an arrival alert.** Choose a stop, line and how many minutes of notice you want. An alert fires once and expires after seven days if it is still pending. Choose a notification or Alarm mode. Android notification permissions, battery restrictions and connectivity can affect delivery, so background alarms are never guaranteed.

Favorites and alerts are stored on your phone. Location is optional and used on-device. Privacy policies in [English](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-en.html), [Español](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-es.html) and [Euskara](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-eu.html).

## Build from source

Set up JDK 17 and the Android SDK using the [Android build guide](apps/android/README.md). From the repository root, build a debug APK with Gradle.

```bash
cd apps/android
./gradlew assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on an Android device or emulator.

## Contribute

Report a [bug](https://github.com/IkerGoni/bus-dbus/issues/new?template=bug_report.yml) or [share feedback](https://github.com/IkerGoni/bus-dbus/issues/new?template=feedback.yml). For code changes, see the [contribution guide](docs/contributing/README.md) and [repository rules](AGENTS.md). AI-assisted work uses isolated Git worktrees, with the maintainer responsible for architecture, integration and releases.

Badator! is built with Kotlin and Jetpack Compose. It monitors arrivals on-device without a project backend. Kotlin and TypeScript tests use the same [Dbus API fixtures](packages/contracts/fixtures/README.md) to verify the [alert rules](packages/contracts/alert-semantics.md).

- [Android CI](.github/workflows/android.yml) uses Gradle for Android Lint, JVM and Robolectric tests, and a debug APK build.
- [Shared packages CI](.github/workflows/ci.yml) uses Node.js and pnpm for lint, type checking, the public identity check, tests and builds. Run `pnpm run verify:offline` from the repository root after installing dependencies with Node.js 22+ and pnpm.

[Architecture decision](docs/03-architecture/adrs/009-android-nativo-mvp.md) · [Project documentation](docs/README.md) · [Roadmap](docs/08-engineering-plan/ROADMAP.md)

Source code by Iker Goñi Cuesta, under the [MIT license](LICENSE). Stop coordinates © OpenStreetMap contributors (ODbL).
