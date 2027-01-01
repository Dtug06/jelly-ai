# S4 FINAL-02 · independent reproduction

Use a separate clean local copy at 4c233eace1c00fa44c243be546c9befdf9cf8602. The A archive contains all files in candidate.sha256 at repository paths. Overlay once on that baseline, checking each SHA-256 before execution. No staging or checkout in the reviewer's working tree. To review only changes from FINAL-01, compare delta.sha256 and parent.sha256. OwnerApi was on the baseline before this batch. For historical receipts use the unchanged FINAL-01 ZIP identified by CONTEXT.yaml. Do not restore any real database or supply credentials.

## Preconditions

PowerShell 7 on the reference Windows setup. Use the launchers from the repository root with the already installed JDK 21.0.10, local Maven wrapper cache, installed frontend lockfile dependencies, Node, Edge and locally verified postgres:17.7 image. No downloads. Keep mock profile, fresh scratch environment, loopback-only port, database identity, tmpfs and browser proxy guards. Use one fixture at a time. Review generated artifacts outside the frozen packages.

## F1

Run ./backend/src/test/run-s4-custody.ps1 with assertions enabled by the launcher. For independent RED, use FINAL-01 SnapshotRotation.java with FINAL-02 SnapshotRotationTest.java in a disposable copy. Observe the child JVM opening the same temporary vault with no inherited manager state. Before correction +25h gives CAPTURE_DUE and +168h leaves the copy. After correction expect RPO_BREACH and false. Check that the next point remains when only the first expires. Inspect rotation resumed from the state after the first replacement, wrong-key refusal and fail-closed inventory faults. A fresh process with missing proof cannot infer a fresh backup.

## F2

Run ./backend/src/test/run-s4-existing.ps1 -Units. Inspect AnswerObserverTest in backend/target/surefire-reports. The four initial pressure cases are the original RED selectors. To reproduce RED swap only AnswerObserver.java for FINAL-01 in the disposable test copy. Each attempts another operation under the same owner within 700 ms while output is unavailable. Four additional cases pause drainage of an accepted start, change owner state, release the drain and reject the next publication. The deadline applies to the competing action. A fake sink violating the Servlet nonblocking contract is not a real network benchmark.

Run ./backend/src/test/run-s4-component.ps1 -BuildOnly then ./backend/src/test/run-s4-auth.ps1 -Http. Verify session and CSRF, acknowledged and uncertain sends, zero deleted sentinel requests, committed ordered output, explicit cancel, logout, restart, cursor reset and balanced settlement. The HTTP path uses an actual guarded servlet and database. Backpressure is injected separately in the deterministic controller tests. No provider streaming.

## Compact and performance

Run ./backend/src/test/run-s4-component.ps1 -ReuseBuild -Case atlas_rich_answer. Verify 390 and 320 CSS px, jump inside composer, keyboard copy and return focus. Run ./backend/src/test/run-s4-cold.ps1 -Coverage then the same script once with no flags and once with -Fallback. Each timing mode needs its own previously absent output directory under S4-01d/runs/lifecycle-01 for that bundle name. Use a fresh copy, never delete prior captures. The first book is the memory dialog with an empty synthetic listing. Historical page-turn tests use a separate populated book. No change to sampling, artwork, fallback policy, population or frame budgets.

Interactive preview follows independent clearance only. See OWNER_PREVIEW.md.
