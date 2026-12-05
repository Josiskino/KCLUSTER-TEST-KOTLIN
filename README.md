# FieldOps Android

Field operations app for the native Android recruitment exercise. Kotlin, Jetpack Compose, Material 3, Room, WorkManager, Maps Compose, CameraX, FCM, Glance and DataStore. Requires Android 10 or later, targets API 35 and compiles against SDK Platform 36.

The APK runs as a standalone simulation by default. On first launch Room seeds 36 interventions and 12 technicians across twelve Douala zones. The first crew of six works today's morning schedule. The second crew is timed from the moment of seeding, so its missions are upcoming or already completed instead of overdue.

## Build

With Android SDK Platform 36 and JDK 17+ installed, point Gradle to the SDK with `ANDROID_HOME` or `sdk.dir` in `local.properties`:

```sh
./gradlew :domain:test :data:testDebugUnitTest :app:lintDebug :app:assembleDebug
node --test backend/server.test.mjs
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`:data:testDebugUnitTest` runs on Robolectric. It covers every Room migration, the repository (queue order, retries, 409 conflicts, rejections, evidence retention and seeding) and the route polyline decoder.

### Release build

`./gradlew :app:assembleRelease` produces a shrunk R8 build. Create an ignored `key.properties` at the repository root to sign it. Without it the APK stays unsigned. It never falls back to the debug key.

```properties
storeFile=keystore/fieldops-release.jks
storePassword=...
keyAlias=fieldops
keyPassword=...
```

Set the version with `-PfieldOps.versionCode=2 -PfieldOps.versionName=1.1`. Cloud backup and device transfer exclude the database, preferences and evidence files.

See the [scenario delivery plan](docs/superpowers/plans/2026-12-05-fieldops-scenarios.md) for the baseline, implementation and acceptance checks.

## Architecture

| Module | Responsibility |
| --- | --- |
| `domain` | Kotlin domain types, repository ports, KPI and scheduling rules |
| `data` | Room migrations and transactions, private evidence files, DataStore, seed, sync and route adapters |
| `app` | Compose screens and ViewModel, Maps, CameraX, signature pad, WorkManager, FCM and Glance widgets |
| `backend` | Loopback demo server, revisioned mutations, evidence uploads, event stream, route proxy and push dispatch |

Compose emits events and reads StateFlow. Room drives every screen and the widgets. The role menu in the app bar, or the switch in Settings, changes the workspace and confirms it with a message. The demo technician chosen in Settings decides which missions are visible and which device receives pushes. Both choices survive a restart.

## Workspace

The bottom bar has five tabs: List (Overview for a manager), Map, Calendar, Sync and Settings.

- **List**: search by client, reference or area, filter with the sliding tab control, swipe a scheduled card to start it. Urgent and high priorities and the sync state appear as badges.
- **Mission**: site, instructions and an in-app **Directions** screen, checklist, before and after photo tiles, auto-saved observations and a closure button pinned to the bottom with what is still missing.
- **Map**: mission pins in the status colours with a legend. It stays loaded behind the other tabs so it opens instantly.
- **Calendar**: month picker, swipeable week strip and an hourly agenda. Missions in the same hour stack vertically and show the technician to a manager.
- **Overview** (manager): completion ring, pending and error counts, status distribution and progress per technician.
- **Settings**: profile card and role switch, language, technician profile or team, push notifications, diagnostics and version. Each entry opens its own page outside the tab bar. A manager's **Team** page is an alphabetical contact list with search and an A to Z index. **Locate** centres the map on a technician with a radar pulse.

## Scenario 1 — Technician offline

1. Select Technician and a demo technician in Settings. The default technician is Paul.
2. Enable airplane mode. Search or filter the list, open an intervention from the list, the map or the calendar and start it with a swipe or the mission button.
3. Check all tasks and take a before or after photo in the full-screen camera. Observations save as you type. One photo is required and the second is optional.
4. Enter the client's name, sign on the pad, then hold the button to validate. The app writes the signature and the completed status with the outbox entry, then plays a confirmation haptic. Wait for the pending badge.
5. Restart the app offline and verify the checklist, evidence and pending status.

## Google Maps and routes

Copy `.env.example` to `.env` and set `GOOGLE_MAPS_API_KEY`. Enable Maps SDK for Android and the Routes API, and authorize the application's package and signing SHA-1. Run `./gradlew :app:signingReport` for the debug certificate. The key is injected into the Android manifest. The root `.env` is ignored.

Map styling hides default points of interest and transit icons. Pins use Room data. If Google Maps is unavailable, the app shows an offline schematic with seeded coordinates.

**Directions** opens an in-app route screen. It requests foreground location, then draws the driving route with its distance and duration. A shared build asks the demo backend first when it runs with `FIELDOPS_ROUTES_API_KEY`. Otherwise the app calls the Routes API with the Maps key and sends its package name and signing certificate, so the key can stay restricted to the app. **Open navigation** hands the trip to Google Maps for turn-by-turn guidance. Route coordinates remain in memory.

## Scenarios 2 and 3 — Shared sync and supervision

Run the loopback backend first, then install two isolated variants. Set a distinct `FIELDOPS_STATE_FILE` when starting a clean demo.

```sh
node backend/server.mjs
adb reverse tcp:8787 tcp:8787
./gradlew :app:assembleDebug -PfieldOps.serverUrl=http://127.0.0.1:8787
adb install -r app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDebug -PfieldOps.serverUrl=http://127.0.0.1:8787 -PfieldOps.demoInstance=manager
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The variants are `com.josiskino.fieldops.shared` and `com.josiskino.fieldops.manager`. For two USB devices, apply `adb -s DEVICE_ID reverse tcp:8787 tcp:8787` to each. An Android emulator can use `http://10.0.2.2:8787`.

- Return online after completing work in airplane mode. Android validates Internet connectivity and the app shows a short banner and haptic on network loss and recovery. WorkManager drains queued operations, and the Sync tab and a local notification report progress. Before confirming a closure, the backend accepts idempotent photo and signature uploads.
- The manager overview reacts to Room data. Online shared builds subscribe to a server event stream and pull acknowledged revisions on each notification and reconnection. The completion rate excludes cancellations. The status distribution uses all interventions. Pending and error counts describe the current Room data.
- On the manager map, filter **Overdue** or **Errors** and tap a zone, or switch to **Technicians** and tap a technician. Zones show an overdue count. The technician sheet lists assignments and the last activity from demo data. A scheduled synced intervention may be reassigned. A stale operation gets HTTP 409. The Sync tab shows local and server statuses and the server assignment. Retry is available for compatible status and assignment revisions. Keeping the server version retains the captured files locally. A change the server rejects (HTTP 4xx) can be sent again or discarded. Discarding drops the queued changes for that intervention, restores its last acknowledged state and removes the unsent signature. Photos remain for a new closure.
- Photos and signatures stay on the device for seven days after a closure the shared server acknowledged, then the sync worker deletes the files and keeps the closure record. Standalone builds keep them. Unreferenced files older than a day are removed.

## Home screen widgets

Three widgets are available in the launcher widget picker. **My day** (4×2) and the two 2×2 widgets fit together on one home screen page, and each can be resized smaller.

- **My day**: completion ring, next intervention, sync state, and **Directions** and **Open list** shortcuts.
- **Urgent**: the next unaccepted urgent mission with its deadline and an **Accept** button.
- **To sync**: pending changes and the time of the last successful sync.

They refresh after app state and WorkManager changes.

## FCM setup and test

Register the variant application IDs in one Firebase project and put the matching `google-services.json` in `app/`. For multiple variant IDs, include a client entry per package in the file. Rebuild. The local Firebase configuration is ignored by Git.

```sh
npm ci --prefix backend
FIELDOPS_FIREBASE_PROJECT=YOUR_PROJECT_ID node backend/server.mjs
```

The backend uses Google Application Default Credentials with permission to send FCM messages. In both installations, choose different demo technicians, turn on push notifications in Settings and grant Android notification permission. The app obtains a token after opt-in and registers the installation and technician with the shared server. Registration is reconciled when opening the app, changing technician or rotating the token. Turning push off removes the registration on the next connected worker run.

Reassign a scheduled intervention from the first technician to the second and wait for the server commit. The old technician receives a withdrawal. The new technician receives a high-priority urgent alert with the FieldOps status icon, the mission reference, client, area and deadline, and two buttons:

- **Accept** opens the mission and queues the acceptance, which is independent of starting work.
- **View on map** opens the technician map on the mission.

Urgent alerts use a dedicated channel and vibration waveform. Android and user channel settings govern delivery and vibration.

For a direct test, Settings > Support copies the FCM token, and debug builds also log it under the `FieldOpsPush` tag. Send an urgent alert with:

```sh
FIELDOPS_FIREBASE_PROJECT=YOUR_PROJECT_ID node backend/send-test-push.mjs TOKEN job-6 tech-2
```

Choose a job assigned to the demo technician selected on the device.

## Verification

The domain and data unit tests, Android lint, debug and release assembly and the Node integration tests pass. On a Samsung running Android 13:

- The styled Google map, calendar, team list, settings pages, radar pulse and route screen rendered as described.
- In airplane mode the technician checklist survived force-stop and relaunch.
- A shared backend reassignment sent an urgent alert and a withdrawal through Firebase to two installations.
- A direct FCM test push displayed the custom alert. Its **Accept** and **View on map** destinations opened the mission and the map.
- The three widgets rendered on one home screen page and **Directions** opened the route screen.

A full camera and signature walkthrough on the redesigned screens and a drawn route with location granted remain to be checked on a device.

## Limits and AI assistance

- The local server is a two-session demo with sample data. The test brief uses a role selector without accounts. A deployed multi-user service requires authenticated identities, server authorization and tenant scoping.
- The offline map renders seeded positions on a schematic. Supervisor technician positions and last-activity timestamps are seeded, with no live GPS tracking. Pending work on an offline phone becomes visible to other devices after synchronization.
- The app preserves evidence on a conflict and prevents a stale technician from replacing a newer assignment. Automatic field-by-field merge for concurrent schedule or evidence edits is pending.
- The standalone build acknowledges writes locally. Shared testing and targeted push require the local server.
- AI assistants were used during development. OpenAI Codex assisted with planning, implementation, independent code reviews and verification. Anthropic's Claude, through Claude Code, assisted with the audit, tests and migrations, the interface redesign, push notifications, widgets and on-device verification.
