# S3 B/D decision delta • DRAFT for re-review

Main 55c11cb1e0e5043f8a17454258f642632a4d49ab. Amends only B accounting and D projection in [the original packet](S3_EXTERNAL_AWARENESS.md), SHA-256 17d0fa9eb3b30dc7bb78635083a2216846a0e19a69316b35739dce06a71ccab9. A and C passed Architect review unchanged. All other clauses stand. Offline synthetic S3 only, live gate separate. Default S1–S2 D20 unchanged. No implementation approval.

## B • BR-25, CT-02/06/07/09, checkpoint 1–2

Apply API08 §6 unchanged before quota. Require current owner and HISTORY_VIEW for replay. Same ID with different text conflicts before new semantic validation. Valid replay precedes busy/state gates and returns 200 with original send or keyed retry attempt, without writes. New retry requires retained ACTIVE source, CURRENT_INPUT, current epoch, latest unsuccessful turn and no active attempt. It adds no input or Evidence.

In one serialized acceptance transaction persist idempotency, attempt and new send input/Evidence. Use database acceptance UTC day and bind owner, day, attempt and reservation uniquely. Atomically reserve 56,000 against 140,000 including existing holds and charges. If insufficient, commit accepted records with terminal FAILED, no hold, debit, queued work or dispatch. New POST remains 201 with {turnId,userMessageId,attemptId,status,statusUrl}. Snapshot 200 reports error {code: BUDGET_EXCEEDED, retryable: false}. Polling has no effects. Only an independently authorized new attempt uses its own acceptance day.

Keep B caps including four model calls of 12,000 input plus 2,000 output UTF-8 bytes each. Before gateway crossing commit one fenced intent per reservation and call ordinal binding exact request digest, lease, epoch and 14,000 ceiling. No second crossing for that intent. Serialize intent creation against terminal fencing. Charge each slot once:

- Zero for unallocated capacity or proven nondispatch. Missing intent qualifies only with proven commit-before-crossing ordering and intact ledger. Otherwise require a durable, bound no-handoff certificate from the dispatch authority that irrevocably closed the slot before crossing.
- Verified bounded usage costs actual input plus output bytes.
- Missing or ambiguous exposure costs the full slot ceiling. Timeout, cancellation and crash never certify nondispatch.

Atomically fence and settle once with terminal success, failure, cancellation or lease expiry. Replace the original hold with summed charges and release the difference. Never replay RUNNING work. Accounting retries stay on the original day. Late verified proof may only replace that slot’s conservative charge through a fenced accounting-only compare-and-set matching the original binding and unique proof identity. Apply the difference once. Identical duplicates and obsolete provisional events are inert. Reject unbound, conflicting or invalid evidence safely, retain existing settlement and flag for review. Never reopen or publish.

Acceptance witnesses include exact caps and one over, concurrent last allowance, 55,999 remaining, midnight retry versus replay, crashes either side of intent and handoff, certified zero, and 3,000 known plus one unknown plus two unused charging 17,000. Late proof of 4,000 reduces this to 7,000 once on the old day despite restart, reordered events or duplicate completion.

## D • CT-09, BR-22, checkpoint 5

Replace optional sources with mandatory sources on every successful GET attempt and POST cancel snapshot. Preserve {attemptId,turnId,status,message,error,sources}. Return [] unless COMPLETED and committed with current owner, root permissions and revisions verified on this read. Project only still-authorized committed sources. On invalidation or uncertain authority return [] without stale metadata. Terminal cancel remains a 200 no-op with fresh projection. Foreign attempt returns 404 without disclosure.

History retains citations on each item under identical checks, populated only for the owning committed assistant result. Preserve existing casing, message/error rules, polling and replay identity. No source writes on reads, no new routes. Verify replay then poll, reload before and after withdrawal, foreign isolation and both cancel/commit orders. Cancellation winning yields [], completion winning still requires current authorization on every response.
