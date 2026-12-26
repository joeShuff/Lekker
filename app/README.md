# Lekker for Android and iOS

The native app, in Kotlin Multiplatform with [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/). It talks to the same server as the web app.

| Where | What |
| --- | --- |
| `shared/` | The whole app: screens, theme, sign-in and API calls. Almost all of it is in `commonMain`. |
| `androidApp/` | The Android entry point, icon and manifest. |
| `iosApp/` | The Xcode project that wraps `shared/`, and the share extension that puts Lekker in the share sheet. |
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

## How it fits together

It's MVVM on top of clean architecture. Code is in one of three layers, which are packages: `domain`, `data` and `ui` for what the whole app shares, and the same three inside each feature's own package. Both `ui` and `data` depend on `domain`, and never on each other. `LayersTest` checks this.

| Layer | What's in it |
| --- | --- |
| `domain` | What the app is about, in plain Kotlin: the interfaces of repositories and the like, such as `Session`, and rules that don't need a screen or a server. The API's classes in `../shared/models/` are its models. |
| `data` | The implementations, named after their interface, such as `SessionImpl`. Only this layer knows about the server and what's kept on the phone. |
| `ui` | Screens and their view models. |

- **View models** hold a screen's state and do its work, in their own `viewModelScope`. Each is next to its screen, such as `HouseholdSetupViewModel`, and only knows the interfaces in `domain`. The composables only show that state and pass taps on: they never call the server or start coroutines for it.
- **Koin** builds them. What a view model needs goes in its constructor, and a screen gets one with `koinViewModel()`. Everything is listed in `Modules.kt`, which is also where an interface gets its implementation, and `ModulesTest` checks that nothing is missing.
- **Use cases** are for what takes more than one call to a repository, such as `MarkMadeToday`: a class in `domain` with one `invoke`. A view model does anything simpler with the repository itself.
- `action()` in a view model is for a button that does something on the server. It keeps whether it's running and what went wrong.
- Text boxes are `TextFieldState`s made with `saved.textField("name")`, so what's typed is still there if the phone puts the app away. A password is a plain `TextFieldState()`, so it's never written to disk.
- Navigation gives each page its own view models, cleared when you leave it. A `Sheet` does the same, and anywhere else `OwnViewModels { }` does.

## Opening it from outside

`PageOpener` holds a page asked for from outside the app until it can be shown, such as a recipe from a timer's notification.

Sharing a web page to Lekker opens the import form with its link filled in. On Android `ShareActivity` receives it. On iOS that's a share extension, a small program of its own in `iosApp/ShareExtension`, which passes the link on by opening `io.github.joeshuff.lekker://import?shared=…`. Apple has no official way for a share extension to open its app, so an iOS update could break this. The extension then says to paste the link instead.

## Adding a page

1. Move the request and response classes it needs from `backend/.../<Feature>Models.kt` to `../shared/models/`, keeping their package.
2. Give it a package beside `stock/` in `shared/src/commonMain/.../client/`, with `domain`, `data` and `ui` inside. Its repository is an interface in `domain`, for the view models, and a class in `data` that knows the API's paths and is the only thing that calls `LekkerApi`. `Modules.kt` puts them together, with `singleOf(::<Name>Impl) bind <Name>::class`.
   - What it fetches is a `Cached`, from `cache.of("/api/...", "<topic>")`. View models know it as a `Fetched`.
   - Its `change()` shows a change before the server answers, takes it back if the server refuses, and finishes even if the page has gone.
   - For changes that should also work offline, add a `Change` in `offline/data/`: what to ask the server for, and what it does to the data on screen. Then call `outbox.send(change)`, or `outbox.save(change)` for a form. Patches should only have the fields that changed.
   - After any other change, call `live.changed("<topic>")` so the pages catch up.
3. Write its view model. `watch(repository.something())` fetches something, keeps it on the phone for next time, and fetches it again whenever its topic changes on the server. Add it to `Modules.kt`.
4. Write the screen, inside a `Page`, and add its route to `MainScreen.kt`. Open it from other pages with `LocalNavigator.current.open(...)`. If a household can turn the page off, add it to `isHidden` there too. Buttons that lead to something turned off are hidden by checking `LocalHousehold.current.features`, or `session.features` in a view model.

Anything only one platform can make goes in that platform's Koin module, as `Settings`, the HTTP engine and the folder for saved files do. `commonMain` then stays free of Android and iOS code, so a web version can be added later.
