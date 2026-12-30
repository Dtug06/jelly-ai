# Final offline verification candidate 02

Detached 55c11cb1e0e5043f8a17454258f642632a4d49ab. [Previous execution](REPRO-01.md) and independent gate reviews remain applicable to unchanged production code. Only two test changes since FINAL-01. No staging or publication.

- S3AggregateTest adds verification of four unique calls across batches then five with the whole second batch withheld. Includes 24 °C publication with WX1 and expiry. No missing production behavior, passed first run 19:31:30 UTC 2026-12-20 via ./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3AggregateTest'. Report C33A5865969CF08B84944B07BDED34D59E7829C7A299B6DDAFC27F1AEAD837B2.
- After the isolated Page.navigate RED in REPRO-01, s1-02-client-browser.test.mjs isolates Edge startup, selects the initial blank page and aligns only initial navigation timeout to 10s with the acceptance harness. Other command times, product timing checks, assertions and overall timeout unchanged. node --test backend/src/test/*.test.mjs 19:32:06, 19:32:21, 19:32:36 UTC all 64/64, exit 0, no skips. This repeated sample cannot establish that every future launch will succeed.

Independent review and full reproduction requested on this snapshot. All S3 selectors for the guarded runner

S3AdmissionTest,S3AggregateTest,S3AllowanceTest,S3BatchIdTest,S3BindingTest,S3EnvelopeTest,S3FenceTest,S3FirstProofTest,S3HoldTest,S3LateObservationTest,S3LoopOutcomeTest,S3LoopPrivacyTest,S3LoopTest,S3MigrationTest,S3ProofTest,S3PublicationTest,S3ReaderTest,S3RecoveryTest,S3RoundTest,S3SettlementTest,S3TimeoutTest,S3ToolsTest,S3UnknownTest,S3WorkerRoundsTest

Backend and frontend SHA256 delta including untracked files

    backend/src/main/java/com/jellyai/conversation/AttemptLifecycle.java F087F8315AB472DE378146B5AC8592F0940EF90DE3CEF590321CC211DF1243BA
    backend/src/main/java/com/jellyai/conversation/ConversationStore.java 53DBCBAE2A14892BB23B647F46A2D368387E773D2425420F5EF1F5EE7993F150
    backend/src/main/java/com/jellyai/conversation/ConversationWorker.java 700659A6E68A7D7D5CB7B34AE6871B6767352AA7FD1BD08B3F5FF7833462BFF7
    backend/src/main/java/com/jellyai/conversation/FixtureReader.java 9D3FA9F2758CD2D62E6EC9615264401F1BF399AC09B82F6379176A43414E3B7F
    backend/src/main/java/com/jellyai/conversation/OfflineLoop.java B9B101F17B97A053A5592398F4FF906852BB5C25F19A737E9A25AEC41305B670
    backend/src/main/java/com/jellyai/conversation/PublishedSources.java EF943F0E8DE9542842E9C6BD4DB4A17B3D98A382A99BEC658E27C33E9F1691FE
    backend/src/main/java/com/jellyai/conversation/RoundBindings.java 51F772AA54B934BB9FDFCC0E0C59348C3B744633CFD5B9D747A0CE54A3DEA196
    backend/src/main/java/com/jellyai/conversation/SyntheticTools.java E0204FF847FC8B3129435169F309C235ECBA472633EAA349E6FEB87D40DED30F
    backend/src/main/java/com/jellyai/conversation/Timelines.java D7C1853132FCA84D7C4472F4A7B6702E51992564CC63321375D1D09C79AF3B4E
    backend/src/main/java/com/jellyai/gateway/ModelGateway.java 1775FCAC45E68122143FC0653D39E3BA4BFDC4226CDD73C6010D144CB11794B0
    backend/src/main/java/com/jellyai/gateway/OfflineGateway.java 57CF2B1A38D40BB25DB9D08A518FE3BCB565C47C59093C2C17DA66B859CB5DBE
    backend/src/main/resources/db/migration/V18__offline_chat_hold.sql 211E442D29AF7C092FA21105DE5DE6E54444F9A3BE974097A1B2ACF171C653DB
    backend/src/main/resources/db/migration/V19__close_queued_chat_hold.sql 94EEDA036A937260C8A455FBA72B694FC04F0C899AF8E2CF55084E3F1C037877
    backend/src/main/resources/db/migration/V20__close_before_first_intent.sql 7B0BE0F4F950B207C0766D140DA7EC5410BC8F522818EE877E74A6684FBB3147
    backend/src/main/resources/db/migration/V21__offline_call_intent.sql B03D30AFDAEBCD6F8D6B64C7CA4EA73334A3D28CE233CE702A82E58C9D9DE54E
    backend/src/main/resources/db/migration/V22__offline_handoff.sql ED974B72F50C153F938D6CB97A1119A1D741EDA74DC1791A4E585D2E73736661
    backend/src/main/resources/db/migration/V23__observed_output.sql E5DA11EE9C9A86B3946379485A568703BBDE6FBF248D4F32CCF13824A2016E0B
    backend/src/main/resources/db/migration/V24__retain_oversized_observation.sql 4EEB88DBF5BE0F4EF90384DF6D42010439B863BAD1D55FDA298F9ADE227C02A9
    backend/src/main/resources/db/migration/V25__offline_tool_results.sql A3295D04F80805D56B2395703B68126A8C75558E37635A9E6062FC850F866E51
    backend/src/main/resources/db/migration/V26__offline_round.sql E12777773FE55177C0BBAA0F3D8A129C06ECA8B85E177093B12E07F094C04988
    backend/src/main/resources/db/migration/V27__offline_source_registration.sql 02D280AFC3C31BFD34A6EDBF783A5D7E95C05BD02882A2F099D6FDE6DC58FB2A
    backend/src/main/resources/db/migration/V28__published_source.sql A4D3EAAFB41415C8C5D6267EB248757153E1A195E7A7D8DD3DC972EB46326776
    backend/src/test/java/com/jellyai/account/FixturePrivacyGate.java C40E777FB8203A0816CB8F8FB64AF9D4FDCD36A9829961421AA3F77699EAEDB4
    backend/src/test/java/com/jellyai/conversation/TimeRounds.java 16E41C2E47582CDEBB42C33DDE88F6D40A93B43BF45FD076D9B8D298AC7E5A00
    backend/src/test/java/com/jellyai/S3AdmissionTest.java 0024F21F5566CC7F5F54B6A8A3B7144F9935A234413577B0CF90BAD0AD355C25
    backend/src/test/java/com/jellyai/S3AggregateTest.java 3EFC775C50EB4BE8AE6BFB574A0B4277950890F07A05ABAFA62A7879CA8AAD57
    backend/src/test/java/com/jellyai/S3AllowanceTest.java A54C643ABB035ED63A697DAD801075E4B8C73830EA562833D3CFBED7EFC06026
    backend/src/test/java/com/jellyai/S3BatchIdTest.java 617394F7CBA5CE6715A06EB1C2B00BD8F6CA82A7F31ABBAFDDC286B06D94EB82
    backend/src/test/java/com/jellyai/S3BindingTest.java F370215D99E3D935EA81EA152F698060949016F0D6309C95AB3D74D5C5EBDE51
    backend/src/test/java/com/jellyai/S3EnvelopeTest.java 3D4DE75B37922F05922971D52FEE1DA114EC6C9626AFB023A67753A392C65C04
    backend/src/test/java/com/jellyai/S3FenceTest.java 60281D55D41FB42CFA8EAC4461BE12B53C3CA0AEF160E3976668E7AA7DA8D83E
    backend/src/test/java/com/jellyai/S3FirstProofTest.java E96BE7EB64CB47FB4DD3CDF39E3D819BC1851D4B523AA3F398B6304443A87154
    backend/src/test/java/com/jellyai/S3HoldTest.java F9E2C9FE0D3F02CC1824FED54118B0E336C6803EB4F0777E14C169B67FF57E29
    backend/src/test/java/com/jellyai/S3LateObservationTest.java 6C4A8A0167F2BD1928417E910A395406380A20BA76CA080BBEE23E5CCA42D875
    backend/src/test/java/com/jellyai/S3LoopOutcomeTest.java D37A93289CA2BFC02DB33185F3EF962AC88811E42C5A891C90D7D589A73A7046
    backend/src/test/java/com/jellyai/S3LoopPrivacyTest.java 347A38532A12671813EA66AE7B76BDD466288F5BBD2F31CF67C22473DF8DE7D8
    backend/src/test/java/com/jellyai/S3LoopTest.java AC490371B2A5B7D07AE1285F314DD07D657FC59294253D9BD40243DFC4468037
    backend/src/test/java/com/jellyai/S3MigrationTest.java 4A29A422672047A7D08ABDDDE7399F394F82EF7386D8753F326EADCCEAB596EB
    backend/src/test/java/com/jellyai/S3ProofTest.java 258AE225906F357692BE520F48DE900CA5DF6F9CE364F7CE7C82E5AE46391604
    backend/src/test/java/com/jellyai/S3PublicationTest.java B2F2FE63BB81868A1CCAFC26D2B4A52B40D20F932ADAF93F0D1E270FE1E6E810
    backend/src/test/java/com/jellyai/S3ReaderTest.java 3533DCA2E31B8DCA6CFE42D500C51B147DBABE3D27F8900D8EEDF270246EA498
    backend/src/test/java/com/jellyai/S3RecoveryTest.java 09B3A95649674A1431BD9041DC364D1B16D8EE109EAD40497A62DEDCDD7B1578
    backend/src/test/java/com/jellyai/S3RoundTest.java 9340AC41AF3EB0A95E3728B62E50F81941B2B0E3E281A37D4A683678A612591A
    backend/src/test/java/com/jellyai/S3SettlementTest.java D25CA0585A0C23A232322CC44523C88DC8774CEA42C79FDD455BB433A186EC7B
    backend/src/test/java/com/jellyai/S3TimeoutTest.java 1E8862E781267159D7ACF69E05CCECEB4ACB7AED1AE396A916A7F6A2FECB81E2
    backend/src/test/java/com/jellyai/S3ToolsTest.java 9906AFDCE244066575BAEFCBE43BD4DE9119AC8A9F64AEF399652DC4502C8CE7
    backend/src/test/java/com/jellyai/S3UnknownTest.java EB8A186F5F7010AD89380AEA767FD910A26AAD63B64E50F95BEB4FE5A26F2FFD
    backend/src/test/java/com/jellyai/S3WorkerRoundsTest.java 1E5014BD84CFCB7D8BF37AE32EB7B7EAD0B498898525D205F31703976C6CA662
    backend/src/test/run-s1-04-acceptance.ps1 D070BCD893A4EB92BDD140E47F9D123287DDABA3FAE0A2F755395E10FA18CD27
    backend/src/test/run-s1-04-postgres.ps1 8336C822053DB71C6463FCB9EDE5F6C7348FFFB6B257CA686D224AB54FEE5319
    backend/src/test/s1-02-client-browser.test.mjs F59E8DAF1F7F6F4CAF3B10EAB121C0FC76AD5AED402DCCB69A6C94E92FA4E463
    backend/src/test/s3-publication.test.mjs AC60BCA2D23F56EA6BA79F3CE0F1DEA64433E7D0AFAC8ACA7AD7331436DD6DE7
    backend/src/test/s3-smoke.mjs 199D09C818B74259513CC6965C6DCC138AAC132F8F17405DF8BFF37CCC329D93
    frontend/src/conversation.ts 958F6D5131AB41C9064449A4656FDE8D087DDF5BAC81EF3799E49144A89D0E92
    frontend/src/ConversationPanel.tsx 46FBEB35855054D58EB4CBFD19C303DD3A0FF1CCF3A947C1526E46A91B6475C0
