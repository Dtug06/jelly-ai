# Gate 2 · worker outcomes

Against [G2-01](G2-01.md), [review findings](REVIEW-G2-01.md) 1, 2 and 5. Local guarded `./backend/src/test/run-s1-04-postgres.ps1` with the selectors below on 2026-12-20 UTC.

- 14:21:14 -Tests 'S3LoopOutcomeTest' RED exit 1. Cancel expected 3402 observed 15643. Oversized final remained RUNNING. COMPLETE with calls on either round published. Oversized proposal lacked observed length 2050. Test 99EA154DF842A237F1DB551336971EE3690DCB21BC0F443E5DF7135E9531B7B6, report 89B3AC7D655CBB5A44401360C5D172A54607753B9F0B1AA2677FD2622A21994C.
- 14:22:12 same selector GREEN exit 0 one passed zero skips. Report 8B76373A57FEBDC0348A71D2F571E2CCE34DDC68262624F2A0EA197EBB5CB53E.
- 14:23:09 -Tests 'S3LoopOutcomeTest,S3LoopTest,S3BindingTest' exit 0 three passed zero skips. Expanded worker test rejected a lower correction after simulated restart on oversized proposal. Real ConversationWorker with synthetic gateway and disposable PostgreSQL. Review still pending.

Report counts and SHA-256, then backend delta from G2-01

```
S3LoopOutcomeTest 1 F5741A21162391E1F3ADD58A90B136535FF44AA164A0B2A358FE10EB77633D76
S3LoopTest 1 562DC0AE0D3033F3C4FF24A2AE1FBE2C866C6E9A8A545751EC7C199BE1655266
S3BindingTest 1 EF394A56A3EDBE339BE7E8E419DCE7708243A1F2F9800A7AD89E9A1F2FAE2C87
backend/src/main/java/com/jellyai/conversation/AttemptLifecycle.java E434274A8C08C06DD1ECCABEF4F25D82484F51010821041A5453498D1F669FBE
backend/src/main/java/com/jellyai/conversation/ConversationWorker.java 55A29151972C52235690918EDD9878F7FC7C9184DAF31FFAD814847CE7409061
backend/src/main/java/com/jellyai/conversation/OfflineLoop.java A7D84DF71DEF58B3B9E15586A6428ED7D39B103F5982EC0A467F9A0AD0B362E5
backend/src/test/java/com/jellyai/S3LoopOutcomeTest.java D37A93289CA2BFC02DB33185F3EF962AC88811E42C5A891C90D7D589A73A7046
```
