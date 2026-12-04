# CaughtU

**Problem:** Students who use Instagram can't safely see who doesn't follow them back, because existing apps demand their Instagram password and a weekly subscription.

**Solution:** CaughtU works from the official Instagram *"Download your information"* export – no Instagram login, no password sharing. The CaughtU analysis gives three numbers (followers, following, *don't follow you back*); this Android app saves each analysis as a **snapshot** in the cloud, so a student can track the numbers over time, search them and compare checks. **Privacy:** only the counts and the student's own label/note go to the cloud – never the export file or any username.

📊 Slides: [`docs/presentation.pdf`](docs/presentation.pdf) · 🎬 Demo video (2 min): [`docs/demo.mp4`](docs/demo.mp4) – register → Pending → Confirmed → Rejected + reason → edit re-check → search, delete → data and function log in the Emulator UI

## Team – se7team

| Member | Role |
| --- | --- |
| Jungwon Jung ([@jungwonJung](https://github.com/jungwonJung)) | Product Owner · Tech Lead · Developer · QA/DevOps (one-person team) |

## Features

| # | Feature | Status |
| --- | --- | --- |
| 1 | Register, log in, log out; the session survives an app restart (Firebase Auth) | ✅ Sprint 1 |
| 2 | Live list of my snapshots – loading, empty, error states | ✅ Sprint 2 |
| 3 | Create / edit a snapshot in one form, errors next to the fields | ✅ Sprint 2 |
| 4 | Delete a snapshot after a confirmation dialog | ✅ Sprint 2 |
| E1 | Search by label, note or type (case-insensitive) | ✅ Sprint 2 |
| E3 | Different empty states: "no snapshots yet" vs. "no results" | ✅ Sprint 2 |
| E4 | Native Material 3 date picker, future dates disabled | ✅ Sprint 2 |
| 5 | **Server-side rule** with a visible status: *Pending → Confirmed / Rejected* + reason | ✅ Sprint 3 |
| 6 | Offline-safe saving: the item shows *Waiting for network* and syncs later | ✅ Sprint 3 |
| – | Parse the Instagram export on the phone / compare two snapshots | ⏸ Dropped for the course – see [Known limitations](#known-limitations) |

| Login | My snapshots (status + reason) | Form with validation | Delete confirmation |
| --- | --- | --- | --- |
| ![Login](docs/screenshots/login.jpg) | ![List](docs/screenshots/list.jpg) | ![Form](docs/screenshots/form.jpg) | ![Delete](docs/screenshots/delete.jpg) |

## Tech stack

| Layer | Choice |
| --- | --- |
| App | Kotlin 2.2 + Jetpack Compose (Material 3), Navigation Compose, ViewModel + StateFlow, min SDK 26 |
| Backend | Firebase (project `caughtu-se7team`, Spark free plan) – **runs locally on the Firebase Emulator Suite** |
| Database | Cloud Firestore (cloud: eur3 Europe) |
| Auth | Firebase Authentication (email + password) |
| Access control | Firestore Security Rules – `firestore.rules` |
| Server-side logic | Cloud Functions 2nd gen, TypeScript – `functions/` (emulator only: Spark has no Functions) |
| Tests | JUnit 4 + kotlinx-coroutines-test (app) · `node:test` (business rule) · REST scenario script (rules) |
| CI | GitHub Actions – 3 required checks on `main` |

## Data model (Cloud Firestore)

Who sets a field: **user** = typed or picked in the form · **app** = written by the app from the session / reference data · **server** = `FieldValue.serverTimestamp()` (server clock).

### `snapshots` (main collection – users create, edit, delete)

| Field | Type | Set by | Notes |
| --- | --- | --- | --- |
| *(document id)* | string | server | auto id |
| `ownerId` | string | app | Firebase Auth uid of the signed-in user, never user input |
| `label` | string | user | 1–40 characters |
| `note` | string | user | 0–200 characters |
| `typeId` | string | user | id of a `snapshotTypes` document (picked from a list) |
| `typeName` | string | app | copied from the picked type, for the list screen |
| `exportedAt` | timestamp | user | date of the Instagram export, not in the future |
| `followerCount` | number (int) | user | ≥ 0 |
| `followingCount` | number (int) | user | ≥ 0 |
| `notFollowingBackCount` | number (int) | user | ≥ 0 and ≤ `followingCount` |
| `status` | string | app → **server** | `pending` on every create/save (app); `confirmed` / `rejected` only by the Cloud Function |
| `rejectReason` | string | **server** | readable reason, only while `rejected` |
| `createdAt` | timestamp | server | set once on create, never changed |
| `updatedAt` | timestamp | server | set on create and on every update |

### `snapshotTypes` (reference collection – read-only for users)

| Field | Type | Set by | Notes |
| --- | --- | --- | --- |
| *(document id)* | string | admin | e.g. `weekly`, `monthly`, `before-cleanup`, `after-cleanup` |
| `name` | string | admin | shown in the picker |
| `intervalDays` | number (int) | admin | suggested days between checks (0 = one-off) |
| `order` | number (int) | admin | sort order in the picker |

Reference data is seeded with `scripts/seed-snapshot-types.sh`; the app can never write it.

## Architecture

```mermaid
flowchart LR
  subgraph App["Android app (Kotlin + Compose)"]
    UI["ui/ – screens"] --> VM["ViewModels<br/>(StateFlow)"]
    VM --> DOM["domain/ – pure validators,<br/>list logic"]
    VM --> REPO["data/ – repository interfaces"]
    REPO --> FB["Firebase repositories<br/>(only code using Firebase)"]
  end
  FB -->|Auth SDK| AUTH[Firebase Auth]
  FB -->|Firestore SDK<br/>live listener| FS[(Cloud Firestore<br/>+ Security Rules)]
  FS -->|onDocumentWritten| FN["Cloud Function<br/>checkSnapshotRule"]
  FN -->|status / rejectReason| FS
```

- `ui` never calls Firebase; ViewModels depend on `AuthRepository` / `SnapshotRepository` interfaces (`AppContainer` picks the Firebase implementations, tests pass fakes).
- Debug builds point the SDKs at the emulators (`CaughtUApp`, `BuildConfig.USE_EMULATORS`).

## Access rules and server logic

**Security Rules** (`firestore.rules`):
- `snapshots`: only the owner can read, update, delete; `ownerId` must be the signed-in user and can never change; `createdAt` / `updatedAt` must equal the server time; all fields validated like the app's `SnapshotValidator` (lengths, counts, *not following back ≤ following*, export date not in the future, the type must exist).
- Status workflow: a client creates `pending` only, may keep the status or reset it to `pending`, must reset it when the `label` changes, can never write `confirmed` / `rejected` / `rejectReason`.
- `snapshotTypes`: read-only for signed-in users. Everything else is denied.

**Business rule** (Cloud Function `checkSnapshotRule`, `functions/src/`): a user may create **at most 5 snapshots in 24 h** and **may not reuse a label within 24 h** (case-insensitive).
- Runs on every write of a `snapshots` document; returns at once unless `status == "pending"` → no loop.
- Sets `confirmed`, or `rejected` with a readable `rejectReason`, and `updatedAt`.
- Deterministic: a record only blocks another if it is confirmed, or pending and earlier (`createdAt`, then id).
- Writes with a `lastUpdateTime` precondition, so a stale decision never overwrites a newer edit; one log line per decision.

## Definition of Done

A story is done when:

1. It is merged to `main` through a PR that says `Closes #…`, after I review and test my own changes (one-person team, no second reviewer).
2. It works on a second device (a physical phone or a second emulator), signed in as a second account.
3. It does not crash on invalid input, screen rotation or Back.
4. Its acceptance criteria are ticked and its issue is closed.

## How to run

Everything runs locally on the Firebase Emulator Suite – no Firebase account, no paid plan, no internet needed for the backend.

**Prerequisites:** Android Studio (latest stable) with an Android emulator image · JDK 21 (Android Studio's bundled `jbr` works: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` on macOS) · Node.js 20+ · Firebase CLI: `npm install -g firebase-tools`

```bash
# 1. Get the code
git clone https://github.com/jungwonJung/caughtu-android.git
cd caughtu-android

# 2. Build the server-side logic (Cloud Functions, TypeScript)
npm --prefix functions ci
npm --prefix functions run build

# 3. Start the backend with the seed data (keep this terminal open)
firebase emulators:start --import=./emulator-data
```

4. Open the folder in Android Studio, wait for Gradle sync, pick an **Android emulator** and press **Run ▶ app** (the `debug` build).
5. Log in with a seed user: `alice@caughtu.test` / `test1234` or `bob@caughtu.test` / `test1234` (these accounts exist only in the local emulator).
6. See the data and the function logs in the Emulator UI: <http://127.0.0.1:4000> (Firestore, Authentication and Logs tabs).

While you change `functions/src`, run `npm --prefix functions run build:watch` in a second terminal – the emulator reloads the function automatically.

| Build | Backend | Switched by |
| --- | --- | --- |
| `debug` | Local emulators (Auth `9099`, Firestore `8080`, Functions `5001`) at `10.0.2.2` = the host PC seen from the Android emulator | `BuildConfig.USE_EMULATORS = true` (`app/build.gradle.kts`) |
| `release` | Cloud project `caughtu-se7team` | `BuildConfig.USE_EMULATORS = false` |

Seed data (`emulator-data/`): the `snapshotTypes` reference collection and the 2 test users. To change it, start the emulators **without** `--import` and run `./scripts/seed-emulator.sh`.

Add `--export-on-exit` to the start command if you want to keep the data you create between runs.

### Troubleshooting

| Problem | Fix |
| --- | --- |
| Every snapshot stays **Pending** | The function was not built: the Emulator log says `functions/lib/index.js does not exist`. Run `npm --prefix functions run build` (step 2) and restart the emulators. Decisions appear in Emulator UI → Logs. |
| Emulator fails because of the Java version | Use JDK 21 (`JAVA_HOME` → Android Studio's `jbr`). |
| The app shows cloud data / can't connect | Use the `debug` build on an Android **emulator**; reinstall the app after switching builds. |
| `SDK location not found` when building from the command line | `export ANDROID_HOME=~/Library/Android/sdk` (Android Studio writes `local.properties` itself). |

### Cloud project (maintainers)

- Deploy rules: `firebase deploy --only firestore:rules`
- Seed reference data in the cloud: `./scripts/seed-snapshot-types.sh` (needs `firebase login` as a project owner)
- Check the access rules in the cloud: set `RULES_A_EMAIL`, `RULES_A_PASSWORD`, `RULES_B_EMAIL`, `RULES_B_PASSWORD` (two test users) and run `python3 scripts/rules_scenarios.py`

## How to run the tests

```bash
./gradlew testDebugUnitTest                      # 23 app unit tests (no device, no backend)
npm --prefix functions test                      # 6 business-rule tests
firebase emulators:exec --import=./emulator-data "python3 scripts/rules_scenarios.py"   # access scenarios 1–13
```

CI (`.github/workflows/ci.yml`) runs all three on every pull request and push to `main`: `android-unit-tests`, `functions-build-and-test`, `rules-scenarios`. All are required by the `protect-main` ruleset.

## Known limitations

- **Cloud Functions need the paid Blaze plan**, so the business rule runs only in the Emulator Suite. A `release` build (cloud project) can save snapshots, but they stay *Pending*.
- **Export parsing and snapshot comparison are not in the Android app.** Parsing usernames on the phone is done by the CaughtU iOS app; the course required a cloud database, and storing usernames in the cloud would break the privacy promise. The Android app therefore stores only counts, entered from an analysis. Issues #2, #5, #6 stay in the Backlog.
- The debug build reaches the emulators at `10.0.2.2` (Android emulator). On a physical phone, run `adb reverse tcp:8080 tcp:8080 && adb reverse tcp:9099 tcp:9099` and change `EMULATOR_HOST` in `CaughtUApp` to `127.0.0.1`.
- The business rule reads all of a user's snapshots on each decision – fine for a personal tracker, would need a date-range query + index for hundreds per user.
- Keep the repository outside an iCloud-synced folder (Desktop/Documents): sync creates `file 2.kt` copies that break builds.
