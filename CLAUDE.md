# Lekker

Household recipe, shopping list, freezer and meal plan app. Kotlin/Ktor backend in `backend/`, React PWA in `frontend/`. See README.md for running it.

## Conventions

- Every API route lives under `/api` and is scoped to one household, which the client names in the `X-Household` header (or `?household=` for EventSource): start handlers with `val ctx = call.ctx()` and filter every query by `ctx.householdId`.
- Each feature package in `backend/` has the same files: `Tables.kt` (Exposed tables), `<Feature>Models.kt` (request and response classes), `<Feature>Repo.kt` (all database logic and validation, as `JdbcTransaction` extension functions) and one `<Thing>Routes.kt` per group of endpoints. Routes stay thin: read the request, call the repo inside `db { }`, publish the event, respond. Use `call.longParam()` for numeric path ids.
- Schema changes are new Flyway files `V<n>__name.sql`; never edit a migration that has shipped. Exposed table objects mirror the SQL and don't create tables.
- After a write, call `events.publish(householdId, "<topic>")`. The frontend refetches every query whose key starts with that topic, which is how phones stay in sync. Use the same string for the query key's first element.
- Quantities are stored as entered (`amount` + unit code). Conversion and scaling happen when shown (`frontend/src/lib/units.ts`, `backend/.../units`).
- Backend tests use the `lekker_test` Postgres database and wipe it before each test (`TestSupport.kt`).
- UK English in the UI.
