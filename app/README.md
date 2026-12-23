# Lekker for Android and iOS

The native app, in Kotlin Multiplatform with [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/). It talks to the same server as the web app.

| Where | What |
| --- | --- |
| `shared/` | The whole app: screens, theme, sign-in and API calls. Almost all of it is in `commonMain`. |
| `androidApp/` | The Android entry point, icon and manifest. |
| `iosApp/` | The Xcode project that wraps `shared/`. |
| `../shared/models/` | The API's request and response classes, and rules both sides must agree on (units, plurals). Compiled into both the server and the app. |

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

## Adding a page

1. Move the request and response classes it needs from `backend/.../<Feature>Models.kt` to `../shared/models/`, keeping their package.
2. Give it a package beside `shopping/` in `shared/src/commonMain/.../client/`, with the screen inside a `Page`. Get data with `LocalLekker.current.api`, and fetch it again whenever `live.changes("<topic>")` emits. Use `rememberAction()` for buttons that change something. If changes should show before the server answers, keep the data in a store as `ShoppingStore` does, and test that.
3. Swap it in for its `ComingSoonScreen` in `MainScreen.kt`.

Keep anything only one platform can do behind something `Lekker` is given, as `Settings` and the HTTP engine are. `commonMain` then stays free of Android and iOS code, so a web version can be added later.
