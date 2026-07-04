# OTP-to-Email Forwarder — Design Spec

**Date:** 2026-07-04
**Status:** Approved for planning
**Platform:** Android (native Kotlin), sideloaded personal/internal app

## 1. Purpose

A personal Android app that listens for every incoming SMS, detects one-time
passwords (OTPs), and forwards each detected OTP as an email through a
user-configured SMTP server. The app runs permanently in the background with a
persistent status notification, and queues + retries any message it cannot send
immediately.

This is an **internal, sideloaded utility** — not a Play Store or production
app. False positives (occasionally forwarding a non-OTP SMS) are acceptable;
missing a real OTP is worse and should be avoided.

## 2. Scope

### In scope
- Receive all incoming SMS (no upfront sender filtering).
- Classify each SMS as OTP or not, using keyword match OR a standalone digit-code pattern.
- Forward OTP messages as email via a generic, user-configured SMTP server.
- Persistent foreground-service notification showing running state and pending count.
- Durable local queue with automatic retry on failure/offline.
- On-device history log of processed messages with status.
- Onboarding for permissions and battery-optimization exemption.
- Cloud build & packaging via GitHub Actions producing an installable APK.

### Out of scope (YAGNI)
- iOS or any cross-platform runtime.
- Play Store distribution / becoming the default SMS handler.
- Release (production) APK signing — noted as an optional future step, not built now.
- Server-side components, accounts, or sync. Everything stays on-device.
- OAuth / "Sign in with Google" — replaced by generic SMTP credentials.

## 3. Behavior Summary (decisions locked)

| Decision | Choice |
|---|---|
| Distribution | Personal sideload (debug-signed APK) |
| Email transport | Generic SMTP with user-supplied host/port/username/password/TLS |
| OTP detection | Keyword match **OR** standalone 4–8 digit code pattern |
| False positives | Acceptable (internal use); bias toward not missing OTPs |
| Send failure handling | Queue locally + retry with exponential backoff (WorkManager) |
| Email content | Subject `OTP from <sender>`; body = sender + timestamp + full SMS text |
| Local history | Yes — in-app log of processed messages with status |
| Tech stack | Native Kotlin (Android Studio Gradle project) |
| Build | GitHub Actions (cloud only; no local build) |

## 4. Architecture

```
Incoming SMS
    │
    ▼
SmsReceiver (BroadcastReceiver, SMS_RECEIVED)
    │  reconstructs full multipart message → (sender, body, timestamp)
    ▼
OtpClassifier ── not OTP ──▶ optionally recorded as "ignored" (not emailed)
    │ is OTP
    ▼
MessageRepository (Room DB)  ← insert record, status = PENDING (dedup checked)
    │
    ▼
Enqueue send ──▶ ForwardWorker (WorkManager, exponential backoff retry)
    │
    ▼
SmtpSender (Jakarta Mail) ──▶ SMTP server ──▶ email delivered
    │                                status = SENT / FAILED
    ▼
ForwarderService (foreground) — owns persistent notification; shows state + pending count
```

### Components (each has a single responsibility)

- **`SmsReceiver`** — manifest-registered `BroadcastReceiver` for
  `android.provider.Telephony.SMS_RECEIVED`. Reassembles multipart PDUs into a
  single `(sender, body, timestamp)` message and hands it to the processing
  layer. Performs no classification or sending itself. Manifest registration
  means it fires even if the app process was previously killed.

- **`OtpClassifier`** — pure Kotlin function, no Android dependencies. Input:
  message body. Output: boolean is-OTP. Rule = body contains any keyword
  (case-insensitive) from the keyword list, **OR** body contains a standalone
  numeric code of 4–8 digits. Fully unit-testable.

- **`SmtpSender`** — given SMTP config and a message, builds a MIME email and
  sends it via Jakarta Mail over TLS/STARTTLS. Knows nothing about SMS or
  storage. Returns success/failure.

- **`MessageRepository` (Room)** — local database of processed messages:
  `id`, `sender`, `body`, `timestamp`, `status` (`SENT` / `PENDING` /
  `FAILED` / `IGNORED`), `attemptCount`, `lastError`. Source of truth for both
  the history screen and the retry queue. Dedup key = `(sender, body, timestamp)`.

- **`ForwardWorker` (WorkManager)** — durable job that reads `PENDING`
  messages and calls `SmtpSender`; on failure it returns `Result.retry()` so
  WorkManager reschedules with exponential backoff. Survives process death and
  reboot. Requires network constraint so it wakes when connectivity returns.

- **`ForwarderService`** — foreground service that keeps the persistent
  notification alive and reflects current status (running / pending count /
  battery-optimization warning). Its purpose is to keep the process resident and
  give Android a reason not to kill it. Uses foreground-service type
  `specialUse` (Android 14+).

- **`BootReceiver`** — `RECEIVE_BOOT_COMPLETED` receiver that restarts
  `ForwarderService` after device reboot.

- **UI (single Activity + Compose screens)**:
  - **Settings** — SMTP host, port, username, password, TLS/STARTTLS toggle,
    recipient email, editable keyword list, and a **"Send test email"** button.
  - **History** — list of processed messages with status, newest first.
  - **Onboarding / status** — permission requests and battery-optimization
    exemption flow; manufacturer-specific guidance when detected.

## 5. Staying Alive (the "never stops" requirement)

Multiple mechanisms combine because Android actively curbs always-on apps:

1. **Foreground service** with an ongoing notification — satisfies Android's
   requirement and doubles as the required status indicator. Foreground-service
   type `specialUse` for Android 14+.
2. **Manifest-registered `SmsReceiver`** — SMS broadcasts wake the app even if
   the process was killed; delivery does not depend on the service running.
3. **`BootReceiver`** — restarts the service after reboot.
4. **Battery-optimization exemption** — onboarding detects if the app is still
   optimized and routes the user to
   `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; the UI/notification warns if it is
   ever re-enabled.
5. **WorkManager** — durable safety net; queued sends resume even if the service
   is killed.

**Known limitation (documented, not a gap):** Aggressive OEM skins (Xiaomi/MIUI,
Oppo/ColorOS, OnePlus, Samsung) have extra auto-start / app-lock settings the OS
API cannot toggle. The app detects the manufacturer and shows tailored guidance,
but cannot fully automate those steps.

## 6. Permissions

- `RECEIVE_SMS` — receive incoming SMS.
- `READ_SMS` — multipart reassembly.
- `INTERNET` — SMTP send.
- `POST_NOTIFICATIONS` — Android 13+ notification permission.
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` — persistent service.
- `RECEIVE_BOOT_COMPLETED` — restart after reboot.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — battery exemption prompt.

First-run onboarding requests each with a short explanation.

## 7. OTP Detection Rule

An SMS is treated as an OTP and forwarded if **either** condition holds:

- **Keyword match** — body contains (case-insensitive) any keyword from the
  editable list. Default keywords: `otp`, `one-time password`, `one time
  password`, `verification code`, `verify`, `passcode`, `security code`, `code`,
  `pin`, `2fa`, `authentication code`.
- **Digit-code pattern** — body contains a standalone run of 4–8 digits (word
  boundaries), e.g. `483920`. Numbers embedded in longer digit strings (phone
  numbers, order IDs longer than 8 digits) are not matched by the standalone
  boundary rule.

Bias is intentionally toward recall (don't miss OTPs). False positives are
acceptable for this internal app. The keyword list is user-editable to tune
behavior over time.

## 8. Email Format

- **Subject:** `OTP from <sender>` (sender number or short-code).
- **Body:** plain text containing sender, received timestamp, and the full SMS
  text verbatim.
- **From / To:** From = SMTP username (or configured from-address); To =
  configured recipient email.

## 9. Error Handling & Edge Cases

- **Offline / SMTP failure** → message stays `PENDING`; `ForwardWorker` retries
  with exponential backoff; notification shows pending count.
- **Multipart SMS** → reassembled before classification so codes split across
  parts are not missed.
- **Invalid SMTP credentials** → surfaced as `FAILED` + notification (not silent);
  the **"Send test email"** button validates config immediately in Settings.
- **Duplicate delivery** → deduped on `(sender, body, timestamp)`.
- **Credentials at rest** → SMTP password stored via
  `EncryptedSharedPreferences` (Android Keystore-backed), never plaintext.
- **Notification permission denied (Android 13+)** → service still runs; app
  surfaces a warning that the required status indicator is suppressed.

## 10. Testing

- **Unit (JVM, no device):**
  - `OtpClassifier` — keyword matches, digit-pattern matches, negative cases
    (long numbers, no code, mixed content), case-insensitivity.
  - Email builder — subject/body formatting.
  - Dedup logic.
- **Integration:**
  - `SmtpSender` against a local fake SMTP server (GreenMail) — auth, TLS,
    success and failure paths.
- **Manual (on a real device, post-build):**
  - Receiver fires on incoming SMS; notification persists; service restarts after
    reboot; behavior with battery optimization on vs. exempted; offline queue
    drains when connectivity returns.

Unit and integration tests run in CI on every build (see §11).

## 11. Build & Packaging (GitHub Actions — cloud only)

All APKs are produced by GitHub Actions; nothing is built locally.

- **Workflow file:** `.github/workflows/build.yml`.
- **Triggers:** push to `main`, pull requests, and `workflow_dispatch` (manual
  on-demand builds).
- **Runner:** `ubuntu-latest`, JDK 17 (Temurin), Gradle with dependency caching.
- **Steps:** checkout → set up JDK → `./gradlew testDebugUnitTest` (unit +
  integration tests must pass) → `./gradlew assembleDebug` → upload the resulting
  APK as a build artifact downloadable from the Actions run summary.
- **Signing:** produces a **debug-signed APK**, directly sideloadable — no
  keystore or GitHub Secrets required.
- **Repo requirement:** the project is a complete Gradle Android project with the
  Gradle wrapper (`gradlew`, `gradle/wrapper/gradle-wrapper.jar`,
  `gradle-wrapper.properties`) committed, so the runner needs no pre-installed
  Android tooling beyond the JDK. The Android SDK is provisioned on the runner
  via the standard `android-actions/setup-android` step (or equivalent) as needed.

**Optional future step (not built now):** a release-signed APK job using a
keystore stored in GitHub Secrets and `assembleRelease`.

**Developer loop:** push or manually dispatch → Actions builds & tests → download
the APK artifact → sideload it. No Android Studio or local SDK required.

## 12. Project Structure (planned)

```
app/
  src/main/
    AndroidManifest.xml
    java/.../                  (Kotlin sources)
      sms/SmsReceiver.kt
      sms/BootReceiver.kt
      otp/OtpClassifier.kt
      mail/SmtpSender.kt
      mail/EmailBuilder.kt
      data/MessageRepository.kt, Message.kt, MessageDao.kt, AppDatabase.kt
      work/ForwardWorker.kt
      service/ForwarderService.kt
      settings/SettingsStore.kt        (EncryptedSharedPreferences)
      ui/                              (Compose screens: Settings, History, Onboarding)
  src/test/                            (JVM unit tests)
  src/androidTest/ or test/           (SmtpSender integration w/ GreenMail)
build.gradle(.kts), settings.gradle(.kts)
gradle/wrapper/…, gradlew, gradlew.bat
.github/workflows/build.yml
```

## 13. Open Items

None blocking. Release signing and OEM auto-start automation are explicitly
deferred/out of scope as noted above.
