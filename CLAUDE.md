# Lekker

Household recipe, shopping list, freezer and meal plan app. Kotlin/Ktor backend in `backend/`, React PWA in `frontend/`. See README.md for running it.

## Conventions

- Every API route lives under `/api` and is scoped to the signed-in user's current household: start handlers with `val ctx = call.ctx()` and filter every query by `ctx.householdId`.
- Each feature package in `backend/` has the same layers: `Tables.kt` (Exposed tables), `<Feature>Models.kt` (request and response classes), `<Feature>Repo.kt` (queries, writes and validation, as `JdbcTransaction` extension functions), `<Feature>Service.kt` (the feature's API: opens the transaction with `db { }`, calls the repo, publishes the event, returns models) and one `<Thing>Routes.kt` per group of endpoints. Routes and MCP tools call services only: they never use `db { }`, Exposed or repo functions (`LayeringTest` checks this), so the data layer can be swapped behind the services. Routes stay thin: read the request, call the service, respond. Use `call.longParam()` for numeric path ids. Services are built once in `Services.kt`.
- Nothing has shipped yet, so the schema is one file, `V1__initial.sql`: change it in place. After the first release, schema changes are new Flyway files `V<n>__name.sql` and shipped ones are never edited. Exposed table objects mirror the SQL and don't create tables.
- After a write, the service calls `events.publish(householdId, "<topic>")`. The frontend refetches every query whose key starts with that topic, which is how phones stay in sync. Use the same string for the query key's first element.
- Quantities are stored as entered (`amount` + unit code). Conversion and scaling happen when shown (`frontend/src/lib/units.ts`, `backend/.../units`).
- Backend tests use the `lekker_test` Postgres database and wipe it before each test (`TestSupport.kt`).
- UK English in the UI.
