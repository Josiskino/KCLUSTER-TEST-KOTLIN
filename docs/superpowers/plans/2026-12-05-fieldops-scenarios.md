# FieldOps Scenario Delivery Plan

**Goal** — Deliver the three Android field scenarios with Flutter-aligned visuals, a simplified Google basemap, and reliable offline changes.

**Architecture** — Compose and Android adapters depend on domain contracts. Room is the canonical read source for list, map, sync, dashboard, and widget. Remote changes enter Room through the repository. Write commands update local state and the outbox atomically.

**Stack** — Kotlin, Compose Material 3, ViewModel and StateFlow, Room, DataStore, WorkManager, Maps Compose, CameraX, Compose Canvas, FCM, and the existing Node demo backend. Android 10 minimum and API 35 target. Glance serves the optional home screen widget.

## Baseline audit

| Requirement | Baseline at `8c0b788` | Acceptance gap |
| --- | --- | --- |
| Role switch | Header selector persisted by DataStore. Technician view is fixed to Paul, manager sees all. | Choose a demo technician per installation for targeted messages. |
| Offline list and map | Room-backed scopes, 24 Douala interventions, six technicians, schematic offline pins. | Search, state filters, swipe, map summary, offline geographic detail. |
| Offline closure | Start and complete persist status and outbox. Completion haptic follows the write. | Required checklist, CameraX photos, observations, signature, restart test. |
| Sync | Ordered revisioned outbox, stable acknowledgement IDs, WorkManager retry and startup recovery. | Per-item progress, media upload, compatible field merge, permanent error handling. |
| Notification | Local sync summary, optional FCM test token and urgent channel with a vibration pattern. | Token association, assignment actions, targeted send, tested vibration. |
| Supervision | Room-driven counts, completion, status distribution and per-technician bars. Demo server polled every five seconds in foreground. | Staleness, overdue grouping, technician sheet, clusters, assignment and realtime delivery. |
| Android bonus | Dark theme. | Glance, optional Material You, predictive back, Compose tests and shared transition. |

## Implementation checkpoint

| Workstream | Delivered | Remaining acceptance work |
| --- | --- | --- |
| Workspace and cartography | Flutter-aligned Android navigation and typography, mission search and filters, swipe start, styled Google Maps and a Room-backed offline schematic with mission selection. Optional in-app Routes API and external directions. | Verify an in-app driving route with a dedicated server key. Evaluate a licensed geographic offline basemap. |
| Technician workflow | Room-backed checklist and observations, before/after CameraX slots, Compose Canvas signature with name and time, guarded closure and atomic outbox. Existing rows survive upgrades. | Run camera capture and signature as one complete airplane-mode device walkthrough. Exercise per-job checklist templates and include signing coordinates only with an actual fix. |
| Connectivity and sync | Validated network transitions, top banner and haptic, WorkManager progress, idempotent evidence uploads, preserved deferred completion on equivalent START conflict and assignment-safe conflict retry. | Automatic field-level merge of concurrent schedule and evidence edits. Verify a failed media recovery and progress on device. |
| Supervisor and push | Room KPIs, live shared revisions, overdue filters and zone grouping, technician sheets, versioned reassignment, opt-in FCM token registration, and separate new and previous technician alerts. Android notification actions accept and open the mission on the map. | Track real last activity if the exercise goes beyond demo data. Verify all notification actions and vibration against device settings. |
| Android bonus and delivery | Dark mode, Glance widget provider, debug APK and English commit history. | Confirm widget behavior on the launcher and record the final walkthrough of up to three minutes. Material You, predictive back and shared transitions are optional. |

## 1. Workspace and cartography

- [ ] Match the Flutter Android navigation, role selector, typography, cards and light palette in `app/.../presentation` and `MainActivity.kt`. Preserve a sync destination and localized labels.
- [ ] Read the Android SDK key from a gitignored root `.env`. Only the manifest receives the key. Document package and SHA-1 restrictions for each build. Keep production and Routes credentials outside the app.
- [ ] Replace osmdroid with Maps Compose in `InterventionsMap.kt`. Hide basemap POIs and transit icons via a raw JSON resource. Render colored Room-backed pins and open a summary sheet by intervention ID. Use the locally rendered map when offline, unconfigured, or map loading fails. Add a licensed offline geographic basemap if the schematic lacks enough field detail.
- [ ] Add search by reference, client and area and filters for all, scheduled and in-progress missions. Add swipe-to-start with a button alternative for accessibility.
- [ ] Request foreground location on route request. Route via a backend endpoint that returns a driving polyline, distance and duration. Keep the server Routes key separate and restrict endpoint requests and quotas. Cancel stale lookups when selection changes. Show clear offline, permission-denied and location-unavailable states.
- [ ] Compare list, map and sheet on a phone and at large font scale. Confirm that a fresh airplane-mode install displays intervention pins and a usable selected summary. Verify Google attribution and map authorization on a physical device.

## 2. Technician workflow

- [ ] Define typed checklist, draft and evidence commands in `domain`. Migrate Room without destroying existing interventions or the outbox. Track item order, required items and optional readings. Seed checklist templates by intervention type and copy them into each mission.
- [ ] Persist checklist changes and observations as the technician edits. Store CameraX JPEG files in app-private storage with stable IDs and capture metadata. Support before and after previews, removal and camera permission denial. Use atomic file promotion and remove abandoned temporary files.
- [ ] Capture strokes in Compose Canvas and store the signature with signer name, signing time and actual coordinates when available. Require an in-progress intervention, required checklist items, a photo and a signed record before closure. Make a long press confirm closure, with an accessible alternative.
- [ ] Finalize the draft, completed state and immutable outbox payload in one Room transaction. Vibrate after the transaction returns successfully. Verify in airplane mode through process death and relaunch, including retained photo and signature.

## 3. Connectivity, sync and FCM

- [ ] Publish validated Internet state from `ConnectivityMonitor` and distinguish it from backend reachability. Surface a temporary animated top banner and haptic once per loss and restoration. Keep pending counts visible in the sync view after the banner disappears.
- [ ] Extend `SyncGateway`, the repository and Node backend to upload evidence idempotently by ID and checksum. Replay in order per intervention, preserving operation identity on ambiguous failures. Retry network or server failures with backoff and surface permanent failures.
- [ ] Emit progress as each operation settles in both the in-app queue and local notification. Compare base, local and received server snapshots on 409. Merge compatible changes, such as checklist plus rescheduled slot, and keep a cancellation or reassignment conflict explicit. Preserve captured files when accepting the server.
- [ ] Link one installation to a demo technician independently of the selected display role. On enabling notifications, request permission and retrieve and register the FCM token. Reconcile rotation, technician changes, opt-out and expired tokens. Register actual Android application IDs in Firebase.
- [ ] Send high-priority targeted urgent messages from a trusted backend after assignment commit. Give each event a durable ID and a unique notification. Implement Accept as an idempotent command distinct from Start. Open the targeted map summary from cold and warm starts. Deduplicate retries and verify the distinct urgent haptic in the background.
- [ ] Exercise no network, captive portal, network restored with backend down, duplicate acknowledgement, concurrent edit, local notifications disabled, and expired FCM token.

## 4. Supervisor and release

- [ ] Compute KPIs from injected domain rules and Room flows. Completion is completed divided by total less cancelled. Pending and error count one intervention each. Status share uses total including cancelled. Handle empty cohorts. Add an animated ring and error alert.
- [ ] Use Douala time for the day and slot rules. Flag scheduled jobs after the start of their slot and in-progress jobs after the slot end. Aggregate overdue jobs by zone and technician. Use last reported activity and timestamped location when available. Make stale or absent data visible.
- [ ] Show status clusters and filters on the manager map. Open zone and technician detail sheets with scoped missions. Reassign by versioned command and show candidate workload and availability based on known data.
- [ ] Commit reassignment and both notification events together on the backend. Server state moves the job from the previous technician to the new one. Confirm it survives retries and preserves offline edits in a conflict. Deliver an urgent assignment and a withdrawal to their respective recipients.
- [ ] Propagate acknowledged changes to online managers through a reconnectable server event stream, using Room and revision-based catch-up. Show pending/error counts for the current local dataset and identify any last-reported remote sync telemetry. An offline phone's unreported changes cannot appear remotely.
- [ ] Add the Glance widget using Room for daily progress, next job, pending count and urgent assignment. Verify an update on the launcher following sync and assignment. Keep dark mode and treat the other Android polish items as bonus.
- [ ] Test all three scenarios in order on Android 10+ and across two installations with real airplane mode and FCM. Run Gradle tests, lint and APK assembly, plus Node tests. Record a video of up to three minutes and publish a debug APK, reproducible seed and English commit history. Document architecture, tested configurations, FCM instructions, simulation limits and AI assistance in the README.

Implementation work can be divided into UI and Maps, Room and evidence, and backend and notification worktrees once the shared contracts are fixed. Review and integrate each milestone separately.
