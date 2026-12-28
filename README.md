<p align="center"><img src="frontend/public/icon.svg" width="96" alt=""></p>

# Lekker

<p align="center"><img src="docs/screenshots/recipe-light-dark.webp" width="860" alt="A paella recipe in Lekker, split diagonally between the light and dark themes, with a timer running from one of its steps"></p>

*Cook it, shop it, freeze it.* a self-hosted recipe book, shopping list and freezer tracker for a household.

- **Recipes** with steps, ingredients, photos and times. Tap a time in a step to start a timer, tap an oven temperature to switch it between °C, fan, °F and gas mark, or download a recipe as a PDF for the servings you want. Ingredients come from a shared library, so two recipes can use the same "onion". Search finds recipes by ingredient too, the ingredient list opens the recipes that use each one, and "What can I make?" takes what you have at home and lists the recipes that use the most of it. An ingredient can link to another recipe, such as a curry's roux, so you can shop for the pack or for what you need to make it.
- **Sharing**: give a recipe a public, read-only link that anyone can open without an account. It always shows the latest version. Add a password, choose whether it shows your notes and comments and offers a PDF, and stop sharing whenever you like.
- **Shopping lists** with free-text or linked items, amounts, variations, tags, urgent/optional flags, live sync between phones, and a check-off order that Lekker learns separately for each shop (or sort by aisle or A to Z, and it keeps learning). Ingredients you store in bulk wait under "Check if needed" when a recipe adds them, so you don't buy more rice for every curry. The list's history shows who added, changed, ticked off or removed what in the last two weeks, and can undo it.
- **Loyalty cards** for the whole household. Add one by scanning its barcode with your camera, or from a photo or a screenshot of the shop's app, and show it at the till. When you're shopping at its shop, it's one tap away from the list.
- **Freezer, fridge and cupboard** stock. When you cook, put spare portions in the freezer and plan them as a meal in a later week.
- **Meal planner** for the week, from recipes, frozen portions or plain text, with one button to add the week's ingredients to a list.
  **Fill my week** suggests a dinner for each empty night from what you eat often and old favourites, with quick meals on busy nights.
- **Use soon** on the meal plan says what to eat first. Lekker guesses from when you ticked things off your shopping list and how long that food usually keeps, so there are no dates to type. Cooking something clears it, and you can correct a guess once for good.
- **Households**: everyone gets their own login, and a household shares everything. Turn off the plan, shopping or the freezer in household settings if you don't use them, and they disappear from the web app. Nothing is deleted.

It's a mobile-first web app you can install on your phone's home screen (PWA).

| Recipes | Meal plan | Shopping | Freezer &amp; fridge |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/recipes.webp" width="200" alt="The recipe book, with photos and when each dish was last eaten"> | <img src="docs/screenshots/plan.webp" width="200" alt="The week's meals"> | <img src="docs/screenshots/shopping.webp" width="200" alt="A shopping list grouped by aisle"> | <img src="docs/screenshots/stock.webp" width="200" alt="What's in the freezer, fridge and cupboard"> |

<sub>Demo data. [Recipe sources and photo credits](docs/screenshots/README.md).</sub>

## Running it

Lekker ships as one Docker image (`ghcr.io/joeshuff/lekker`) that serves both the API and the web app, plus Postgres.

```sh
cp .env.example .env   # set POSTGRES_PASSWORD
docker compose up -d
```

Then open `http://your-server:8080` and create the first account. After that, new people join with an invite code from **Account → Invite someone**. A code lets one person in, or any number if you choose so, for 7 days. Set `LEKKER_OPEN_REGISTRATION=true` if you want anyone to be able to sign up.

The image is private while the repository is private, so the server needs to log in once:
`echo <a PAT with read:packages> | docker login ghcr.io -u joeShuff --password-stdin`.

Put it behind your reverse proxy with HTTPS, and set `LEKKER_BIND=127.0.0.1` if the proxy runs on the same machine. If you really want plain http, set `LEKKER_SECURE_COOKIES=false`, or the session cookie won't stick.

If your proxy asks for a password of its own, shared recipe links only open for other people when these paths skip it: `/share/*`,
`/api/shared/*`, `/assets/*` and the files at the top level, such as `/icon.svg`.

### Configuration

| Variable | Default | What it does |
| --- | --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/lekker` | JDBC URL of the Postgres database |
| `DATABASE_USER` / `DATABASE_PASSWORD` | `lekker` / `lekker` | Database login |
| `LEKKER_DATA_DIR` | `/data` in Docker | Where photos are stored. The nightly backup includes them. |
| `LEKKER_SECURE_COOKIES` | `false` (`true` in compose) | Secure flag on the session cookie |
| `LEKKER_OPEN_REGISTRATION` | `false` | Allow sign-ups without an invite code |
| `PORT` | `8080` | Port to listen on |

### Backups

The `backup` container saves the database and photos every night at 3am, and once when it first starts. Each backup is a folder in
`LEKKER_BACKUP_DIR`, such as `backups/2026-12-28_0300`. It's only kept if it passes a restore test: the database is restored into a
throwaway Postgres inside that container, and every photo in it has to be in the backup. The last 14 good ones are kept.

Point `LEKKER_BACKUP_DIR` at another disk, and copy that folder off the machine now and then. The backups hold everyone's data and only
root can read them. If a night fails, it tries again every hour and says why in `docker compose logs backup`. After 26 hours without a
good backup, `docker compose ps` shows the container as unhealthy.

To make one now: `docker compose exec backup /backup.sh now`.

To go back to a backup, run this as root in the folder with `docker-compose.yml`. The database you had is kept as `lekker_old`:

```sh
from=backups/2026-12-28_0300
docker compose stop lekker backup
docker compose exec db psql -U lekker -d postgres -c 'ALTER DATABASE lekker RENAME TO lekker_old' -c 'CREATE DATABASE lekker'
docker compose exec -T db pg_restore -U lekker -d lekker --exit-on-error < $from/lekker.dump
docker compose run --rm -T --entrypoint tar lekker -x -C /data < $from/photos.tar
docker compose up -d
```

Once you're happy with it, remove the old one with `docker compose exec db dropdb -U lekker lekker_old`. Restore with the version of
Lekker that made the backup or a newer one.

### Versions and releases

Versions are the date (UK time). The first build of a day is `2026.12.23`, and later ones that day are `2026.12.23.1`, `2026.12.23.2` and
so on. Edge builds end in `e` and are counted separately: `2026.12.23e`, `2026.12.23.1e`.
The version is at the bottom of the **Account** page, in the server's log when it starts, in the browser console and in `/api/health`, and is a git tag.

| Branch | Built when | Image tags |
| --- | --- | --- |
| `develop` | a pull request is merged | `edge`, and its version, such as `2026.12.23.4e` |
| `main` | a release or hotfix is merged | `latest`, and its version, such as `2026.12.23.1` |

The web app and server are one image, so a change to either builds both. If neither they nor `shared/` have changed since the last image,
nothing is built and the version stays the same.

Pull requests go into `develop`. To release:

1. Run [**Prepare release**](https://github.com/joeShuff/Lekker/actions/workflows/prepare-release.yml). It opens a pull request from `develop` to `main` that lists what's new.
2. Merge it with a merge commit. That builds `latest` and publishes a GitHub release.
3. Run `docker compose pull && docker compose up -d` on your server.

To fix something live without releasing the rest of `develop`, branch `hotfix/<name>` from `main` and open the pull request against `main`.
Merging it builds `latest`, and a pull request opens to bring the fix back to `develop`. A hotfix can't include a database migration,
because it would run before the ones waiting in `develop`.

Set `LEKKER_TAG` in `.env` to follow `edge` or stay on one version. Give an edge copy its own database: it can change the schema, and an
older version may not work with that afterwards.

## Using it from Claude (MCP)

Lekker has a built-in [Model Context Protocol](https://modelcontextprotocol.io) server at `/api/mcp`, so Claude (or any MCP client) can
search and write recipes, manage the shopping list, plan meals and keep track of the freezer.

1. In the app, go to **Household → AI assistants** and make a key. It's shown once and works in that household only.
2. Add the server to your client. For Claude Code:

   ```sh
   claude mcp add --transport http lekker https://lekker.example.com/api/mcp --header "Authorization: Bearer lk_..."
   ```

   Any client that can send a custom header over Streamable HTTP works the same way.

Tools: `search_recipes`, `get_recipe` (scaled, with step links written out), `create_recipe`, `update_recipe`, `get_shopping_list`,
`add_shopping_items`, `update_shopping_item`, `check_shopping_items`, `get_purchases`, `add_recipe_to_shopping_list`, `get_meal_plan`, `plan_meal`,
`remove_planned_meal`, `list_storage`, `add_to_storage`, `use_from_storage`. Changes sync to everyone's phones like any other edit.

The server speaks MCP 2026-07-28 (stateless, `server/discover`) and still answers older clients that open with `initialize`
(2025-03-26 to 2025-11-25). It sends single JSON responses and has no server-to-client stream. Remove a key in the app to cut off access.

## Home Assistant

The [Lekker integration](https://github.com/joeShuff/lekker-homeassistant) adds a household's meal plan, shopping lists and freezer to
Home Assistant. **Account → Home Assistant** has links that open each step of the set-up in your own Home Assistant.

## Using the API with a key

Every `/api` route the app uses also takes a key as `Authorization: Bearer lk_...`, acting in the household the key was made in.
That includes `/api/events`, the live feed of changes. Keys can't make or remove other keys, change the household or manage its members.

## Developing

Backend: Kotlin, Ktor, Exposed, Flyway, Postgres, in `backend/`. Frontend: React, TypeScript, Vite, TanStack Query, Tailwind, in `frontend/`.

```sh
# Postgres for dev and tests
docker run -d --name lekker-db -p 5432:5432 -e POSTGRES_USER=lekker -e POSTGRES_PASSWORD=lekker -e POSTGRES_DB=lekker postgres:17-alpine
docker exec lekker-db createdb -U lekker lekker_test

cd backend && ./gradlew run          # API on :8080
cd frontend && npm install && npm run dev   # app on :5173, proxies /api to :8080

cd backend && ./gradlew test         # uses the lekker_test database
cd frontend && npm test
```

The schema lives in `backend/src/main/resources/db/migration`. Until the first release it is a single `V1__initial.sql` that is edited in place; after that, schema changes go in new Flyway migrations.

The native Android and iOS app is in `app/`, and has [its own README](app/README.md). So far it signs in and shows the tabs; the pages are being added one at a time.

Brand colours, logo and voice are in [BRANDING.md](BRANDING.md).
