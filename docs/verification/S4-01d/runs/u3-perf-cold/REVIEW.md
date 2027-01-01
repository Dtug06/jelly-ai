# U3 · cold light reef follow-up

Request independent disposition on renderer performance and worker lifecycle. F2 clearance pending. Keep Owner preview closed. PRIOR-PERF-AND-CONTRACTS.md is the byte-identical first packet review and unchanged proposals for U5a/U4/U5b. No downstream terms approved here. No U3 acceptance or release.

Apply to codex/s4-u3-atlas 4c233eace1c00fa44c243be546c9befdf9cf8602 plus the F1–F4 archive, F2 archive 23b2cfa28f33a3b9b8a468d7900d0d1d572bb75e49005749fa4b9c574cf0162b, then first performance archive a56b83877bbf8061423ca37dfc83a644e561962a439a88007640df175d1d7225. Three prior renderer files changed, one worker and two test files new. F2 implementation and prior archives unchanged. Current status recorded here to preserve the reviewed status file.

## Evidence and decision

The first packet measured desktop light chat p95 24.6 and first light book maxima 165.2/58.2 ms. The profiled baseline reproduced stalls in script. Static generation and filtered compositing ran inside the draw callback. The desktop long animation frame was 123 ms including 102 ms scripting, mobile 110 including 95. Blur draw calls alone took 27.7 and 23.2 ms. The prior desktop chat p95 miss did not reproduce consistently even before edits. No causal attribution of scheduling variance to the reef.

|Light, ms|Baseline desktop / mobile|Prepared desktop / mobile|Second worker sample|
|---|---|---|---|
|Peak foreground draw at book entry|101.5 / 88.2|3 / 1.7|2.8 / 4.4|
|First book window max gap|124.8 / 102|18.4 / 18.2|23 / 22.2|
|Open latency including CDP waits|184 / 150|34 / 33|34 / 64|
|Moving chat p95|21.8 / 17.9|18 / 17.9|17.9 / 18.2|

One short-lived same-origin module worker after 250 ms stable viewport, cancelled on resize, hidden, context loss and unmount. Only dimensions and view flag enter. No private text or DOM in worker. Same seeded coral geometry, blur and wash, no changes to motion cadence, pressure heuristics, fauna, CSS, chat, sound or book. Two light caches, one dark, max 4M CSS pixels per surface plus temporary worker canvases. Worker output can transiently overlap existing caches. No new package. First entry before preparation, unsupported worker or resize race can still use synchronous path. No claim of instantaneous entry on initial navigation.

## Receipts

- cold-red.txt records prior bundle DdfQLoV5. worker.txt was a setup error requiring two static widths even in dark reader which has no reader bed. Corrected dark minimum only. matched.txt on DjZAGN5L passed unchanged time limits. All four moving chat medians 16.6–16.7, p95 17.9–18.0, no stalls over 50. One attached canvas and one clear per draw. All four light static RGBA SHA-256 values match baseline.
- fallback.txt is an adverse SECOND WORKER run. Node --test did not forward --fallback, filters remained empty. Desktop light book median 17.5 over 16.7, warm median 18.8 and p95 23.6 over 22. No long frame or cold stall. Chat met both targets. System load and compositor scheduling uncontrolled. The second run replaced only the first worker screenshots in this new folder. comparison.html pairs these with prior-build profiles. Visually inspected mobile light book and chat, dark chat. Motion phase differs, reef geometry and controls remain. Harness now refuses existing capture directories. Use a fresh evidence tree for reruns. matched-harness.sha256 identifies pre-fallback scripts.
- scene.txt passed existing atlas_scene_resume with 120 dark callback gaps median 16.6, p95 17.8, max 19.8, zero stalls. Covers rapid themes, populated book draft and focus, responsive layout, reduced motion, pause, pressure and lifecycle. Build tsc and Vite passed. Cleared-environment Node ESLint on four renderer files exited 0. No PG, provider, F2 or full-stage rerun.
- Same headless CPU-rendered Edge and synthetic workload as first packet. Arrays give count, median, p95, max and gaps over 50 ms. Approximate JS heap excludes GPU/native caches. Sampling, CDP and OS variance prevent physical FPS or independent timing acceptance claims. Further attribution requires a controlled scheduling/compositor trace and physical UAT. No threshold changes or selective reruns.
- no-worker.txt is the verified fallback control on the same final bundle, direct Node test file invocation with --fallback. Worker explicitly undefined. Functionality passed. Synchronous cold light stalls returned at 137.5 / 65.3 ms with peak draw 119.8 / 52 ms. Light static hashes unchanged. Fallback performance fails. This control isolates foreground preparation from unrelated timing variance. No general performance clearance requested without disposition of the adverse sample and physical limitations.
