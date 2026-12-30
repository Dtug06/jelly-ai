# CT-05 dispatch intent correction · 28 December 2026 UTC

Architect returned FINAL-02 with one major F1 under Decision A. Historical [FINAL-02 receipts](FINAL_VERIFICATION.md) remain as executed, including Edge timeouts and conditional skips. The earlier native Goal recorded completion. Current lookup returned null and offered no reopen operation. This single owner-authorized correction does not start another Goal.

Rechecked AGENTS, status and index, [decision register](../../../../tasks/S3_DECISION_REGISTER.md), [§12](../../../../specs/jelly_ai_design_v02/12_S3_OFFLINE.md), [ordered gates](../offline-ready/CHANGE_IMPACT.md) and prior handoff. FINAL-02 BD7FDF51805F630A32569AF5B4788D28AFB3BF39D510D3489A520E176E3A8DE4 matched 55/55, authoritative hashes 20/20 including status prefix. Detached baseline unchanged. Single writer, index empty, old migrations untouched. Verified cached PG17.7, free loopback port, unused fixture name and guarded tmpfs runner.

## Behavior and observations

Use ./backend/src/test/run-s1-04-postgres.ps1 -Tests with the quoted selectors below.

- 05:51:50 'S3TimeoutTest' RED exit 1, line 47 expected one committed get_time intent visible to an independent connection inside the invocation, observed zero. Surefire SHA256 9E413BD242A18B3B831251887BA82A30B68E8F4C9C01803F8D2282300FC7D912.
- 05:52:48 'S3TimeoutTest,S3RoundTest' GREEN exit 0. Timeout leaves an intent without result. Both 10s and shorter 4s budgets stop further dispatch. Four model admissions retain settlement behavior.
- 05:53:42 'S3ToolIntentTest' additional coverage passed first execution. Reads intent before GET result from a separate connection, verifies exact digest against outbound capture and matching lease, epoch, lineage and parent. Invalid batch sends nothing. Tests duplicate insertion conflict, cancel, simulated crash via Error and new lifecycle recovery, no replay, successful result join and released holds. No actual process kill.

Report selector, count, UTC and SHA256

```
S3TimeoutTest 1 2026-12-28T05:53:02.8781322Z D8F1CC3D5E072714B5294DC6C084A3FC3DEDE96BFEC356E0140D3AE1083A5B88
S3RoundTest 1 2026-12-28T05:53:14.4628015Z 094BD39A1E4F5876DBE515AEDBFD7AF9662E22A9746C519F027983F935EF0779
S3ToolIntentTest 1 2026-12-28T05:54:00.4637215Z 5423295CB9F07E0773C3F3915A1ABE9B17520FADA598D07EB099432C93676BCF
```

AttemptLifecycle shares one guarded commit path for local and external tools. Canonical digest covers tool and sorted projected JSON with GET for reader. V29 enforces per-reservation unique ID, position and request digest. Composite foreign key applies to new results without retroactively asserting that V25 historical rows had pre-dispatch intent. No page, location, query or tool output in intent rows. No transaction spans tool IO. No model ceiling or quota changes.

## Independent technical review

Read-only reviewer f1 verified [F1-01](F1-01.md) SHA256 361A264924D27D28BC7F41E7E8173752078A6D9633C4DA11ACC2B6B5EF5A86FB and all 57 hashes. PASS G2/G3 and G1/G4/G5 dependencies, zero findings. Confirmed commit before handoff, freshness, result binding, batch checks and unchanged accounting and replay. [FINAL-03](FINAL-03.md) has identical 57 entries. Prior approvals and unchanged design rationale carry forward. All mandatory runtime checks require fresh independent results. Architect review remains separate.
