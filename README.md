# Desk Hub

A personal dashboard and productivity hub for an Android tablet repurposed as a
permanent desk companion. Desk Hub turns an idle tablet into an ambient surface
that shows the time, weather, your calendar and notes at a glance, controls
music, and responds to voice — all while staying offline-first and keeping your
data on the device.

**Ambient-first. Offline-first. Local-first.**

> Status: early active development (`0.1.0`). The app is functional across all
> feature tabs; APIs and data schema may still change. See the open pull
> requests for the next slices landing in `main`.

---

## Table of contents

- [Philosophy](#philosophy)
- [Features](#features)
- [Architecture](#architecture)
- [Tech stack](#tech-stack)
- [Project structure](#project-structure)
- [Integrations and configuration](#integrations-and-configuration)
- [Build and run](#build-and-run)
- [Testing](#testing)
- [Data and privacy](#data-and-privacy)
- [Roadmap](#roadmap)
- [License](#license)

---

## Philosophy

Desk Hub is built around three principles that drive every design decision:

- **Ambient-first** — the device sits on a desk and is glanceable from across
  the room. The UI favours large, legible type, calm colour, and a theme that
  follows the time of day (circadian phases) instead of a hard day/night
  toggle, so the screen never glares at night.
- **Offline-first** — every feature works without a network. The local
  database is the source of truth; remote data (calendar, weather, music) is
  cached and reconciled opportunistically when connectivity returns.
- **Local-first** — there is no Desk Hub backend. The app talks directly to
  third-party APIs from the device, and all user data lives in on-device
  storage. Nothing is sent to a server we operate.

## Features

| Tab | What it does |
|-----|--------------|
| **Home** | Ambient overview: clock, current weather, next events, quick glance at the day. |
| **Agenda** | Day/agenda view of calendar events with recurrence expansion, backed by two-way Google Calendar sync. |
| **Notes** | Fast local notes, stored offline. |
| **Weather** | Current conditions and hourly/short-term forecast from Open-Meteo, with location search. |
| **Spotify** | Now-playing and playback control over the Spotify Web API (play/pause, skip, queue, album art). |
| **Settings** | Theme and schedule preferences, calendar connection, and integration status. |

Cross-cutting capabilities:

- **Voice assistant** — on-device speech-to-text and text-to-speech with a
  rule-based intent parser; create notes, add events and control playback by
  voice, no cloud NLP.
- **Circadian theming** — the palette shifts through day phases on a schedule
  rather than a binary light/dark switch.
- **Opportunistic sync** — a connectivity observer and WorkManager jobs sync
  calendar changes when the network is available, with conflict resolution for
  concurrent edits.

## Architecture

Desk Hub follows a layered, unidirectional architecture (a pragmatic Clean
Architecture) with MVVM on the presentation layer:

```
features (Compose UI + ViewModels)
      |          state flows down, events flow up
      v
  domain  (models, repository interfaces, use-case logic)
      ^
      |          interfaces implemented by
  data    (repository impls, Room, DataStore, Retrofit APIs, sync engines)
```

- **`domain`** — pure Kotlin: models (`Task`, `Note`, `CalendarEvent`,
  `Weather`, playback), repository interfaces, and framework-free business
  rules (recurrence, mapping, conflict policy). No Android dependencies.
- **`data`** — concrete repositories, the Room database, DataStore
  preferences, Retrofit/OkHttp clients per integration, and the calendar sync
  engine/worker. Secrets and tokens are handled here.
- **`features`** — Jetpack Compose screens with per-screen `ViewModel`s that
  expose immutable UI state via `StateFlow` and receive user events. The UI is
  a function of state.
- **`core`** — shared infrastructure: design system (colour palettes,
  typography, spacing, circadian theme), database setup and migrations,
  connectivity, navigation, and utilities.
- **Dependency injection** — manual, via a single `ServiceLocator`
  (`di/ServiceLocator.kt`). No DI framework; wiring is explicit and
  inspectable.

## Tech stack

- **Language:** Kotlin 2.0, coroutines + Flow
- **UI:** Jetpack Compose (Material 3), Compose BOM
- **Persistence:** Room (schema v5, versioned migrations), DataStore Preferences
- **Background work:** WorkManager (calendar sync)
- **Networking:** Retrofit + OkHttp + kotlinx.serialization
- **Images:** Coil
- **Auth / security:** Google Play Services Auth (Google Identity Services),
  AndroidX Security Crypto (encrypted token storage on the Android Keystore)
- **Testing:** JUnit4, kotlinx-coroutines-test, OkHttp MockWebServer, Paparazzi
  (JVM snapshot tests)
- **Build:** Gradle (Kotlin DSL) with a version catalog (`gradle/libs.versions.toml`), KSP

**Platform targets:** `minSdk 26` (Android 8.0), `compileSdk`/`targetSdk 34`.
Optimised for a tablet form factor used as a stationary desk display.

## Project structure

```
desk-hub/
├── app/
│   ├── build.gradle.kts            # module config, BuildConfig fields
│   ├── licenses/                   # bundled third-party asset licenses
│   └── src/
│       ├── main/java/com/deskhub/app/
│       │   ├── core/               # design system, database, navigation, sync, util
│       │   ├── data/               # calendar, spotify, weather, voice, local (Room), repositories
│       │   ├── di/                 # ServiceLocator (manual DI)
│       │   ├── domain/             # models, repository interfaces, business rules
│       │   └── features/           # home, agenda, notes, weather, spotify, settings, voice
│       ├── main/res/               # drawables (weather icons), fonts, themes, strings
│       └── test/                   # unit tests + Paparazzi snapshot goldens
├── gradle/libs.versions.toml       # dependency version catalog
├── build.gradle.kts
└── settings.gradle.kts
```

## Integrations and configuration

Desk Hub works out of the box with no configuration for everything that does
not require a developer account. Two integrations need per-developer setup.

### Weather (Open-Meteo)

No configuration required. Open-Meteo is used for geocoding and forecast and
needs no API key.

### Spotify (optional)

Playback control uses the Spotify Web API with the **Authorization Code + PKCE**
flow (no client secret on the device). The Client ID is a public identifier and
is **not** committed; the build reads it from `local.properties` (git-ignored)
or the `SPOTIFY_CLIENT_ID` environment variable. Without it, the Spotify tab
simply shows as not configured.

1. Create an app in the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard).
2. Add the redirect URI `deskhub://spotify-callback`.
3. Put the Client ID in `local.properties`:

   ```properties
   SPOTIFY_CLIENT_ID=your_client_id_here
   ```

Access/refresh tokens are stored encrypted at rest (Android Keystore via
Security Crypto).

### Google Calendar (optional)

Calendar sync uses Google Identity Services' `AuthorizationClient` to request
narrowly scoped access on-device:

- `calendar.events` — read/write events
- `calendar.calendarlist.readonly` — list calendars for the multi-calendar picker

No OAuth client secret or web client ID is embedded in the app. Authorization is
resolved by Play Services against the OAuth client you configure in the Google
Cloud Console (matched by application package name and signing certificate
SHA-1). To enable sync on your own build:

1. In the Google Cloud Console, enable the **Google Calendar API**.
2. Create an **OAuth 2.0 Android client** for the `com.deskhub.app` package and
   your signing certificate's SHA-1.
3. Configure the OAuth consent screen with the two scopes above.

Access tokens are short-lived and fetched on demand; no refresh token is
persisted on the device.

## Build and run

**Requirements:** JDK 17, Android SDK with API 34, and the Android SDK location
in `local.properties` (`sdk.dir=...`) — Android Studio creates this
automatically.

Build a debug APK:

```bash
# Linux / macOS
./gradlew assembleDebug

# Windows (PowerShell)
.\gradlew.bat assembleDebug
```

Install on a connected device/emulator:

```bash
./gradlew installDebug
```

Or open the project in Android Studio (Koala or newer) and run the `app`
configuration.

## Testing

Unit and snapshot tests run entirely on the JVM — no device or emulator needed.

```bash
# Run all unit + snapshot tests
./gradlew test

# Verify Paparazzi snapshots against the committed goldens
./gradlew verifyPaparazziDebug

# Re-record golden snapshots after an intentional UI change
./gradlew recordPaparazziDebug
```

Coverage spans repository logic, sync and conflict resolution, weather caching
and time-zone handling, recurrence expansion, the voice intent parser, and the
design system. Paparazzi renders each screen in day and night phases and
compares against committed PNG goldens under
`app/src/test/snapshots/`.

## Data and privacy

- All user content (tasks, notes, events, cached weather, preferences) is stored
  **only on the device** (Room + DataStore).
- There is **no Desk Hub server**. The app communicates directly with Open-Meteo,
  Spotify and Google from the device.
- Third-party tokens are encrypted at rest using the Android Keystore.
- The app requests only the permissions it needs: `INTERNET`,
  `ACCESS_NETWORK_STATE` (opportunistic sync) and `RECORD_AUDIO` (voice).

## Roadmap

This is an evolving personal project. Near-term directions include broadening
the voice command set, richer Home widgets, and finalising the target tablet
hardware profile. Track upcoming work through the repository's open pull
requests and issues.

## License

Desk Hub is released under the [MIT License](LICENSE).

The bundled **Rubik** font keeps its own license (SIL Open Font License 1.1),
included under [`app/licenses/`](app/licenses/). The weather icons are original
vector drawables shipped under the project's MIT license.
