# Architecture and data model

## Runtime architecture

```mermaid
flowchart LR
    Browser[React + Vite\nZustand + dnd-kit]
    Proxy[Nginx\nlocal load balancer]
    API1[Spring Boot instance 1]
    API2[Spring Boot instance 2]
    PG[(PostgreSQL\nboard state + event history)]
    Redis[(Redis Pub/Sub\noptional session presence)]

    Browser -->|REST + STOMP| Proxy
    Proxy --> API1
    Proxy --> API2
    API1 --> PG
    API2 --> PG
    API1 <-->|publish / subscribe| Redis
    API2 <-->|publish / subscribe| Redis
```

The backend is a modular monolith. Controllers validate/route DTOs, services own authorization and transactional use cases, repositories encapsulate persistence, and entities remain internal. PostgreSQL transactions persist business state and sequenced event records together. After commit, Redis may distribute a board event to other instances; each local broker forwards events to its authorized connected clients. When Redis is absent or unavailable, local WebSocket delivery continues and missed-event recovery remains backed by PostgreSQL.

## Entity relationship diagram

```mermaid
erDiagram
    USER ||--o{ BOARD : owns
    USER ||--o{ BOARD_MEMBER : joins
    BOARD ||--o{ BOARD_MEMBER : has
    BOARD ||--o{ BOARD_COLUMN : contains
    BOARD_COLUMN ||--o{ CARD : contains
    BOARD ||--o{ BOARD_EVENT_RECORD : sequences
    BOARD ||--o{ BOARD_INVITATION : issues
    USER ||--o{ BOARD_INVITATION : invites
    BOARD ||--o{ ACTIVITY_LOG : records
    USER ||--o{ ACTIVITY_LOG : performs

    USER {
        uuid id PK
        string email UK
        string password_hash
        string display_name
        timestamp created_at
    }
    BOARD {
        uuid id PK
        string name
        string description
        string visibility
        uuid owner_id FK
        bigint last_event_sequence
        bigint version
    }
    BOARD_MEMBER {
        uuid id PK
        uuid board_id FK
        uuid user_id FK
        string role
    }
    BOARD_COLUMN {
        uuid id PK
        uuid board_id FK
        string name
        int position
        bigint version
    }
    CARD {
        uuid id PK
        uuid column_id FK
        string title
        string description
        string priority
        int position
        bigint version
    }
    BOARD_EVENT_RECORD {
        uuid id PK
        uuid board_id FK
        bigint sequence_number
        string event_id UK
        string event_type
        text payload
        timestamp occurred_at
    }
    BOARD_INVITATION {
        uuid id PK
        uuid board_id FK
        uuid inviter_id FK
        string token UK
        string role
        timestamp expires_at
        timestamp accepted_at
    }
    ACTIVITY_LOG {
        uuid id PK
        uuid board_id FK
        uuid actor_id FK
        string activity_type
        text description
        timestamp created_at
    }
```

## Concurrency and event flow

1. A REST request is authenticated and board-role checked.
2. A transactional service method updates board/column/card data and increments the board event sequence.
3. The complete typed event JSON is stored under a unique `(board_id, sequence_number)` constraint in the same PostgreSQL transaction.
4. After commit, Redis Pub/Sub distributes the event where configured; local WebSocket clients receive it from the in-process broker.
5. JPA `@Version` rejects stale writes. A client receiving a 409 or sequence gap synchronizes from the current board state and can query `/api/boards/{boardId}/events?afterSequence=...`.

Redis Pub/Sub is ephemeral by design. It is not the event log and is not the state recovery mechanism.
