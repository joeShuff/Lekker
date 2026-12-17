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

### Deploying from GitHub Actions

`.github/workflows/release.yml` builds and pushes the image on every push to `main` (`:latest`) and on `v*` tags (`:1.2.3`). If you add these repository secrets it also SSHes into your server and runs `docker compose pull && docker compose up -d` in `DEPLOY_PATH`:

`DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY`, `DEPLOY_PATH`, and optionally `DEPLOY_PORT`.

Without them the workflow only builds the image.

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

Schema changes go in a new Flyway migration in `backend/src/main/resources/db/migration`.

Brand colours, logo and voice are in [BRANDING.md](BRANDING.md).
