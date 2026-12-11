## Rating 2
- REST: POST, GET, 201, 400, 404, 409
- Security: login, register, two roles (USER, ADMIN), 401, 403, locked promote
- Config: dev and prod, health and info
- Integration: timeout, correlation id, one log line
- Delivery: Dockerfile, Actions verify, local health 200
- Frozen: bug fixes only until the defense


## After the freeze: model details and a real dashboard
- DB: model description, algorithm, framework, version, owner, accuracy, updated_at; model_event history table
- REST: GET /api/v1/models (list), GET /api/v1/models/{id}/events (history); POST accepts the new optional fields
- Page: dashboard with counts, search and status filter, register form, model card with history; removed the marketing sections, demo account, raw activity log
- Metrics: precision, recall, F1, latency stored per model (given at register or at evaluate)
- Reject: POST /api/v1/models/{id}/reject (ADMIN, reason required); REJECTED only from EVALUATED and final; history keeps the reason
- Page: Review queue tab for the admin, Rejected counter and filter, "Register a new version" from a rejected model
- Fix: only a unique-key clash is reported as DUPLICATE (a failed check is no longer called a duplicate)
- Catalog: catalog_model table with 432 public Hugging Face models (db/catalog.sql, loaded at startup, works offline); GET /api/v1/catalog; refresh the snapshot with scripts/fetch_catalog.py
- Page: Catalog tab with search, task/library/license filters, sort, details, compare up to 3, and "Register in my registry" with the form prefilled
- Overview: GET /api/v1/activity plus an Overview tab (KPIs, status bar, last 14 days, frameworks, algorithms, F1 and production lists)
- Page: Activity tab, one feed of every register, evaluate, promote and reject step with a step filter
- Page: filters and the compare bar fit a 390px screen
- Policy: promote is also refused for a measured F1 below app.policy.min-f1 (0.70) or latency above app.policy.max-latency-ms (500); QualityGate runs before the registry call; thresholds come from app.policy.* and GET /api/v1/policy
- Accounts: GET /api/v1/users (ADMIN only, no password hashes) and an Accounts tab with model and step counts per account
- Page: Only mine filter and Export CSV on the Models tab; review cards show which rule a model fails before the admin clicks Promote
- Drafts: PUT /api/v1/models/{id} edits and DELETE /api/v1/models/{id} removes a DRAFT (owner or admin; 403 for others, 409 once evaluated); Edit details and Delete draft in the model window, delete asks twice
- Paging: GET /api/v1/models takes page, size (1 to 500, default 500), status, q, owner and sort (NEWEST, UPDATED, WAITING, NAME, ACCURACY) and sends the number of matches in X-Total-Count; GET /api/v1/models/stats counts per status; the list is no longer cut at 500
- Overview: GET /api/v1/overview is counted by the server (the page no longer needs the whole registry); the Models tab has a pager (10 to 100 per page), a sort select, a debounced server-side search, and the review queue and Export CSV page through the server
- Demo data: db/demo.sql (dev profile only), 260 invented models with their steps, made by scripts/generate_demo.py; catalog snapshot grown to 432 models (24 per task)
- Index: ml_model(status)


## Midterm 2: documents and delivery
- README: architecture notes (modular monolith and what could become a service, API versioning, logs/metrics/traces, one production failure, one trade-off); the freeze section names the frozen commit
- CI: verify also builds the Docker image; new publish job (needs verify, main only) pushes the image to ghcr.io with the workflow token
