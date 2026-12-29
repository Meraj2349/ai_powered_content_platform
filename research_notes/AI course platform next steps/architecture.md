# Architecture options for the React + Spring Boot + FastAPI + MongoDB app

Researched 29 December 2026. **Evidence labels:** `[read]` = the page or its official source file was fetched. `[extract]` = only a search-result extract was seen, because the host was outside this session's network allowlist (fastapi.tiangolo.com, microservices.io, martinfowler.com, learn.microsoft.com, docs.aws.amazon.com direct). Unlabelled code statements come from reading the current working tree; nothing was run.

## Overall recommendation

### Takeaway
Keep two deployables, but make Spring the only owner of MongoDB. Turn the Python service into a stateless generation worker, and put a small lease-based job queue in the MongoDB already being paid for. Keep polling. Upgrade Spring Boot, because 3.5 lost open-source support on 30 June 2026.

### Cited Findings
Evidence for each point is in the sections below. The target design, which is a judgement and not a sourced fact:

1. **SPA** calls `POST /generate` with an idempotency key. The API inserts a `PENDING` job, returns 202 with a job id, and the SPA polls the API.
2. **Python worker** calls the API, not MongoDB: `claim` (returns job, `attempt`/lease token and any finished topics), `topic result` (saves one topic checkpoint and renews the lease), `complete`, `fail`.
3. **Spring API** implements `claim` with an atomic `findOneAndUpdate`, validates results, and alone writes course, topic, enrolment and job documents.
4. **Recovery**: an expired lease makes the job claimable again; after a maximum number of attempts it becomes `FAILED`.
5. **Hosting**: the claim loop can start inside the existing FastAPI process, so no extra process or Redis is needed at first. Move it to a separate worker process when volume justifies the cost.

| Option | Durable | Extra infrastructure | Fit |
|---|---|---|---|
| Today: BackgroundTasks + shared collections | No | None | Replace |
| **API-owned Mongo queue, Python claims over HTTP** | Yes, with leases | None | **Recommended** |
| Python claims from Mongo directly | Yes, with leases | None | Quick interim step; keeps shared schema |
| Dramatiq/RQ/Celery + Redis | Yes, if configured | Redis + worker process | Next step if job types multiply |
| Temporal | Strongest | Cloud account, or server + SQL database, + workers | Overkill for one workflow |
| All orchestration in Spring | Only if a queue is added too | None (one service fewer) | Viable later; video search is the blocker |

### Inferences
- Suggested order: (1) Boot 3.5.0 to 3.5.16; (2) characterisation tests around the generate/poll contract; (3) job state machine and lease in Spring, test-first; (4) internal endpoints and Python API client; (5) per-topic checkpoints; (6) remove Mongo from Python; (7) architecture rules in CI; (8) Boot 4.2.
- What would change this: several job types or high volume favours Redis and Dramatiq/Celery. Multi-step, multi-day or human-approval flows favour Temporal. Dropping yt-dlp for an HTTP video API favours a single Spring service.

### Gaps
- No load, traffic or cost data for this app was available, so scale judgements are assumptions.

## Two services sharing one database

### Takeaway
Azure says not to do it; AWS accepts it conditionally but warns against exactly the pattern used here, where several services write the same collections. API-owned writes are the best-fitting remedy.

### Cited Findings
- Azure: "Two services should not share a data store"; sharing a physical server is fine, and problems arise when services share a schema or read and write the same tables — [Azure Architecture Center](https://learn.microsoft.com/en-us/azure/architecture/microservices/design/data-considerations) `[extract]`
- Azure: if services constantly exchange data, consider redrawing the boundary or merging them — [Azure Architecture Center](https://learn.microsoft.com/en-us/azure/architecture/microservices/design/data-considerations) `[extract]`
- AWS treats a shared database as a legitimate but conditional pattern. Avoid "hot tables (single tables that multiple microservices write to)" and keep all changes backward-compatible; it creates development-time and runtime coupling — [AWS Prescriptive Guidance](https://docs.aws.amazon.com/prescriptive-guidance/latest/modernization-data-persistence/shared-database.html) `[read via AWS docs tool]`
- AWS lists reasons to accept it: little refactoring wanted, ACID consistency, only one database to operate — [AWS Prescriptive Guidance](https://docs.aws.amazon.com/prescriptive-guidance/latest/modernization-data-persistence/shared-database.html) `[read via AWS docs tool]`
- microservices.io also credits the pattern with familiar ACID transactions and simpler operation — [microservices.io](https://microservices.io/patterns/data/shared-database.html) `[extract]`
- Fowler's site: an integration database "gives the semblance of a distributed system that can evolve independently but in fact is a single tightly coupled system at the database level" — [Extracting a data-rich service](https://www.martinfowler.com/articles/extract-data-rich-service.html) `[extract]`

**Observed in the project code**
- `ai-analyzer/src/api_config/main.py` writes five collections: jobs, topics, courses, user progress and **users** (it appends to `createdCoursePaths` and `enrolledCoursePaths`). Java reads all of these and also writes users, courses and progress.
- Enrolment logic exists twice: Python `_persist_course_path` and Java `enrollInCoursePath`.
- Python stores topics, course, progress and user in sequence without a transaction. A failure partway leaves orphan documents, and a rerun creates new course ids.
- Java saves the whole user document (`userRepository.save`) during enrolment, so it could overwrite a concurrent Python `$addToSet`. This is a lost-update risk inferred from the code, not reproduced.

### Inferences

| Alternative | For | Against |
|---|---|---|
| **API-owned writes via authenticated callback/result endpoints** | One writer, validation in one place, Python needs no DB credentials | Callbacks must be retried and idempotent |
| Result pulled by the API | No inbound endpoint | Worker must hold results; a restart loses them |
| Schema contract only (JSON Schema plus contract tests in both suites) | Smallest change | Two writers and duplicated rules remain |
| Restrict Python to a raw `generationResult` collection | Easy interim step, no hot collections | Still a shared schema |

- Whichever is chosen, publish one versioned contract for the result payload and test both sides against it. FastAPI/Pydantic can generate the schema.
- One database is fine for this team. The issue is who writes, not how many databases exist.

### Gaps
- The full microservices.io drawback list and Fowler's own IntegrationDatabase page could not be opened.

## Durable background jobs

### Takeaway
FastAPI's own docs position BackgroundTasks for small in-process work and point heavier work to tools such as Celery. For one job type and an existing MongoDB, a lease-based Mongo queue gives restart recovery at no added infrastructure cost, but the team must own a small amount of correctness-critical code.

### Cited Findings

**BackgroundTasks**
- "If you need to perform heavy background computation and you don't necessarily need it to be run by the same process… you might benefit from using other bigger tools like Celery." Small tasks "like sending an email notification" can "simply just use BackgroundTasks" — [FastAPI docs source](https://github.com/fastapi/fastapi/blob/master/docs/en/docs/tutorial/background-tasks.md) `[read]`
- The caveat section does **not** say tasks are lost on restart. That follows from in-process execution and is an inference, though it matches the project's observed design.

**Why restarts are routine, not rare**
- Heroku restarts all dynos at least once per day, and also on releases and config changes — [Heroku dyno restarts](https://devcenter.heroku.com/articles/dyno-restarts) `[extract]`
- Processes get SIGTERM, then SIGKILL after 30 seconds — [Heroku shutdown behavior](https://devcenter.heroku.com/articles/dyno-shutdown-behavior) `[extract]`. A several-minute job cannot drain in that window.

**MongoDB queue**
- A write to a single document is atomic — [MongoDB atomicity](https://www.mongodb.com/docs/manual/core/write-operations-atomicity/) `[extract]`
- `findOneAndUpdate` updates the first match and returns the original document by default — [MongoDB reference](https://www.mongodb.com/docs/v8.0/reference/method/db.collection.findOneAndUpdate/) `[extract]`. So a claim must explicitly request the *updated* document to see its new lease.
- With retryable writes it copies the entire document to a side collection, which is costly for large documents — [MongoDB reference](https://www.mongodb.com/docs/v8.0/reference/method/db.collection.findOneAndUpdate/) `[extract]`. Keep job documents small.
- Standalone MongoDB does not support transactions; a replica set is required — [MongoDB transactions](https://www.mongodb.com/docs/manual/core/transactions-production-consideration/) `[extract]`. The project's `docker-compose.yml` runs a standalone `mongo:8`.

**Python queues on Redis**
- Celery on Redis: default visibility timeout is 1 hour; an unacknowledged task is redelivered after that. With `task_acks_late`, a forced kill delays redelivery until the timeout — [Celery Redis docs](https://docs.celeryq.dev/en/v5.6.3/_sources/getting-started/backends-and-brokers/redis.rst.txt) `[extract]`
- Dramatiq assumes actors are idempotent and retries exceptions with exponential backoff. Its default time limit is **10 minutes per actor** — [Dramatiq guide](https://github.com/Bogdanp/dramatiq/blob/master/docs/source/guide.rst) `[read]`. A long course would need a raised limit or one message per topic.
- RQ is backed by Redis/Valkey and needs Redis >= 6.2 or Valkey >= 7.2 plus worker processes — [RQ README](https://github.com/rq/rq/blob/master/README.md) `[read]`
- ARQ is "in maintenance only mode" — [ARQ README](https://github.com/python-arq/arq/blob/main/README.md) `[read]`. Its docs state interrupted jobs stay queued and "may be called more than once" — [ARQ docs source](https://github.com/python-arq/arq/blob/main/docs/index.rst) `[read]`

**Temporal**
- Cloud: pricing page advertises pay-as-you-go with no minimum, from $50 per million actions — [Temporal pricing](https://temporal.io/pricing) `[extract]`. The former $100/month minimum was removed — [Temporal blog](https://temporal.io/blog/paygo-developer-support) `[extract]`. Many third-party pages still quote $100; treat them as stale.
- Self-hosted minimum is a Temporal server, a PostgreSQL database and the web UI — [Temporal small deployment](https://docs.temporal.io/self-hosted-guide/small-deployment) `[extract]`. MongoDB is not among its listed databases — [Temporal persistence](https://docs.temporal.io/self-hosted-guide/persistence) `[extract]`

**Spring-side scheduling**
- ShedLock supports Mongo and ensures a scheduled task runs "at most once at the same time", but it "is not and will never be full-fledged scheduler, it's just a lock" — [ShedLock README](https://github.com/lukas-krecan/ShedLock/blob/master/README.md) `[read]`. It suits a reaper, not job execution.
- Spring Modulith's event registry can republish incomplete events and mark stale ones failed (staleness monitor since 2.0). Its Mongo starter needs a replica set, although transaction auto-configuration can be disabled — [Spring Modulith events docs source](https://github.com/spring-projects/spring-modulith/blob/main/src/docs/antora/modules/ROOT/pages/events.adoc) `[read]`

**Cost**
- Heroku list prices found: Eco $5/month for 1,000 shared hours (sleeps when idle), Basic at most $7/month per dyno, Key-Value Store Mini at most $3/month — [Heroku billing](https://devcenter.heroku.com/articles/usage-and-billing), [low-cost plans](https://www.heroku.com/blog/new-low-cost-plans) `[extract; partly 2022 material, recheck]`
- Heroku moved to "sustaining engineering" in February 2026: maintained, no new features, no end date announced — [Heroku blog](https://www.heroku.com/blog/an-update-on-heroku/), [The Register](https://www.theregister.com/2026/02/09/heroku_freeze/) `[extract]`. Avoid deep Heroku-specific coupling.

### Inferences

| | Retry | Idempotency | Resume mid-job | Monthly cost added | Burden |
|---|---|---|---|---|---|
| Mongo lease queue | You write it | You write it | Yes, via per-topic checkpoints | None | About one module and its tests |
| Celery + Redis | Built in | Yours | Only if split per topic | About $10 (Redis $3 + Basic worker $7) | Highest config of the Python options |
| Dramatiq or RQ + Redis | Dramatiq automatic; RQ not verified | Yours | Only if split per topic | About $10 | Moderate |
| ARQ + Redis | Built in | Yours | Only if split per topic | About $10 | Avoid for new work: maintenance only |
| Temporal | Built in | Activities still need it | Yes, built in | Low usage fee on Cloud, plus workers | New programming model |
| `@Scheduled` + ShedLock | You write it | Yours | No | None | Good only for sweeping expired jobs |

**Lease design worth specifying in tests**
- Fields: `status`, `attempt`, `maxAttempts`, `leaseOwner`, `leaseExpiresAt`, `nextRunAt`, `idempotencyKey`, and small checkpoint references.
- Claim filter: (`PENDING` and `nextRunAt <= now`) or (`RUNNING` and `leaseExpiresAt < now`), with `attempt < maxAttempts`. Set the owner and lease, increment `attempt`, return the updated document. Index `status`, `nextRunAt` and `leaseExpiresAt`.
- **Fencing**: every progress, complete and fail call must match the current `attempt` and owner. Otherwise a slow old worker can overwrite a newer one. Leases alone do not prevent two workers overlapping.
- Lease of about 2-3 minutes, renewed by a timer rather than only between topics, since one slow topic could outlast it.
- Checkpoint each topic keyed by `(jobId, topicIndex)`. A restart then repeats at most the topic in progress, which protects LLM spend. Store the generated topic list first, because a rerun may produce a different list.
- Without transactions: derive ids from the job id, upsert topics, then course, then enrolment, and mark the job `COMPLETED` last. Completion can then be repeated safely.
- Delivery is at-least-once. LLM calls can be billed twice for the interrupted topic; exactly-once is not realistic.

**Current-code gaps this fixes**
- `CoursePathService.getGenerationJob` reports jobs silent for 10 minutes as failed, but only in the response. The stored job stays `RUNNING` and nothing retries it.
- The API waits up to 30 seconds for the analyzer. If that times out after the job was inserted, the user sees 502 while generation continues, and a retry creates a second course.
- Failed topics are skipped silently, so a course with one topic out of 40 still completes. A minimum-success threshold is a product decision to make.

### Gaps
- Celery's idempotency guidance, RQ's current retry semantics and Temporal's heartbeat documentation were not opened.
- Not verified: how idle Eco sleeping affects a process whose only activity is an outbound polling loop. If sleeping plans are used, have the API send a wake-up request after inserting a job, and test this on the actual host.

## Whether two backend services are needed

### Takeaway
Not for scale or team reasons. The one solid justification is the Python-only video-search dependency (yt-dlp). Keep Python as a thin worker, and move ownership, validation and job state into Spring.

### Cited Findings
- Fowler: managing a suite of services slows a team, "favoring a monolith for simpler applications" — [MonolithFirst](https://www.martinfowler.com/bliki/MonolithFirst.html) `[extract]`; the premium "often gets projects into serious trouble" — [MicroservicePremium](https://martinfowler.com/bliki/MicroservicePremium.html) `[extract]`
- A counter-view on the same site argues against starting with a monolith when the target is microservices — [Don't start with a monolith](https://www.martinfowler.com/articles/dont-start-monolith.html) `[title only, not read]`
- Spring AI has a Google GenAI (Gemini) starter, `spring-ai-starter-model-google-genai` — [Spring AI docs](https://docs.spring.io/spring-ai/reference/api/chat/google-genai-chat.html) `[extract]`
- Spring AI compatibility: **1.1.x with Boot 3.5, 2.0.x with Boot 4.1, 2.1.x with Boot 4.2** — [Spring AI README](https://github.com/spring-projects/spring-ai/blob/main/README.md) `[read]`
- Spring Modulith's compatibility table pairs 1.4 with Boot 3.5 and 2.0 with Boot 4.0 — [Modulith appendix source](https://github.com/spring-projects/spring-modulith/blob/main/src/docs/antora/modules/ROOT/pages/appendix.adoc) `[read]`. The table lags: 2.2.0 is already published — [Maven Central](https://repo1.maven.org/maven2/org/springframework/modulith/spring-modulith-bom/maven-metadata.xml) `[read]`

**Observed:** the Python service pins `yt-dlp`, `google-genai` and `beautifulsoup4`. The orchestration itself is a sequential loop: generate topics, then search and pick a video for each.

### Inferences

| | Keep Python as worker | Move everything to Spring |
|---|---|---|
| Gain | Reuses working code and tests; keeps yt-dlp | One language, one deploy, no internal API, in-process transactions |
| Cost | Two deploys and a contract to maintain | Rewrite; replace yt-dlp or shell out to it; long jobs share the web process |
| Still required | Durable queue | Durable queue: moving code does not make jobs survive restarts |

- Porting the LLM calls is the easy part. Video search decides this, so choose the video data source first.
- The refactor preserves the choice: once Spring owns jobs behind a `CourseGenerator` port, the implementation can later move in-process without changing the API.
- Do not adopt Spring AI on Boot 3.5 now. That line is tied to a Boot version already out of open-source support.

### Gaps
- No benchmark or case study comparing these two shapes for a comparable small team was found.

## Internal structure and enforcement

### Takeaway
Package by feature everywhere, and use ports and adapters only around generation, where slow external systems make it pay off. Enforce with ArchUnit or Spring Modulith, import-linter and an ESLint import rule, all run in CI.

### Cited Findings
- Spring Modulith `verify()` checks for no cycles between modules, access only through API packages, and optionally only allowed dependencies. Violations throw, so it runs as an ordinary test — [Modulith verification source](https://github.com/spring-projects/spring-modulith/blob/main/src/docs/antora/modules/ROOT/pages/verification.adoc) `[read]`
- `detectViolations().filter(...)` lets existing violations be ignored during a migration — [same source](https://github.com/spring-projects/spring-modulith/blob/main/src/docs/antora/modules/ROOT/pages/verification.adoc) `[read]`
- ArchUnit checks package and class dependencies, layers, slices and cycles from a plain Java unit test; the README shows version 1.5.1 — [ArchUnit README](https://github.com/TNG/ArchUnit/blob/main/README.md) `[read]`
- import-linter offers `layers` and `forbidden` contracts, and `lint-imports` errors on violations — [import-linter layers](https://import-linter.readthedocs.io/en/stable/contract_types/layers/), [forbidden](https://import-linter.readthedocs.io/en/latest/contract_types/forbidden/) `[extract]`
- Bulletproof React puts most code in `src/features/*`, warns against importing across features, and enforces a `shared -> features -> app` direction with ESLint `import/no-restricted-paths`. It now advises against barrel files because of Vite tree-shaking issues, and says to create only the folders a feature needs — [bulletproof-react](https://github.com/alan2207/bulletproof-react/blob/master/docs/project-structure.md) `[read]`
- `eslint-plugin-boundaries` is a dedicated alternative — [project repository](https://github.com/javierbrea/eslint-plugin-boundaries) `[existence confirmed; features not reviewed]`

**Observed in the project code**
- Java already has `user`, `content` and `admin` packages, but with a **cycle**: `content` uses `user` entities, repositories and utilities, while `UserController` imports a `content` repository. `admin` reaches directly into both modules' repositories. Modulith verification would fail today.
- `CoursePathService` (361 lines) mixes the HTTP client, job status, enrolment, search and reviews.
- `main.py` (233 lines) mixes routes, job state and persistence; imports run the environment loader.
- React is organised by type (`pages`, `components`, `services`, `contexts`), about 25 source files.

### Inferences

| Part | Structure | First rules to enforce |
|---|---|---|
| Spring | Modules `identity`, `courses`, `generation`, `admin`; simple layers within each; ports in `generation` only | No cycles; no access to another module's repositories; controllers never touch repositories |
| Python | `domain` (pure pipeline), `ports` (LLM, video search, job API), `adapters`, `entrypoints` | `domain` cannot import `adapters`, FastAPI, genai or yt-dlp |
| React | `app`, `features/{auth,courses,generation,admin}`, `shared` | No cross-feature imports; `shared` cannot import features |

- **Start with ArchUnit.** It is independent of the Boot version, and its rules survive the upgrade. Add Modulith after moving to Boot 4 if named interfaces or persistent events are wanted.
- Full hexagonal architecture for the CRUD modules would add mapping code with little return at this size.
- Ports support TDD directly: test the pipeline with fake LLM and video adapters, and the lease logic with an injected clock and a real MongoDB. Prefer real MongoDB over `mongomock` for claim-concurrency tests, since atomicity is the thing under test.
- Freeze existing violations, block new ones, and shrink the list. Do not attempt a big-bang restructure.

### Gaps
- No quantitative evidence was found that one of these structures outperforms the others; this section rests on tool documentation, one community guide and judgement.

## Polling versus SSE versus WebSocket

### Takeaway
Keep polling. It matches the standard 202-plus-status pattern, survives restarts on both sides, and a several-minute job gains little from sub-second updates.

### Cited Findings
- Azure's asynchronous request-reply pattern: return 202 quickly, expose a status endpoint, and use `Retry-After` to limit client polling — [Azure pattern](https://learn.microsoft.com/azure/architecture/patterns/async-request-reply) `[extract]`
- SSE without HTTP/2 is limited to 6 connections per browser and domain across all tabs; it reconnects automatically, and comment lines can serve as keep-alives — [MDN source](https://github.com/mdn/content/blob/main/files/en-us/web/api/server-sent_events/using_server-sent_events/index.md) `[read]`
- Native `EventSource` cannot set request headers such as `Authorization` — [W3C bug 25984](https://www.w3.org/Bugs/Public/show_bug.cgi?id=25984) `[extract]`
- Heroku requires a first response within 30 seconds, then ends connections with no data in a rolling 55-second window — [Heroku request timeout](https://devcenter.heroku.com/articles/request-timeout) `[extract]`

### Inferences

| | Polling | SSE | WebSocket |
|---|---|---|---|
| Update delay | Up to the interval | Near-instant | Near-instant |
| Auth here | Existing bearer header works | Needs cookies or a fetch-based client | Needs a handshake scheme |
| Extra server work | None | Keep-alives, open connections, fan-out from Mongo or worker | Same, plus protocol and session handling |
| Best for | This use case | Streaming tokens or live topic reveal | Two-way interaction |

- At 4 seconds, one user makes 15 requests per minute, or about 75 for a 5-minute job. Each is one lookup by id (arithmetic, not measured).
- Cheap refinements: a server-sent `Retry-After`, backing off to 8-10 seconds after the first minute, pausing in hidden tabs, and returning each finished topic so progress feels real. That last item follows naturally from checkpointing.
- Add SSE only if streamed generation becomes a product feature, and keep polling as the fallback.
- `pom.xml` includes the WebSocket starter, but no main source file mentions WebSocket, so it is probably removable.

### Gaps
- No measured comparison for this kind of workload was found.

## Spring Boot 3.5 support and the move to Boot 4

### Takeaway
Boot 3.5 has been out of open-source support since 30 June 2026, and the project pins 3.5.**0**, sixteen patch releases behind. Go to 3.5.16 now, then to **4.2**. Skip 4.0 as a destination: its open-source support ends 31 December 2026.

### Cited Findings
- 3.5.16 (25 June 2026) is "the last OSS release of the 3.5.x generation"; Spring advises moving to 4.0.x or 4.1.x, with commercial support as the alternative — [Spring blog](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) `[read]`

| Line | Released | Latest | OSS support ends | Commercial ends |
|---|---|---|---|---|
| 3.5 | May 2025 | 3.5.16 | **30 Jun 2026** | 30 Jun 2032 |
| 4.0 | Nov 2025 | 4.0.11 | **31 Dec 2026** | 31 Dec 2027 |
| 4.1 | Jun 2026 | 4.1.4 | 31 Jul 2027 | 31 Jul 2028 |
| 4.2 | Nov 2026 | 4.2.1 | 31 Dec 2027 | 31 Dec 2028 |

Table source: [endoflife.date data file](https://github.com/endoflife-date/endoflife.date/blob/master/products/spring-boot.md) `[read]`. It is a community source that states it scrapes Spring's own support table. Spring's project page confirms 4.2.1 as current — [spring.io](https://spring.io/projects/spring-boot) `[read]`. One blog gave different 3.5 and 4.0 dates, [dev.to](https://dev.to/endoflifeai/spring-boot-end-of-life-dates-complete-version-eol-guide-2x-3x-and-4x-1i24) `[extract]`; this was not followed.

**What the upgrade involves**, from the [Boot 4.0 Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) `[read through a summarising tool; confirm names while migrating]`:
- Upgrade to the latest 3.5.x first and clear deprecated calls, which are removed in 4.0.
- Java 17+, Spring Framework 7, Jakarta EE 11, Servlet 6.1. Undertow support is dropped.
- Starters renamed: `web` to `webmvc`, and `oauth2-*` gains a `security-` prefix. "Classic" starters exist as a temporary bridge.
- Jackson 3 is the default and moves to `tools.jackson`, except annotations. A deprecated Jackson 2 module is available temporarily.
- Mongo connection properties move from `spring.data.mongodb.*` to `spring.mongodb.*`, while `auto-index-creation` keeps the old prefix. UUID and BigDecimal representations no longer have defaults.
- Tests: `@MockBean`/`@SpyBean` removed; `@SpringBootTest` needs explicit `@AutoConfigureMockMvc`; security test annotations need a security test starter.

### Inferences
**Impact on this project, from a code scan**
- *Java 21 already meets the baseline.*
- `application.properties`: rename `host`, `port` and `database`; leave `auto-index-creation`. This is the easiest item to miss, since the app could fall back to a default connection.
- Jackson: `IpRateLimitFilter` and `ApiIntegrationTest` import `com.fasterxml.jackson.databind`. `@JsonIgnore` in `GenerationJobEntity` can stay. `jjwt-jackson` 0.12.6 needs a check, as it may still bring Jackson 2.
- Starters to rename: `web` and `oauth2-client`. Test imports of `AutoConfigureMockMvc` probably move package. No `@MockBean` use was found.
- `javax.annotation-api` appears unused and can probably be removed.
- Overall this is a small-to-moderate upgrade: 70 Java files including tests, no Undertow, and an integration test suite already in place.
- Going 3.5.16 to 4.2 still means applying the 4.0 guide plus the 4.1 and 4.2 release notes.

### Gaps
- The 4.1 and 4.2 release notes were not reviewed, so extra breaking changes are possible.
- Compatibility of `jjwt` 0.12.6 and `bucket4j-core` 8.1.0 with Boot 4 was not verified.
- Published vulnerabilities affecting 3.5.0 to 3.5.16 were not researched here.
