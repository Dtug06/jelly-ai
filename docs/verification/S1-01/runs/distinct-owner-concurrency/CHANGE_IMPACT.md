# Distinct-owner defensive acceptance increment

Authority/scope: test-only addition under existing D12/D13; no contract, architecture, production behavior or migration change. Orchestration relayed owner authorization and independent readiness review at c9b6e75. No new decision approval inferred.

Clean reviewed branch feat/s1-01-private-auth-timeline-reviewed / HEAD c9b6e75a606df4a7f4a4a0cdcd8a16209719a25f was checked before edits. Ignored backend/target/distinct-owner-review/BEFORE.json records all tracked raw hashes and timestamp; original dirty feature checkout is not used or changed.

Only backend/src/test/s1-01-smoke.mjs changes: reuse existing inspected disposable synthetic PostgreSQL fixture and cooperative pg_locks barrier for two distinct normalized candidate owners. Require exits0/1, expected CLI diagnostic after both reached provisioning lock, no logged infrastructure/startup/SQL failure, winner complete graph/defaults, no loser row, winner healthy replay and repeated loser denial preserving graph. Clear only this disposable fixture before retaining original same-owner, rollback and sequential rejection cases. No custom fixture orchestration.

References: BR-01 one-owner atomic provisioning, BR-02 owner scoping, BR-18 safe credentials; CT-01/09; partial AT-05/06/22. Accounts/settings and Conversation/timeline ownership, application transaction and advisory lock unchanged.

Dependencies: actual Docker/PostgreSQL17.7 isolated tmpfs, Java21, Node22, existing Maven/npm caches and Edge/Vite for full slice regression. No real credentials, personal data, live providers, dev DB/volume, S1-02 or publication. Blocking product ambiguity: none; an unexpected production defect must return to orchestration rather than broaden implementation.
