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
The URL rule and `@PreAuthorize` on `ModelPromotionService` name the same role (`ADMIN`). A model must be `EVALUATED` with accuracy of at least 0.80.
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

`.github/workflows/ci.yml` runs `mvn -B -ntp verify` on every push and pull request against `postgres:16` with Temurin 21. It has no deploy job.
The `dev` profile points at `localhost`, user `css`, password `css`; that password exists only on the runner.

Green run of `verify`: https://github.com/mukhamedzhankubantov/ml-model-lifecycle/actions/runs/46844195697

### Freeze

`CHANGELOG.md` lists Rating 2. From now until the defense only bug fixes, the README, the diagram and the CHANGELOG change. No new endpoint, table, role or service.
