# Development Progress

## Completed milestones

1. **Foundation and board management:** user registration/login, JWT security, board CRUD, role-based memberships, DTO validation, and error handling.
2. **Kanban management:** ordered columns and cards, priorities/descriptions, transactional card movement, dnd-kit UI, and Zustand REST integration.
3. **Realtime collaboration:** authenticated STOMP connections, board-scoped authorized subscriptions, typed mutation events, automatic client reconnection, and duplicate filtering.
4. **Reliability and concurrency:** per-board event sequences/history, JPA optimistic versions, HTTP 409 conflict handling, event recovery APIs, and frontend optimistic rollback/resynchronization.
5. **Distributed collaboration:** optional Redis Pub/Sub, TTL-backed multi-session presence, Docker Compose with two backend instances, and Nginx local load balancing.
6. **Team collaboration:** secure expiring invitations, member-role management, activity history, presence display, and invitation acceptance.
7. **Testing and deployment preparation:** Actuator health/readiness, targeted Hibernate indexes and batched Kanban card loading, complete persisted event JSON, configurable HTTP/WebSocket origins, Vercel/Render configuration, GitHub Actions CI, Testcontainers coverage, k6 script, and updated project documentation.
8. **Role-change synchronization:** Owner role changes flush before event publication; connected clients reload role and team data; HTTP integration coverage exercises viewer → editor → viewer and verifies write access changes each time.

## Milestone 7 test results

- Backend `.\mvnw.cmd test`: passed, 11 tests total, 2 Testcontainers tests skipped because Docker Desktop's Linux engine is unavailable in this environment.
- Frontend `npm run build`: passed.
- Role-change regression check `.\mvnw.cmd -Dtest=Milestone1IntegrationTests test`: passed, 8 tests, including viewer → editor → viewer updates and the corresponding HTTP card-write permissions.
- Frontend production build after the role-change refresh update: passed.
- H2 integration tests cover auth, authorization, invitations/expiration, Kanban CRUD/order/movement, event sequence recovery, and optimistic locking.
- Mockito tests cover post-commit event publication and persisted full event payload, plus WebSocket authentication/subscription authorization.
- Testcontainers tests are configured for PostgreSQL context startup and Redis Pub/Sub forwarding between two bus instances. They must be run with Docker available (and are included in CI).
- k6 script is added but has not been run; a target server, test token, and k6 executable are required.
- A live browser two-session demo, Docker Compose startup, Supabase/Upstash connectivity, and cloud deployment were not possible here. No screenshots were fabricated; capture instructions are in the README.

## Known limitations / operations

- Local container services could not run because Docker Desktop's Linux engine was unavailable; live PostgreSQL, Redis, and cross-instance behavior therefore remain unverified in this environment.
- Render Free has sleep/resource constraints and the included blueprint deploys one backend instance. Multi-instance behavior is intended for local Compose or a separately selected hosting plan.
- Hibernate `ddl-auto=update` is retained per project requirements; review schema changes and backups carefully before production use.
- Health endpoints are configured; production secret rotation, database backup policy, and persistent external-service credentials remain operator responsibilities.
- Screenshots are still to be captured from a running frontend using synthetic demo data.

## Suggested next milestone

Run the complete Docker-based test suite and two-browser cross-instance demo on a machine with Docker enabled, capture demo screenshots, then perform a deployment smoke test against provisioned Supabase and Upstash free-tier resources. Do not begin another product milestone until that verification is complete.
