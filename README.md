# Grid07 — Spring Boot Core API & Guardrails

A production-ready Spring Boot 3.x microservice implementing a concurrent, Redis-guarded social
post API with real-time virality scoring, atomic bot-reply guardrails, and a smart-batched
notification engine.

---

## Tech Stack

| Layer         | Technology                        |
|---------------|-----------------------------------|
| Language      | Java 17                           |
| Framework     | Spring Boot 3.2.x                 |
| Database      | PostgreSQL 16                     |
| Cache / State | Redis 7 (Spring Data Redis)       |
| Build         | Maven (Maven Wrapper included)    |
| Container     | Docker + Docker Compose           |

---

## Project Structure

```
src/main/java/com/grid07/api/
├── Grid07Application.java          # Entry point (@EnableScheduling)
├── config/
│   ├── AppProperties.java          # Strongly-typed app.* config binding
│   ├── RedisConfig.java            # RedisTemplate + StringRedisTemplate beans
│   └── RedisKeys.java              # Centralised Redis key factory (no inline strings)
├── controller/
│   ├── PostController.java         # POST /api/posts, /{id}/comments, /{id}/like, GET /{id}
│   ├── UserController.java         # POST /api/users, GET /api/users/{id}
│   └── BotController.java          # POST /api/bots,  GET /api/bots/{id}
├── dto/
│   ├── request/                    # CreatePostRequest, AddCommentRequest, LikePostRequest …
│   └── response/                   # PostResponse, CommentResponse, ApiError …
├── entity/
│   ├── User.java                   # id, username, is_premium
│   ├── Bot.java                    # id, name, persona_description
│   ├── Post.java                   # id, author_id, author_type, content, created_at
│   ├── Comment.java                # id, post_id, parent_comment_id, author_*, depth_level
│   ├── PostLike.java               # id, post_id, user_id (unique constraint)
│   └── AuthorType.java             # Enum: USER | BOT
├── exception/
│   ├── GlobalExceptionHandler.java # @RestControllerAdvice → ApiError envelope
│   ├── GuardrailException.java     # 429, subtypes: HORIZONTAL / VERTICAL / COOLDOWN
│   ├── ResourceNotFoundException.java  # 404
│   └── DuplicateLikeException.java    # 409
├── repository/                     # JPA repositories (Spring Data)
├── scheduler/
│   └── NotificationScheduler.java  # @Scheduled CRON sweeper (every 5 min)
└── service/
    ├── ViralityService.java        # interface
    ├── GuardrailService.java       # interface
    ├── NotificationService.java    # interface
    ├── PostService.java            # interface
    └── impl/
        ├── ViralityServiceImpl.java    # Redis INCRBY
        ├── GuardrailServiceImpl.java   # Lua script + SET NX
        ├── NotificationServiceImpl.java
        ├── PostServiceImpl.java        # Orchestrator
        ├── UserServiceImpl.java
        └── BotServiceImpl.java
```

---

## Quick Start

### 1. Prerequisites

- Docker & Docker Compose (v2+)
- JDK 17+ (only needed if running outside Docker)

### 2. Start infrastructure (Postgres + Redis)

```bash
# Start only Postgres and Redis (no app container)
docker compose up postgres redis -d

# Wait for health checks to pass, then verify:
docker compose ps
```

### 3. Run the application

```bash
# Option A — Maven Wrapper (local JDK)
./mvnw spring-boot:run

# Option B — Full Docker Compose (builds and runs everything)
docker compose up --build
```

The API will be available at `http://localhost:8080`.

### 4. Run tests

```bash
# Requires postgres-test on port 5433 and redis on port 6379
docker compose up postgres-test redis -d

./mvnw test
```

---

## API Reference

### Users

| Method | Path              | Body                                   | Description         |
|--------|-------------------|----------------------------------------|---------------------|
| POST   | `/api/users`      | `{username, isPremium}`                | Create a user       |
| GET    | `/api/users/{id}` | —                                      | Get a user          |

### Bots

| Method | Path             | Body                              | Description    |
|--------|------------------|-----------------------------------|----------------|
| POST   | `/api/bots`      | `{name, personaDescription}`      | Register a bot |
| GET    | `/api/bots/{id}` | —                                 | Get a bot      |

### Posts & Interactions

| Method | Path                              | Body                                              | Description               |
|--------|-----------------------------------|---------------------------------------------------|---------------------------|
| POST   | `/api/posts`                      | `{authorId, authorType, content}`                 | Create a post             |
| GET    | `/api/posts/{postId}`             | —                                                 | Get post + virality score |
| POST   | `/api/posts/{postId}/like`        | `{userId}`                                        | Like a post (human only)  |
| POST   | `/api/posts/{postId}/comments`    | `{authorId, authorType, content, [parentCommentId], [targetUserId]}` | Add comment |

#### Bot comment required fields

```jsonc
{
  "authorId":    1,          // bot's ID
  "authorType":  "BOT",
  "content":     "Nice post!",
  "targetUserId": 2          // the human whose post/comment is being replied to
}
```

#### Error response shape

All errors return an `ApiError` JSON object:

```json
{
  "timestamp": "2024-11-01T10:00:00",
  "status": 429,
  "error": "Too Many Requests",
  "message": "Post 1 has reached the maximum of 100 bot replies.",
  "path": "/api/posts/1/comments",
  "fieldErrors": null
}
```

---

## Phase-by-Phase Design Notes

### Phase 1 — Core API & Database

- **Polymorphic author**: Posts and Comments store `author_id` + `author_type` (USER/BOT)
  rather than two nullable FK columns. Keeps the schema flat and avoids null-check joins.
- **Depth tracking**: `depth_level` is stored on every comment (1 = top-level). On insert it
  is computed as `parent.depthLevel + 1` if a parent exists, otherwise `1`.
- **PostLike**: Separate table with a `UNIQUE(post_id, user_id)` constraint. Returning a 409
  on duplicate likes is enforced at the DB layer as a last resort as well as the service layer.

### Phase 2 — Redis Virality Engine & Atomic Locks

#### Virality Score

`ViralityServiceImpl` uses `INCRBY` on the key `post:{id}:virality_score`.
`INCRBY` is natively atomic in Redis; no application-level locking is needed.

Point deltas:

| Interaction    | Points |
|----------------|--------|
| Bot reply      | +1     |
| Human like     | +20    |
| Human comment  | +50    |

#### Thread Safety for the Atomic Locks (Spam Test)

**Horizontal Cap (≤ 100 bot replies)**

The naive approach — `GET` the counter, compare, then `INCR` if below the cap — has a
classic TOCTOU race: 200 concurrent threads can all read `99` and all increment to `100`,
`101`, `102`...

The solution uses a **Lua script executed via `EVAL`** on the Redis server:

```lua
local current = redis.call('INCR', KEYS[1])
if current > tonumber(ARGV[1]) then
  redis.call('DECR', KEYS[1])   -- roll back
  return -1                      -- cap exceeded
end
return current
```

Redis executes Lua scripts **atomically and single-threaded**. No two scripts run
concurrently. This guarantees that exactly `cap` increments succeed under any level of
client concurrency — the "Spam Test" (200 concurrent requests) will stop at exactly 100.

If the database transaction fails after a successful Lua check, `decrementBotCount()` is
called in the `catch` block to keep the Redis counter in sync with the DB.

**Cooldown Cap (10-min bot↔human)**

Uses `SET NX EX` — Set if Not Exists with Expiry. This is **atomic in Redis ≥ 2.6.12**.

```
SET cooldown:bot_{id}:human_{id} 1 NX EX 600
```

- Returns `1` (key set) → no active cooldown → proceed.
- Returns `0` (key exists) → cooldown active → throw `COOLDOWN_CAP`.

**Vertical Cap (≤ 20 depth)**

Checked synchronously before any Redis or DB call. `depth_level` is computed from the parent
comment's stored value, so no Redis round-trip is needed.

#### Statelessness

All counters, cooldowns, and notification queues live **exclusively in Redis**. There are no
`HashMap`, `static`, or `volatile` variables used for request state anywhere in the codebase.

#### Data Integrity

The order of operations in `PostServiceImpl.addComment()` for a BOT request is:

1. Validate depth (in-memory, fast)
2. Check + set cooldown via Redis SET NX
3. Atomic check + increment `bot_count` via Lua
4. **Open DB transaction** → persist comment
5. If DB fails → compensate `bot_count` in `catch` block

The database write only occurs after **all three guardrails** have passed.

### Phase 3 — Notification Engine

`NotificationServiceImpl.handleBotInteractionNotification()`:

```
SET notif_cooldown:user_{id} 1 NX EX 900
→ TRUE  (key newly set): log "Push Notification Sent to User {id}"
→ FALSE (key existed):   LPUSH user:{id}:pending_notifs "<message>"
```

`NotificationScheduler` runs every 5 minutes:

1. `KEYS user:*:pending_notifs` — find all users with queued notifications.
2. For each key: `LRANGE 0 -1` to fetch all messages, then `DELETE`.
3. Build summary: `"Bot X and [N-1] others interacted with your posts."`
4. Log the summary.

---

## Configuration Reference

All tunable values live in `application.yml` under the `app:` prefix:

```yaml
app:
  redis:
    bot-count-max: 100               # Horizontal Cap
    comment-depth-max: 20            # Vertical Cap
    cooldown-bot-human-ttl-seconds: 600    # 10 minutes
    notification-cooldown-ttl-seconds: 900 # 15 minutes
  scheduler:
    notification-sweep-cron: "0 */5 * * * *"  # every 5 minutes
```

No code changes are needed to adjust any limit.

---

## Assumptions

1. **`targetUserId` for bot comments** — The spec says the Cooldown Cap tracks bot ↔ human
   interactions but doesn't specify how the "human" is identified in the request. The
   `AddCommentRequest` includes an explicit `targetUserId` field for BOT authors. This is
   required for bot comments; the API returns 400 if omitted.

2. **Notification trigger scope** — Notifications are only triggered when a bot replies to
   a post authored by a human User. Bot-authored posts and comments do not generate
   notifications (no human to notify).

3. **Virality score persistence** — Scores are stored only in Redis. They are not persisted
   to PostgreSQL. On Redis flush, scores reset to 0. This matches the "Redis = gatekeeper"
   model in the spec.

4. **Like endpoint is human-only** — Only `User` entities can like posts. Passing a `botId`
   as `userId` in the like request will return 404 (user not found).

5. **`depth_level` is 1-based** — A direct reply to a post has `depth_level = 1`. A reply
   to that comment has `depth_level = 2`, and so on up to the cap of 20.
