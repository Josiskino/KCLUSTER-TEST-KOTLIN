# FieldOps Android

Native Kotlin and Jetpack Compose implementation of the FieldOps recruitment exercise. The app requires Android 10 or later and targets API 35. The build uses SDK Platform 36 for AndroidX compilation.

## Build and verify

With Android SDK Platform 36 and JDK 17+ installed, run:

```sh
./gradlew :domain:test :data:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
node --test backend/server.test.mjs
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug app is identified by `com.josiskino.fieldops`. The seed runs transactionally on the first Room read and contains 24 interventions across six Douala zones, six technicians, and sample checklist rows. Start the app offline to see the technician's list and schematic map. Open a planned intervention, start it, and validate it. Room commits the status and queued operation together. Restore connectivity to let WorkManager drain the queue. Switch to Manager to inspect the updated metrics. Language and role selections are persisted by DataStore.

## Google Maps setup

Copy `.env.example` to `.env` and fill in `GOOGLE_MAPS_API_KEY`. Enable Maps SDK for Android for that key and authorize the APK's application ID and signing SHA-1. Run `./gradlew :app:signingReport` to find the debug fingerprint. The root `.env` is ignored. The Gradle build passes only this client key to the manifest. Keep server-side credentials separate.

The map style resource hides basemap points of interest and transit icons. Intervention pins are rendered from Room. A build without a key uses the schematic map.

## Architecture

| Module | Responsibility |
| --- | --- |
| `domain` | Kotlin models, repository ports, StateFlow-compatible data contracts, and pure KPI calculations |
| `data` | Room schema and transactions, DataStore preferences, demo seed, and synchronization gateway adapters |
| `app` | Compose screens, lifecycle-aware ViewModel state, Maps Compose, WorkManager, FCM, and Koin composition root |

The domain depends on neither Android nor an implementation module. The data module implements domain ports and maps persistence models to domain entities. The Compose layer sends events to a ViewModel and observes a single immutable state. Room is the source of truth for the intervention list, map, outbox and KPIs. The completion rate counts completed interventions over eligible interventions, excluding cancelled entries.

## Shared sync demo

The default build uses a deterministic simulated acknowledgement on the device. To demonstrate distinct sessions, run the provided local Node server and build against it:

```sh
node backend/server.mjs
adb reverse tcp:8787 tcp:8787
./gradlew :app:assembleDebug -PfieldOps.serverUrl=http://127.0.0.1:8787
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The shared build uses application ID `com.josiskino.fieldops.shared` to isolate its data from the standalone demo. For two isolated sessions on one test device, build a second APK with the same server URL and `-PfieldOps.demoInstance=manager`. Its application ID is `com.josiskino.fieldops.manager`.

For multiple USB devices, run `adb -s DEVICE_ID reverse tcp:8787 tcp:8787` for each one. The Android emulator can use `http://10.0.2.2:8787` in its build. Turn the technician's network off, complete an intervention, and reload the app to verify the pending row. After reconnection, a foreground manager installation using the same server picks up the status on the next scheduled refresh. The server stores the current revision per intervention and deduplicates repeated operation IDs. Competing edits based on an old revision return HTTP 409. The sync queue shows both statuses and lets the user retry the local update against the current revision or discard the local queue for that intervention.

Use a fresh app installation and an unused server state file for a clean multi-device demo. The server accepts demo data on loopback and has no identity or production deployment configuration.

## FCM test

1. Create a Firebase Android app for `com.josiskino.fieldops` and place its `google-services.json` in `app/`. Rebuild and install the debug APK.
2. Open Settings, allow notifications on Android 13+, then request and copy the test token. Registration is opt-in.
3. From a trusted sender with permission to send messages to the same Firebase project, submit a high-priority **data-only** FCM HTTP v1 message. Use the following shape and replace the token with the device token.

```json
{
  "message": {
    "token": "DEVICE_TOKEN",
    "android": { "priority": "high" },
    "data": {
      "kind": "urgent",
      "title": "Urgent intervention",
      "body": "Check the new assignment in FieldOps."
    }
  }
}
```

FieldOps uses a separate urgent channel with the requested vibration pattern. Keep FCM sender credentials outside the Android app and repository. The local demo can be built without Firebase configuration.

## Scope and current limits

- The current milestone covers Flutter prototype parity and the native architecture. Checklist editing, photo and signature capture, manager reassignment, a production map tile archive, and the final screen recording remain scenario milestones.
- The offline map is a schematic view of the seeded markers. The Google basemap is available online with an authorized Android SDK key. The schematic also serves as a fallback when the basemap fails to load.
- The shared backend synchronizes demo status changes. The conflict actions apply to status revisions. FCM reception is wired for an opt-in test configuration, with a trusted sender supplied by the test setup.
- Pending and error counts reflect this installation's outbox. The shared server distributes acknowledged statuses.

## AI assistance

OpenAI Codex assisted with architecture planning, implementation, isolated read-only reviews, and verification.
