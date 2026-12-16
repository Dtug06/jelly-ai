# Incremental acceptance traceability

| Approved behavior | New assertion | Boundary |
|---|---|---|
| Single Alpha owner even with distinct initial candidates | Both valid candidates reach existing advisory-lock barrier; exits exactly0/1 | Real CLI processes and PostgreSQL, no mocked provisioning |
| Expected rejection rather than arbitrary failed launch | Rejected CLI exit1, Started marker and fixed safe failure line, no success/ERROR/FATAL/SQL/startup failure; repeat loser rejection with healthy winner replay | CLI deliberately hides exception type; no raw cause claim |
| Atomic winner graph/defaults | One account/settings/timeline, joined winner normalized username/displayName/ACTIVE/version1/next_seq1, zero loser account/orphans | Actual persisted state |
| No loser side effects | Winner graph/hash/IDs/defaults unchanged by repeat denial | Verified synthetic fixture only |
| Existing cases preserved | Forced rollback, same-owner concurrency and sequential rejection still execute afterward | Full existing HTTP/browser acceptance continues |

AT-05 remains PARTIAL: this adds one approved defensive initialization scenario, not future turn sequence/grouping/replay coverage. AT-06/22 remain PARTIAL with their existing boundaries. No new foreign resource route, populated history, personal data, production TLS or provider privacy acceptance.
