# SyncBoard Project Context

## Architecture and technologies

SyncBoard is a domain-based modular monolith. Backend packages include `auth`, `user`, `board`, `security`, `config`, and `common`. Domains keep controllers, services, repositories, entities, and DTOs separated. Controllers remain thin, services own business rules and transactions, repositories handle persistence, and JPA entities are not exposed through APIs.

- Java 21; Spring Boot 4; Spring MVC, Security, Validation, Actuator
- Spring Data JPA / Hibernate; PostgreSQL; Hibernate schema management (`ddl-auto=update`), not Flyway
- JWT, BCrypt
- STOMP over WebSocket; optional Redis Pub/Sub and TTL-backed session presence
- React 19, Vite, JSX/JavaScript only, Zustand, Tailwind CSS, dnd-kit
- Docker Compose, Nginx, GitHub Actions, Testcontainers, k6

## Entities and relationships

- `User` owns boards and participates in boards through `BoardMember`.
- `Board` owns ordered `BoardColumn` records, invitations, activity, and persisted sequenced events.
- `BoardColumn` owns ordered `Card` records. Cards support descriptions and LOW/MEDIUM/HIGH/URGENT priorities.
- `BoardInvitation` holds an unpredictable token, role, expiration, and acceptance/revocation state.
- `ActivityLog` records actor, board, activity type, and timestamp.
- `Board`, `BoardColumn`, and `Card` use `@Version`. Board event sequence numbers are persisted with unique `(board_id, sequence_number)` constraints.

See [architecture and ER diagrams](./docs/architecture.md) for the visual model.

## Authorization and conflict behavior

JWTs are required for application APIs except register/login and health probes. Board owners and editors can mutate Kanban state; viewers can read but cannot mutate. Private boards require owner/member access; authenticated users may read public boards. Owners manage members, roles, and invitations. OWNER cannot be granted by invitation or role-update requests. Default board membership limit is 50; invitations expire after 168 hours.

WebSocket CONNECT frames authenticate through JWT. Board event subscriptions are checked against membership; WebSocket SEND mutations are rejected. REST mutations are authoritative. JPA version conflicts produce HTTP 409; clients roll back optimistic UI changes and reload authoritative state rather than attempting an implicit merge.

## Main REST API

All routes have `/api` prefix:

- Auth: `POST /auth/register`, `POST /auth/login`, `GET /auth/me`
- Board CRUD: `/boards` and `/boards/{boardId}`
- Members/roles: `/boards/{boardId}/members`, `/boards/{boardId}/members/{memberId}/role`
- Invitations: `/boards/{boardId}/invitations`, `/invitations/{token}/accept`
- Activity/presence: `/boards/{boardId}/activity`, `/boards/{boardId}/presence`, `/boards/{boardId}/presence/heartbeat`
- Kanban: `/boards/{boardId}/kanban`; ordered column and card CRUD under `/boards/{boardId}/columns`
- Recovery: `/boards/{boardId}/events?afterSequence={sequence}`

## WebSocket and distributed behavior

Clients connect to `/ws` using STOMP with `Authorization: Bearer <JWT>` and subscribe to `/topic/boards/{boardId}/events`. Typed event payloads include event ID, board ID, sequence, timestamp, type, and card/column data.

Events are persisted to PostgreSQL in the mutation transaction and published only after commit. Role changes are flushed to the database before the event is published; connected clients reload board permissions and team membership when they receive the role-change event. Redis Pub/Sub on `syncboard:board-events` distributes events across instances when `REDIS_URL` is set. Redis failure does not block REST mutations or local WebSocket delivery. PostgreSQL event history is the sole recovery source. Presence uses `syncboard:presence:{boardId}:{userId}:{sessionId}` keys with a 30-second TTL and allows multiple sessions per user.

## Configuration and deployment

Backend variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION_MS`, `REDIS_URL`, `CORS_ALLOWED_ORIGINS`, `BOARD_MAX_MEMBERS`, `INVITATION_EXPIRATION_HOURS`, and `PORT`.

Frontend build variables: `VITE_API_BASE_URL` (include `/api`) and optional `VITE_WS_URL` (include `/ws`). CORS and STOMP origins are exact configurable allowlists. No secrets belong in frontend build variables.

Docker Compose runs PostgreSQL, Redis, two backend instances, and Nginx for local distributed testing. `render.yaml` describes a single Render Free backend; `frontend/vercel.json` supports SPA routing. Supabase PostgreSQL and Upstash Redis credentials are supplied out of band. Free hosting may sleep and is not highly available; no paid scaling or auto-upgrade is configured.

## Quality and documentation

- Backend: `cd backend; .\\mvnw.cmd test` (Windows) or `./mvnw test`
- Frontend: `cd frontend; npm ci; npm run build`
- Testcontainers PostgreSQL and Redis Pub/Sub tests skip when Docker is not available.
- k6 read-only smoke/load script: `tests/load/kanban.js`
- CI: `.github/workflows/ci.yml`
- Setup/deployment/demo: [README](./README.md)
