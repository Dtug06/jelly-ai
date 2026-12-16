# Current S1-01 acceptance traceability

Purpose: map approved synthetic slice to executable assertions. Authority: coverage record only. Actual execution is bound by FINAL_VERIFICATION.json to SOURCE_MANIFEST.json; a selector alone is not PASS. The detailed historical [behavior table](../S1-01_IMPLEMENTATION.md#behavior-classification-and-traceability) remains unchanged and is not current execution evidence.

| Rule/contract and behavior | Current executable assertion | Coverage boundary |
|---|---|---|
| BR-01 atomic owner/settings/timeline | s1-01-smoke.mjs forced timeline failure, all three tables zero; successful retry | Actual PostgreSQL rollback |
| BR-01 concurrent initialization | concurrentProvision lock barrier, two waiters, both exit 0, one durable owner/settings/timeline | Partial AT-05; no future turn ordering/grouping |
| Idempotent provision and DB constraints | Same owner preserves credential; other owner denied; unique/FK/version/next_seq failures | Synthetic CLI and actual PostgreSQL |
| BR-02, CT-01 identity isolation | Two synthetic principals resolve own displayName; owner missing timeline cannot borrow another | Partial AT-06; no owner-addressed foreign resource lookup route exists |
| BR-18 credentials | BCrypt persisted; bounded inputs; no credential/hash/captured token in child logs; bundle secret scan | Partial AT-22; not provider privacy or all future surfaces |
| CT-09 auth/envelope | SecurityConfigurationTest, ApiErrorsTest and HTTP hasError exact keys/no-store/requestId | 400/401/403/429/500/503 and handler precedence |
| Session/CSRF | HTTP session rotation, old cookie denial, refreshed token, logout replay, inactivity expiry, backend restart | Actual client/backend sessions; deployment TLS proxy not exercised |
| Login throttling | LoginThrottleTest clock, concurrent/capacity/keys; HTTP fifth 401 then 429/Retry-After | Process-local defaults; no distributed throttle |
| Read-only timeline/history | Exact empty page; bounds/cursor denial; durable before/after unchanged | Empty page only, no pagination or chat turns |
| Missing settings/timeline | OwnerApiTest and HTTP/CLI safe OWNER_STATE_INVALID, no repair | Consistency failure, not transient retry |
| F1 fixture safety | fixture-safety.test.mjs plus actual inspect/version/mapping/tmpfs/identity/empty preflight | Refuses unsafe database before destructive SQL |
| F2 database classification | ApiErrorsTest; rename relation 500 false; pause DB 503 true; recovery 200 | Actual outage/recovery on disposable fixture |
| F3 fallback | ApiErrorsTest unexpected RuntimeException via MockMvc; generic500/no-store/requestId; sanitized correlated log | Specific handlers retain precedence; no exception internals returned |
| Frontend | s1-01-browser.mjs actual Edge/Vite/backend login failure, login, empty page, reload, logout, anonymous reload | Browser smoke, not exhaustive component/accessibility suite |
| Restart durability | Old session401, account/hash/settings/timeline preserved, original credential works | DB stays running while backend restarts |
| HTTPS/local boundary | DeploymentSecurityTest plus local filter tests | Actual deployment/reverse-proxy TLS NOT RUN |

Functional acceptance and security/data-integrity acceptance of the approved synthetic slice are supported only when the current run status is PASS. Full AT-05/06/22 remain PARTIAL regardless of test count. Real personal data BLOCKED; live provider and S1-02 NOT RUN by scope.
