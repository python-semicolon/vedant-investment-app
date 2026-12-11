# Vedant Invest & Insure — Android app

The native Android app for the Vedant Invest & Insure software, written in Kotlin with Jetpack Compose. It works on the same Firebase project as the website ([vedant-investment](https://github.com/python-semicolon/vedant-investment)). Both share one database, the same files and the same staff accounts, so a change made in the app shows on the website straight away and the other way round.

## Open it in Android Studio

1. Clone this repository and open the folder in Android Studio (Ladybug or newer).
2. Let Gradle sync. Android Studio creates `local.properties` with your SDK path.
3. Set the website address in `gradle.properties` (see [Configuration](#configuration)).
4. Run the `app` configuration on a phone or emulator (Android 9 / API 28 or newer).

Command line: `./gradlew assembleDebug` builds `app/build/outputs/apk/debug/app-debug.apk`; `./gradlew testDebugUnitTest` runs the unit tests.

## Configuration

**Website address.** Sign-in, the office-hours email code and password resets go through the website's API routes (`/api/login/start`, `/api/login/verify`, `/api/password/*`). Shared client folder links also point at the website. Set its address in `gradle.properties`, with no trailing slash:

```
VEDANT_API_BASE_URL=https://your-live-website.example
```

**Firebase.** The app uses the website's public Firebase settings (`VedantApp.kt`), so it works as it is. Access is controlled by `firestore.rules` and `storage.rules`, the same as the website. Two things to check in the Firebase / Google Cloud console:

- If the Firebase **API key is restricted to websites** (HTTP referrers), requests from the app are refused. Either allow Android apps for the key, or register an Android app (next point) and use its key.
- Optional: register an Android app in the Firebase console (package `com.vedantinvest.app`) and replace `setApplicationId(...)` and `setApiKey(...)` in `VedantApp.kt` with that app's values. This gives the app its own entry in Firebase.

**Database rules.** Tasks are private: only the creator, the assignee, and the participants and observers added to a task can see it. The website's `firestore.rules` enforces this, and the app reads tasks the same way. Make sure those rules are published in Firebase.

## What's in the app

| Screen | What it does |
| --- | --- |
| Sign in | User ID or email and password. From 9 AM to 6 PM IST a 6-digit code is emailed and must be entered, the same as on the website. Forgot password sends a reset code. |
| Dashboard | Policies and premium by period, renewals due, your open tasks, premium by line of business, top insurers, leads, follow-ups, quote-to-close time. |
| Policies | Search (full product names too, e.g. "two wheeler") and filter by line of business; admins export the list as CSV. Policy details with call / WhatsApp / email, documents, notes, client folder, renew, add a task, delete (moves to Restore). |
| Add / Edit / Renew policy | AI auto-fill from the policy PDF (new policies and renewals, through the website's n8n workflow), all the policy fields, commission as % or ₹, PDF upload or Drive link, other documents (as many as needed, kept in the policy's documentsFolder like the website), and the client folder (suggested from the client's name, or last year's folder for a renewal). A renewal marks last year's term renewed; a policy from a won lead is recorded on the lead. |
| CRM (leads) | Pipeline by stage, search, "assigned to me". Lead details: move stage, won / lost (with reason) / reopen, add their policy, follow-up tasks, log calls, WhatsApp, meetings and notes with the next follow-up date. Quote and close dates are saved automatically and can be corrected when editing. |
| Home | One search box for clients, policies, leads and tasks; what needs doing today; quick actions; every section one tap away. |
| Tasks | Private tasks (my tasks, I created, all open, done, following, upcoming repeats, archived), sorted by deadline (soonest or latest), priority, or newest / oldest created. Repeating tasks (every day, chosen weekdays, or the same date each month, for a number of periods or until a date) are saved one per date and each appears 3 days before its date, as on the website. Admins see Team performance. Task details: rename, complete / reopen, reassign, deadline, priority, participants and observers, Quotation given (time tracking until the task is completed), history, and chat with file attachments and unread counts. |
| Reminders | Search (name, policy number, phone, vehicle, insurer, product…) and an expiry date range, as on the website. Renewals due (30 days before expiry to 10 days after) with a Send reminder on WhatsApp button (opens WhatsApp or WhatsApp Business with the message typed in), Renew (add the new policy or link one already added) and Mark as Lapsed; lead follow-ups; your tasks due. |
| Stay in Touch | Every client from their policies, with calls logged by date, contacts this quarter (n/3) and the next contact due (30 days after the last, sooner near quarter end, or a date set by hand). Clients due a call show on Home and Reminders. |
| Client Folders | Folders per client, add or move policies, upload client documents, rename, delete, and share a link with the client (or stop sharing).  Cross-sell: each folder shows what the client has and what to pitch; Pitch creates a task linked to the folder. |
| Claims | In progress, settled (amount and date, optionally with NCB 0), last year's claim, claim documents, remove a claim. |
| Commission | By financial year and line of business. Staff fill in the net premium and commission; admins see amounts month by month, per line and per lead source, and export the website's four CSVs (monthly, by lead source, by line, full statement). Lapsed policies are included. |
| Renewal Tracker (admin) | Each client's renewed / lapsed record, renewal rate and standing. |
| Lapsed | Lapsed policies with reasons; restore. |
| Activity Log | The latest 100 changes, with what changed. |
| Restore | Deleted policies (restore; admins can delete for good) and deletion requests (admins approve or reject). |
| Support | Contact and common questions. |

### Still website-only

These parts of the website aren't in the app yet:

- AI auto-fill of several PDFs in a row (the app reads one PDF at a time).
- The analytics PDF report and the client-premium CSV on Client Folders. (Policies and Commission CSV exports are in the app, for admins; they open the share sheet.)
- The leads board's drag and drop. The app moves leads with stage buttons instead.
- Client folder suggestions for grouping existing policies.
- Company-name clean-up tools.

## Project layout

```
app/src/main/java/com/vedantinvest/app/
  VedantApp.kt, MainActivity.kt   Firebase set-up and the single activity
  data/                           Records and their Firestore / Storage reads and writes
                                  (AuthRepository, PolicyRepository, TaskRepository,
                                  LeadRepository, FolderRepository, Files)
  domain/                         Business rules ported from the website: reminders,
                                  renewals, commission, lead pipeline, quotation timing,
                                  task visibility
  ui/                             Compose screens, navigation (VedantRoot.kt), theme and
                                  shared components
app/src/test/                     Unit tests for the business rules
```

The data layer writes records exactly as the website does, with the same fields, activity logs, task history and shared-folder updates. Keep the two in step: when a rule changes on the website (for example in `src/utils/*.ts`), change the matching file in `domain/`.

## Download the app

The latest APK is always at:

https://github.com/python-semicolon/vedant-investment-app/releases/latest/download/vedant-invest-insure.apk

Open it on an Android phone (Android 9 or newer) and allow installing from that source when asked. The link works for anyone only while this repository is public.

## Publishing a new version

The **Publish APK** workflow (`.github/workflows/release.yml`) builds the app on GitHub, runs the tests and publishes the APK as a release, which the link above always points to.

- Run it from **Actions → Publish APK → Run workflow** and enter the version (for example `1.0.1`), or push a tag such as `v1.0.1`.
- Each run gets a higher version code, so a new APK installs over the old one.

### Signing key

Releases are signed with a private key that is **never** kept in this repository. The workflow reads it from four repository secrets under **Settings → Secrets and variables → Actions**: `VEDANT_KEYSTORE_BASE64` (the `.jks` file, base64-encoded), `VEDANT_KEYSTORE_PASSWORD`, `VEDANT_KEY_ALIAS` and `VEDANT_KEY_PASSWORD`. Without them it stops instead of publishing.

To build a signed release on your own PC, put a `keystore.properties` file (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) in `~/.vedant-signing/`, or point `VEDANT_SIGNING_PROPERTIES` at one. Keep the key and its password backed up somewhere safe: every future release must be signed with the same key, or the new APK won't install over the old one.

The key used before December 2026 was public (it was committed here) and must not be used again. `signing/rotation.lineage` is that key's signed handover to the current key (Android APK Signature Scheme v3 key rotation): the workflow signs each APK with the current key plus this lineage, so phones with an older version accept it as a normal update, and the old key can no longer sign updates (its rollback capability is off). The lineage holds only certificates and signatures, no private key. This is why the app needs Android 9 or newer.
