# S1-04 TDD receipts

No S1-03 waiver applies. The [handoff](HANDOFF.md) distinguishes meaningful assertion RED from configuration/compile/setup failures and identifies structural refactoring. Supporting passing tests are verification, not reconstructed RED.

| Phase | Exit | Source fingerprint | Receipt |
|---|---:|---|---|
| admission-green | 0 | 23de2b8f8a5c6150ce455284b26cdfc93c7837a99202daa38dd47b7760652ec9 | [result](runs/tdd/admission-green-result.json) |
| admission-red | 1 | 038efbf61aaf07199019691d7457b9ac8eeb3e20276cb6634fda15f5774736e5 | [result](runs/tdd/admission-red-result.json) |
| attestation-green | 0 | d61849d98165962b2453530cf0e329d2b9bcfca84099b63c49264eae22fb0e92 | [result](runs/tdd/attestation-green-result.json) |
| attestation-red | 1 | 5cee64c9420e757a00b506153a9f21d22ec2b3f5a9e47c74ef63b7c307ce8ff9 | [result](runs/tdd/attestation-red-result.json) |
| boundary-verification | 1 | a4a9ca0015dacfc080a1b011dcd977803203b46ae54d3c5a101cdf4bd6dd6c88 | [result](runs/tdd/boundary-verification-result.json) |
| boundary-verification2 | 0 | a31b9d826459677ad6c9b38473710ea9bb65b12c6fade4cf130bd390f2728fde | [result](runs/tdd/boundary-verification2-result.json) |
| catalog-green | 1 | d7010fc6d0beeae9d7f1d80c4683f5e994bc6e42c0a6b7072af0893dc99dfe6b | [result](runs/tdd/catalog-green-result.json) |
| catalog-green2 | 0 | aee12f50f7359c5ec287a2673a344eddbed7eaae531a37e51bed0d2e969345e3 | [result](runs/tdd/catalog-green2-result.json) |
| catalog-red | 1 | 0e046bbe139c1f59ed6470b60144fd4d897ff84011baad73c97ca76cdbdb309d | [result](runs/tdd/catalog-red-result.json) |
| certification-cutoff-green | 0 | 6b381c1077c8c22ee9e372a10571f39fe1deca86394ebd3836151a31047d6da4 | [result](runs/tdd/certification-cutoff-green-result.json) |
| certification-cutoff-red | 1 | e56cca69d12eddce120fa70117e7d6601294b4abb610a76789c3c3599b057648 | [result](runs/tdd/certification-cutoff-red-result.json) |
| compose-green | 1 | 9e583adf6d1054f9ce47b25daf4a69cd4276ebf68851d794f8de94e138548a8f | [result](runs/tdd/compose-green-result.json) |
| compose-green2 | 0 | 8479986c81aa1de118b4b58eab5a69cd5923f98467006cdc2bc07eb060f435ac | [result](runs/tdd/compose-green2-result.json) |
| compose-red | 1 | afa86efbe30783e07f3c241aae999834ccd27ca1144201d1186dedea57d3aead | [result](runs/tdd/compose-red-result.json) |
| handoff-binding-green | 1 | 6d45e47afd66b6f51e4e464aaa975563c8787f0e1dce6da40b84bc03782ecf95 | [result](runs/tdd/handoff-binding-green-result.json) |
| handoff-binding-green2 | 0 | a42de1faefa93ed32068c5b795892045b7af7c587881eecef96e11b430fc473e | [result](runs/tdd/handoff-binding-green2-result.json) |
| handoff-binding-red | 1 | 6f45698118f8717a8e0c7bd5c921ebf7df11ce5d39273f098a6509965616fcb2 | [result](runs/tdd/handoff-binding-red-result.json) |
| lease-green | 0 | b470ab70769398a4a9a96b615dc34f99940d0ec78e82dfc02316593af6eb7f1b | [result](runs/tdd/lease-green-result.json) |
| lease-red | 1 | b5ba55d1f5c21169188fcce2cb4aeba2734731c18a2aa77b4ac164a9f1dd257f | [result](runs/tdd/lease-red-result.json) |
| mock-proof-green | 0 | 49496c8fcf32df88e153dd329d2cdeaef66cb2239145a8be8b6d285e93c2ac78 | [result](runs/tdd/mock-proof-green-result.json) |
| mock-proof-red | 1 | 4e4f002ea4f46caccb9f10c50d419672b396d0b86d978d78940ac412fe8d958e | [result](runs/tdd/mock-proof-red-result.json) |
| packing-green | 0 | a222a8996ba30714e291623ba863ceed6e219323f372c59860e864196e02866c | [result](runs/tdd/packing-green-result.json) |
| packing-red | 1 | e242fec1a27d1075b53cd98212ca707a4e1019ffba5434938842c0808a9f519e | [result](runs/tdd/packing-red-result.json) |
| renewal-seam-green | 0 | 633c8f2d79f2f7e04f7ea691cb615c2bec2380e3c9f381b0444b290b4031a888 | [result](runs/tdd/renewal-seam-green-result.json) |
| renewal-temporal-regression | 0 | 633c8f2d79f2f7e04f7ea691cb615c2bec2380e3c9f381b0444b290b4031a888 | [result](runs/tdd/renewal-temporal-regression-result.json) |
| reservation-fk-green | 0 | ee12899db049869845eca65986907b3a83486a3656468032259c847a6b0af252 | [result](runs/tdd/reservation-fk-green-result.json) |
| reservation-fk-red | 1 | 0dd463e7741c3a3db290ad0fd6aeb8ec5b0775f61dd3b7f18ae28b2311bf483e | [result](runs/tdd/reservation-fk-red-result.json) |
| restart-http-first | 0 | 62d91b4db6c98cc898feea8862d133ccb20b17b804328e2c8e0343b4af951776 | [result](runs/tdd/restart-http-first-result.json) |
| revoke-green | 0 | 68aa14e1d1d1571e2e4c3f381d16138b2c3a0e2f1fb6d2935d0b760511a9cce2 | [result](runs/tdd/revoke-green-result.json) |
| revoke-red | 1 | 913718cf6d01787f042010e44b2058e2672a28c1896002a9df03b2244219ed93 | [result](runs/tdd/revoke-red-result.json) |
| roots-green | 0 | d29a3b2021dd5695dd35a6d238ee02e24a173cfdfb5f507dceb1ca2a073c5bd4 | [result](runs/tdd/roots-green-result.json) |
| roots-red | 1 | 44e4fcad2fab546168e2c959b3c5b3038e7132f90ccfa2b626e58f99847ed94e | [result](runs/tdd/roots-red-result.json) |
| s102-fixture-compatibility | 1 | ee12899db049869845eca65986907b3a83486a3656468032259c847a6b0af252 | [result](runs/tdd/s102-fixture-compatibility-result.json) |
| s102-fixture-compatibility2 | 1 | ee12899db049869845eca65986907b3a83486a3656468032259c847a6b0af252 | [result](runs/tdd/s102-fixture-compatibility2-result.json) |
| s102-fixture-compatible | 1 | 76b7773057cc39532da1006f01fdbe7f8f920964bed82f6e6814e2d425bdcc45 | [result](runs/tdd/s102-fixture-compatible-result.json) |
| s102-integrity-green | 0 | 14a8c1fe516042f11152ce51869343030555470e70758f5ab0075512f830bca8 | [result](runs/tdd/s102-integrity-green-result.json) |
| s103-fixture-compatibility | 1 | ee12899db049869845eca65986907b3a83486a3656468032259c847a6b0af252 | [result](runs/tdd/s103-fixture-compatibility-result.json) |
| s103-fixture-compatible | 0 | 76b7773057cc39532da1006f01fdbe7f8f920964bed82f6e6814e2d425bdcc45 | [result](runs/tdd/s103-fixture-compatible-result.json) |
| s104-baseline-green | 0 | 49496c8fcf32df88e153dd329d2cdeaef66cb2239145a8be8b6d285e93c2ac78 | [result](runs/tdd/s104-baseline-green-result.json) |
| temporal-green | 0 | 7b1cffb9a5368e18fd172edfab976b49b95865ae270cb7d9672cff9b8705a5cc | [result](runs/tdd/temporal-green-result.json) |
| temporal-red | 1 | cfa57cbd3cfe065f16c6fccc272b5420924134f01b19ef8d85220aaff7c811a2 | [result](runs/tdd/temporal-red-result.json) |
| terminal-binding-green | 0 | 94c59322f008865e55ec7300c1624aa67ddf53c1fc1b7e80a858764b02725947 | [result](runs/tdd/terminal-binding-green-result.json) |
| terminal-binding-red | 1 | fd0c47cdb1efcb6306f64b4279c6b922f25d2d532b1869d13a4a3394ad04611d | [result](runs/tdd/terminal-binding-red-result.json) |
| terminal-ordering-regression | 0 | 14a8c1fe516042f11152ce51869343030555470e70758f5ab0075512f830bca8 | [result](runs/tdd/terminal-ordering-regression-result.json) |
| v4-green | 0 | cbdf8d3ecac7b69fac549cd7d92769e496d2d4491d3c5b8c61784f6864fc8358 | [result](runs/tdd/v4-green-result.json) |
| v4-red | 1 | 65d75d0a79513c7c69a1a01ca9cefa37ccd16cfa4f01627fe190c100f5f83a07 | [result](runs/tdd/v4-red-result.json) |
| v4-red2 | 1 | a4680f6b7c4e8ef1bd7ce803530569c046f8dd195af57990f57b793739991a08 | [result](runs/tdd/v4-red2-result.json) |
