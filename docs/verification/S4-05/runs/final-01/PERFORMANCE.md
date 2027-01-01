# Atlas Calm callback measurements

Post-inlining bundle index-CZXFMNmG, single headless Edge sample each on worker and idle fallback. 844 CSS px high at DPR 1. Real app assets, synthetic history and transport. The earlier local search RED and local-trace identify a second request for the same worker when changing viewport. Bundling the same module inline fixed this without any new exception to the request assertion. local-inline preserves the exact checks. No reduction in visible population or drawing resolution.

All times in milliseconds. Each chat and book triple is median / p95 / max. No interval over 50 ms in those windows. Preparation covers the broader scenario including screenshots and navigation. Its values are max / count over 50 ms. Interactions include waiting for two animation frames. Type includes paced input of nine characters, 65 ms each. Blank switch means the theme was already selected.

|Mode|Width|Theme|Moving chat|First book|Preparation|Switch|Type|Send|Open|Reopen|
|---|---:|---|---|---|---|---:|---:|---:|---:|---:|
|worker|1440|dark|16.6 / 17.7 / 21.3|16.6 / 17.8 / 27.4|200.9 / 2||734|172|67|55|
|worker|1440|light|16.7 / 20 / 24.5|16.7 / 20.3 / 27.4|171.8 / 1|214|756|131|45|56|
|worker|390|dark|16.7 / 17.8 / 18.4|16.6 / 17.8 / 18.6|91.3 / 1|93|750|141|34|45|
|worker|390|light|16.6 / 18 / 19|16.6 / 18.1 / 19|20.6 / 0|32|741|131|32|33|
|fallback|1440|dark|16.6 / 18.1 / 46.5|16.6 / 17.8 / 27.9|227.3 / 3||730|152|67|23|
|fallback|1440|light|16.7 / 20.9 / 24.2|16.6 / 21.7 / 26.5|192.6 / 1|240|756|164|42|38|
|fallback|390|dark|16.6 / 17.6 / 18.3|16.7 / 17.6 / 18.4|92.5 / 2|66|729|124|34|34|
|fallback|390|light|16.7 / 17.9 / 18.6|16.6 / 18.1 / 20.9|23 / 0|29|738|150|36|45|

Worker releases prepared bitmaps on loss and hide. Actual worker and idle fallback outputs in cold-worker.txt and cold-fallback.txt include contrast, backing surfaces, live bitmap count and pixel digests. Post-inlining screenshots in S4-01d/runs/lifecycle-01/index-CZXFMNmG-* alongside the immutable prior captures. Inspected dark desktop chat and compact light book. Text and code remain distinct, jellyfish and coral are visible and book controls fit. Functional scene pass before inlining included a 16.8 ms moving median. Keep the earlier timing failures and preparation stalls. No physical-device FPS or full interaction latency acceptance inferred.

All sampled static reef digests in the eight measured scenes matched corresponding pre-inlining lifecycle fixtures. The later S1 pagination correction changes the application bundle to index-CUO_QBe9 without changing the renderer, assets, or Atlas history behavior. The two sets of results remain separate.

## Final candidate index-CsMDyAXb

The exact successor index-CUO_QBe9, with the S1 fix, failed the desktop light thresholds. See candidate-worker.txt and candidate-fallback.txt (the latter recovered from the original execution record after interruption). Desktop light p95 in milliseconds went from 26.0 chat and 24.9 book to 19.0 and 19.6 with Worker. The fallback went from 24.2 and 26.7 to 17.9 and 19.7.

light-profile.txt compares normal → compositor hint → bounded source rectangle → reverse order on the same synthetic scene. The hint measured 21.0/19.9 ms p95 and a smaller source rectangle 18.1/17.8 versus normal 22.0/21.5. coverage-red.txt shows all transparent rows included. coverage-green.txt verifies the full width, identical source and destination coordinates, preserved visible ink and margin at three sizes. The production renderer uses the known reef geometry and blur radius. No readback in the render path. No changes to resolution, adaptive behavior, frame rate or art.

|Mode|Width|Theme|Moving chat|First book|Preparation|Switch|Type|Send|Open|Reopen|
|---|---:|---|---|---|---|---:|---:|---:|---:|---:|
|worker|1440|dark|16.6 / 18.4 / 20.6|16.7 / 18.1 / 19.2|225.5 / 2||763|130|32|42|
|worker|1440|light|16.7 / 19 / 22.3|16.7 / 19.6 / 29.5|219.9 / 1|260|805|170|46|35|
|worker|390|dark|16.7 / 17.7 / 18.8|16.7 / 18 / 18.8|124.1 / 2|103|725|140|49|35|
|worker|390|light|16.7 / 17.9 / 18.7|16.7 / 18 / 19.3|22.5 / 0|40|716|138|37|56|
|fallback|1440|dark|16.7 / 18.4 / 52.5|16.7 / 17.9 / 27.9|232.4 / 4||769|142|83|38|
|fallback|1440|light|16.7 / 17.9 / 20.3|16.7 / 19.7 / 25.5|218 / 1|258|755|154|44|40|
|fallback|390|dark|16.6 / 18.1 / 18.8|16.7 / 18.1 / 18.7|117.7 / 2|112|722|136|34|25|
|fallback|390|light|16.6 / 17.9 / 23.6|16.7 / 17.8 / 19.1|27.4 / 0|27|737|170|33|57|

All measured static source hashes matched the corresponding pre-fix run. Final screenshots under S4-01d/runs/lifecycle-01/index-CsMDyAXb-*. Both TAP runs passed median ≤16.7 ms and p95 ≤22 ms across measured windows. The dark desktop fallback chat had one 52.5 ms stall. The full collection, including screenshots and geometry changes, peaked at 232.4 ms. No claim that all frames meet budget. These are callback intervals, not a physical display FPS result.
