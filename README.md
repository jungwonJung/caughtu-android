# CaughtU

**Problem statement:** Students who use Instagram can't safely see who doesn't follow them back, because existing apps demand their Instagram password and a weekly subscription.

CaughtU reads the official Instagram *"Download your information"* export instead — no Instagram login, no password sharing — and shows who doesn't follow you back, your fans and your mutuals. Each analysis is saved as a snapshot so you can track changes over time. **Privacy:** only the counts and your own label/note go to the cloud – the export file and the usernames in it never leave the phone.

## Team – se7team

| Member | Role |
| --- | --- |
| Jungwon Jung ([@jungwonJung](https://github.com/jungwonJung)) | Product Owner · Tech Lead · Developer · QA/DevOps (one-person team) |

## Definition of Done

A story is done when:

1. It is merged to `main` through a PR that says `Closes #…`, after I review and test my own changes (one-person team, no second reviewer).
2. It works on a second device (a physical phone or a second emulator), signed in as a second account.
3. It does not crash on invalid input, screen rotation or Back.
4. Its acceptance criteria are ticked and its issue is closed.

## MVP features

| # | Feature | Status |
| --- | --- | --- |
| 1 | Register, log in, log out, auto-login (Firebase Auth) | ✅ Sprint 1 (Lab 1) |
| 2 | Live list of my snapshots, search, empty states | ✅ Sprint 2 (Lab 2) |
| 3 | Create / edit a snapshot (type picker, date picker, validation) | ✅ Sprint 2 (Lab 2) |
| 4 | Delete a snapshot with confirmation | ✅ Sprint 2 (Lab 2) |
| 5 | Parse the Instagram export **on the phone** and pre-fill the counts | Backlog |
| 6 | Compare two snapshots – who unfollowed me | Backlog |

Screens: Login · Register · Snapshot list · Snapshot form (create / edit)

## Tech stack

| Layer | Choice |
| --- | --- |
| App framework | Kotlin 2.2 + Jetpack Compose (Material 3), Navigation Compose, min SDK 26 |
| Backend | Firebase (project `caughtu-se7team`, Spark free plan) |
| Database | Cloud Firestore, location **eur3 (Europe)**, production mode |
| Auth | Firebase Authentication (email + password) |
| Access control | Firestore Security Rules (`firestore.rules`, deployed with `firebase deploy --only firestore:rules`) |
| Test tools | JUnit 4 (JVM unit tests), Firebase Rules Playground / REST calls for rule scenarios |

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
  A[Android app<br/>Kotlin + Compose] -->|Auth SDK| B[Firebase Authentication]
  A -->|Firestore SDK| C[(Cloud Firestore)]
```

Inside the app: `data` (repositories – the only code that talks to Firebase) · `domain` (pure Kotlin validators and list logic) · `ui` (screens + one ViewModel per screen, Navigation Compose).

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

### Cloud project (maintainers)

- Deploy rules: `firebase deploy --only firestore:rules`
- Seed reference data in the cloud: `./scripts/seed-snapshot-types.sh` (needs `firebase login` as a project owner)
- Check the access rules in the cloud: set `RULES_A_EMAIL`, `RULES_A_PASSWORD`, `RULES_B_EMAIL`, `RULES_B_PASSWORD` (two test users) and run `python3 scripts/rules_scenarios.py`
