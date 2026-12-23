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
2. Give it a package beside `stock/` in `shared/src/commonMain/.../client/`, with the screen inside a `Page`.
   - `rememberData<T>("/api/...", "<topic>")` fetches something, keeps it on the phone for next time, and fetches it again whenever that topic changes on the server.
   - Its `change()` shows a change before the server answers, and takes it back if the server refuses.
   - For changes that should also work offline, add a `Change` in `offline/`: what to ask the server for, and what it does to the data on screen. Then call `outbox.send(change)`, or `outbox.save(change)` from a form. Patches should only have the fields that changed.
   - For forms, `rememberAction()` runs a call for a button. Call `live.changed("<topic>")` afterwards so the pages catch up.
3. Add its route to `MainScreen.kt`. Open it from other pages with `LocalNavigator.current.open(...)`.

Keep anything only one platform can do behind something `Lekker` is given, as `Settings`, the HTTP engine and the folder for saved files are. `commonMain` then stays free of Android and iOS code, so a web version can be added later.
