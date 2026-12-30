# Gate 2 · first worker loop

## Invalid proposals and cancellation

2026-12-20 UTC. Same guarded runner as below. All runs used S3LoopTest except where noted.

- 10:40:29 RED line 84 invalid batch expected cumulative 5325 observed 17626. Report BB45585BBB3998E76E2453F03A3E4B1C110538AE7080C8D6C419DF65570527F9.
- 10:41:06 GREEN `-Tests 'S3LoopTest,S3SettlementTest,S3RoundTest'` exit 0, three passed zero skipped. Reports 294DBD69CE1CEAEEBE33935F3E7DB6161206858E956ED24DBC2D12AC45BA22A5, 42333C048D9E8FD75176B9BBED8922CD86FD8DCFB8277B217979C95C318C8C33 and ED6C98B7BA0BBFC6FA9AC2338EEC4B7DE5D1346BCBED46F01CF2983A9FC30C5B. AttemptLifecycle 70AD0D8FBF14FF80B4AFD554D3EF3C6D4A070F9907902E4C25D5EBD6B577F0CF, OfflineLoop BCB8FB03166E8E718C2571A0524FE1381A9686A670553F12768762BE1A7D29A9, test 43273D959264B2C01A08F8FF9A945F2580B9BEA535415D726192BFC64369A789.
- 14:13:09 RED expanded test C088021B3457A72B7B45ED0AAB0E1CD0DCCCCDA51CEC69CB23F3646D321276C7 line 115 expected 15771 observed 28062 after cancellation. Report FF97DE1CF1DABB0CF857D9604F318B11B84FE471B22D27C3467F5A6B46156DE0.
- 14:13:55 GREEN one passed zero skipped. Report DA2C8F90D5E320E87D8F795E55124D9BE3DB5A96E2616D52335A40C65CD9D58C. AttemptLifecycle 15B3078222A94D3B1A89E736AAA1E49EFACD042333C4DDFCEE112DDE05F01ACF, OfflineLoop EBB9CC001C5AD05CF34C7A7E2DDBC8B090A2CC315C6DFD10CF4D084CDEC6E521. Scripted cancellation, lease expiry, deadline and epoch change prevent tool results or second model admission and retain verified usage. No real provider.

## Initial worker test

[Gate 1 clearance](REVIEW-G1-PASS.md) and inherited approvals apply. Commands `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3LoopTest'` on isolated fixtures, 2026-12-20 UTC.

- 10:38:20 RED line 44 expected 2 model requests observed 1. Report 4C19162938E9E81EAE740EF7F7F5B7F5BB88584BB59C770EEB77CFF7448D69CF. Initial test B8BF23248DF3CA071EC965D9BC12DF2486E456BA40ADCCA113D8833135232DDD. Corrected timestamp expectations to existing millisecond format before GREEN.
- 10:39:41 GREEN exit 0, one passed zero skipped. Scripted gateway, two ordered get_time calls, fresh UTC and local midnight rollover, discarded planning text, exact debit, one final message. Not yet verified for invalid plans, non-time tools, cancellation or all timeout paths.

Report and changed backend hashes relative to [DELTA-03](DELTA-03.md)

```
S3LoopTest 1 BCF639C0843198277D776EE716178A2014F0303A41F0BA739A336DE1A2D6E64D
backend/src/main/java/com/jellyai/conversation/AttemptLifecycle.java 8810201125C24991D383B2E04124F46176D0F3D5607303785331402DA5856499
backend/src/main/java/com/jellyai/conversation/ConversationWorker.java 55AD18B5D9756936AC5DCE438A58C59935573134DD570E52EAFE4E5E4438083C
backend/src/main/java/com/jellyai/conversation/OfflineLoop.java 80AD0F1BB9A790EE0FF053B9B05F5E8299A1A1A313C3F3DCF008C536F4703D16
backend/src/main/java/com/jellyai/gateway/ModelGateway.java 1775FCAC45E68122143FC0653D39E3BA4BFDC4226CDD73C6010D144CB11794B0
backend/src/main/resources/db/migration/V25__offline_tool_results.sql A3295D04F80805D56B2395703B68126A8C75558E37635A9E6062FC850F866E51
backend/src/test/java/com/jellyai/S3LoopTest.java 529591169CD2CC6EBFB7C286A194EA75784A2F97E4449D076C94337E2E4ACEA7
```
