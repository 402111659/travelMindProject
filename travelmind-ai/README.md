# TravelMind AI

An AI travel planner where the map is the main workspace. Tell it where you are going, for how long, your budget and what you enjoy, and it builds a day-by-day itinerary on an interactive map. Every stop has a cost label, and the backend checks the plan against your budget.

It is built to run for free: no paid map or AI services are needed.

The interface uses a deep-space theme: navy glass panels, a mint accent, the Inter font and a real-time 3D Earth on the landing page (three.js, NASA imagery) that turns as you scroll. The trip workspace is a full-screen dark map with a floating glass panel, and on phones the panel becomes a bottom sheet you can drag between three heights.

## Features

- **Map-first planning.** A dark MapLibre GL map shows numbered stops, a glowing route line for each day, day and category filters, and a "free only" filter. When no road route is available, the leg is drawn as a dotted line and the map says it is a straight-line estimate.
- **Live map that always works.** Places load live as you pan and zoom, anywhere in the world. They are read from the same OpenFreeMap vector tiles the map draws, a fast CDN, so they appear in about a second. The whole Western Cape ships in the app as well: 6,456 real places across 232 towns, with wine farms, beaches, nature reserves and waterfalls. They load into the database on first start, so planning there works even offline from public servers. Overpass adds websites and opening hours in the background and never makes anyone wait. Routing falls back from OSRM to the FOSSGIS servers and then to a straight-line estimate.
- **Prices in your currency.** Amounts show with the right symbol, for example R 12,000 for rand.
- **Budget-aware itineraries.** The backend owns all budget totals. Every cost is labelled **Free**, **Listed** (from the place's own data), **Estimate**, or **Your price**. When a plan goes over budget, you can ask it to fit the budget and it swaps in cheaper stops.
- **AI with guard rails.** The AI may only choose from real candidate places that the backend found. The backend validates the AI's JSON before anything is saved. Without an API key, a built-in planner and a rule-based assistant take over, so the app still works.
- **Editing tools.**
  - Drag and drop to reorder stops, or move a stop to another day.
  - Replace a stop with nearby alternatives.
  - Set your own price for a stop.
  - Regenerate a single day.
  - Get a rainy-day version of a day.
  - Optimise the route order (nearest neighbour plus 2-opt).
  - Set where you are staying.
- **Assistant chat.** Ask questions like "make day 2 cheaper" and get answers with one-click actions.
- **Weather.** A daily forecast from Open-Meteo for the trip dates.
- **Explore.** Search places around the destination and add them to any day.
- **Sharing.** Create a read-only public link to a trip. Viewers can report it.
- **PDF export** of the itinerary.
- **Profiles.** Upload a profile picture (PNG, JPEG or WebP, checked by file signature, resized in the browser). Add a bio, home city, preferred currency, travel style, favourite interests and saved places.
- **Admin page.** See usage stats, enable or disable users and change their roles, and review reports.

## Stack

| Layer | Choice |
| --- | --- |
| Frontend | Angular 22 (standalone components, signals), MapLibre GL JS, three.js (landing planet), Lenis smooth scroll, Inter font, Angular CDK drag-drop, jsPDF |
| Map tiles | [OpenFreeMap](https://openfreemap.org) "dark" style with a navy tint (free, no key) |
| Backend | Java 21, Spring Boot 4, Spring Security (JWT), Spring Data JPA, Flyway, springdoc OpenAPI |
| Database | PostgreSQL 16 |
| AI | Google Gemini free tier by default. Any OpenAI-compatible API also works (Groq free tier, or Ollama locally). |
| Geodata | Nominatim (search), Overpass (places), OSRM (routes), Open-Meteo (weather), Wikimedia Commons (photos) |
| Tooling | Maven, npm, Vitest, JUnit 5, Docker Compose, GitHub Actions |

## Architecture

```
Angular SPA ──/api──▶ Spring Boot API ──▶ PostgreSQL
                          │
                          ├─▶ LLM (Gemini / OpenAI-compatible), optional
                          ├─▶ Nominatim, Overpass (places, cached in DB)
                          ├─▶ OSRM (routes; straight-line fallback)
                          └─▶ Open-Meteo (weather)
```

Backend packages (`backend/src/main/java/com/travelmind`):

| Package | What it does |
| --- | --- |
| `auth`, `user` | Registration, login, JWT, profile and avatar |
| `place` | Place search, the place cache, saved places |
| `geo` | Clients for the OpenStreetMap services and Open-Meteo |
| `trip` | Trips, days, stops, the planner, route optimiser and every itinerary action |
| `budget` | Cost estimates, currencies, budget summary |
| `ai` | LLM clients, prompt and response validation, assistant |
| `share` | Public links and content reports |
| `admin` | Usage tracking and the admin API |
| `common`, `config` | Errors, rate limiting, security, HTTP clients |

### Data model

The main tables are:

- `users` (profile fields and avatar)
- `trips`, which have many `itinerary_days`, which have many `itinerary_stops`
- `places`, a cache of OpenStreetMap places that stops point to
- `saved_places`
- `trip_shares`
- `content_reports`
- `usage_events`

The schema is in `backend/src/main/resources/db/migration/V1__init.sql`.

### API

Interactive docs are at **http://localhost:8080/swagger-ui.html** when the backend is running.

| Area | Endpoints |
| --- | --- |
| Auth | `POST /api/auth/register`, `POST /api/auth/login` |
| Profile | `GET/PUT /api/me`, `POST/DELETE /api/me/avatar`, `GET /api/users/{id}/avatar`, `GET/POST/DELETE /api/me/saved-places` |
| Places | `GET /api/geocode`, `GET /api/places/search`, `GET /api/places/{id}` |
| Trips | `GET/POST /api/trips`, `GET/DELETE /api/trips/{id}`, `PATCH /api/trips/{id}/preferences`, `POST /api/trips/{id}/generate` |
| Itinerary | `.../optimise`, `.../cheapen`, `.../fit-budget`, `.../days/{n}/regenerate`, `.../days/{n}/rain-plan`, `PUT .../days/{dayId}/order`, `POST .../days/{dayId}/stops`, `PATCH/DELETE .../stops/{stopId}`, `.../stops/{stopId}/move`, `.../stops/{stopId}/replace`, `GET .../stops/{stopId}/alternatives`, `PUT .../accommodation`, `GET .../weather` |
| Assistant | `POST /api/assistant/chat` |
| Sharing | `POST/GET/DELETE /api/trips/{id}/share`, `GET /api/shared/{token}`, `POST /api/shared/{token}/report` |
| Admin | `GET /api/admin/stats`, `GET /api/admin/users`, `PATCH /api/admin/users/{id}`, `GET/PATCH /api/admin/reports` |
| Other | `GET /api/meta`, `GET /actuator/health` |

## Running it locally

You need Java 21 or newer, Maven, Node 22 or newer and Docker Desktop (Docker is only used for the database here).

### Windows (PowerShell)

Open three PowerShell windows, each in the unzipped `travelmind-ai` folder.

1. **Database** (window 1)

   ```powershell
   docker compose up db
   ```

   Leave it running. The first start creates a `travelmind` database with user and password `travelmind`.

2. **Backend** (window 2)

   ```powershell
   cd backend
   $env:GEMINI_API_KEY = "your-gemini-key"         # optional, see below
   $env:ADMIN_EMAIL    = "you@example.com"          # optional, this account becomes admin
   $env:JWT_SECRET     = "any-random-text-of-at-least-32-characters"
   mvn spring-boot:run
   ```

   Wait for `Started TravelMindApplication`. The API runs on http://localhost:8080, and Flyway creates or updates the tables.

   The database settings are `TRAVELMIND_DB_URL`, `TRAVELMIND_DB_USER` and `TRAVELMIND_DB_PASSWORD`. You only need them if your database is not the one from step 1. An old `DB_URL` from another project is ignored.

3. **Frontend** (window 3)

   ```powershell
   cd frontend
   npm install
   npm start
   ```

   Open http://localhost:4200. The dev server forwards `/api` to the backend.

The `$env:` values only last for that window. To keep them, use `setx GEMINI_API_KEY "your-key"` once and open a new window.

### macOS or Linux

Same steps, with `export GEMINI_API_KEY=your-key` instead of `$env:GEMINI_API_KEY = "..."`.

### Everything in Docker

```bash
cp .env.example .env    # then fill in what you need
docker compose up --build
```

Open http://localhost:4200. Compose runs Postgres, the backend and an nginx server for the frontend.

### Getting a free AI key

1. Go to https://aistudio.google.com/apikey and create a key. A Google account is enough, and no card is needed.
2. Set `GEMINI_API_KEY` in your environment, or in `.env` for Docker.

The free tier has limits per model and per day (Flash allows only about 20 requests a day, Flash-Lite far more), so the app uses Flash-Lite first, moves to the next model when one is busy or out of quota, and caps AI calls per user per hour (`AI_HOURLY_LIMIT`, default 30). With no key, the built-in planner is used. Each plan says which planner made it, and the admin page shows the active AI provider.

To use Groq or Ollama instead, see the comments in `.env.example`.

### Environment variables

| Variable | Default | Purpose |
| --- | --- | --- |
| `TRAVELMIND_DB_URL`, `TRAVELMIND_DB_USER`, `TRAVELMIND_DB_PASSWORD` | `jdbc:postgresql://localhost:5432/travelmind`, `travelmind`, `travelmind` | PostgreSQL connection |
| `JWT_SECRET` | random at each start | Signs login tokens. Set it, or everyone is logged out on restart. |
| `ADMIN_EMAIL` | empty | The account registered with this email becomes an admin |
| `AI_PROVIDER` | `gemini` | `gemini`, `openai-compatible` or `none` |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | empty, `gemini-flash-lite-latest` | Gemini settings |
| `GEMINI_FALLBACK_MODELS` | `gemini-flash-latest` | Models tried when the main one is busy (503) or out of free quota (429) |
| `OPENAI_COMPAT_BASE_URL`, `OPENAI_COMPAT_API_KEY`, `OPENAI_COMPAT_MODEL` | Ollama on localhost | Groq, Ollama or another compatible API |
| `AI_HOURLY_LIMIT` | `30` | AI requests per user per hour |
| `OSM_USER_AGENT` | `TravelMindAI/0.1 (portfolio project)` | Identifies the app to OpenStreetMap services |
| `NOMINATIM_URL`, `OVERPASS_URL`, `OSRM_URL`, `OPEN_METEO_URL` | public servers | Point to your own instances if you have them |
| `OVERPASS_MIRRORS` | VK Maps (maps.mail.ru), then private.coffee | Comma-separated backup Overpass servers, tried after `OVERPASS_URL` |
| `PLACE_CACHE_DAYS` | `14` | How long searched places are reused from the database |
| `PLACE_SEED` | `true` | Load the bundled Western Cape places on first start |
| `PLACE_LIVE_TOPUP` | `true` | Add detail from Overpass in the background |
| `PLACE_TILES_URL` | `https://tiles.openfreemap.org/planet` | Tile source for live places |
| `OSRM_CAR_MIRROR_URL`, `OSRM_FOOT_URL` | FOSSGIS routing servers | Backup driving server and walking server |
| `FRONTEND_URL`, `CORS_ORIGINS` | `http://localhost:4200` | Allowed browser origin |
| `PORT` | `8080` | Backend port |

## Tests

```bash
cd backend && mvn test                     # unit + integration tests (H2, external services mocked)
cd frontend && npx ng test --watch=false   # Vitest component and utility tests
cd frontend && npx ng build                # production build
```

GitHub Actions runs all three on every push and pull request (`.github/workflows/ci.yml`).

## Known limitations

- **Prices are estimates.** OpenStreetMap has no ticket prices or ratings. When a place lists a fee, it is shown as listed. Everything else is an estimate based on category and travel style, and is labelled as one. You can enter your own price for any stop.
- **Currency conversion is approximate.** It uses fixed rates and is not live.
- **Public OpenStreetMap servers have usage limits.** Nominatim allows about 1 request per second, and the backend throttles and caches calls to stay within it. Overpass servers are often busy. The app never waits on them: live places come from the map tiles, which carry names, categories and positions but not opening hours or websites. Those details appear once Overpass answers in the background. If routing fails everywhere, the app draws dotted straight lines and estimates the travel time.
- **Disabling a user** in the admin page takes effect the next time they log in. Tokens they already have stay valid until they expire.
- **Hosting is not set up yet.** The Docker setup is for running on your own computer.

## Credits

Map data © OpenStreetMap contributors. Tiles by OpenFreeMap. Weather by Open-Meteo. Photos from Wikimedia Commons. Bundled Western Cape places are OpenStreetMap data (ODbL), extracted from OpenFreeMap vector tiles and Overpass with `tools/seed/build_western_cape.py`. Planet textures are NASA Blue Marble and Black Marble imagery (public domain), via the three-globe examples (MIT); see `frontend/public/planet/CREDITS.txt`.
