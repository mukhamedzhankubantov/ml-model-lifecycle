# ML Model Lifecycle

Spring Boot integration for ML Model Lifecycle management using Clean Architecture principles.

## Package Architecture

```
  dto          client        handler        config
  (JSON later) (HTTP later)  (HTTP week 9)   Application
                                             @Service
        \            \            /                |
         \            \          /            injects Rule
          \            \        /
                        domain
               *Id  *Status  *Policy
               Rule  + two implementations
                     (no Spring)
```

## Features & Domain Rules
- **ModelId**: Immutable domain identifier with validation.
- **ModelStatus**: Enum defining lifecycle states (`DRAFT`, `EVALUATED`, `PRODUCTION`, `REJECTED`).
- **ModelPolicy**: Clean Java rules engine managing status transitions.
    - **TransitionRule**: Prevents skipping directly from `DRAFT` to `PRODUCTION`.
    - **AccuracyStopRule**: Enforces minimum accuracy threshold (80%) before moving to `PRODUCTION`.
    - **RejectionRule**: Only an `EVALUATED` model can be `REJECTED`, and `REJECTED` is final.
- **QualityGate**: F1 and latency limits for `PRODUCTION`, checked only for values that were measured.

## Tasks Covered
- `MLOPS-1`: Setup Spring Boot application structure
- `MLOPS-2`: Domain Core implementation (`ModelId`, `ModelStatus`)
- `MLOPS-3`: Domain Rules & Policy (`ModelRule`, `TransitionRule`, `AccuracyStopRule`, `ModelPolicy`)
- `MLOPS-4`: Spring Boot Beans configuration & `ModelService`

## Status Table (tested)

| From | To | Accuracy | Result |
| --- | --- | --- | --- |
| DRAFT | EVALUATED | 0.90 | allowed |
| EVALUATED | PRODUCTION | 0.90 | allowed |
| DRAFT | PRODUCTION | 0.90 | IllegalStateException |
| EVALUATED | PRODUCTION | 0.50 | IllegalStateException |


## Lab 4: REST contract and platform
- `POST /api/v1/models` creates a model (201 + `Location`), `GET /api/v1/models/{id}` reads it by UUID (200).
- Errors use one body: `code`, `message`, `correlationId`. 400 `VALIDATION`, 404 `NOT_FOUND`, 409 `DUPLICATE`, 415 `UNSUPPORTED`, 500 `INTERNAL`.
- `handler` package holds the controller, request/response/error records and `ApiExceptionHandler`. `domain` has no Spring, no `ResponseEntity`, no `jakarta.validation`.
- Swagger UI: `/swagger-ui.html`, spec: `/v3/api-docs`.
- Config: `application.yaml` (shared), `application-dev.yaml` (localhost, `css`/`css`), `application-prod.yaml` (env vars `CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD`, `CSS_DOWNSTREAM_URL`). `app.downstream` is bound by `@ConfigurationProperties`.
- Actuator exposes only `health` and `info`.
- Run: start PostgreSQL, then `mvn -q verify` or `mvn spring-boot:run` (profile `dev` is the default).

## Lab 5: Security rules

Two roles: `USER` (everyone who registers) and `ADMIN` (exactly one account).
Locked action: `promote` (moves a model to `PRODUCTION`).

| Action | USER | ADMIN | No token |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login` | anyone | anyone | allowed |
| `POST /api/v1/auth/register` (always creates a `USER`) | anyone | anyone | allowed |
| Create and read a model (`POST /api/v1/models`, `GET /api/v1/models/{id}`) | yes | yes | 401 |
| Evaluate: `POST /api/v1/models/{id}/evaluate` (DRAFT to EVALUATED) | yes | yes | 401 |
| Locked: `POST /api/v1/models/{id}/promote` | 403 | yes | 401 |
| `GET /api/me` | yes | yes | 401 |
| `GET /actuator/health` | anyone | anyone | allowed |
| Auth page (`/`, `/index.html`, `/styles.css`, `/app.js`, `/img/**`) | anyone | anyone | allowed |
| springdoc UI and `/v3/api-docs/**` | anyone | anyone | allowed |
| Anything else | 403 | 403 | 401 |

Error bodies stay `code`, `message`, `correlationId`:
- no or bad token: 401 `UNAUTHENTICATED`, `valid token required`
- wrong role: 403 `FORBIDDEN`, `not allowed for your role`
- wrong login: 401 `UNAUTHENTICATED`, `bad username or password`
- the policy forbids a move (for example DRAFT to PRODUCTION): 409 `POLICY_VIOLATION`, the row does not change

`/actuator/info` and every other URL fall under "Anything else". Actuator endpoints that are not exposed (`env`, `metrics`, `beans`, `heapdump`) are 404 since Lab 6.

### Login and token

`POST /api/v1/auth/login` with `{"username","password"}` returns `accessToken`, `tokenType` (`Bearer`), `expiresIn` (`900`).
The token is HS256, issuer `ml-model-lifecycle`, lifetime 15 minutes, claims `iss`, `sub`, `iat`, `exp`, `roles` (role names without `ROLE_`).
Unknown user and wrong password give the same 401. Send the token as `Authorization: Bearer <token>`.

### Secret and users

- `app.jwt.secret` is at least 32 bytes. It is set in `application-dev.yaml` (classroom value) and `application-prod.yaml` (`${CSS_JWT_SECRET}`, no default). `application.yaml` has none, and `src/main/java` has no secret literal. A short secret fails at startup.
- Accounts live in the `app_user` table (BCrypt hashes, no `{noop}`). `src/main/resources/db/schema.sql` is applied at every start (`spring.sql.init.mode: always`); it only uses `IF NOT EXISTS`, so it is safe to run again, and an empty database (CI, a new container) gets its tables.
- The one admin comes from config, not from the API. `app.admin.username` / `app.admin.password` (`admin` / `admin-dev` on `dev`, `CSS_ADMIN_USER` / `CSS_ADMIN_PASSWORD` on `prod`, no default). At startup the account is created only if no admin exists yet; changing the config later does not add a second admin or change the password.

### Registration and the single admin

`POST /api/v1/auth/register` with `{"username","password"}` returns 201 `{"username","role":"USER"}`. No token is needed.
- The role is never read from the request. A `role` or `roles` field in the body is ignored, so nobody can register as `ADMIN`.
- Username: 3-32 letters, digits, `.`, `_`, `-`; compared without case. Password: 8-72 printable ASCII characters. Bad input is 400 `VALIDATION`.
- A taken username (including `admin`) is 409 `USERNAME_TAKEN`.
- The database enforces one admin: a unique partial index on `app_user(role) WHERE role = 'ADMIN'`.

| Role | Can do |
| --- | --- |
| `USER` | register, read and evaluate models; cannot promote (403) |
| `ADMIN` | everything a user can, plus promote to `PRODUCTION` |

### Locked action

`POST /api/v1/models/{id}/promote` with `{"accuracy": 0.91}`. The actor is `Authentication.getName()`; an `actor` or `role` field in the body is ignored.
The URL rule and `@PreAuthorize` on `ModelPromotionService` name the same role (`ADMIN`). A model must be `EVALUATED` with accuracy of at least 0.80 (and, since the freeze, pass the quality gate below).
`POST /api/v1/models/{id}/evaluate` moves a `DRAFT` model to `EVALUATED` (both roles), so the page can reach a promotable model.

### Auth page

Run `mvn spring-boot:run` (profile `dev`) and open `http://localhost:8080/`. The page is served from `src/main/resources/static/`
(`index.html`, `styles.css`, `app.js`, `img/`), has no external libraries, and keeps the token in a JavaScript variable only.
Open "Create account", register a user (you are signed in at once) and run Promote to see 403 and an unchanged status; log out, sign in as `admin` / `admin-dev` and promote to see `PRODUCTION`;
log out and any call is 401. Swagger UI: `/swagger-ui.html`.


## Lab 6: Integrations, Docker, CI

### Downstream

The product keeps its nouns: a model (`DRAFT`, `EVALUATED`, `PRODUCTION`, `REJECTED`), business key `ML-...`, roles `USER` and `ADMIN`.
One call to another system: when an `ADMIN` promotes a model to `PRODUCTION`, the service publishes it to the model registry.

- Call: `POST {app.downstream.base-url}/models/{id}/publish`, no body, sent once. The base URL and the timeout come from `app.downstream` (`DownstreamProperties`); `application-dev.yaml` says `timeout: 2s`, prod says `5s`.
- Port: `ModelRegistryPort` (in `domain`, no Spring). Adapter: `HttpModelRegistryClient` in `client`, built on `RestClient` from `DownstreamConfig.downstream(...)`. Connect timeout and read timeout are the same `Duration`.
- It is a **required call**, not a side effect. It runs before the status column is written, in the same transaction as the update.

**A timeout fails the action.** The model stays `EVALUATED`, the admin sees **503** `DOWNSTREAM`, and a retry from the portal is safe.

| | Required call (this product: publish before promote) |
| --- | --- |
| When | Before the status change |
| Timeout, connection refused, 429, 5xx | **503** `DOWNSTREAM`, `downstream unavailable`. Row unchanged (`EVALUATED`). |
| Other 4xx from the registry (400, 401, 404, 409) | **422** `DOWNSTREAM_REJECTED`, `downstream rejected the request`. Row unchanged. |
| What is logged | one INFO line with `correlationId=` and the domain error text (`downstream 503`) |
| Second time | the model is already `PRODUCTION`: the service returns it and does **not** call the registry again |

Rules behind the table:
- `DownstreamUnavailable` (timeout, connection refused, 429, 5xx) and `DownstreamRejected` (other 4xx) are `RuntimeException`s in `domain`. `domain` has no `org.springframework` and no `java.net.http` import.
- The POST is attempted once. There is no `for` loop and no retry. "No read to retry": this product has no read that calls the downstream, so nothing is retried.
- `springdoc` lists 503 and 422 on `POST /api/v1/models/{id}/promote`, the operation that performs the required call. `evaluate` does not call the registry.
- There is no side-effect column here. A handler that returned 200 for a failed publish would break the lab, so the model never becomes `PRODUCTION` unless the registry accepted it.

Tests that lock this:
- `HttpModelRegistryClientTest`: JDK `HttpServer` on `127.0.0.1` sleeps one second, the client gives up at 200 ms; a mock answers 503, 429 or 400 and the request count is 1.
- `ModelPromotionServiceTest`: unavailable and rejected registry leave the row `EVALUATED`; a second promote calls `publish` once; a retry after a timeout promotes.
- `ModelControllerTest`: 503 `DOWNSTREAM` and 422 `DOWNSTREAM_REJECTED` bodies.

### Correlation id and logs

`CorrelationFilter` runs at `HIGHEST_PRECEDENCE`, before Spring Security. It takes a clean `X-Correlation-Id` (1-64 characters of letters, digits, `.`, `_`, `-`) or makes one UUID, sets it on the response, and puts it in MDC.
The advice, the 401 handler and the 403 handler read the same id from MDC (`missing` if the filter did not run). The outbound POST sends the same header. The page uses ids like `mlops-...`.

`logging.pattern.level` is `%5p correlationId=%X{correlationId:-}`, so a line outside a request prints `correlationId=-`.
Log lines carry ids and statuses only: no model name, no password, no `Bearer` token.

The two signals this service ships are **logs** and **metrics**. Metrics are in-process: the `RestClient.Builder` is the one Spring Boot observes.
They are not public: `exposure.include` is `health,info`, and `GET /actuator/metrics`, `/actuator/env`, `/actuator/beans` and `/actuator/heapdump` are **404** (with or without a token). `/actuator/info` stays closed behind the security chain. `GET /actuator/health` is 200 without a token.

### Docker image

`Dockerfile` has a build stage (Maven, Temurin 21) and a run stage (`eclipse-temurin:21-jre-jammy`, one jar, user `app`, no Maven, no source, no password).
`.dockerignore` keeps `target`, `.git`, `.idea`, `.env` and `*.md` out of the build. `server.port` is `${PORT:8080}`.

PostgreSQL runs on the host with the classroom database. Inside the container `localhost` is the container, so the URL uses `host.docker.internal`.
The schema is applied by `db/schema.sql` at start (`IF NOT EXISTS`), so the host database needs only the `css` user.

```powershell
docker build -t ml-model-lifecycle:local .

docker run --rm -p 8080:8080 `
  -e SPRING_PROFILES_ACTIVE=prod `
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css `
  -e CSS_DB_USER=css `
  -e CSS_DB_PASSWORD=css `
  -e CSS_ADMIN_USER=admin `
  -e CSS_ADMIN_PASSWORD=<admin password> `
  -e CSS_JWT_SECRET=<32+ characters> `
  -e CSS_DOWNSTREAM_URL=http://host.docker.internal:9090 `
  ml-model-lifecycle:local
```

The prod profile has no defaults for these variables, so a missing `CSS_JWT_SECRET` stops the boot. The secret value is not in this file or in git.

Proof on the laptop (localhost only, no public URL):

```text
GET http://localhost:8080/actuator/health   -> 200 {"status":"UP"}
GET http://localhost:8080/actuator/env      -> 404
GET http://localhost:8080/actuator/heapdump -> 404
```

### CI

`.github/workflows/ci.yml` has two jobs.
- `verify` runs on every push and pull request against `postgres:16` with Temurin 21: `mvn -B -ntp verify`, then `docker build` of the image (nothing is pushed), so a broken Dockerfile fails the build like a broken test.
- `publish` is the CD step. It needs `verify` to be green and runs only for a push to `main`. It logs in to `ghcr.io` with the workflow's own `GITHUB_TOKEN` (`packages: write` on this job only, no secret to store), builds the image and pushes it twice: `ghcr.io/<owner>/ml-model-lifecycle:<commit sha>` and `:latest`. A green `main` therefore always leaves one runnable image, and the tag says which commit it is.

There is no server to deploy to, so "deploy" stops at the registry. Running it is a `docker pull` and the `docker run` above, with the prod variables from the environment.
The `dev` profile points at `localhost`, user `css`, password `css`; that password exists only on the runner.

Green run of `verify`: https://github.com/mukhamedzhankubantov/ml-model-lifecycle/actions/runs/46844195697

### Freeze

`CHANGELOG.md` lists Rating 2. From now until the defense only bug fixes, the README, the diagram and the CHANGELOG change. No new endpoint, table, role or service.

The frozen state is commit `dc1b972`, the merge of pull request #5 (`lab6-integrations-docker-ci`). Pull request #6 came after the freeze, on purpose: it added the product pages, the quality gate, paging and the demo data, and the section "After the freeze" below lists every change. To show exactly what was frozen, check out `dc1b972`.


## After the freeze: product pages

Added after the freeze above, on purpose, so it is listed here and in the CHANGELOG. One lab rule is stricter now: promote can also be refused for F1 or latency (the quality gate below). The page has tabs, not separate files, because the token lives only in memory.

| Tab | Who | Backed by |
| --- | --- | --- |
| Models: pages of 10 to 100, search, status filter, sort, "Only mine", Export CSV, register, edit or delete a draft, details with history | USER, ADMIN | `GET/POST /api/v1/models`, `GET /api/v1/models/stats`, `PUT/DELETE /api/v1/models/{id}`, `GET /api/v1/models/{id}/events` |
| Review queue: promote or reject evaluated models, each card shows which rule it fails | ADMIN | `POST .../promote`, `POST .../reject` |
| Catalog: 432 public Hugging Face models, filters, compare up to 3, "Register in my registry" | USER, ADMIN | `GET /api/v1/catalog` |
| Overview, Activity: counts, last 14 days, one feed of every step | USER, ADMIN | `GET /api/v1/overview`, `GET /api/v1/activity?limit=` |
| Accounts: every account with its model and step counts | ADMIN (others get 403) | `GET /api/v1/users` |

- **Paging**: `GET /api/v1/models?page=0&size=25&status=&q=&owner=&sort=` answers one page as a JSON array and says how many models match in the `X-Total-Count` header. `size` is 1 to 500 (default 500, so a caller that sends no parameters gets what it got before, at most 500 models); `page` starts at 0 and a page past the end is an empty array, not an error; `status` is one of the four statuses; `q` searches name, key, owner, algorithm, framework and description, and `%`, `_` and `\` in it are plain characters; `owner` is one account (case does not matter); `sort` is `NEWEST` (default), `UPDATED`, `WAITING` (the model that has waited longest first), `NAME` or `ACCURACY`, and ties are broken by the row id so no model is skipped or shown twice between pages. A `page` below 0 is read as 0 and a `size` outside 1 to 500 is cut to it; a `page`, `size`, `status` or `sort` that is not valid at all (not a number, not one of the values) is 400. `GET /api/v1/models/stats[?owner=]` returns the counts per status for the whole registry (or one account), which the cards above the list use. The page asks for one page at a time and for a newer answer only: when the answers come back in another order, the older one is dropped.
- **Overview**: `GET /api/v1/overview?offsetMinutes=300` is counted by the server (status counts, average accuracy of the models in production, top frameworks and algorithms, best F1, production by accuracy, steps per day for the last 15 days). `offsetMinutes` is how far the viewer's clock is ahead of UTC, so a day ends at the viewer's midnight; it is cut to 14 hours either way.
- **Demo data (dev only)**: `src/main/resources/db/demo.sql` adds 260 invented models with 610 steps from 9 invented owners (dev profile only; the prod profile loads the catalog and nothing else). It is made by `python scripts/generate_demo.py` (same seed, same file), can be loaded twice without duplicates, makes no account, and every model "in production" meets the rules above. Delete the rows with `DELETE FROM ml_model WHERE business_key LIKE 'DEMO-%'` (their history goes with them).
- **Reject**: `POST /api/v1/models/{id}/reject` with `{"reason": "..."}` (ADMIN, reason required, at most 500 characters). Only an `EVALUATED` model can be rejected; the model keeps the reason and the history records it. A rejected model is final: register a new version.
- **Edit and delete a draft**: `PUT /api/v1/models/{id}` replaces name, version, description, algorithm, framework and the four measured values (a field left out is cleared; the business key never changes) and answers 200 with the model; `DELETE /api/v1/models/{id}` answers 204 and takes the history with it. Both are for the owner or the admin (anyone else gets 403 `FORBIDDEN`) and only while the model is a `DRAFT` (otherwise 409 `POLICY_VIOLATION`), because what was decided about an evaluated, promoted or rejected model has to stay. An edit adds no step to the history. The page asks twice before it deletes.
- **Production rules** (`GET /api/v1/policy` returns them): accuracy at least `app.policy.min-accuracy` (default 0.80); if F1 was measured, at least `app.policy.min-f1` (0.70); if latency was measured, at most `app.policy.max-latency-ms` (500). A value that was never measured is not held against the model. The gate runs before the registry is called, so a refused model publishes nothing and keeps its status. A refusal is 409 `POLICY_VIOLATION`.
- **Metrics**: precision, recall, F1 (0 to 1) and latency in ms are optional on register and on evaluate; the database also checks the ranges.
- **Catalog data**: `src/main/resources/db/catalog.sql` is a snapshot of public model metadata, loaded at startup, so the page works offline. Refresh it with `python scripts/fetch_catalog.py` (no key, no packages). Every model keeps its own license.
- **CSV export** writes every model the filters match, not only the page on screen (it asks for pages of 500, up to 10,000 models). A cell that starts with `=`, `+`, `-` or `@` gets a leading apostrophe, so a model name cannot run as a spreadsheet formula.
- **Tests and the dev database**: the integration tests drop and recreate `ml_model` and `model_event` in the dev database, so run them against a database you can lose.

## Architecture notes

### Monolith, microservices, and what could become a service

This product is one program with one database and one deploy: a **modular monolith**. The modules are packages, and the rule between them is one direction only: `handler` calls `service`, `service` calls `domain` and `persistence`, `domain` imports nothing from Spring. `client` is the only code that talks to another system, and it does so through `ModelRegistryPort`, which lives in `domain`.

Why it is not microservices today: one team, one table set, and `promote` has to change a status, write a history row and publish in one step. Split in two, that step would need a second database, a message and a way to undo; nothing here pays for that yet.

What could become a service later, and why it is cheap to cut:
- **The model registry client.** It is already a port with one adapter and one timeout; it is the one place the product already calls out.
- **Catalog.** Read-only snapshot of public models (`catalog_model`), no write path, no link to a model's life cycle.
- **Activity and Overview.** They only read `ml_model` and `model_event`; a separate reporting service could read a copy.
- **Accounts and login.** Login and the token live in `security`, the accounts in the `app_user` table; an identity service could issue the same JWT.

What should stay together: the registry of models, their metrics, their history and the status rules, because one decision touches all of them.

### API versioning and compatibility

Every path starts with `/api/v1`, and the OpenAPI document says `v1`. Inside `v1` a change may add things and may not take them away: new optional request fields, new response fields, new endpoints. A client written for the first release still works, for example `GET /api/v1/models` without parameters still returns the models as an array (at most 500), and the paging parameters and the `X-Total-Count` header are extras. A change that removes a field, renames one, or makes an optional field required would be `/api/v2`.

### Logs, metrics, traces

- **Logs**: one line format with `correlationId=` on every line, ids and statuses only.
- **Metrics**: the `RestClient.Builder` is the one Spring Boot observes, so the outbound call is timed in process. The endpoint is not public (`/actuator/metrics` is 404), so nobody reads them from outside.
- **Traces**: not shipped. With one service, the correlation id plays that part: the same id is on the response, in the log lines of the request and in the header of the call to the registry. A trace backend becomes useful when there is a second service that logs the same id; then Micrometer Tracing with OpenTelemetry would replace the hand-made header.

### One production failure: the registry does not answer on promote

- **What the admin sees**: Promote answers **503** `DOWNSTREAM`, `downstream unavailable`, with a `correlationId`. The model is still `EVALUATED`.
- **What the log shows**: `downstream unavailable: downstream timeout or unreachable` with the same `correlationId=` (a 5xx or 429 reads `downstream 503`). The same id went to the registry in `X-Correlation-Id`, so its own log can be searched with it.
- **Why nothing is half done**: the publish happens before the status is written, inside one transaction. If the call fails, the exception leaves the transaction, so there is no `PRODUCTION` row and no `PROMOTED` history step.
- **What to do**: nothing special. Promote again when the registry is back; a model that is already `PRODUCTION` is returned as it is and the registry is not called a second time. The call is never retried by the service, so an outage cannot turn into a burst of requests.
- **Locked by tests**: `HttpModelRegistryClientTest`, `ModelPromotionServiceTest` (row stays `EVALUATED`, a retry after a timeout promotes) and `ModelControllerTest` (503 body).

### One trade-off: publish first, write second

`promote` calls the registry first and writes `PRODUCTION` second, both inside `@Transactional` in `ModelPromotionService`.

- **What it buys**: consistency in the direction that matters. A model is never `PRODUCTION` here unless the registry accepted it, and a failed quality gate publishes nothing because the gate runs before the call.
- **What it costs, availability**: while the registry is down nobody can promote anything. The product chose to refuse rather than to promise something it cannot keep.
- **What it costs, a small gap**: an HTTP call cannot be rolled back with a database transaction. If the registry accepts and the status update then fails (for example the row changed in between, which the service reports as 409 `POLICY_VIOLATION`), the registry has the model and this database still says `EVALUATED`. Promoting again repeats the publish, so the registry has to accept a repeat for the same id.
- **The other design**: write `PRODUCTION` first and publish afterwards from an outbox that is retried. That keeps promote available when the registry is down, but the screen would say `PRODUCTION` while the registry does not have the model yet. For this product that is the worse lie.
