# Independent FINAL-01 run, 20 December 2026 UTC

gate3_review checked the [53-file freeze](FINAL-01.md) and index before and after. [Guarded PostgreSQL](FINAL-PG.md) passed. No production changes follow this run.

- Root node --test backend/src/test/*.test.mjs at 19:22:39 passed 63/64, initial filtered output did not retain a failure name. 19:23:05 passed 64/64. Three further isolated runs 19:27:10, 19:27:29 and 19:27:48 yielded 63/64, 64/64 and 64/64. The second observed failure was a CDP Page.navigate timeout at 5000 ms in s1-02-client-browser.test.mjs line 93 before UI assertions. Initial cause unknown.
- node tools/verification/check-s1-docs.mjs 19:22:43 passed 132. From frontend npm.cmd run lint at 19:25:49 passed with two existing main.tsx Fast Refresh warnings. npm.cmd run build passed at 19:25:59, 18 modules.
- From backend ./mvnw.cmd -o verify initially stalled on a sandbox denial opening the JVM attach pipe. Stopped the affected attacher. Offline rerun outside sandbox succeeded at 19:26:56 with 55 passed and 226 skipped including conditional fixtures. See separate guarded runs for database coverage.
- From root ./backend/src/test/run-s1-04-acceptance.ps1 -MemoryControls exit 0 at 19:30:17. All four S206 scenarios passed including desktop, stale handling, narrow restart and purge. Same command with -S3 exit 0 at 19:30:52, real loopback HTTP and Edge with synthetic doubles. Both passed fixture checks. History, polling, reload, CSRF, cancel, no-store, deletion and verified purge covered. Vite envFile deprecation warning. Ports free at 19:31:03.
- Independent execution passed with intermittent Node timeout disclosed. Final clearance deferred for aggregate boundary coverage and browser harness adjustment.
