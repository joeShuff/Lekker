# Lekker for Android and iOS

The native app, in Kotlin Multiplatform with [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/). It talks to the same server as the web app.

| Where | What |
| --- | --- |
| `shared/` | The whole app: screens, theme, sign-in and API calls. Almost all of it is in `commonMain`. |
| `androidApp/` | The Android entry point, icon and manifest. |
| `iosApp/` | The Xcode project that wraps `shared/`. |
| `../shared/models/` | The API's request and response classes, compiled into both the server and the app. |

## Running it

```sh
./gradlew :shared:run                  # a phone-sized window on your computer, the quickest way to try a screen
./gradlew :shared:jvmTest              # tests
./gradlew :androidApp:installDebug     # on a connected Android phone or emulator
open iosApp/iosApp.xcodeproj           # iOS, on a Mac with Xcode
```

Android builds need the Android SDK: open this folder in Android Studio, or set `ANDROID_HOME`.
Every pull request that touches the app also builds an `.apk`, under **Artifacts** on the App workflow's run page. Each one is signed with a new throwaway key, so uninstall the last test build before installing the next.

From the Android emulator, a server on your own computer is at `http://10.0.2.2:8080`.

## Installing it with Obtainium

Add `https://github.com/joeShuff/Lekker` in [Obtainium](https://github.com/ImranR98/Obtainium). Keep **Fallback to older releases** on, because a release where the app didn't change has no `.apk`.
Turn on **Include prereleases** for edge builds. They install over the normal app, and the next normal release installs over them.

## The signing key

Android only installs an update signed with the same key as the app it replaces. The release workflow signs with a key kept in the
repository's `app-signing` environment, which only `develop` and `main` can use. Until it is set up, the workflow skips the app with a warning.

1. Make the key with `keytool`, which comes with Java. It asks for a password.

   ```sh
   keytool -genkeypair -keystore lekker.jks -alias lekker -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Lekker"
   ```

2. Keep `lekker.jks` and its password somewhere safe, such as a password manager. If they are lost, everyone has to uninstall the app to get the next version.
3. In the repository's settings, under **Environments**, make `app-signing`. Limit its deployment branches to `develop` and `main`.
4. Add two secrets to that environment: `KEYSTORE`, which is the file as base64, and `KEYSTORE_PASSWORD`.

## Adding a page

1. Move the request and response classes it needs from `backend/.../<Feature>Models.kt` to `../shared/models/`, keeping their package.
2. Write the screen in `shared/src/commonMain/.../ui/screens/`, inside a `Page`. Get data with `LocalLekker.current.api`, and fetch it again whenever `live.changes("<topic>")` emits. Use `rememberAction()` for buttons that change something.
3. Swap it in for its `ComingSoonScreen` in `MainScreen.kt`.

Keep anything only one platform can do behind something `Lekker` is given, as `Settings` and the HTTP engine are. `commonMain` then stays free of Android and iOS code, so a web version can be added later.
