# Gate 2 independent review · HOLD

Read-only reviewer gate2_review confirmed detached HEAD, [G2-01](G2-01.md) freeze B624E56189BE73181BD6EF32F95C6D2F1794D26D1E553CE01ABFA1714613325A, backend identities and approved A–D plus B/D hashes. No test execution by reviewer. Gate 1 clearance unchanged.

1. AttemptLifecycle lines 29–48 and 61–63. Settle malformed or oversized continuation finals immediately. Reconcile valid late usage when cancellation wins during the second gateway call.
2. ModelGateway lines 17–19, OfflineLoop lines 54–61, AttemptLifecycle lines 89–101. Reject COMPLETE with calls at any round. Prevent planning text publication and account for all bytes.
3. RoundBindings line 23 and AttemptLifecycle lines 239–284. Require previous registered batch and exact rebuilt envelope. Test missing results, changed context with same results and four actual worker rounds.
4. OfflineLoop lines 75–80 and AttemptLifecycle lines 208–223. Enforce the shorter of ten seconds and remaining time per tool. Test both with deterministic barriers and ensure no further work or publication.
5. OfflineLoop lines 63–67 and AttemptLifecycle lines 305–325. Retain observed proposal size on malformed or oversized usage and reject conflicting lower late proof.
6. S3LoopTest lines 86–117. Exercise S2 direct-root withdrawal and pending privacy barriers before continuation and during final generation.

No Gate 3 reliance before independent delta clearance.
