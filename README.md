<p align="center"><img src="frontend/public/icon.svg" width="96" alt=""></p>

# Lekker

*Cook it, shop it, freeze it.* a self-hosted recipe book, shopping list and freezer tracker for a household.

- **Recipes** with steps, ingredients, photos and times. Ingredients come from a shared library, so two recipes can use the same "onion".
- **Shopping lists** with free-text or linked items, amounts, variations, tags, urgent/optional flags, live sync between phones, and a check-off order that Lekker learns separately for each shop.
- **Freezer, fridge and cupboard** stock. When you cook, put spare portions in the freezer and plan them as a meal in a later week.
- **Meal planner** for the week, from recipes, frozen portions or plain text, with one button to add the week's ingredients to a list.
- **Households**: everyone gets their own login, and a household shares everything.

It's a mobile-first web app you can install on your phone's home screen (PWA).

## Running it

Lekker ships as one Docker image (`ghcr.io/joeshuff/lekker`) that serves both the API and the web app, plus Postgres.

```sh
cp .env.example .env   # set POSTGRES_PASSWORD
docker compose up -d
```

Then open `http://your-server:8080` and create the first account. After that, new people join with an invite code from **Household → Invite someone**. Set `LEKKER_OPEN_REGISTRATION=true` if you want anyone to be able to sign up.

The image is private while the repository is private, so the server needs to log in once:
`echo <a PAT with read:packages> | docker login ghcr.io -u joeShuff --password-stdin`.

Put it behind your reverse proxy with HTTPS. If you really want plain http, set `LEKKER_SECURE_COOKIES=false`, or the session cookie won't stick.

### Configuration

| Variable | Default | What it does |
| --- | --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/lekker` | JDBC URL of the Postgres database |
| `DATABASE_USER` / `DATABASE_PASSWORD` | `lekker` / `lekker` | Database login |
| `LEKKER_DATA_DIR` | `/data` in Docker | Where photos are stored. Back this up with the database. |
| `LEKKER_SECURE_COOKIES` | `false` (`true` in compose) | Secure flag on the session cookie |
| `LEKKER_OPEN_REGISTRATION` | `false` | Allow sign-ups without an invite code |
| `PORT` | `8080` | Port to listen on |

### Images from GitHub Actions

`.github/workflows/release.yml` builds and pushes `ghcr.io/<owner>/lekker` on every push to `main` (`:latest`) and on `v*` tags (`:1.2.3`). To update your server, run `docker compose pull && docker compose up -d` there.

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
`add_shopping_items`, `update_shopping_item`, `check_shopping_items`, `add_recipe_to_shopping_list`, `get_meal_plan`, `plan_meal`,
`remove_planned_meal`, `list_storage`, `add_to_storage`, `use_from_storage`. Changes sync to everyone's phones like any other edit.

The server speaks MCP 2026-07-28 (stateless, `server/discover`) and still answers older clients that open with `initialize`
(2025-03-26 to 2025-11-25). It sends single JSON responses and has no server-to-client stream. Remove a key in the app to cut off access.

## Home Assistant

`GET /api/meal-plan/day?date=2026-12-21` (optionally `&slot=lunch`, default dinner) returns one day's meal: `title`, `mealId`,
`recipeId` and `imageUrl`, a photo link that loads without signing in so it works in phone notifications and dashboard cards.
`title` is null when nothing is planned. Send an API key (see above) as `Authorization: Bearer lk_...`.

In `secrets.yaml`:

```yaml
lekker_day_url: https://lekker.example.com/api/meal-plan/day
lekker_auth: Bearer lk_...
```

In `configuration.yaml`, then restart Home Assistant:

```yaml
rest:
  - resource: !secret lekker_day_url
    params:
      date: "{{ now().date() }}"
    headers:
      Authorization: !secret lekker_auth
    scan_interval: 600
    sensor:
      - name: Lekker todays meal
        unique_id: lekker_todays_meal
        value_template: "{{ value_json.title or 'unknown' }}"
        json_attributes: [date, mealId, recipeId, imageUrl]
  - resource: !secret lekker_day_url
    params:
      date: "{{ (now() + timedelta(days=1)).date() }}"
    headers:
      Authorization: !secret lekker_auth
    scan_interval: 600
    sensor:
      - name: Lekker tomorrows meal
        unique_id: lekker_tomorrows_meal
        value_template: "{{ value_json.title or 'unknown' }}"
        json_attributes: [date, mealId, recipeId, imageUrl]
```

That gives `sensor.lekker_todays_meal` and `sensor.lekker_tomorrows_meal`, with the photo in the `imageUrl` attribute.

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

Brand colours, logo and voice are in [BRANDING.md](BRANDING.md).
