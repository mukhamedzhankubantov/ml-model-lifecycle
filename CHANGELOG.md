## Rating 2
- REST: POST, GET, 201, 400, 404, 409
- Security: login, two roles, 401, 403
- Frontend: your page on the server, in this process or its own project
- Config: dev and prod, health and info
- Integration: timeout, correlation id, one log line
- Delivery: Dockerfile, CI verify, CD to the server, public health 200
- Frozen: bug fixes only until the defense

## Final exam alignment
- Build: Spring Boot 3.4 (was 4.1); two Maven modules, `domain` (plain Java, no Spring) and `app`; `Application` lives in `config`
- Domain: `ModelId` and `ModelKey` are records; `ModelStatus` is a sealed interface (DRAFT, EVALUATED, PRODUCTION); `ModelPolicy.move(from, to, accuracy)` returns the new status or throws `IllegalStateException`; two rules, `StatusTableRule` and `AccuracyStopRule`, chained by a `@Bean` in `config`
- Database: JPA entity `ModelEntity` with `ddl-auto: validate`; Flyway `V1__create_ml_model.sql` replaces `schema.sql`; one table, `ml_model` (UUID, unique business key, CHECK on status and accuracy)
- Security: roles `SCIENTIST` (junior) and `LEAD` (senior); two users per profile, BCrypt, no user table, no registration endpoint
- REST: only create, read, evaluate and the locked promote; removed list, PUT, DELETE, reject, stats, events, catalog, overview, activity, users and policy endpoints, the demo data and the quality gate
- Page: one small page: two roles and the dev users before login, token in a variable, `/api/me`, `expiresIn`, `code` + `message` + `correlationId` on errors, logout then 401
- Tests: no `DROP TABLE` (rows are `DELETE`d); rollback, duplicate, `@WebMvcTest` with the real filter chain, JWT decode, Flyway/CHECK, actuator, springdoc
- Delivery: Dockerfile and `.dockerignore` for the two modules; CI `deploy` job posts to a deploy hook secret instead of pushing an image to a registry; `scripts/mock_registry.py` for the laptop
- Config: `APP_DOWNSTREAM_BASEURL`, `CSS_SCIENTIST_PASSWORD` and `CSS_LEAD_PASSWORD` on `prod`; `server.error.*` hides stack traces
