# Gate 2 · continuation binding

[Finding 3](REVIEW-G2-01.md). 2026-12-20 UTC. Guarded runner ./backend/src/test/run-s1-04-postgres.ps1 with -Tests selectors below.

- 14:25:33 S3EnvelopeTest RED exit 1. Changed input with identical length and copied identity crossed with and without registered results. Report 5F913B39BA0C7CBA3806EFCB085959565D8EAD7103320EB635CD4B9E6D60A111.
- 14:26:48 S3EnvelopeTest,S3LoopTest,S3SettlementTest,S3RoundTest,S3UnknownTest,S3LateObservationTest GREEN exit 0. Accounting fixtures now use local registered time results and real context rebuilds in place of arbitrary padded envelopes. Settlement retains exact 3000 and 4000 totals through adjusted byte splits.
- 14:28:56 S3WorkerRoundsTest passed on first run. ConversationWorker with synthetic scripted gateway, three ordered time calls, four model admissions, 12000 final request and 2000 output bytes. At 12001 request bytes the fourth model call never starts. No final message on overflow. All seven selectors ran once without skips.

Report counts and SHA-256, followed by changed backend hashes since [G2-OUTCOMES](G2-OUTCOMES.md).

```
S3EnvelopeTest 1 6D020F9EEAC14356696E1346EC08C5BEDE39B875134D81562911F3669D5F1BF4
S3LoopTest 1 DF15B31A4065652B3E5DD1386C8ACA242714EFC6F669B8407A41185275F2CD5F
S3SettlementTest 1 C959085EDF09F42F3DCF82AF7446A3CE65C7A6343A30D6BCDC477755CF9BF235
S3RoundTest 1 74CEA887A098EDBE65CE070A547085E4A1F9D4EB29E81C4307C41F4D53DFA5A7
S3UnknownTest 1 C29387C45770A9161D992780553F2899F5E266F253860DC6CAED8576B6AC57C0
S3LateObservationTest 1 D409725A1E739751032441ECB973AD87B17416BE035196B06AA758728545A1B9
S3WorkerRoundsTest 1 6A00E4968643F1032E165439841DFCE7ED297C48AC59B241F934BD027D1C2260
backend/src/main/java/com/jellyai/conversation/AttemptLifecycle.java 651D906EA75045AD984A028EB21A90F285CB922C568B1CD8C50CB4560C6A19FA
backend/src/main/java/com/jellyai/conversation/OfflineLoop.java 15A5C79F6AC84EDD7328EF682C1E0DE783F06D97EA70EBE280BBBAF4F756DF15
backend/src/main/java/com/jellyai/conversation/RoundBindings.java A70EBB1F3695B54A5C3E4B0011DACE280707AB3D3D4445835F1AAA5E0DDD3A40
backend/src/test/java/com/jellyai/conversation/TimeRounds.java 990467C83A9EA419ACCF63473F2762FD14443864AE0E5E0356872818182BB588
backend/src/test/java/com/jellyai/S3EnvelopeTest.java 3D4DE75B37922F05922971D52FEE1DA114EC6C9626AFB023A67753A392C65C04
backend/src/test/java/com/jellyai/S3LateObservationTest.java 6C4A8A0167F2BD1928417E910A395406380A20BA76CA080BBEE23E5CCA42D875
backend/src/test/java/com/jellyai/S3RoundTest.java 9340AC41AF3EB0A95E3728B62E50F81941B2B0E3E281A37D4A683678A612591A
backend/src/test/java/com/jellyai/S3SettlementTest.java D25CA0585A0C23A232322CC44523C88DC8774CEA42C79FDD455BB433A186EC7B
backend/src/test/java/com/jellyai/S3UnknownTest.java EB8A186F5F7010AD89380AEA767FD910A26AAD63B64E50F95BEB4FE5A26F2FFD
backend/src/test/java/com/jellyai/S3WorkerRoundsTest.java 1E5014BD84CFCB7D8BF37AE32EB7B7EAD0B498898525D205F31703976C6CA662
```
