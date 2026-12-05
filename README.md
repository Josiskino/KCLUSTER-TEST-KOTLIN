# FieldOps Android

Field application for the native Android recruitment exercise. Kotlin, Jetpack Compose, Material 3, Room, WorkManager, Maps Compose, CameraX, FCM and DataStore. Requires Android 10 or later, targets API 35 and compiles against SDK Platform 36.

## Build

With Android SDK Platform 36 and JDK 17+ installed, point Gradle to the SDK with `ANDROID_HOME` or `sdk.dir` in `local.properties`:

```sh
./gradlew :domain:test :data:testDebugUnitTest :app:lintDebug :app:assembleDebug
node --test backend/server.test.mjs
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`:data:testDebugUnitTest` runs the Room migration tests and the repository tests (queue order, retries, 409 conflicts, rejections and evidence retention) on Robolectric.

### Release build

`./gradlew :app:assembleRelease` produces a shrunk R8 build. Create an ignored `key.properties` at the repository root to sign it. Without it the APK stays unsigned. It never falls back to the debug key.

```properties
storeFile=keystore/fieldops-release.jks
storePassword=...
keyAlias=fieldops
keyPassword=...
```

Set the version with `-PfieldOps.versionCode=2 -PfieldOps.versionName=1.1`. Cloud backup and device transfer exclude the database, preferences and evidence files.

The APK defaults to a standalone simulation. Room seeds 24 interventions across six Douala zones and six technicians on first run. See the [scenario delivery plan](docs/superpowers/plans/2026-12-05-fieldops-scenarios.md) for the baseline, implementation and remaining acceptance checks.

## Architecture

| Module | Responsibility |
| --- | --- |
| `domain` | Kotlin domain types, repository ports, KPI and scheduling rules |
| `data` | Room migrations and transactions, private evidence files, DataStore, seed and HTTP adapters |
| `app` | Compose and ViewModels, Maps, CameraX, signature canvas, WorkManager, FCM and Glance |
| `backend` | Loopback demo server, revisioned mutations, evidence uploads, event stream and push dispatch |

Compose emits events and reads StateFlow. Room drives the list, map, detail, sync queue, supervision and home widget. The role selector changes the active workspace. The demo technician selected in Settings determines assignment visibility and push registration, independently of the displayed role. Both preferences survive restart.

## Scenario 1 — Technician offline

1. Select Technician and a demo technician in Settings. The default technician is Paul.
2. Enable airplane mode. Search or filter the list, open an intervention on the map or in the calendar and start it from the list with a swipe or the detail button.
3. Check all tasks and take a before or after photo. Save any observations. One photo is required and the second slot is optional.
4. Enter the client's name, draw a signature, then hold to validate. The app writes the signature and the completed status with the outbox entry, then requests a confirmation haptic. Wait for the pending badge.
5. Restart the app offline and verify the checklist, evidence and pending status.

## Google Maps and routes

Copy `.env.example` to `.env` and set `GOOGLE_MAPS_API_KEY`. Enable Maps SDK for Android and authorize the application's package and signing SHA-1. Run `./gradlew :app:signingReport` for the debug certificate. The key is injected into the Android manifest. Restrict the client key for the APKs that will use it. The root `.env` is ignored.

Map styling hides default points of interest and transit icons. Pins use Room data. If Google Maps is unavailable, the app shows an offline schematic with seeded coordinates. The mission sheet can open directions in Google Maps.

**Directions** on a mission opens an in-app route screen. It requests foreground location, then draws the driving route, distance and duration. A shared build asks the demo backend first when it runs with `FIELDOPS_ROUTES_API_KEY`. Otherwise the app calls the Routes API with the Maps key and sends its package name and signing certificate, so the key can stay restricted to the app. Enable the Routes API for that key. **Open navigation** hands the trip to Google Maps for turn-by-turn guidance. Route coordinates remain in memory.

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

- Return online after completing work in airplane mode. Android validates Internet connectivity and the app displays a transient banner and haptic on network loss and recovery. WorkManager drains queued operations and the in-app queue and local notification report progress. Before confirming a closure, the backend accepts idempotent photo and signature uploads.
- The manager dashboard reacts to Room data. Online shared builds subscribe to a server event stream and pull acknowledged revisions on each notification and reconnection. The completion denominator excludes cancellations. The status distribution uses all interventions. Pending and error counts describe the current Room data.
- Open the manager map, choose **Overdue**, and tap a zone or switch to **Technicians** and tap a technician. The technician sheet shows current assignments and the last activity from demo data. A scheduled synced intervention may be reassigned. A stale operation gets HTTP 409. The queue shows local and server statuses and the server assignment. Retry is available for compatible status and assignment revisions. Keeping the server retains the captured files locally. A change the server rejects (HTTP 4xx) can be sent again or discarded. Discarding drops the queued changes for that intervention, restores its last acknowledged state and removes the unsent signature. Photos remain for a new closure.
- Photos and signatures stay on the device for seven days after a closure the shared server acknowledged, then the sync worker deletes the files and keeps the closure record. Standalone builds keep them. Unreferenced files older than a day are removed.
- Three home screen widgets are available in the launcher widget picker. **My day** shows the completion ring, the next intervention, the sync state and **Directions** and **Open list** shortcuts. **Urgent** shows the next unaccepted urgent mission with an **Accept** button. **To sync** counts pending changes and the last successful sync. They refresh after app state and WorkManager changes.

## FCM setup and test

Register the variant application IDs in one Firebase project and put the matching `google-services.json` in `app/`. For multiple variant IDs, include a client entry per package in the file. Rebuild. The local Firebase configuration is ignored by Git.

```sh
npm ci --prefix backend
FIELDOPS_FIREBASE_PROJECT=YOUR_PROJECT_ID node backend/server.mjs
```

The backend uses Google Application Default Credentials with permission to send FCM messages. In both installations, choose different demo technicians, opt into notifications and grant Android notification permission. The app obtains a token after opt-in and registers the installation and technician with the shared server. Registration is reconciled when opening the app, changing technician or rotating the token. Disabling push removes the registration on the next connected worker run.

Reassign a scheduled intervention from the first technician to the second and wait for the server commit. The old technician receives a withdrawal. The new technician receives a high-priority assignment with **Accept** and **View on map** actions. Acceptance is independent of starting work and is queued for synchronization. Urgent alerts use a dedicated channel and vibration waveform. The alert carries the FieldOps icon and two buttons: **Accept** opens the mission and queues the acceptance, **View on map** opens the technician map on it. Android and user channel settings govern delivery and vibration. The Settings screen can also copy the token for a direct data-only FCM diagnostic; debug builds also log it under the `FieldOpsPush` tag. Send a test alert with `FIELDOPS_FIREBASE_PROJECT=YOUR_PROJECT_ID node backend/send-test-push.mjs TOKEN job-6 tech-2`, choosing a job assigned to the selected demo technician.

## Verification

Gradle domain and data unit tests, Android lint, debug assembly and all Node integration tests passed. A Samsung running Android 13 rendered the styled Google map. In airplane mode the technician checklist survived force-stop and relaunch. A shared backend reassignment sent an urgent alert and a withdrawal through Firebase to two separate installations on that phone. Notification actions were present on the urgent alert. Device verification of the action result, full photo and signature walkthrough, optional Routes endpoint and installed widget is pending.

## Limits and AI assistance

- The local server is a two-session demo with sample data. The test brief uses a role selector without accounts. A deployed multi-user service requires authenticated identities, server authorization and tenant scoping.
- The offline map renders seeded positions on a schematic. Supervisor technician positions and last-activity timestamps are seeded, with no live GPS tracking. Pending work on an offline phone becomes visible to other devices after synchronization.
- The app preserves evidence on a conflict and prevents a stale technician from replacing a newer assignment. Automatic field-by-field merge for concurrent schedule or evidence edits is pending.
- The standalone build acknowledges writes locally. Shared testing requires the local server. In-app routes and targeted push require their separate server configuration.
- OpenAI Codex assisted with planning, implementation, independent code reviews and verification.
