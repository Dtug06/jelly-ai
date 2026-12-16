# Accepted synthetic coverage and residuals

Approved behavior-to-test mapping: [current supplement traceability](../distinct-owner-concurrency/TRACEABILITY.md) and [full S1-01 behavior map](../../TRACEABILITY.md). These source mappings remain unchanged. Current actual execution, not inherited PASS, is bound by this run's SOURCE_MANIFEST.json and FINAL_VERIFICATION.json.

- Functional scope: explicit idempotent single-owner provisioning, complete account/settings/timeline defaults, read-only empty history, principal identity, frontend login/reload/logout.
- Security/data integrity: BCrypt handling; auth/envelope/error precedence; session rotation/logout/expiration/restart; CSRF/throttle; PostgreSQL constraints/atomic rollback; same-owner and distinct-owner barrier concurrency; expected rejection/unchanged graph; missing-state denial; actual DB outage/recovery; safe fallback.
- AT-05 PARTIAL: initialization/concurrency verified, not all future turn order/grouping scenarios.
- AT-06 PARTIAL: principal-derived isolation and own timeline existence, not owner-addressed foreign resource lookup (route absent).
- AT-22 PARTIAL: synthetic credential/token/log/bundle checks, not provider privacy or all future surfaces.
- Owner acceptance applies only to that synthetic S1-01 subset. No live provider/personal data, populated history, production deployment, release or S1-02 acceptance. Offline reliability19 are SIMULATED PASS.
