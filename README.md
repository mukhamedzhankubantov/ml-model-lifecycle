# ML Model Lifecycle

## Product

We build ML Model Lifecycle. People track a model.

A team registers machine-learning models, measures them, and only a lead may send a model to production. One program, one PostgreSQL database, one page served by the same process.

## Core item

A **model**: a surrogate UUID, a business key (`ML-17`, unique), a name, a status and the measured accuracy. It lives in the table `ml_model`.

Statuses: `DRAFT` (just registered), `EVALUATED` (accuracy measured), `PRODUCTION` (serving). The type is a sealed interface in `domain`, not a string.

## Status table

| From | To | Accuracy | Result |
| --- | --- | --- | --- |
| DRAFT | EVALUATED | 0.90 | allowed |
| EVALUATED | PRODUCTION | 0.90 | allowed |
| DRAFT | PRODUCTION | 0.90 | forbidden: `IllegalStateException` |
| EVALUATED | PRODUCTION | 0.50 | forbidden: `IllegalStateException` |

`ModelPolicy.move(from, to, accuracy)` returns the new status when the row is allowed and throws when it is forbidden. The same four rows are the `@CsvSource` of `ModelPolicyTest`. Every other move (for example PRODUCTION back to DRAFT) is forbidden too.

## Forbidden — why

- **DRAFT to PRODUCTION**: a draft has no measured accuracy. Sending it to production would put an unchecked model in front of users, so it must be evaluated first.
- **EVALUATED to PRODUCTION at 0.50**: the model was measured and it is not good enough. The threshold is 0.80 (`app.policy.min-accuracy`); below it a wrong prediction costs more than the model earns. The stop-factor is `AccuracyStopRule`, the table is `StatusTableRule`.

## Rules table (roles)

Two roles. The locked action is **promote**: EVALUATED to PRODUCTION.

| Action | Scientist (junior) | Lead (senior) | No token |
| --- | --- | --- | --- |
| `POST /api/v1/auth/login` | yes | yes | open |
| `POST /api/v1/models` create, `GET /api/v1/models/{id}` read | yes | yes | 401 |
| `POST /api/v1/models/{id}/evaluate` (DRAFT to EVALUATED) | yes | yes | 401 |
| **Locked:** `POST /api/v1/models/{id}/promote` | **403** | yes | 401 |
| `GET /api/me` | yes | yes | 401 |
| `/`, `/actuator/health`, `/swagger-ui.html`, `/v3/api-docs` | open | open | open |
| Anything else | 403 | 403 | 401 |

Failure bodies are always `code`, `message`, `correlationId`:

| Case | Status | `code` | `message` |
| --- | --- | --- | --- |
| Unknown user or wrong password (one answer) | 401 | `UNAUTHENTICATED` | `bad username or password` |
| No token, bad or expired token | 401 | `UNAUTHENTICATED` | `valid token required` |
| Scientist on promote (the row stays, the service is never called) | 403 | `FORBIDDEN` | `not allowed for your role` |
| Blank or too long field (the message names the field) | 400 | `VALIDATION` | `name: must not be blank` |
| No such model | 404 | `NOT_FOUND` | |
| Second create of the same business key (the first row stays) | 409 | `DUPLICATE` | |
| The policy forbids the move | 409 | `POLICY_VIOLATION` | |
| Registry timed out, 429 or 5xx | 503 | `DOWNSTREAM` | `downstream unavailable` |
| Registry answered another 4xx | 422 | `DOWNSTREAM_REJECTED` | `downstream rejected the request` |
| A bug nobody mapped | 500 | `INTERNAL` | `unexpected error` |

No stack trace, no exception class name, no binding dump (`server.error.include-stacktrace: never`).

## Architecture

One **modular monolith**: one program, one database, one deploy.

```
 browser page (static/, served at /)
        |
 handler  ->  service  ->  domain   <-  client  (RestClient)  ->  model registry (external)
 (REST)       (@Transactional)  (pure Java)     |
                  |                              '-- implements ModelRegistryPort
              persistence (JPA entity)  ->  PostgreSQL (Flyway V1)
```

- **Maven modules:** `domain` (plain Java 21: `ModelId` record, sealed `ModelStatus`, `ModelPolicy`, `ModelRule`, `StatusTableRule`, `AccuracyStopRule`, `ModelRegistryPort`, the exceptions; it compiles without `spring-web` and has no Spring import) and `app` (Spring Boot 3.4: `config`, `dto`, `handler`, `service`, `persistence`, `security`, `client`, the page). Arrows point inward: everything depends on `domain`, `domain` depends on nothing.
- **Rules:** the chain `ModelRule.allOf(new StatusTableRule(), new AccuracyStopRule(...))` is a `@Bean` in `config`. The services inject the `ModelRule`; there is no `@Service` or `@Component` on a rule or on `ModelPolicy`.
- **External systems:** PostgreSQL, and the model registry that gets `publish` when a model is promoted.
- **Could become a service later:** the registry client. It is already one port, one adapter and one timeout. Everything else shares one table and one transaction, so it stays together; no second service is built for the defense.

## REST

| Call | Success | Failures |
| --- | --- | --- |
| `POST /api/v1/models` `{"businessKey","name"}` | **201** + `Location` | 400, 401, 409 |
| `GET /api/v1/models/{id}` (the UUID, not the business key) | **200** | 400, 401, 404 |
| `POST /api/v1/models/{id}/evaluate` `{"accuracy":0.91}` | 200 | 400, 401, 404, 409 |
| `POST /api/v1/models/{id}/promote` (locked, lead only; the actor is `Authentication.getName()`) | 200 | 401, **403**, 404, 409, 422, 503 |

There is no `PUT`, `PATCH`, `DELETE` or list endpoint. The response is the record `ModelResponse`, never the JPA entity. Swagger UI is `/swagger-ui.html` and lists the statuses above (`OpenApiTest` checks them).

## Security

- `spring-boot-starter-security` and `spring-boot-starter-oauth2-resource-server` only. No form login, no HTTP Basic, no `oauth2-client`. The chain is stateless; there is no CORS configuration, because the page is served by the same process.
- Filter chain order: promote needs `hasRole(LEAD)`, then `/api/v1/**` for both roles, then `anyRequest().denyAll()`. `@PreAuthorize` on `ModelPromotionService.promote` names the same role.
- Two users, no user table, no Flyway script for accounts. BCrypt through `PasswordEncoder`, no `{noop}`. `@Profile("dev")` users come from `application-dev.yaml`; `@Profile("prod")` users take their passwords from the environment.
- `POST /api/v1/auth/login` returns `accessToken`, `tokenType` `Bearer`, `expiresIn` `900`. The token is HS256, issuer `ml-model-lifecycle`, 15 minutes, claims `iss`, `sub`, `iat`, `exp`, `roles` (no `ROLE_` prefix; no password, no personal data).
- The JWT secret is at least 32 characters, in yaml. `prod` reads `CSS_JWT_SECRET`; a missing or short one stops the boot. No secret literal is in `src/main/java`.

## Downstream

The call: when a lead promotes a model, the service publishes it to the model registry: `POST {app.downstream.base-url}/models/{id}/publish`, no body, sent **once**.

It is a **required call**, not a side effect. It runs **before** the status column is written, inside the same transaction.

| | Required call (publish before promote) |
| --- | --- |
| Timeout, connection refused, 429, 5xx | **503** `DOWNSTREAM`. The row stays `EVALUATED`. |
| Any other 4xx | **422** `DOWNSTREAM_REJECTED`. The row stays `EVALUATED`. |
| Asked again later | A retry from the page is safe. A model that is already `PRODUCTION` is returned as it is and the registry is **not** called again. |
| Logged | one line with `correlationId=` and the reason |

- Port `ModelRegistryPort` is in `domain`. The adapter `HttpModelRegistryClient` uses `RestClient` built from `DownstreamProperties`; connect and read timeout are the same `Duration`. `DownstreamUnavailable` and `DownstreamRejected` are `RuntimeException`s in `domain`. There is no retry loop.
- `CorrelationFilter` runs at `HIGHEST_PRECEDENCE`, before Spring Security. It keeps a clean `X-Correlation-Id` or makes one UUID, echoes it and stores it in MDC. The error advice and the 401 and 403 handlers read that id; the outbound POST sends it. The log pattern is `%5p correlationId=%X{correlationId:-}`; lines carry ids and statuses, never a password or a bearer token.
- Locked by tests: `HttpModelRegistryClientTest` (a JDK `HttpServer` on `127.0.0.1` that sleeps one second, client timeout 200 ms, no Spring context; a 503 mock is called once), `ModelPromotionServiceTest` (row stays `EVALUATED`, one call, registry mocked), `PromoteEndToEndTest` (503 body, row unchanged).

## Config and Actuator

| Name | Where | Dev | Prod |
| --- | --- | --- | --- |
| Datasource | yaml, `spring.datasource` | `jdbc:postgresql://localhost:5432/css`, user `css` / `css` | `CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD` |
| `app.downstream` (`base-url`, `timeout`) | `@ConfigurationProperties` | `http://localhost:9090`, `2s` | `APP_DOWNSTREAM_BASEURL`, `5s` |
| `app.jwt.secret` | `@ConfigurationProperties` | a dev-only value in yaml | `CSS_JWT_SECRET` |
| Users | `@ConfigurationProperties` | `scientist` / `scientist-dev`, `lead` / `lead-dev` (dev only) | `CSS_SCIENTIST_PASSWORD`, `CSS_LEAD_PASSWORD` |
| Profile | | `dev` (default) | `SPRING_PROFILES_ACTIVE=prod` |
| Port | `server.port` | `${PORT:8080}` | the host sets `PORT` |

Java has no JDBC URL and no `http://` literal. Only `health` and `info` are exposed: `GET /actuator/health` is 200 `UP`; `env`, `beans`, `heapdump`, `shutdown` and `metrics` are 404.

## Database

Flyway `V1__create_ml_model.sql` (`app/src/main/resources/db/migration/`) is the `CREATE TABLE`: UUID primary key, `UNIQUE` business key, a `CHECK` that lists the three statuses and one for the accuracy range. The `@Entity` `ModelEntity` (in `persistence`) maps it; `spring.jpa.hibernate.ddl-auto` is `validate`. A change after `V1` has run is `V2`, never an edit of `V1`. The database is PostgreSQL, never H2. The service is `@Transactional`, persists through JPA and returns domain types.

Tests `DELETE` rows and never `DROP` the table. A clean database boots and gets the table from Flyway.

**Older local database:** earlier versions of this project created their tables from `schema.sql`. Flyway will not start on a schema that already has tables, so on your own laptop reset the classroom database once (its data is disposable):

```sql
DROP SCHEMA public CASCADE;
CREATE SCHEMA public;
```

## Run it on the laptop

Needs JDK 21 and PostgreSQL on `localhost:5432` with the classroom user `css` / `css` and database `css`.

```powershell
python scripts/mock_registry.py            # the stand-in registry on :9090 (204); optional: 503, or a delay
./mvnw -q verify                           # tests, with a real database
./mvnw -q -pl app -am spring-boot:run      # http://localhost:8080/
```

Open `http://localhost:8080/`. The page shows the two roles and the two dev users (labeled dev-only). Sign in as `scientist`, create a model, evaluate it, press the locked action: **403**, the row stays. Log out: the next call is **401**. Sign in as `lead`, promote: the status becomes `PRODUCTION`.

## Frontend

HTML, CSS and one script in `app/src/main/resources/static/`, served by the same Spring Boot process at `/`. Before login it shows the product name, the two roles and the two dev usernames. The token stays in a JavaScript variable (not in the URL, not in browser storage, not in the page). The page shows the username and role from `GET /api/me` and `expiresIn` (15 minutes), sends `X-Correlation-Id` on every call, and shows `code`, `message` and `correlationId` on 400, 401 and 403.

## Docker

`Dockerfile` and `.dockerignore` are at the root. A Maven build stage and a `eclipse-temurin:21-jre` run stage with one jar, user `app`, no secret. `server.port` is `${PORT:8080}`.

Inside the container `localhost` is the container, not your laptop and not the database, so a local run uses `host.docker.internal`:

```powershell
docker build -t ml-model-lifecycle:local .

docker run --rm -p 8080:8080 `
  -e SPRING_PROFILES_ACTIVE=prod `
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css `
  -e CSS_DB_USER=css -e CSS_DB_PASSWORD=css `
  -e CSS_JWT_SECRET=<32 or more characters> `
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 `
  -e CSS_SCIENTIST_PASSWORD=<password> -e CSS_LEAD_PASSWORD=<password> `
  ml-model-lifecycle:local
```

Check on that container before the host gets the repository: `GET http://localhost:8080/actuator/health` is **200** `UP`, `GET /actuator/env` and `/actuator/heapdump` are **404**.

## CI and CD

`.github/workflows/ci.yml`:

- **`verify`** runs on every push and every pull request, with Postgres 16 and Temurin 21: `mvn -B -ntp verify` (no `-DskipTests`), then `docker build`. A pull request stops here.
- **`deploy`** is the CD job. It `needs: verify` and runs only for a push to `main`, so a red `main` never deploys and a pull request never deploys. It posts to the host's deploy hook, which is the GitHub secret `RENDER_DEPLOY_HOOK` (not in the file, not printed). Auto-deploy on the host is **off**, so this job is the only deploy.

## Server (Render)

One Docker web service and one PostgreSQL database on Render. The host builds the `Dockerfile`; the profile is `prod`. The dashboard holds the values; git holds only the names:

`SPRING_PROFILES_ACTIVE`, `CSS_DB_URL` (a `jdbc:postgresql://<internal host>:5432/<database>` URL, no password in it), `CSS_DB_USER`, `CSS_DB_PASSWORD` (not `css`), `CSS_JWT_SECRET`, `APP_DOWNSTREAM_BASEURL`, `CSS_SCIENTIST_PASSWORD`, `CSS_LEAD_PASSWORD`.

Set up once, by hand:
1. Create the PostgreSQL database; copy its **internal** host, database name, user and password into `CSS_DB_*`.
2. Create the web service from this repository (runtime Docker), turn **Auto-Deploy off**, set the variables above.
3. Copy the service's deploy hook URL into the GitHub secret `RENDER_DEPLOY_HOOK` (Settings, Secrets and variables, Actions).
4. Push to `main`; the `deploy` job asks Render to build. Flyway creates `ml_model` on the empty database at the first start.

`APP_DOWNSTREAM_BASEURL` must be an address that answers `POST /models/{id}/publish` with a 2xx, otherwise every promote on the server is 503. A public echo service such as `https://httpbin.org/anything` accepts any path and works as a stand-in.

| What | Value |
| --- | --- |
| Public URL (page and API, same process) | TODO: fill after the Render service exists |
| Database created on | TODO: date |

At the defense (on the server, not localhost): wake the service, `GET /actuator/health` is 200 `UP`, `env` and `heapdump` are 404, open the public URL, sign in, the scientist gets 403 on promote, the lead changes the status, log out and the next call is 401.

## Freeze

`CHANGELOG.md` lists Rating 2. After the public health check is 200, only these change: a failing test, a boot error from a missing environment variable, this README, the diagram and `CHANGELOG.md`. No new endpoint, table or third role.
