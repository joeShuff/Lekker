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

## How it fits together

It's MVVM on top of clean architecture. Code is in one of three layers, which are packages: `domain`, `data` and `ui` for what the whole app shares, and the same three inside each feature's own package. Both `ui` and `data` depend on `domain`, and never on each other. `LayersTest` checks this.

| Layer | What's in it |
| --- | --- |
| `domain` | What the app is about, in plain Kotlin: the interfaces of repositories and the like, such as `Session`, and rules that don't need a screen or a server. The API's classes in `../shared/models/` are its models. |
| `data` | The implementations, named after their interface, such as `SessionImpl`. Only this layer knows about the server and what's kept on the phone. |
| `ui` | Screens and their view models. |

- **View models** hold a screen's state and do its work, in their own `viewModelScope`. Each is next to its screen, such as `HouseholdSetupViewModel`, and only knows the interfaces in `domain`. The composables only show that state and pass taps on: they never call the server or start coroutines for it.
- **Koin** builds them. What a view model needs goes in its constructor, and a screen gets one with `koinViewModel()`. Everything is listed in `Modules.kt`, which is also where an interface gets its implementation, and `ModulesTest` checks that nothing is missing.
- `action()` in a view model is for a button that does something on the server. It keeps whether it's running and what went wrong.
- Text boxes are `TextFieldState`s made with `saved.textField("name")`, so what's typed is still there if the phone puts the app away. A password is a plain `TextFieldState()`, so it's never written to disk.
- Navigation gives each page its own view models, cleared when you leave it. Anywhere else, `OwnViewModels { }` does the same.

## Adding a page

1. Move the request and response classes it needs from `backend/.../<Feature>Models.kt` to `../shared/models/`, keeping their package.
2. Write its view model and add it to `Modules.kt`. It gets data from a repository, with its interface in `domain` and its implementation in `data`, and fetches it again whenever `LiveUpdates.changes("<topic>")` emits.
3. Write the screen in `shared/src/commonMain/.../ui/screens/`, inside a `Page`, and swap it in for its `ComingSoonScreen` in `MainScreen.kt`.

Anything only one platform can make goes in that platform's Koin module, as `Settings` and the HTTP engine do. `commonMain` then stays free of Android and iOS code, so a web version can be added later.
