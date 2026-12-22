# Lekker

Household recipe, shopping list, freezer and meal plan app. Kotlin/Ktor backend in `backend/`, React PWA in `frontend/`, native Android and iOS app (Kotlin and Compose Multiplatform) in `app/`. See README.md for running it.

## Conventions

- Every API route lives under `/api` and is scoped to the signed-in user's current household: start handlers with `val ctx = call.ctx()` and filter every query by `ctx.householdId`.
- Each feature package in `backend/` has the same layers: `Tables.kt` (Exposed tables), `<Feature>Models.kt` (request and response classes), `<Feature>Repo.kt` (queries, writes and validation, as `JdbcTransaction` extension functions), `<Feature>Service.kt` (the feature's API: opens the transaction with `db { }`, calls the repo, publishes the event, returns models) and one `<Thing>Routes.kt` per group of endpoints. Routes and MCP tools call services only: they never use `db { }`, Exposed or repo functions (`LayeringTest` checks this), so the data layer can be swapped behind the services. Routes stay thin: read the request, call the service, respond. Use `call.longParam()` for numeric path ids. Services are built once in `Services.kt`.
- Lekker is live with real data, so schema changes are new Flyway files `V<n>__name.sql`, and existing ones are never edited (Flyway refuses to start if one changes). Migrations merge in number order: take the next number after main and the open PRs. The `migration-order` check blocks a PR until every earlier number is on main. Exposed table objects mirror the SQL and don't create tables.
- After a write, the service calls `events.publish(householdId, "<topic>")`. The frontend refetches every query whose key starts with that topic, which is how phones stay in sync. Use the same string for the query key's first element.
- Request and response classes the native app uses live in `shared/models/`, compiled into both the backend and `app/`. Move a feature's `<Feature>Models.kt` there, keeping its package, when the app needs it. Rules both sides must agree on (units, plurals) live there too. They may only use kotlinx.serialization, never JVM classes. The app and server update separately, so new fields need defaults and existing ones aren't renamed or removed.
- `app/`: everything goes in `shared/src/commonMain` unless only one platform can do it. See `app/README.md` for how to add a page.
- Quantities are stored as entered (`amount` + unit code). Conversion and scaling happen when shown (`frontend/src/lib/units.ts`, `backend/.../units`).
- Backend tests use the `lekker_test` Postgres database and wipe it before each test (`TestSupport.kt`).
- Imports are plugins: a class implementing `ImportProvider` in `backend/.../imports/providers/<name>/` is found at startup, and the Import page draws its actions' forms from their `ImportField`s. Plugins hand `RecipeDraft`s and `MealDraft`s to the `ImportSink` and never touch the database; the engine matches, links and saves them.
- UK English in the UI.
