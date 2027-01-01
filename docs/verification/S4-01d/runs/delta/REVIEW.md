# U3 correction candidate · independent review pending

Architect requested changes on all four findings. No clearance implied. See HANDOFF.md for the reviewed identities, behavioral failures, setup attempts, corrections and design limitations. BASELINE.csv compares against review-01. Apply the candidate files over 4c233eace1c00fa44c243be546c9befdf9cf8602. SHA256SUMS covers the archive except itself.

Only delta-* directories are final runs. Earlier final-atlas_* and review-http are intermediate. Each final snapshot lists its invocation. All 239 hash observations matched at packaging. Offline ./backend/src/test/run-s4-component.ps1 -BuildOnly passed TypeScript and Vite 8.4.3. Frontend ESLint and git diff --check passed. No added packages. Six single-selector Edge passes with zero skips.

|Finding|Final evidence under delta-|
|---|---|
|F1|atlas_session_restore, atlas_account_midnight, http|
|F2|atlas_attempt_replay, http dropped acknowledgements, settings and deletion|
|F3|atlas_local_search, atlas_scene_resume, http, visual/index.html|
|F4|atlas_rich_answer, http committed citations|

Authenticated -Http passed with disposable PostgreSQL 17.7 and deterministic mocks. No skip counter emitted. Two turns, two attempts, two USER records, two settled holds, one balanced usage day, one known and one conservative outcome. See output.txt for denial and purge checks. Synthetic loopback controls apply to fixtures and browser only.

Performance remains partial. Moving dark chat p95 23.30 ms exceeded 22 ms across 120 gaps, median 16.65, max 44.5, no stalls over 50. Paused p95 18.10. Independent disposition required. Frame sequences are sampled, mobile is emulated, audio captured digitally without speaker verification. Owner preview switch unexercised. Independent clearance and subsequent Owner interactive preview required before 02. U4 and U5a/b remain gated.
