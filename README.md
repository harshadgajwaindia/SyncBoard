# SyncBoard

SyncBoard is a real-time collaborative Kanban application built as a modular monolith. It supports board membership, ordered columns and cards, JWT authentication, invitations, activity history, optimistic concurrency, STOMP events, and optional Redis Pub/Sub and session presence.

## Technology

- Backend: Java 21, Spring Boot 4, Spring MVC, Spring Security, Spring Data JPA/Hibernate
- Database: PostgreSQL; Hibernate `ddl-auto=update` manages the schema
- Authentication: JWT and BCrypt
- Realtime: STOMP over WebSocket; optional Redis Pub/Sub
- Frontend: React 19, Vite, JSX/JavaScript, Zustand, Tailwind CSS, dnd-kit
- Local infrastructure: Docker Compose, PostgreSQL, Redis, two backend instances, Nginx

The backend is organized by domain (`auth`, `user`, `board`) with `controller`, `service`, `repository`, `entity`, and `dto` layers. Shared security, configuration, and API error handling live in `security`, `config`, and `common`.

## Local development

### Requirements

- Java 21
- Node.js 22 and npm
- Docker Desktop with its Linux engine running for the full local stack and Testcontainers tests

### Start the services

From the repository root:

```powershell
docker compose up --build
```

This starts PostgreSQL, Redis, two Spring Boot backend instances, and Nginx on `http://localhost:8080`. To run the Vite frontend separately:

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. Vite proxies REST requests to Nginx; the frontend connects to the WebSocket endpoint on port 8080.

For frontend-only work without Docker, run `npm ci` and `npm run dev`; backend requests require a separately running backend and PostgreSQL. Set `JWT_SECRET` in the backend process before starting it; the application intentionally has no built-in JWT signing-key fallback.

### Environment variables

Copy `.env.example` as a reference and set environment variables in the process/deployment environment. Spring Boot reads `application.properties` and its `${ENV_NAME:default}` placeholders; it does **not** automatically load a plain `.env` file. Docker Compose, Render/Vercel settings, IDE launch configurations, or your shell must inject those variables. Never commit actual credentials.

| Variable | Purpose |
| --- | --- |
| `DB_URL` | PostgreSQL JDBC URL |
| `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL credentials |
| `JWT_SECRET` | Long, random signing key; required for all backend runs |
| `JWT_EXPIRATION_MS` | Token lifetime in milliseconds |
| `REDIS_URL` | Optional `redis://` or TLS `rediss://` endpoint |
| `CORS_ALLOWED_ORIGINS` | Comma-separated exact frontend origins |
| `BOARD_MAX_MEMBERS` | Per-board membership cap (default 50) |
| `INVITATION_EXPIRATION_HOURS` | Invitation lifetime (default 168 hours) |
| `PORT` | Backend HTTP port (default 8080) |
| `VITE_API_BASE_URL` | Frontend API base including `/api`, e.g. `https://api.example.com/api` |
| `VITE_WS_URL` | Optional full STOMP WebSocket URL; defaults from API origin |

Local Compose includes development-only credentials in its YAML. Replace them before exposing any service outside a developer machine.

## REST API

All REST paths below are prefixed with `/api`. Except registration/login and health endpoints, requests require `Authorization: Bearer <JWT>`. JSON errors include a message and may include field validation errors.

| Area | Routes |
| --- | --- |
| Auth | `POST /auth/register`, `POST /auth/login`, `GET /auth/me` |
| Boards | `GET /boards`, `POST /boards`, `GET /boards/{boardId}`, `PUT /boards/{boardId}`, `DELETE /boards/{boardId}` |
| Members | `GET /boards/{boardId}/members`, `POST /boards/{boardId}/members`, `DELETE /boards/{boardId}/members/{memberId}`, `PUT /boards/{boardId}/members/{memberId}/role`, `DELETE /boards/{boardId}/members/{memberId}/team` |
| Invitations | `POST /boards/{boardId}/invitations`, `GET /boards/{boardId}/invitations`, `DELETE /boards/{boardId}/invitations/{invitationId}`, `POST /invitations/{token}/accept` |
| Activity and presence | `GET /boards/{boardId}/activity?page=0&size=20`, `POST /boards/{boardId}/presence/heartbeat?sessionId={id}`, `GET /boards/{boardId}/presence` |
| Kanban | `GET /boards/{boardId}/kanban`; column/card CRUD and ordering under `/boards/{boardId}/columns` |
| Recovery | `GET /boards/{boardId}/events?afterSequence={sequence}` |

Card create/update requests accept title, description, and priority (`LOW`, `MEDIUM`, `HIGH`, or `URGENT`). Card move requests accept `targetColumnId` and `targetPosition`; column order requests include all column IDs. Board mutations require OWNER or EDITOR, while VIEWER is read-only. Private-board reads require membership; authenticated users can read public boards.

Conflicting optimistic writes return HTTP 409. Clients should reload the board state and retry deliberately; stale changes are not silently merged.

## WebSocket API

- Connect to `/ws` using STOMP and send `Authorization: Bearer <JWT>` in the CONNECT headers.
- Subscribe to `/topic/boards/{boardId}/events`.
- The server checks authenticated board membership when accepting each subscription. STOMP `SEND` mutations are rejected; changes use the REST API.
- Event payloads include `eventId`, `boardId`, monotonically increasing `sequence`, `type`, `occurredAt`, and the applicable column/card data.
- Events are persisted in PostgreSQL and broadcast after the mutation transaction commits. Clients can request missed events after reconnect; PostgreSQL is the recovery source, not Redis Pub/Sub.

## Testing and quality

Backend tests:

```powershell
Set-Location backend
.\mvnw.cmd test
```

Frontend production build:

```powershell
Set-Location frontend
npm ci
npm run build
```

H2-backed integration tests cover authentication, board/Kanban permissions, ordering, movement, invitation expiration/roles, optimistic conflicts, event recovery, publisher behavior, and WebSocket authorization. PostgreSQL and Redis Testcontainers tests run when Docker is available and are skipped otherwise.

Run the optional k6 read-only smoke/load profile after deployment:

```powershell
k6 run -e BASE_URL=https://your-backend.example.com `
  -e JWT_TOKEN=<short-lived-test-token> -e BOARD_ID=<test-board-uuid> `
  tests/load/kanban.js
```

Use a dedicated test account and board. The script only reads health and Kanban state.

Actuator exposes `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`, and `/actuator/info`. Health details are not public.

## Render + Vercel deployment

The Render blueprint (`render.yaml`) defines the Docker backend and health check. It expects you to provide the database and Redis connection details; those services are not created by the blueprint. Vercel serves the Vite frontend from `frontend/`.

1. Push the repository to GitHub. In Render, create a PostgreSQL database and, if you need the presence feature or plan to run multiple backend instances, a Key Value/Redis service. Use their **internal** connection details when available.
2. In Render, create a Blueprint Instance from this repository and provide the requested values on the `sync: false` variables. Or create a Web Service manually with root directory `backend`, Docker runtime, and `backend/Dockerfile`. The blueprint uses one backend instance and has auto-deploy disabled; use Render's **Manual Deploy** after pushing changes.
3. Set these variables on the Render backend service:

   | Variable | Value |
   | --- | --- |
   | `DB_URL` | `jdbc:postgresql://<internal-db-host>:5432/<database-name>` |
   | `DB_USERNAME` | Database username from Render |
   | `DB_PASSWORD` | Database password from Render |
   | `REDIS_URL` | Redis internal URL, usually `redis://<internal-redis-host>:6379`; required for Redis-backed presence and for shared events when running multiple instances |
   | `JWT_SECRET` | Generated by the blueprint. If creating the service manually, set a long, random secret (at least 32 bytes) |
   | `CORS_ALLOWED_ORIGINS` | Set after the frontend is deployed; see step 6 |

   `JWT_EXPIRATION_MS` is optional (defaults to `86400000`). The app reads `PORT` from Render (the blueprint sets it to `8080`). If using an external PostgreSQL provider that requires TLS, add `?sslmode=require` to `DB_URL`. Do not put database credentials in the frontend.
4. Deploy the backend and confirm `https://<render-service>.onrender.com/actuator/health/readiness` reports `UP`.
5. In Vercel, import the same repository and set the project **Root Directory** to `frontend`. Use the Vite framework preset, build command `npm run build`, and output directory `dist`.
6. Add this Vercel **Production** environment variable, replacing the host with your Render service:

   ```text
   VITE_API_BASE_URL=https://<render-service>.onrender.com/api
   ```

   `VITE_WS_URL` is optional; without it the app derives the secure WebSocket endpoint from `VITE_API_BASE_URL`. If setting it explicitly, use `wss://<render-service>.onrender.com/ws`. Vite embeds these values at build time, so redeploy Vercel after changing them.
7. Once you know the Vercel production domain, set Render's `CORS_ALLOWED_ORIGINS` to the exact frontend origin, for example `https://<project>.vercel.app`. Include any custom frontend domain as another comma-separated origin. Do not add a trailing slash, path, or the backend URL. Save and redeploy the backend.
8. Test registration/login, board operations, and realtime updates from the deployed frontend. In the browser's Network panel, REST requests should target the Render `/api` URL and the WebSocket connection should target `wss://<render-service>.onrender.com/ws`.

### CORS behavior

`CORS_ALLOWED_ORIGINS` is a comma-separated list of exact frontend origins. It is used by Spring Security/REST on `/api/**` and by the `/ws` WebSocket handshake. REST allows `GET`, `POST`, `PUT`, `DELETE`, and preflight `OPTIONS`, with `Authorization` and `Content-Type` headers. The API uses bearer tokens rather than cookies, so credentialed CORS is disabled. Add a Vercel preview origin only if you intentionally need that specific preview deployment; do not use `*` for authenticated production traffic.

Without Redis, a single backend instance can still serve REST and local WebSocket board events, but the presence feature will not report users. PostgreSQL stores the durable board events; Redis Pub/Sub and Redis-backed presence are used for cross-instance delivery/presence. If you scale the Render backend beyond one instance, configure Redis so realtime messages and presence are shared. Free or low-cost service plans may sleep or have limited storage/resources; choose plans and backups appropriate for your data and uptime requirements.

## Demo walkthrough and screenshots

1. Register two users in separate browser profiles (or a normal and private window).
2. As the first user, create a board and a few columns/cards.
3. Create an invitation link, accept it as the second user, and verify member role/presence.
4. Open the board in both sessions; move a card in one and confirm the other session updates without a page refresh.
5. Change a card nearly simultaneously in both sessions; verify the stale operation receives conflict feedback and the board recovers from server state.
6. Reconnect one session and verify its board state and event sequence recover.

No screenshots are checked in yet: the complete browser flow could not be captured without the local container services running. Before a public demo, capture the dashboard, populated Kanban board, member/presence panel, and activity timeline into `docs/screenshots/`, using synthetic accounts/data only.

## Project documentation

- [Project context](./PROJECT_CONTEXT.md)
- [Development progress](./DEVELOPMENT_PROGRESS.md)
- [Architecture and entity relationship diagrams](./docs/architecture.md)
- [CI workflow](./.github/workflows/ci.yml)
- [k6 script](./tests/load/kanban.js)
