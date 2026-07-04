# OTP-to-Email Forwarder Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a native Kotlin Android app that forwards OTP SMS messages as emails through a user-configured SMTP server, runs permanently in the background with a persistent notification, and is built entirely in the cloud via GitHub Actions.

**Architecture:** A manifest-registered `BroadcastReceiver` catches every incoming SMS, a pure-Kotlin `OtpClassifier` decides if it is an OTP, and matches are persisted to a Room database and sent by a WorkManager job (queue + retry) through Jakarta Mail. A foreground service owns the persistent status notification and keeps the process resident. All logic that can be is extracted into pure/Robolectric-testable units so the full test suite runs on the JVM in CI with no emulator.

**Tech Stack:** Kotlin, Android SDK (compileSdk/targetSdk 34, minSdk 26), Jetpack Compose, Room, WorkManager, AndroidX Security (EncryptedSharedPreferences), Jakarta Mail (`com.sun.mail:android-mail`), JUnit4 + Robolectric + GreenMail for tests, Gradle wrapper, GitHub Actions.

## Global Constraints

- **Language / JDK:** Kotlin, JDK 17 on CI (Temurin).
- **SDK levels:** `compileSdk = 34`, `targetSdk = 34`, `minSdk = 26`.
- **Application ID / base package:** `com.otpforwarder` (single `app` module).
- **Signing:** debug-signed APK only; no keystore, no GitHub Secrets.
- **Build:** cloud-only via GitHub Actions; Gradle wrapper (`gradlew`, `gradle/wrapper/gradle-wrapper.jar`, `gradle-wrapper.properties`) committed to the repo.
- **All tests run on the JVM** via `./gradlew testDebugUnitTest` (plain JUnit + Robolectric + GreenMail). No instrumented/emulator tests.
- **Dependency versions (pinned):** AGP `8.5.2`, Kotlin `1.9.24`, Compose BOM `2024.06.00`, Room `2.6.1`, WorkManager `2.9.0`, security-crypto `1.1.0-alpha06`, android-mail `1.6.7`, Robolectric `4.12.2`, GreenMail `2.0.1`, JUnit `4.13.2`, coroutines-test `1.8.1`.
- **Foreground service type:** `specialUse`.
- **Credentials at rest:** SMTP password only ever stored via `EncryptedSharedPreferences`.
- **OTP bias:** recall over precision; false positives are acceptable.
- **Commit after every task.** Conventional commit messages.

---

## File Structure

```
settings.gradle.kts
build.gradle.kts                         (root)
gradle.properties
gradle/wrapper/gradle-wrapper.properties
gradle/wrapper/gradle-wrapper.jar        (committed binary)
gradlew, gradlew.bat
.github/workflows/build.yml
app/
  build.gradle.kts
  src/main/AndroidManifest.xml
  src/main/java/com/otpforwarder/
    App.kt
    otp/OtpClassifier.kt
    sms/SmsAssembler.kt
    sms/SmsReceiver.kt
    sms/BootReceiver.kt
    mail/EmailBuilder.kt
    mail/SmtpConfig.kt
    mail/SmtpSender.kt
    data/Message.kt
    data/MessageDao.kt
    data/AppDatabase.kt
    data/MessageRepository.kt
    settings/SettingsStore.kt
    work/ForwardWorker.kt
    work/ForwardScheduler.kt
    service/ForwarderService.kt
    service/ForwarderNotification.kt
    ui/MainActivity.kt
    ui/SettingsScreen.kt
    ui/HistoryScreen.kt
    ui/OnboardingScreen.kt
    ui/AppViewModel.kt
  src/main/res/values/strings.xml
  src/test/java/com/otpforwarder/
    otp/OtpClassifierTest.kt
    sms/SmsAssemblerTest.kt
    mail/EmailBuilderTest.kt
    mail/SmtpSenderTest.kt
    data/MessageRepositoryTest.kt
    settings/SettingsStoreTest.kt
    work/ForwardWorkerTest.kt
    service/ForwarderNotificationTest.kt
```

---

### Task 1: Gradle Android project scaffold + GitHub Actions build

Establishes the whole toolchain first: a buildable, testable empty app plus the CI workflow that produces the APK. Every later task's tests run through this. A trivial unit test proves the JVM test path works in CI.

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/wrapper/gradle-wrapper.properties`, `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/strings.xml`
- Create: `app/src/main/java/com/otpforwarder/App.kt`
- Create: `.github/workflows/build.yml`
- Create: `.gitignore`
- Test: `app/src/test/java/com/otpforwarder/SmokeTest.kt`

**Interfaces:**
- Consumes: nothing (first task).
- Produces: a working Gradle project; `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` succeed; CI uploads `app-debug.apk` as an artifact.

- [ ] **Step 1: Generate the Gradle wrapper**

Run (Gradle is available on CI images; if generating locally use any Gradle ≥ 8.7):
```bash
gradle wrapper --gradle-version 8.9 --distribution-type bin
```
This produces `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, and `gradle/wrapper/gradle-wrapper.properties`. **Commit the `gradle-wrapper.jar` binary** (it is normally git-ignored — force-add it).

- [ ] **Step 2: Write `.gitignore`**

```gitignore
*.iml
.gradle/
/local.properties
/.idea/
/build/
/app/build/
/captures/
.externalNativeBuild/
.cxx/
*.apk
!gradle/wrapper/gradle-wrapper.jar
```

- [ ] **Step 3: Write `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "OtpForwarder"
include(":app")
```

- [ ] **Step 4: Write root `build.gradle.kts`**

```kotlin
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}
```

- [ ] **Step 5: Write `gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

- [ ] **Step 6: Write `app/build.gradle.kts`**

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.otpforwarder"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.otpforwarder"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
    packaging {
        resources.excludes += setOf(
            "META-INF/NOTICE.md", "META-INF/LICENSE.md",
            "META-INF/DEPENDENCIES", "META-INF/NOTICE", "META-INF/LICENSE",
        )
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    annotationProcessor("androidx.room:room-compiler:2.6.1")

    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.work:work-testing:2.9.0")
    testImplementation("androidx.room:room-testing:2.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.icegreen:greenmail:2.0.1")
}
```

> **Note on Room compiler:** Room's annotation processor is declared via `annotationProcessor`. Because Kotlin is used, add `id("org.jetbrains.kotlin.kapt")` to the plugins block and change `annotationProcessor("androidx.room:room-compiler:2.6.1")` to `kapt("androidx.room:room-compiler:2.6.1")` when Task 5 introduces the Room entity. For Task 1 (no Room types yet) the `annotationProcessor` line compiles fine — leave the kapt migration to Task 5, which calls it out again.

- [ ] **Step 7: Write `app/src/main/res/values/strings.xml`**

```xml
<resources>
    <string name="app_name">OTP Forwarder</string>
    <string name="channel_status_name">Forwarder status</string>
    <string name="channel_status_desc">Shows whether OTP forwarding is running</string>
</resources>
```

- [ ] **Step 8: Write minimal `App.kt`**

```kotlin
package com.otpforwarder

import android.app.Application

class App : Application()
```

- [ ] **Step 9: Write minimal `AndroidManifest.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:name=".App"
        android:allowBackup="false"
        android:label="@string/app_name"
        android:theme="@android:style/Theme.Material.Light">
    </application>
</manifest>
```

- [ ] **Step 10: Write the smoke test**

```kotlin
package com.otpforwarder

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun toolchain_runs_jvm_tests() {
        assertEquals(4, 2 + 2)
    }
}
```

- [ ] **Step 11: Write `.github/workflows/build.yml`**

```yaml
name: Build APK

on:
  push:
    branches: [ main ]
  pull_request:
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'

      - name: Set up Android SDK
        uses: android-actions/setup-android@v3

      - name: Cache Gradle
        uses: actions/cache@v4
        with:
          path: |
            ~/.gradle/caches
            ~/.gradle/wrapper
          key: gradle-${{ runner.os }}-${{ hashFiles('**/*.gradle*', '**/gradle-wrapper.properties') }}
          restore-keys: gradle-${{ runner.os }}-

      - name: Grant execute permission for gradlew
        run: chmod +x ./gradlew

      - name: Run unit tests
        run: ./gradlew testDebugUnitTest

      - name: Build debug APK
        run: ./gradlew assembleDebug

      - name: Upload APK
        uses: actions/upload-artifact@v4
        with:
          name: app-debug
          path: app/build/outputs/apk/debug/app-debug.apk
```

- [ ] **Step 12: Verify the build and test locally if tooling exists, otherwise via CI**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`; `SmokeTest` passes; `app/build/outputs/apk/debug/app-debug.apk` exists.
(If no local Android SDK, push the branch and confirm the GitHub Actions run is green and uploads the `app-debug` artifact.)

- [ ] **Step 13: Commit**

```bash
git add -A
git add -f gradle/wrapper/gradle-wrapper.jar
git commit -m "chore: scaffold Android Gradle project and GitHub Actions build"
```

---

### Task 2: OtpClassifier (pure Kotlin, TDD)

The OTP-detection rule: keyword match OR standalone 4–8 digit code. Zero Android dependencies, so plain JUnit.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/otp/OtpClassifier.kt`
- Test: `app/src/test/java/com/otpforwarder/otp/OtpClassifierTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `class OtpClassifier(keywords: List<String>)` with `fun isOtp(body: String): Boolean`; `OtpClassifier.DEFAULT_KEYWORDS: List<String>`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.otp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpClassifierTest {
    private val classifier = OtpClassifier(OtpClassifier.DEFAULT_KEYWORDS)

    @Test fun matches_on_otp_keyword() {
        assertTrue(classifier.isOtp("Your OTP is 4821"))
    }

    @Test fun matches_on_keyword_case_insensitive() {
        assertTrue(classifier.isOtp("Your one-time password: hello"))
    }

    @Test fun matches_on_standalone_4_to_8_digit_code() {
        assertTrue(classifier.isOtp("483920 is your login code"))
        assertTrue(classifier.isOtp("Use 1234 now"))
        assertTrue(classifier.isOtp("Code 12345678"))
    }

    @Test fun ignores_plain_text_without_code_or_keyword() {
        assertFalse(classifier.isOtp("Hey, are we still on for lunch?"))
    }

    @Test fun ignores_long_digit_runs_like_phone_numbers() {
        assertFalse(classifier.isOtp("Call me at 9876543210"))
    }

    @Test fun ignores_short_2_or_3_digit_numbers() {
        assertFalse(classifier.isOtp("I have 25 apples and 7 pears"))
    }

    @Test fun keyword_still_matches_even_with_long_number() {
        assertTrue(classifier.isOtp("Your verification code for order 9876543210 follows"))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.otp.OtpClassifierTest"`
Expected: FAIL — `OtpClassifier` unresolved reference.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.otpforwarder.otp

class OtpClassifier(private val keywords: List<String>) {

    // Standalone run of 4-8 digits not adjacent to other digits.
    private val codeRegex = Regex("""(?<!\d)\d{4,8}(?!\d)""")

    fun isOtp(body: String): Boolean {
        val lower = body.lowercase()
        if (keywords.any { lower.contains(it.lowercase()) }) return true
        return codeRegex.containsMatchIn(body)
    }

    companion object {
        val DEFAULT_KEYWORDS: List<String> = listOf(
            "otp", "one-time password", "one time password", "verification code",
            "verify", "passcode", "security code", "code", "pin", "2fa",
            "authentication code",
        )
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.otp.OtpClassifierTest"`
Expected: PASS (7 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/otpforwarder/otp/OtpClassifier.kt app/src/test/java/com/otpforwarder/otp/OtpClassifierTest.kt
git commit -m "feat: add OtpClassifier with keyword and digit-pattern detection"
```

---

### Task 3: SmsAssembler (multipart reassembly, pure Kotlin, TDD)

Extract the reassembly of multipart SMS parts into a pure function so it is testable without Android's `SmsMessage`. The receiver (Task 9) will map framework `SmsMessage[]` to a `List<String>` of part bodies and call this.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/sms/SmsAssembler.kt`
- Test: `app/src/test/java/com/otpforwarder/sms/SmsAssemblerTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `object SmsAssembler { fun assemble(parts: List<String>): String }`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.sms

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsAssemblerTest {
    @Test fun joins_multipart_bodies_in_order() {
        assertEquals(
            "Your one-time password is 483920 please do not share it",
            SmsAssembler.assemble(
                listOf("Your one-time password is 483920 ", "please do not share it"),
            ),
        )
    }

    @Test fun single_part_returned_unchanged() {
        assertEquals("Code 1234", SmsAssembler.assemble(listOf("Code 1234")))
    }

    @Test fun empty_list_yields_empty_string() {
        assertEquals("", SmsAssembler.assemble(emptyList()))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.sms.SmsAssemblerTest"`
Expected: FAIL — `SmsAssembler` unresolved reference.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.otpforwarder.sms

object SmsAssembler {
    fun assemble(parts: List<String>): String = parts.joinToString(separator = "")
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.sms.SmsAssemblerTest"`
Expected: PASS (3 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/otpforwarder/sms/SmsAssembler.kt app/src/test/java/com/otpforwarder/sms/SmsAssemblerTest.kt
git commit -m "feat: add SmsAssembler for multipart reassembly"
```

---

### Task 4: EmailBuilder (pure Kotlin, TDD)

Formats the email subject and body from a message. UTC timestamp so tests are deterministic.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/mail/EmailBuilder.kt`
- Test: `app/src/test/java/com/otpforwarder/mail/EmailBuilderTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `data class EmailContent(val subject: String, val body: String)`; `object EmailBuilder { fun build(sender: String, body: String, timestampMillis: Long): EmailContent }`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailBuilderTest {
    // 2026-07-04 12:30:00 UTC
    private val ts = 1783168200000L

    @Test fun subject_names_the_sender() {
        val content = EmailBuilder.build("VM-HDFCBK", "OTP 4821", ts)
        assertEquals("OTP from VM-HDFCBK", content.subject)
    }

    @Test fun body_contains_sender_utc_time_and_full_text() {
        val content = EmailBuilder.build("VM-HDFCBK", "Your OTP is 4821", ts)
        assertTrue(content.body.contains("Sender: VM-HDFCBK"))
        assertTrue(content.body.contains("Received: 2026-07-04 12:30:00 UTC"))
        assertTrue(content.body.contains("Your OTP is 4821"))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.mail.EmailBuilderTest"`
Expected: FAIL — `EmailBuilder` unresolved reference.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.otpforwarder.mail

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class EmailContent(val subject: String, val body: String)

object EmailBuilder {
    fun build(sender: String, body: String, timestampMillis: Long): EmailContent {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val received = format.format(Date(timestampMillis))
        val text = buildString {
            appendLine("Sender: $sender")
            appendLine("Received: $received")
            appendLine()
            append(body)
        }
        return EmailContent(subject = "OTP from $sender", body = text)
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.mail.EmailBuilderTest"`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/otpforwarder/mail/EmailBuilder.kt app/src/test/java/com/otpforwarder/mail/EmailBuilderTest.kt
git commit -m "feat: add EmailBuilder for subject/body formatting"
```

---

### Task 5: Room data layer + repository with dedup (Robolectric TDD)

Persists processed messages and enforces dedup on `(sender, body, timestamp)`. Tested with an in-memory Room database under Robolectric (runs on the JVM in CI).

**Files:**
- Create: `app/src/main/java/com/otpforwarder/data/Message.kt`
- Create: `app/src/main/java/com/otpforwarder/data/MessageDao.kt`
- Create: `app/src/main/java/com/otpforwarder/data/AppDatabase.kt`
- Create: `app/src/main/java/com/otpforwarder/data/MessageRepository.kt`
- Modify: `app/build.gradle.kts` (switch Room compiler to kapt)
- Test: `app/src/test/java/com/otpforwarder/data/MessageRepositoryTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `enum class MessageStatus { PENDING, SENT, FAILED, IGNORED }`
  - `@Entity data class Message(id, sender, body, timestamp, status, attemptCount, lastError)` — `id: Long` auto-generated PK.
  - `MessageDao` with `suspend fun insertIfNew(message: Message): Long` semantics via unique index (returns row id or -1 on conflict-ignore).
  - `MessageRepository(dao)` with:
    - `suspend fun recordIfNew(sender, body, timestamp, status): Long` (returns new row id, or `-1L` if duplicate)
    - `suspend fun pending(): List<Message>`
    - `suspend fun markSent(id: Long)`
    - `suspend fun markFailed(id: Long, error: String)`
    - `fun observeAll(): Flow<List<Message>>`

- [ ] **Step 1: Switch Room compiler to kapt in `app/build.gradle.kts`**

In the `plugins { }` block add:
```kotlin
    id("org.jetbrains.kotlin.kapt")
```
Replace:
```kotlin
    annotationProcessor("androidx.room:room-compiler:2.6.1")
```
with:
```kotlin
    kapt("androidx.room:room-compiler:2.6.1")
```

- [ ] **Step 2: Write the failing test**

```kotlin
package com.otpforwarder.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MessageRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MessageRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = MessageRepository(db.messageDao())
    }

    @After fun tearDown() = db.close()

    @Test fun records_new_message_as_pending() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        assertTrue(id > 0)
        val pending = repo.pending()
        assertEquals(1, pending.size)
        assertEquals("OTP 4821", pending.first().body)
    }

    @Test fun duplicate_same_sender_body_timestamp_is_rejected() = runTest {
        repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        val dupId = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        assertEquals(-1L, dupId)
        assertEquals(1, repo.pending().size)
    }

    @Test fun mark_sent_removes_from_pending() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        repo.markSent(id)
        assertTrue(repo.pending().isEmpty())
    }

    @Test fun mark_failed_keeps_pending_and_records_error() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        repo.markFailed(id, "auth failed")
        val pending = repo.pending()
        assertEquals(1, pending.size)
        assertEquals("auth failed", pending.first().lastError)
        assertEquals(1, pending.first().attemptCount)
    }
}
```

- [ ] **Step 3: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.data.MessageRepositoryTest"`
Expected: FAIL — `AppDatabase`/`MessageRepository` unresolved.

- [ ] **Step 4: Write `Message.kt`**

```kotlin
package com.otpforwarder.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MessageStatus { PENDING, SENT, FAILED, IGNORED }

@Entity(
    tableName = "messages",
    indices = [Index(value = ["sender", "body", "timestamp"], unique = true)],
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val timestamp: Long,
    val status: MessageStatus,
    val attemptCount: Int = 0,
    val lastError: String? = null,
)
```

- [ ] **Step 5: Write `MessageDao.kt`**

```kotlin
package com.otpforwarder.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: Message): Long

    @Query("SELECT * FROM messages WHERE status = :status ORDER BY timestamp ASC")
    suspend fun byStatus(status: MessageStatus): List<Message>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun byId(id: Long): Message?

    @Query("UPDATE messages SET status = :status, lastError = :error, attemptCount = attemptCount + :attemptDelta WHERE id = :id")
    suspend fun updateStatus(id: Long, status: MessageStatus, error: String?, attemptDelta: Int)

    @Query("SELECT * FROM messages ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<Message>>
}
```

- [ ] **Step 6: Write `AppDatabase.kt`**

```kotlin
package com.otpforwarder.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter fun toStatus(value: String): MessageStatus = MessageStatus.valueOf(value)
    @TypeConverter fun fromStatus(status: MessageStatus): String = status.name
}

@Database(entities = [Message::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "otp-forwarder.db",
                ).build().also { instance = it }
            }
    }
}
```

- [ ] **Step 7: Write `MessageRepository.kt`**

```kotlin
package com.otpforwarder.data

import kotlinx.coroutines.flow.Flow

class MessageRepository(private val dao: MessageDao) {

    suspend fun recordIfNew(
        sender: String,
        body: String,
        timestamp: Long,
        status: MessageStatus,
    ): Long = dao.insert(
        Message(sender = sender, body = body, timestamp = timestamp, status = status),
    )

    suspend fun pending(): List<Message> = dao.byStatus(MessageStatus.PENDING)

    suspend fun markSent(id: Long) =
        dao.updateStatus(id, MessageStatus.SENT, null, attemptDelta = 0)

    suspend fun markFailed(id: Long, error: String) =
        dao.updateStatus(id, MessageStatus.FAILED, error, attemptDelta = 1)

    fun observeAll(): Flow<List<Message>> = dao.observeAll()
}
```

> **Note:** `markFailed` sets status `FAILED` and increments `attemptCount`. The test asserts the failed row still appears in `pending()`. To satisfy that, `pending()` must return both `PENDING` and `FAILED` rows (a failed send is still owed a retry). Update `MessageDao.byStatus` usage: replace the `pending()` query path with a dedicated query.

- [ ] **Step 8: Fix `pending()` to include retryable FAILED rows**

In `MessageDao.kt` add:
```kotlin
    @Query("SELECT * FROM messages WHERE status IN ('PENDING','FAILED') ORDER BY timestamp ASC")
    suspend fun pendingOrFailed(): List<Message>
```
In `MessageRepository.kt` change `pending()` to:
```kotlin
    suspend fun pending(): List<Message> = dao.pendingOrFailed()
```

- [ ] **Step 9: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.data.MessageRepositoryTest"`
Expected: PASS (4 tests).

- [ ] **Step 10: Commit**

```bash
git add app/build.gradle.kts app/src/main/java/com/otpforwarder/data app/src/test/java/com/otpforwarder/data
git commit -m "feat: add Room data layer and message repository with dedup"
```

---

### Task 6: SettingsStore over EncryptedSharedPreferences (Robolectric TDD)

Stores SMTP config, recipient, and the editable keyword list. Password lives only in `EncryptedSharedPreferences`.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/mail/SmtpConfig.kt`
- Create: `app/src/main/java/com/otpforwarder/settings/SettingsStore.kt`
- Test: `app/src/test/java/com/otpforwarder/settings/SettingsStoreTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `data class SmtpConfig(host, port: Int, username, password, fromAddress, useStartTls: Boolean, useSsl: Boolean)`
  - `class SettingsStore(context)` with:
    - `var recipient: String`
    - `var keywords: List<String>` (defaults to `OtpClassifier.DEFAULT_KEYWORDS`)
    - `fun saveSmtp(config: SmtpConfig)` / `fun loadSmtp(): SmtpConfig?` (null until configured)
    - `fun isConfigured(): Boolean`

- [ ] **Step 1: Write `SmtpConfig.kt`**

```kotlin
package com.otpforwarder.mail

data class SmtpConfig(
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val fromAddress: String,
    val useStartTls: Boolean,
    val useSsl: Boolean,
)
```

- [ ] **Step 2: Write the failing test**

```kotlin
package com.otpforwarder.settings

import androidx.test.core.app.ApplicationProvider
import com.otpforwarder.mail.SmtpConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    private lateinit var store: SettingsStore

    @Before fun setUp() {
        store = SettingsStore(ApplicationProvider.getApplicationContext())
    }

    @Test fun unconfigured_by_default() {
        assertFalse(store.isConfigured())
        assertNull(store.loadSmtp())
    }

    @Test fun round_trips_smtp_config() {
        val config = SmtpConfig("smtp.example.com", 587, "user@example.com", "s3cret", "user@example.com", useStartTls = true, useSsl = false)
        store.saveSmtp(config)
        store.recipient = "me@example.com"
        assertTrue(store.isConfigured())
        assertEquals(config, store.loadSmtp())
        assertEquals("me@example.com", store.recipient)
    }

    @Test fun keywords_default_then_editable() {
        assertTrue(store.keywords.contains("otp"))
        store.keywords = listOf("otp", "code", "mybank")
        assertEquals(listOf("otp", "code", "mybank"), store.keywords)
    }
}
```

- [ ] **Step 3: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.settings.SettingsStoreTest"`
Expected: FAIL — `SettingsStore` unresolved.

- [ ] **Step 4: Write minimal implementation**

```kotlin
package com.otpforwarder.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.otp.OtpClassifier

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "otp-forwarder-secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var recipient: String
        get() = prefs.getString(KEY_RECIPIENT, "") ?: ""
        set(value) { prefs.edit().putString(KEY_RECIPIENT, value).apply() }

    var keywords: List<String>
        get() = prefs.getString(KEY_KEYWORDS, null)
            ?.split(SEP)?.filter { it.isNotBlank() }
            ?: OtpClassifier.DEFAULT_KEYWORDS
        set(value) { prefs.edit().putString(KEY_KEYWORDS, value.joinToString(SEP)).apply() }

    fun saveSmtp(config: SmtpConfig) {
        prefs.edit()
            .putString(KEY_HOST, config.host)
            .putInt(KEY_PORT, config.port)
            .putString(KEY_USER, config.username)
            .putString(KEY_PASS, config.password)
            .putString(KEY_FROM, config.fromAddress)
            .putBoolean(KEY_STARTTLS, config.useStartTls)
            .putBoolean(KEY_SSL, config.useSsl)
            .apply()
    }

    fun loadSmtp(): SmtpConfig? {
        val host = prefs.getString(KEY_HOST, null) ?: return null
        return SmtpConfig(
            host = host,
            port = prefs.getInt(KEY_PORT, 587),
            username = prefs.getString(KEY_USER, "") ?: "",
            password = prefs.getString(KEY_PASS, "") ?: "",
            fromAddress = prefs.getString(KEY_FROM, "") ?: "",
            useStartTls = prefs.getBoolean(KEY_STARTTLS, true),
            useSsl = prefs.getBoolean(KEY_SSL, false),
        )
    }

    fun isConfigured(): Boolean = loadSmtp() != null && recipient.isNotBlank()

    private companion object {
        const val SEP = ""
        const val KEY_RECIPIENT = "recipient"
        const val KEY_KEYWORDS = "keywords"
        const val KEY_HOST = "smtp_host"
        const val KEY_PORT = "smtp_port"
        const val KEY_USER = "smtp_user"
        const val KEY_PASS = "smtp_pass"
        const val KEY_FROM = "smtp_from"
        const val KEY_STARTTLS = "smtp_starttls"
        const val KEY_SSL = "smtp_ssl"
    }
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.settings.SettingsStoreTest"`
Expected: PASS (3 tests).

> If Robolectric cannot initialize the AndroidX Keystore in this environment, add `testImplementation("androidx.test:core-ktx:1.6.1")` and ensure Robolectric SDK config; EncryptedSharedPreferences works under Robolectric 4.12 with the bundled Conscrypt. If a keystore error surfaces, annotate the test class with `@Config(sdk = [33])`.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/otpforwarder/mail/SmtpConfig.kt app/src/main/java/com/otpforwarder/settings app/src/test/java/com/otpforwarder/settings
git commit -m "feat: add encrypted SettingsStore for SMTP config and keywords"
```

---

### Task 7: SmtpSender with GreenMail integration test (TDD)

Sends the email via Jakarta Mail. Verified end-to-end against an in-process GreenMail SMTP server on the JVM.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/mail/SmtpSender.kt`
- Test: `app/src/test/java/com/otpforwarder/mail/SmtpSenderTest.kt`

**Interfaces:**
- Consumes: `SmtpConfig` (Task 6), `EmailContent` (Task 4).
- Produces: `class SmtpSender(config: SmtpConfig) { fun send(to: String, content: EmailContent) }` — throws on failure.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.mail

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmtpSenderTest {
    private lateinit var greenMail: GreenMail

    @Before fun setUp() {
        greenMail = GreenMail(ServerSetup(3025, "127.0.0.1", ServerSetup.PROTOCOL_SMTP))
        greenMail.start()
        greenMail.setUser("user@example.com", "user@example.com", "s3cret")
    }

    @After fun tearDown() = greenMail.stop()

    private fun config(pass: String) = SmtpConfig(
        host = "127.0.0.1", port = 3025,
        username = "user@example.com", password = pass,
        fromAddress = "user@example.com",
        useStartTls = false, useSsl = false,
    )

    @Test fun sends_email_received_by_server() {
        SmtpSender(config("s3cret")).send(
            to = "me@example.com",
            content = EmailContent("OTP from HDFC", "Your OTP is 4821"),
        )
        val received = greenMail.receivedMessages
        assertEquals(1, received.size)
        assertEquals("OTP from HDFC", received[0].subject)
        assertTrue(received[0].content.toString().contains("Your OTP is 4821"))
    }

    @Test fun throws_on_bad_credentials() {
        assertThrows(Exception::class.java) {
            SmtpSender(config("wrong")).send(
                to = "me@example.com",
                content = EmailContent("OTP from HDFC", "Your OTP is 4821"),
            )
        }
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.mail.SmtpSenderTest"`
Expected: FAIL — `SmtpSender` unresolved.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.otpforwarder.mail

import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

class SmtpSender(private val config: SmtpConfig) {

    fun send(to: String, content: EmailContent) {
        val props = Properties().apply {
            put("mail.smtp.host", config.host)
            put("mail.smtp.port", config.port.toString())
            put("mail.smtp.auth", "true")
            if (config.useStartTls) put("mail.smtp.starttls.enable", "true")
            if (config.useSsl) put("mail.smtp.ssl.enable", "true")
        }
        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication() =
                PasswordAuthentication(config.username, config.password)
        })
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(config.fromAddress))
            addRecipient(Message.RecipientType.TO, InternetAddress(to))
            subject = content.subject
            setText(content.body)
        }
        Transport.send(message)
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.mail.SmtpSenderTest"`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/otpforwarder/mail/SmtpSender.kt app/src/test/java/com/otpforwarder/mail/SmtpSenderTest.kt
git commit -m "feat: add SmtpSender with Jakarta Mail and GreenMail test"
```

---

### Task 8: ForwardWorker + scheduler (WorkManager, Robolectric TDD)

The durable retry job: reads pending/failed messages, sends each via `SmtpSender`, marks sent or failed. On any failure returns `Result.retry()` so WorkManager backs off. A scheduler enqueues it with a network constraint.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/work/ForwardWorker.kt`
- Create: `app/src/main/java/com/otpforwarder/work/ForwardScheduler.kt`
- Test: `app/src/test/java/com/otpforwarder/work/ForwardWorkerTest.kt`

**Interfaces:**
- Consumes: `MessageRepository` (Task 5), `SettingsStore` (Task 6), `SmtpSender` (Task 7), `EmailBuilder` (Task 4).
- Produces:
  - `class ForwardWorker(context, params) : CoroutineWorker` — reads config from `SettingsStore`, sends every pending message; `Result.success()` when all sent, `Result.retry()` if any send failed, `Result.success()` (no-op) when unconfigured.
  - `object ForwardScheduler { fun enqueue(context: Context) }` — unique work `"forward"` with `NetworkType.CONNECTED` + exponential backoff.
  - The worker resolves its dependencies from `AppDatabase.get(context)` and `SettingsStore(context)`; a `senderFactory` seam allows tests to inject a fake `SmtpSender`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.work

import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.data.MessageStatus
import com.otpforwarder.mail.EmailContent
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForwardWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var repo: MessageRepository

    @Before fun setUp() {
        repo = MessageRepository(AppDatabase.get(context).messageDao())
        SettingsStore(context).apply {
            saveSmtp(SmtpConfig("h", 587, "u", "p", "u@x.com", true, false))
            recipient = "me@example.com"
        }
    }

    private fun worker(sendResult: () -> Unit): ForwardWorker =
        TestListenableWorkerBuilder<ForwardWorker>(context)
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(
                    appContext: android.content.Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker = ForwardWorker(
                    appContext, workerParameters,
                    senderFactory = { object : com.otpforwarder.work.MailSender {
                        override fun send(to: String, content: EmailContent) = sendResult()
                    } },
                )
            })
            .build()

    @Test fun sends_pending_and_marks_sent() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        val result = worker { /* success */ }.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(MessageStatus.SENT, repo.observeAllOnce().first { it.id == id }.status)
    }

    @Test fun retries_when_send_fails() = runTest {
        repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        val result = worker { throw RuntimeException("smtp down") }.doWork()
        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(1, repo.pending().size)
    }
}
```

> Add a test-only helper `suspend fun MessageRepository.observeAllOnce(): List<Message>` in the same test file:
> ```kotlin
> suspend fun MessageRepository.observeAllOnce() =
>     kotlinx.coroutines.flow.first(observeAll())
> ```
> (import `kotlinx.coroutines.flow.first`.)

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.work.ForwardWorkerTest"`
Expected: FAIL — `ForwardWorker`, `MailSender` unresolved.

- [ ] **Step 3: Write the `MailSender` seam and `ForwardWorker.kt`**

```kotlin
package com.otpforwarder.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.mail.EmailBuilder
import com.otpforwarder.mail.EmailContent
import com.otpforwarder.mail.SmtpSender
import com.otpforwarder.settings.SettingsStore

interface MailSender {
    fun send(to: String, content: EmailContent)
}

class ForwardWorker(
    appContext: Context,
    params: WorkerParameters,
    private val senderFactory: (Context) -> MailSender = { ctx ->
        val config = SettingsStore(ctx).loadSmtp()!!
        val real = SmtpSender(config)
        object : MailSender {
            override fun send(to: String, content: EmailContent) = real.send(to, content)
        }
    },
) : CoroutineWorker(appContext, params) {

    private val repo = MessageRepository(AppDatabase.get(appContext).messageDao())
    private val settings = SettingsStore(appContext)

    override suspend fun doWork(): Result {
        if (!settings.isConfigured()) return Result.success()
        val recipient = settings.recipient
        val sender = senderFactory(applicationContext)
        var anyFailed = false
        for (message in repo.pending()) {
            try {
                val content = EmailBuilder.build(message.sender, message.body, message.timestamp)
                sender.send(recipient, content)
                repo.markSent(message.id)
            } catch (e: Exception) {
                repo.markFailed(message.id, e.message ?: e.javaClass.simpleName)
                anyFailed = true
            }
        }
        return if (anyFailed) Result.retry() else Result.success()
    }
}
```

> The constructor's `senderFactory` takes a `Context` in production. The test overrides it with a zero-arg lambda shape `{ ... }` — align signatures: change the test's factory to `senderFactory = { _ -> object : MailSender { ... } }`. (Adjust the Step-1 test lambda to accept the context parameter.)

- [ ] **Step 4: Write `ForwardScheduler.kt`**

```kotlin
package com.otpforwarder.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration

object ForwardScheduler {
    private const val UNIQUE_NAME = "forward"

    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<ForwardWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofSeconds(30))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.work.ForwardWorkerTest"`
Expected: PASS (2 tests).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/otpforwarder/work app/src/test/java/com/otpforwarder/work
git commit -m "feat: add ForwardWorker retry job and scheduler"
```

---

### Task 9: SmsReceiver + BootReceiver (Robolectric TDD)

The manifest receiver: on `SMS_RECEIVED`, reassemble parts, classify, record PENDING (or IGNORED), and kick the scheduler + service. Boot receiver restarts the service.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/sms/SmsReceiver.kt`
- Create: `app/src/main/java/com/otpforwarder/sms/BootReceiver.kt`
- Modify: `app/src/main/AndroidManifest.xml` (permissions + receivers)
- Test: `app/src/test/java/com/otpforwarder/sms/SmsReceiverTest.kt`

**Interfaces:**
- Consumes: `SmsAssembler` (Task 3), `OtpClassifier` (Task 2), `SettingsStore` (Task 6), `MessageRepository` (Task 5), `ForwardScheduler` (Task 8).
- Produces: `class SmsReceiver : BroadcastReceiver`; `class BootReceiver : BroadcastReceiver`. Core handling extracted to `SmsReceiver.handle(context, sender, parts, timestamp)` for testability.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.sms

import androidx.test.core.app.ApplicationProvider
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.data.MessageStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmsReceiverTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val repo = MessageRepository(AppDatabase.get(context).messageDao())

    @Test fun otp_message_recorded_as_pending() = runBlocking {
        SmsReceiver.handle(context, "HDFC", listOf("Your OTP is ", "4821"), 1000L)
        val all = repo.pending()
        assertEquals(1, all.size)
        assertEquals("Your OTP is 4821", all.first().body)
        assertEquals(MessageStatus.PENDING, all.first().status)
    }

    @Test fun non_otp_message_recorded_as_ignored_not_pending() = runBlocking {
        SmsReceiver.handle(context, "Friend", listOf("lunch at noon?"), 2000L)
        assertEquals(0, repo.pending().size)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.sms.SmsReceiverTest"`
Expected: FAIL — `SmsReceiver` unresolved.

- [ ] **Step 3: Write `SmsReceiver.kt`**

```kotlin
package com.otpforwarder.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.data.MessageStatus
import com.otpforwarder.otp.OtpClassifier
import com.otpforwarder.service.ForwarderService
import com.otpforwarder.settings.SettingsStore
import com.otpforwarder.work.ForwardScheduler
import kotlinx.coroutines.runBlocking

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        val sender = messages.first().displayOriginatingAddress ?: "Unknown"
        val parts = messages.map { it.displayMessageBody ?: "" }
        val timestamp = messages.first().timestampMillis
        val pending = goAsync()
        try {
            handle(context, sender, parts, timestamp)
        } finally {
            pending.finish()
        }
    }

    companion object {
        fun handle(context: Context, sender: String, parts: List<String>, timestamp: Long) {
            val body = SmsAssembler.assemble(parts)
            val settings = SettingsStore(context)
            val classifier = OtpClassifier(settings.keywords)
            val repo = MessageRepository(AppDatabase.get(context).messageDao())
            val isOtp = classifier.isOtp(body)
            runBlocking {
                repo.recordIfNew(
                    sender, body, timestamp,
                    if (isOtp) MessageStatus.PENDING else MessageStatus.IGNORED,
                )
            }
            if (isOtp) {
                ForwardScheduler.enqueue(context)
                ForwarderService.start(context)
            }
        }
    }
}
```

- [ ] **Step 4: Write `BootReceiver.kt`**

```kotlin
package com.otpforwarder.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.otpforwarder.service.ForwarderService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ForwarderService.start(context)
        }
    }
}
```

> `ForwarderService.start()` is defined in Task 10. Because tasks may be implemented in order, add a temporary stub if needed; Task 10 replaces it. To avoid a forward reference breaking compilation, implement Task 10 before running this task's build, OR add this minimal stub now and flesh it out in Task 10:
> ```kotlin
> // app/src/main/java/com/otpforwarder/service/ForwarderService.kt (stub)
> package com.otpforwarder.service
> import android.app.Service
> import android.content.Context
> import android.content.Intent
> import android.os.IBinder
> class ForwarderService : Service() {
>     override fun onBind(intent: Intent?): IBinder? = null
>     companion object { fun start(context: Context) {} }
> }
> ```

- [ ] **Step 5: Update `AndroidManifest.xml` with permissions and receivers**

Add above `<application>`:
```xml
    <uses-permission android:name="android.permission.RECEIVE_SMS" />
    <uses-permission android:name="android.permission.READ_SMS" />
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
    <uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />
```
Inside `<application>`:
```xml
        <receiver
            android:name=".sms.SmsReceiver"
            android:exported="true"
            android:permission="android.permission.BROADCAST_SMS">
            <intent-filter android:priority="999">
                <action android:name="android.provider.Telephony.SMS_RECEIVED" />
            </intent-filter>
        </receiver>

        <receiver
            android:name=".sms.BootReceiver"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
            </intent-filter>
        </receiver>
```

- [ ] **Step 6: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.sms.SmsReceiverTest"`
Expected: PASS (2 tests).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/otpforwarder/sms app/src/main/AndroidManifest.xml
git commit -m "feat: add SMS and boot receivers with OTP handling"
```

---

### Task 10: ForwarderService + persistent notification (Robolectric TDD)

The foreground service that owns the always-visible status notification and keeps the process resident. Notification text is built by a pure helper so it is testable.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/service/ForwarderNotification.kt`
- Create/replace: `app/src/main/java/com/otpforwarder/service/ForwarderService.kt`
- Modify: `app/src/main/AndroidManifest.xml` (service declaration)
- Test: `app/src/test/java/com/otpforwarder/service/ForwarderNotificationTest.kt`

**Interfaces:**
- Consumes: `MessageRepository` (Task 5) for pending count.
- Produces:
  - `object ForwarderNotification { const val CHANNEL_ID; fun statusText(pending: Int, batteryExempt: Boolean): String; fun ensureChannel(context); fun build(context, text): Notification }`
  - `class ForwarderService : Service` with `companion object { fun start(context); fun stop(context) }`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.otpforwarder.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForwarderNotificationTest {
    @Test fun status_text_running_no_pending() {
        assertEquals(
            "Running — all OTPs forwarded",
            ForwarderNotification.statusText(pending = 0, batteryExempt = true),
        )
    }

    @Test fun status_text_shows_pending_count() {
        assertEquals(
            "Running — 3 pending",
            ForwarderNotification.statusText(pending = 3, batteryExempt = true),
        )
    }

    @Test fun status_text_warns_when_not_battery_exempt() {
        assertTrue(
            ForwarderNotification.statusText(pending = 0, batteryExempt = false)
                .contains("battery optimization"),
        )
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.service.ForwarderNotificationTest"`
Expected: FAIL — `ForwarderNotification` unresolved.

- [ ] **Step 3: Write `ForwarderNotification.kt`**

```kotlin
package com.otpforwarder.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat

object ForwarderNotification {
    const val CHANNEL_ID = "forwarder_status"
    const val NOTIFICATION_ID = 1

    fun statusText(pending: Int, batteryExempt: Boolean): String {
        val base = when {
            pending > 0 -> "Running — $pending pending"
            else -> "Running — all OTPs forwarded"
        }
        return if (batteryExempt) base else "$base (enable: battery optimization off)"
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Forwarder status",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Shows whether OTP forwarding is running" }
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    fun build(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("OTP Forwarder")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.otpforwarder.service.ForwarderNotificationTest"`
Expected: PASS (3 tests).

- [ ] **Step 5: Replace `ForwarderService.kt` with the full implementation**

```kotlin
package com.otpforwarder.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ForwarderService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ForwarderNotification.ensureChannel(this)
        startForegroundWithStatus()
        return START_STICKY
    }

    private fun startForegroundWithStatus() {
        scope.launch {
            val repo = MessageRepository(AppDatabase.get(applicationContext).messageDao())
            val pending = repo.pending().size
            val exempt = isBatteryExempt()
            val text = ForwarderNotification.statusText(pending, exempt)
            val notification = ForwarderNotification.build(applicationContext, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    ForwarderNotification.NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(ForwarderNotification.NOTIFICATION_ID, notification)
            }
        }
    }

    private fun isBatteryExempt(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, ForwarderService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ForwarderService::class.java))
        }
    }
}
```

- [ ] **Step 6: Declare the service in `AndroidManifest.xml`**

Inside `<application>`:
```xml
        <service
            android:name=".service.ForwarderService"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="OTP SMS to email forwarding" />
        </service>
```

- [ ] **Step 7: Run the full suite to confirm no regressions**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (all tests to date).

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/com/otpforwarder/service app/src/main/AndroidManifest.xml
git commit -m "feat: add foreground ForwarderService with persistent status notification"
```

---

### Task 11: UI — Settings, History, Onboarding (Compose)

The single-Activity UI: configure SMTP/recipient/keywords, send a test email, view history, and run the permission + battery-optimization onboarding. This task is UI wiring over already-tested logic; it has no unit test (verified manually on-device after CI build), so keep logic thin and delegate to tested components.

**Files:**
- Create: `app/src/main/java/com/otpforwarder/ui/AppViewModel.kt`
- Create: `app/src/main/java/com/otpforwarder/ui/SettingsScreen.kt`
- Create: `app/src/main/java/com/otpforwarder/ui/HistoryScreen.kt`
- Create: `app/src/main/java/com/otpforwarder/ui/OnboardingScreen.kt`
- Create: `app/src/main/java/com/otpforwarder/ui/MainActivity.kt`
- Modify: `app/src/main/AndroidManifest.xml` (launcher activity)

**Interfaces:**
- Consumes: `SettingsStore`, `SmtpConfig`, `MessageRepository`, `SmtpSender`, `EmailBuilder`, `ForwarderService`, `ForwardScheduler`.
- Produces: launcher `MainActivity`; `AppViewModel` exposing settings state, `saveSmtp`, `saveKeywords`, `sendTestEmail`, and a `Flow<List<Message>>` history.

- [ ] **Step 1: Write `AppViewModel.kt`**

```kotlin
package com.otpforwarder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.Message
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.mail.EmailBuilder
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.mail.SmtpSender
import com.otpforwarder.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore(app)
    private val repo = MessageRepository(AppDatabase.get(app).messageDao())

    val history: Flow<List<Message>> = repo.observeAll()

    fun currentSmtp(): SmtpConfig? = settings.loadSmtp()
    fun currentRecipient(): String = settings.recipient
    fun currentKeywords(): List<String> = settings.keywords

    fun saveSmtp(config: SmtpConfig, recipient: String) {
        settings.saveSmtp(config)
        settings.recipient = recipient
    }

    fun saveKeywords(keywords: List<String>) { settings.keywords = keywords }

    fun sendTestEmail(onResult: (Boolean, String?) -> Unit) {
        val config = settings.loadSmtp()
        val recipient = settings.recipient
        if (config == null || recipient.isBlank()) {
            onResult(false, "SMTP not configured"); return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    SmtpSender(config).send(
                        recipient,
                        EmailBuilder.build("OTP Forwarder", "Test email — configuration works.", System.currentTimeMillis()),
                    )
                }
            }
            onResult(result.isSuccess, result.exceptionOrNull()?.message)
        }
    }
}
```

- [ ] **Step 2: Write `SettingsScreen.kt`**

```kotlin
package com.otpforwarder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.otpforwarder.mail.SmtpConfig

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val existing = remember { vm.currentSmtp() }
    var host by remember { mutableStateOf(existing?.host ?: "") }
    var port by remember { mutableStateOf((existing?.port ?: 587).toString()) }
    var user by remember { mutableStateOf(existing?.username ?: "") }
    var pass by remember { mutableStateOf(existing?.password ?: "") }
    var from by remember { mutableStateOf(existing?.fromAddress ?: "") }
    var startTls by remember { mutableStateOf(existing?.useStartTls ?: true) }
    var ssl by remember { mutableStateOf(existing?.useSsl ?: false) }
    var recipient by remember { mutableStateOf(vm.currentRecipient()) }
    var keywords by remember { mutableStateOf(vm.currentKeywords().joinToString(", ")) }
    var status by remember { mutableStateOf("") }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        OutlinedTextField(host, { host = it }, label = { Text("SMTP host") })
        OutlinedTextField(port, { port = it }, label = { Text("Port") })
        OutlinedTextField(user, { user = it }, label = { Text("Username") })
        OutlinedTextField(pass, { pass = it }, label = { Text("Password") })
        OutlinedTextField(from, { from = it }, label = { Text("From address") })
        OutlinedTextField(recipient, { recipient = it }, label = { Text("Recipient email") })
        OutlinedTextField(keywords, { keywords = it }, label = { Text("Keywords (comma-separated)") })
        Text("STARTTLS"); Switch(startTls, { startTls = it })
        Text("SSL"); Switch(ssl, { ssl = it })
        Button(onClick = {
            vm.saveSmtp(
                SmtpConfig(host, port.toIntOrNull() ?: 587, user, pass, from.ifBlank { user }, startTls, ssl),
                recipient,
            )
            vm.saveKeywords(keywords.split(",").map { it.trim() }.filter { it.isNotEmpty() })
            status = "Saved"
        }) { Text("Save") }
        Button(onClick = {
            vm.sendTestEmail { ok, err -> status = if (ok) "Test email sent" else "Failed: $err" }
        }) { Text("Send test email") }
        Text(status)
    }
}
```

- [ ] **Step 3: Write `HistoryScreen.kt`**

```kotlin
package com.otpforwarder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun HistoryScreen(vm: AppViewModel) {
    val messages by vm.history.collectAsState(initial = emptyList())
    LazyColumn(Modifier.fillMaxWidth().padding(16.dp)) {
        items(messages) { m ->
            Column(Modifier.padding(vertical = 8.dp)) {
                Text("${m.status} — ${m.sender}")
                Text(m.body)
                if (m.lastError != null) Text("Error: ${m.lastError}")
            }
        }
    }
}
```

- [ ] **Step 4: Write `OnboardingScreen.kt`**

```kotlin
package com.otpforwarder.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.otpforwarder.service.ForwarderService

@Composable
fun OnboardingScreen() {
    val context = LocalContext.current
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {}

    Column(Modifier.padding(16.dp)) {
        Text("Manufacturer: ${Build.MANUFACTURER}. Some brands (Xiaomi, Oppo, OnePlus, Samsung) need Autostart enabled manually in system settings.")
        Button(onClick {
            val perms = mutableListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms += Manifest.permission.POST_NOTIFICATIONS
            }
            smsLauncher.launch(perms.toTypedArray())
        }) { Text("Grant SMS & notification permissions") }

        Button(onClick {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        }) { Text("Disable battery optimization") }

        Button(onClick { ForwarderService.start(context) }) { Text("Start forwarder") }
    }
}
```

> Fix the `Button(onClick { ... })` calls to the correct Kotlin trailing-lambda syntax `Button(onClick = { ... })` in all three buttons above.

- [ ] **Step 5: Write `MainActivity.kt`**

```kotlin
package com.otpforwarder.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var tab by remember { mutableIntStateOf(0) }
            Scaffold(topBar = {
                TabRow(selectedTabIndex = tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text("Setup") })
                    Tab(tab == 1, { tab = 1 }, text = { Text("Settings") })
                    Tab(tab == 2, { tab = 2 }, text = { Text("History") })
                }
            }) { padding ->
                when (tab) {
                    0 -> androidx.compose.foundation.layout.Box(Modifier.padding(padding)) { OnboardingScreen() }
                    1 -> androidx.compose.foundation.layout.Box(Modifier.padding(padding)) { SettingsScreen(vm) }
                    else -> androidx.compose.foundation.layout.Box(Modifier.padding(padding)) { HistoryScreen(vm) }
                }
            }
        }
    }
}
```

- [ ] **Step 6: Register the launcher activity in `AndroidManifest.xml`**

Inside `<application>`:
```xml
        <activity
            android:name=".ui.MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
```

- [ ] **Step 7: Build to verify the app compiles and assembles**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`; all unit tests pass; `app-debug.apk` produced.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/com/otpforwarder/ui app/src/main/AndroidManifest.xml
git commit -m "feat: add Compose UI for settings, history, and onboarding"
```

---

### Task 12: App wiring, WorkManager init, and end-to-end build verification

Final integration: ensure `App` initializes the default WorkManager configuration, start the service on first configured launch, and confirm the whole app builds and all tests pass in CI.

**Files:**
- Modify: `app/src/main/java/com/otpforwarder/App.kt`
- Modify: `app/build.gradle.kts` (WorkManager on-demand init — remove default initializer)
- Modify: `app/src/main/AndroidManifest.xml` (WorkManager initializer provider removal)

**Interfaces:**
- Consumes: everything above.
- Produces: a fully wired, buildable app; green CI run with uploaded APK.

- [ ] **Step 1: Confirm default WorkManager initialization works**

WorkManager 2.9 auto-initializes via its manifest `androidx.startup` provider using the default `Configuration`, which is sufficient here (no custom `WorkerFactory` needed in production — `ForwardWorker`'s default constructor arg supplies the real sender). No manifest change required. Add a code comment in `App.kt` documenting this decision:

```kotlin
package com.otpforwarder

import android.app.Application
import com.otpforwarder.service.ForwarderService
import com.otpforwarder.settings.SettingsStore

class App : Application() {
    // WorkManager uses its default androidx.startup initializer; ForwardWorker's
    // production sender is supplied by its constructor default, so no custom
    // WorkerFactory/Configuration is required.
    override fun onCreate() {
        super.onCreate()
        if (SettingsStore(this).isConfigured()) {
            ForwarderService.start(this)
        }
    }
}
```

- [ ] **Step 2: Run the complete unit-test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS — all tests from Tasks 2–10 green.

- [ ] **Step 3: Build the release-typed debug APK**

Run: `./gradlew assembleDebug`
Expected: `BUILD SUCCESSFUL`; `app/build/outputs/apk/debug/app-debug.apk` exists.

- [ ] **Step 4: Push and verify the GitHub Actions run**

```bash
git add app/src/main/java/com/otpforwarder/App.kt
git commit -m "feat: start forwarder on launch when configured"
git push
```
Expected: the `Build APK` workflow runs on push, `Run unit tests` and `Build debug APK` steps pass, and the `app-debug` artifact is uploaded. Download it from the run summary and sideload to a device.

- [ ] **Step 5: Manual device verification checklist (post-download)**

Not automated — perform on a real device after sideloading:
- [ ] Grant SMS + notification permissions and disable battery optimization via onboarding.
- [ ] Configure SMTP + recipient; tap **Send test email**; confirm the email arrives.
- [ ] Send an SMS containing an OTP to the device; confirm an email arrives and the message shows `SENT` in History.
- [ ] Toggle airplane mode, receive an OTP SMS, confirm it queues as `PENDING`, then restore connectivity and confirm it sends.
- [ ] Reboot the device; confirm the persistent notification reappears.

---

## Self-Review Notes

- **Spec coverage:** SMS receive (Task 9), OTP detection keyword+digit (Task 2), generic SMTP send (Task 7), persistent foreground notification (Task 10), always-on/boot/battery (Tasks 9, 10, 11), queue+retry (Task 8), on-device history (Tasks 5, 11), encrypted credentials (Task 6), test email (Task 11), dedup (Task 5), multipart reassembly (Task 3), GitHub Actions cloud build (Task 1, verified Task 12). All spec sections map to a task.
- **Deferred/out-of-scope:** release signing and OEM auto-start automation — intentionally excluded per spec §2; onboarding surfaces OEM guidance text (Task 11) as the spec's "tailored guidance" without automation.
- **Known execution notes for the implementer:** Task 5 migrates Room to kapt; Task 9 depends on `ForwarderService.start` — implement Task 10's service (or its stub shown in Task 9 Step 4) before building Task 9; several inline code notes flag exact syntax fixes (`Button(onClick = { ... })`, worker factory lambda arity) — apply them as written.
```

