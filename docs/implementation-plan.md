# FieldOps Implementation Plan

## Delivery scope

Establish the required native Android architecture and reproduce the implemented field workflows from the Flutter prototype. Deliver a seeded workspace that runs on a cold offline start, a technician list/map/detail flow, queued validation, and a reactive manager dashboard. The deeper scenario milestones follow the order in the supplied brief.

## Dependency direction

- `domain` contains Kotlin entities, repository ports, synchronization outcomes and KPI rules.
- `data` depends on `domain`. Room owns intervention and outbox state. DataStore owns role and language preferences. Remote implementations sit behind a synchronization gateway.
- `app` owns Compose, Android integrations and the composition root. ViewModels consume domain contracts and expose StateFlow. Koin supplies implementations at startup.

## Ordered milestones

1. Commit the API 29–35 Gradle project, module boundaries and build wrapper. Verify the project opens and the SDK target is correct.
2. Commit domain ports and KPI rules with unit tests. Establish one contract for Room, Compose and background sync.
3. Implement Room entities, DAO transactions, DataStore and a reproducible seed for Douala in one worktree. Verify offline completion and outbox consistency.
4. Implement the responsive Compose workspace and bilingual Android resources in a second worktree. Verify role switching, detail navigation and reactive metrics.
5. Implement the osmdroid view and Android notification and push integrations in a third worktree. Verify map behavior and document external configuration.
6. Review the independent commits, integrate dependency wiring and test debug packaging and the available device.
7. Complete scenario 1 evidence capture (checklist, photos, signature, haptics), scenario 2 conflict UI and real push demonstration, and scenario 3 reassignment and per-technician analytics, in that order. The final exercise also asks for a screen recording of up to three minutes.

## Verification

Run `./gradlew :domain:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` with JDK 17+ and Android SDK Platform 36. Inspect that the resulting package targets 35 and starts on an Android device. The README documents the backend and notification test configuration and declares AI assistance.

## Foundation verification

- Gradle assembled a signed debug APK targeting API 35 with minimum API 29. The domain tests and Android lint passed.
- The backend test verified idempotent retries, a shared read, and a stale revision returning HTTP 409.
- Two isolated installations on a Samsung running Android 13 verified that start and completion stayed queued across a process restart while the demo backend was unavailable. The operations reached the backend as successive revisions after recovery and the manager installation refreshed to the new completion count.
- Three isolated read-only reviews checked the architecture, platform integrations, and data safety. The orchestrator supports coding worktrees only within the active thread's project. Implementation commits were integrated directly in this native repository.
- Real FCM delivery, a licensed offline tile archive, evidence capture, reassignment, and the final recording are outside this foundation verification.
