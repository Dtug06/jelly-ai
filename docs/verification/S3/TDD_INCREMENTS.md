# S3 offline TDD increments

## F1 · Durable tool dispatch

[Behavior cycle and independent review](runs/offline-implementation/F1-TDD.md) and [FINAL-03 regression](runs/offline-implementation/F1-HANDOFF.md) supersede FINAL-02 for CT-05. Earlier evidence follows unchanged.

[Ordered contracts and AT mapping](runs/offline-ready/CHANGE_IMPACT.md) apply throughout. [Initial context](runs/offline-implementation/CONTEXT_MANIFEST.yaml) and [final freeze](runs/offline-implementation/FINAL-01.md) identify the detached baseline and deltas. The linked run records retain actual observations, timestamps and selector commands. Each PostgreSQL witness uses an isolated synthetic fixture. [Final reproduction](runs/offline-implementation/FINAL-PG.md) covers all selectors below. Setup failures have no RED credit. No live or general semantic claim.

## B1 · Atomic acceptance and release
[Inherited RED](runs/offline-implementation/RED.md) observed zero reserved instead of 56,000. [Admission](runs/offline-implementation/GREEN.md) covers the hold, replay, queued cancellation, quota, first digest and handoff. S3AdmissionTest stays unchanged.

## B2 · UTC accounting and uncertain handoff
[Settlement](runs/offline-implementation/SETTLEMENT.md) tracks recovery, rollover and four ordered calls. [Migration and fencing](runs/offline-implementation/GATE1.md) covers legacy data, competing claims and invalidation.

## B3 · Late proof and conflicting observations
[First corrections](runs/offline-implementation/DELTA-01.md), [second corrections](runs/offline-implementation/DELTA-02.md) and [retained observations](runs/offline-implementation/DELTA-03.md) close the accounting findings. [Independent clearance](runs/offline-implementation/REVIEW-G1-PASS.md).

## A1 · Sequential tool loop
[Worker loop](runs/offline-implementation/LOOP.md) exercises fresh time, ordering and cancellation. [Round admission](runs/offline-implementation/G2-01.md) tracks bounded continuations and settled holds.

## A2 · Continuation integrity
[Outcomes](runs/offline-implementation/G2-OUTCOMES.md), [bindings](runs/offline-implementation/G2-BINDINGS.md), [timeout and privacy](runs/offline-implementation/G2-02.md) and [batch identity](runs/offline-implementation/G2-03.md) cover withheld output and rejection before dispatch. [Independent clearance](runs/offline-implementation/REVIEW-G2-PASS.md).

## C1 · Minimal tool projection
[Projection and expiry](runs/offline-implementation/G3-01.md) covers exact city, dates, catalog search, denied intent and expiration at commit.

## C2 · CT-05 result envelope and lineage
[Delta](runs/offline-implementation/G3-02.md) covers wrong source position and missing callId for weather and time. [Independent clearance](runs/offline-implementation/REVIEW-G3-PASS.md).

## D1 · Reader authorization
[Reader](runs/offline-implementation/G4-01.md) records the URL failure and approved registry path. Untrusted text is a typed field. No network destinations are contacted.

## D2 · Per-hop checks and limits
[Transport](runs/offline-implementation/G4-01.md) separates initial test errors from three assertion failures. Revalidation precedes each simulated GET. [Independent security clearance](runs/offline-implementation/REVIEW-G4-PASS.md).

## D3 · Committed projection and rendering
[Publication](runs/offline-implementation/G5-01.md) records absent sources, two missing client behaviors and the missing application-level Edge citation. The valid bulletin is published with metadata and escaped display.

## D4 · Grounding and withdrawal
[Delta](runs/offline-implementation/G5-02.md) covers unsupported assertions, missing or altered registrations, fresh polling and history. Additional Delete and verified purge coverage passed on first execution. [Independent clearance](runs/offline-implementation/REVIEW-G5-PASS.md).

## Regression infrastructure
[Fixture changes](runs/offline-implementation/REGRESSION.md) record isolation and rerun issues. No product behavior credit is attributed to setup fixes. [Scope](runs/offline-implementation/SCOPE-01.md) records remaining boundaries.

## Final test delta
[First frozen run](runs/offline-implementation/REPRO-01.md) reproduced an intermittent timeout before Edge navigation completed. [Second freeze](runs/offline-implementation/FINAL-02.md) records harness changes and three full Node reruns. The additional four versus five aggregate calls and weather publication test passed against the unchanged implementation on first execution. It expands verification without claiming a new product RED.
