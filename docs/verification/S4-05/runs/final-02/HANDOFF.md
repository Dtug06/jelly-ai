# S4 offline FINAL-02 · request for independent delta review

Owner relayed CHANGES REQUIRED on FINAL-01, 0 BLOCKING / 2 MAJOR, 2027-01-01 16:10 ICT. Please reassess F1 and F2 and the compact renderer changes against candidate.sha256. No implementation clearance, Owner acceptance, live operation, S5 or release is assumed. The prior F2 about deleted chat content is a different historical finding. Original packages remain immutable. The native Goal still reports blocked. Work continued in the same authorized session.

## F1 · recovery inventory

SnapshotRotation previously lost its only references on restart. inventory.v1 now records header identity, store, sequence, head, capture Instant, key version, verification or retirement state, encrypted file digest and verified high-water time. The existing Header derives expiry at exactly 168 hours. The current file and every managed copy are checked when reopening and before operation. The index is written with a format-specific filename, checksum, forced temporary file and atomic replacement. Verification decrypts and compares each new copy before it counts. Rotation validates existing replacements by opening them with the replacement key and expected header. No old copy is retired before all replacements verify. A persisted REMOVE marker makes interrupted deletion resumable. Expiry retains the alarm timestamp. An empty unproven store reports a breach.

Evidence in F1-red (transcribed launcher output), F1-green, F1-index-red and F1-final. Verified a second JVM, +25 hours, UTC half-day boundary, +168 hours, next point, wrong key, partial rotation, orphan, torn or absent inventory, live index loss and damaged ciphertext. Rotation faults are constructed file states, not a power-cut experiment.

**Limits.** Single operator and dedicated trusted directory. The index checksum detects accidental corruption. It cannot authenticate malicious replacement of both index and files or prove rollback freshness. Opening still requires the original authenticated envelope and independent authorities. No key stored in the index. Missing proof, unrelated files, unfinished writes and legacy directories without inventory quarantine the vault. Stop, preserve evidence under restricted custody and reconcile against trusted operator records before reuse. Do not initialize over an uncertain store. Automatic expiry cannot be certified in quarantine. Directory durability under host power loss, unattended scheduling, real key custody and full operational reopening remain unverified. The original contained restore and zero-effective-privacy-loss rules remain unchanged.

## F2 · observer publication

F2-red is the initial JUnit summary with four owner-operation timeouts. AnswerObserver now installs a Servlet WriteListener before any publication, waits at most one second for the initial indication, and discards a nonready observer on the first failed readiness check. There is one producer per attached generation and no application backlog. Retained replay remains the bounded start only. Recheck current snapshot, policy epoch, fence, session and slot identity before handing at most 16 KiB to a ready nonblocking stream. OwnerApi synchronizes logout and session rotation against the session check and handoff. Cleanup compares slot identity so an old callback cannot remove an equivalent replacement. No database transaction spans transport I/O. Flush runs outside both locks after acceptance. No transport retry or dispatch change.

http-01 caught an initial readiness race with zero frames. Waiting for the first callback fixed that path in http-02 and final-http. See final-surefire and observer-cases for four blocked writers, four competing changes during a paused drain and one source validation case. No stale payload was submitted in those injected cases. The real HTTP run covers terminal order, support, gap, logout, explicit cancel, process loss, no duplicate charge and zero post-purge sentinel hits. The observer does not grant send authority.

**Limits.** Handoff to the ready container is the publication boundary. Already accepted bytes cannot be recalled. Container buffers, physical delivery time and a nonconforming servlet that blocks despite signaling readiness are outside the application backlog bound. A synthetic paused flush was explicitly released after the competing action. Active observers still occupy a polling execution thread. No internet, provider-native streaming or external load test.

## Other affected behavior

See PERFORMANCE.md for the adverse samples, geometry proof and the two final timing modes. REPRODUCE.md provides commands, OWNER_PREVIEW.md is gated and unexecuted. Evidence identifiers in the final gate table supersede interim filenames. In particular worker-final and fallback-final are intermediate failures. The final timing pair is verified-worker and verified-fallback.

## Final gate table

|Gate|Result and receipts|
|---|---|
|Operator|F1-final, assertion-enabled JDK 21, fresh child process.|
|Java|final-surefire.txt, 64 in 19 classes with zero failures, errors or skips including security. Raw unit logger noise and deliberate error stacks omitted. observer-cases gives full method times including setup, not lock durations.|
|Disposable PG17.7|pg-auth and pg-surefire 33 S102. privacy and privacy-surefire 43 across four isolated classes. Encrypted drill RPO 416 ms and contained recovery 731 ms on this small fixture only. Dispatch remained closed.|
|UI|final-build and final-lint, 63 Node checks in final-client. All ten Atlas component selectors including the rich answer in final-build, plus legacy. Verified by Edge using real frontend assets and synthetic transport.|
|Authenticated path|final-http, 25 PASS lines including browser and SQL checks. This supersedes http-01 and http-02. The final-build.sha256 file covers dist, lock and backend build. build.sha256 belongs to the first intermediate renderer.|
|Performance|Both verified timing transcripts and final-coverage passed. See PERFORMANCE.md.|
|Inherited|inherited.sha256 binds selected prior receipts. Reused unaffected original full PG sweep and S1–S3 end-to-end smoke evidence from FINAL-01. These were not repeated on the new digest. The new shared auth, visibility, privacy and terminal paths have the targeted runs above. Historical counts overlap. Original approvals and limitations continue to apply.|

The new candidate has 65 files relative to Git HEAD. 12 files changed relative to the reviewed parent, including one newly touched baseline file. 53 parent entries remain byte-identical. The status document records the checkpoint. No effective v0.2 specification change. See exits.txt for grouped launcher statuses, individual transcripts for the remaining runs, final-build.sha256 for actual installed build identities and freeze.txt for the source check.
