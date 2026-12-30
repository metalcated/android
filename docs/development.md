# Developing Mirador for Android

How to build and run the app, sign in with Google and Microsoft in your own build, work on the engine beside it, and where the code lives. [Architecture](architecture.md) explains the layers, and [CONTRIBUTING.md](../CONTRIBUTING.md) what a good change looks like.

- [Getting started](#getting-started)
- [Sign-in](#sign-in)
- [An app id of your own](#an-app-id-of-your-own)
- [Working on the engine](#working-on-the-engine)
- [Tests](#tests)
- [Layout](#layout)

## Getting started

Requirements: JDK 17 and the Android SDK with platform 37.2 (Android Studio installs both).

```sh
./gradlew assembleDebug
./gradlew installDebug    # on a running emulator or device
```

Or open the folder in Android Studio and run the `app` configuration. The app runs on Android 10 (API 29) and newer, on arm64 phones and on the emulator (arm64 on Apple silicon, x86_64 elsewhere).

A debug build started with the extra `signedIn` opens on built-in sample mail instead of the engine, for screenshots and for trying screens without an account:

```sh
adb shell am start -n dev.metalcated.mirador/.MainActivity --ez signedIn true
```

Add `--es present add-account` to open on the add-account sheet (09 · Add account), or `--es present other-address` on Another address (10 · IMAP setup). `--es present computer` opens on Scan code from computer, with `--es scanDemo number`, `failed`, `review`, `new`, `added` or `paired` for its later steps without a computer. `--es present inbox-zero` opens on an empty inbox (07 · Inbox zero), `notifications-ask` on 16 · Ask, and `notify` asks for notifications if they were never answered and posts one for the newest thread. The sample mail knows Fastmail's own domains and the well-known providers' servers, never touches the network, and refuses every sign-in.

The mail engine, [mirador-core](https://github.com/metalcated/mirador-core), comes from its GitHub release: the `miradorCore` Gradle task downloads `MiradorCoreAndroid.zip` for the version in `gradle.properties` (`mirador.core.version`), refuses it unless its SHA-256 matches `mirador.core.sha256`, and adds its shared libraries and Kotlin bindings to the build. No Rust needed. To change the engine and the app together, see [Working on the engine](#working-on-the-engine).

## Sign-in

Google and Microsoft sign in on their own pages (OAuth with PKCE), opened in a Custom Tab, with the app's own client ids. They are public (a phone app has no secret) but not in the repo: put them in the gitignored `local.properties`.

```properties
mirador.googleClientId=1234-abc.apps.googleusercontent.com
mirador.microsoftClientId=00000000-0000-0000-0000-000000000000
```

- **Google** sends the page back to the client id reversed, `com.googleusercontent.apps.1234-abc:/oauth2redirect`, which the manifest catches. Use a Google OAuth client that allows that custom-scheme redirect for the package `dev.metalcated.mirador`.
- **Microsoft** sends it back to `msauth.dev.metalcated.mirador://auth` (`msauth.<app id>://auth`), the redirect the iOS app registers too: Azure portal › App registrations › Mirador › Authentication › Mobile and desktop applications.

Build again after changing them. A value left empty, or of the wrong shape, keeps that button, which then says sign-in isn't set up in this build. A redirect counts only while a sign-in started in the app waits for it, and only once.

### Push

Mirador has no push relay: the phone registers nowhere, and every account keeps the background check. The code used to name Nimbra's (`push.nimbra.me`): Mirador removed it, and `PushTest.withoutAPushServerNothingIsMade` keeps it out.

The code for push is Nimbra's and stays in the app, unused ([push](https://github.com/nimbra-mail/push) is Nimbra's; the engine's side is `docs/push.md` in mirador-core, which also names the only server it accepts). Change `docs/privacy.md` in mirador-desktop before a build has one: it says that there is none. Such a build pushes through the relay and Firebase Cloud Messaging. It needs the relay's address and the Firebase app's four public values; they are not in the repo. Put them in the gitignored `local.properties`:

```properties
mirador.pushServer=https://push.example.com
mirador.firebase.projectId=mirador-mail
mirador.firebase.appId=1:123456789012:android:0123456789abcdef
mirador.firebase.apiKey=AIza...
mirador.firebase.senderId=123456789012
mirador.gmailTopic=projects/<pub/sub project>/topics/gmail-push
```

or drop the Firebase console's `google-services.json` (gitignored too) into `app/`: the build reads the client for `dev.metalcated.mirador` from it. There is no Google Services plugin: the app starts Firebase itself (`PushTokens`), only in a build that pushes, with token auto-init off, Firebase's own start provider removed, and nothing of Firebase but Messaging (no analytics). Without the relay or the values, or with any of the wrong shape, the push service is left out of the manifest, sign-in asks for nothing push needs, and every account keeps the background check. `mirador.gmailTopic` is the relay's Pub/Sub topic (its README); without it Gmail accounts stay on the background check while Microsoft's are pushed.

The relay must have FCM turned on (`FCM_*` in its README) and the Android Google client id in `GOOGLE_CLIENT_IDS`. The server takes 30 registrations a day from a phone, accounts included, so the app registers only when the FCM token changed or a day passed, and counts what it spends (`PushStore.spendRegistration`).

### Usage counts

Release builds count opens anonymously (README, "Telemetry") when they are made with the PostHog key: `MIRADOR_POSTHOG_KEY` from the environment or a Gradle property, else the line `MIRADOR_POSTHOG_KEY=phc_…` in `~/.config/mirador/build.env`, as the iOS and Mac releases get it. Debug builds never send anything.

## An app id of your own

A phone keeps one app per id and only updates it from the same signer, so a build of yours can't replace the Mirador from Mirador's releases. To have both, give yours an id of its own in the gitignored `local.properties`:

```properties
mirador.applicationId=com.example.mirador
```

Its accounts and mail are its own. Microsoft's redirect follows the id, `msauth.<app id>://auth`, so the registration behind `mirador.microsoftClientId` needs that one (Authentication › Add a platform › iOS / macOS makes it from the id, and it serves an iPhone build under the same id too). Push needs a Firebase app for the id and a relay that pushes to it; without them new mail comes with the background check. An id of the wrong shape stops the build.

## Working on the engine

To build the app against your own copy of [mirador-core](https://github.com/metalcated/mirador-core) instead of the release, clone it next to this repo, build it for Android and switch to it. Building the engine needs rustup, the Android NDK (Android Studio's SDK Manager) and cargo-ndk:

```sh
git clone https://github.com/metalcated/mirador-core ../core
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
../core/scripts/build-android-core.sh   # again after every change to the engine
scripts/local-core.sh on                # the engine from ../core/android
scripts/local-core.sh status            # which one the build uses
scripts/local-core.sh off               # back to the release
```

`on` sets `mirador.core=local` in the gitignored `local.properties`; nothing committed changes. To take up a new engine release, set `mirador.core.version` and `mirador.core.sha256` in `gradle.properties` to the release's version and the checksum of its `MiradorCoreAndroid.zip` (core's release prints it).

The bindings are generated by UniFFI from the same `mirador-ffi` crate as the iOS app's Swift package, so the engine's API is the same on both: a method the iOS app calls has the same name and arguments here, in Kotlin's spelling.

## Tests

```sh
./gradlew testDebugUnitTest              # on the JVM: the model, DNS answers, the OAuth config, retries
./gradlew connectedDebugAndroidTest      # on a device or emulator: the Keystore secret store
```

Unit tests run the app model on `SampleEngine` (no engine library is loaded), and never touch the network or a real account.

## Layout

- `app/build.gradle.kts`: the app (Android 10+, Compose), its client ids, and the `miradorCore` task that brings in the engine
- `gradle/libs.versions.toml`: every dependency's version
- `app/src/main/java/dev/metalcated/mirador/`
  - `MainActivity.kt`: the one activity: opens the engine, sign-in pages and their answers
  - `app/`: the root (Welcome, or the Inbox and its threads)
  - `features/`: one folder per screen (Welcome, Inbox, Thread)
  - `model/`: app state (`AppModel`), the sample mail and `SampleEngine`, dates and names as shown
  - `engine/`: the engine's host (its threads, folders, Keystore secret store, DNS resolver, OAuth config and errors), and `SharedEngine`, the process's one
  - `background/`: what runs outside a screen: notifications (`SystemNotifier`, their ledger `NotificationStore`, their answers), the background refresh (WorkManager) and usage counts
  - `design/`: colors, text styles, icons, avatars, pills and buttons, from the Figma kit
- `app/src/main/res/`: strings, fonts, and the kit's icons as vector drawables (`scripts/import-icons.py`)
- `app/src/test/`, `app/src/androidTest/`: unit and device tests
