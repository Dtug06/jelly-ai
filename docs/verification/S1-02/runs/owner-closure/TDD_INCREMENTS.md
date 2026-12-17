# S1-02 behavior evidence

Inherited increments cover the migration, Evidence append, atomic turn creation, replay, auth and CSRF, context, offline gateway, admission, finish, cancellation, retry, recovery and history. The original ordered database history test failed with zero rows instead of two. An isolated selector without V2 was a setup error. Worker registration originally found zero workers. Both passed after implementation.

The independent review corrections used the following regression assertions before the final passing run.

- conversation-client.test.mjs and s1-02-client-browser.test.mjs reproduced a locked draft after definitive 422. A parsed rejection now unlocks editing. A truncated success still reuses the original operation. Edge confirmed draft correction against the real backend.
- The delayed GET fixture observed two requests instead of one after a visibility toggle. Single-flight polling and obsolete response cleanup passed the same scenario.
- S102PostgresTest cases 30 and 32 reproduced a cancellation gap and a 14000-unit charge on certified local non-dispatch. Owner serialization now extends through thread start and ends before waiting. Unknown handoff retains the full conservative charge.
- Case 33 reproduced a purged history leak. Both roles require retained same-owner Evidence. SUPPRESSED stays visible, PURGED and missing roots are excluded.

An intermediate client test syntax error and a JDBC bind error were excluded from passing evidence. See [final counts](RESULTS.json). Original runs and superseded receipts remain archived locally.
