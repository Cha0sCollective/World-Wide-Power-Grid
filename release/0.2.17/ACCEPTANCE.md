# WWPG 0.2.17 acceptance

The gameplay jar and separate test companion were built from
[`e5dd6827aaeeee1d28c9c8f1aec87779a8753750`](https://github.com/Cha0sCollective/World-Wide-Power-Grid/commit/e5dd6827aaeeee1d28c9c8f1aec87779a8753750).
The independent Windows build matched both GitHub artifacts byte for byte.

| Artifact | SHA-256 |
| --- | --- |
| Gameplay | `4f6f7ff3cf47e93e93546abe9c4b74428dd9339d0d6f64c1a3b2b13904602126` |
| GameTest companion | `6165295de83996c4a28de6802ace692c37d944dabdb93773dfc8695dad54dc45` |

## Coverage

- [GitHub headless run](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/52327977603) covered 258 checks across Windows and Ubuntu 24.04, Native and Java, BASE and ADDONS.
- The local Windows graphical lane covered 12 scenarios on both solvers, including the integrated and two-client combined Yard and Workshop scenarios, BASE Workshop and the extracted SDK starter. It used the Windows Native exports and the same frozen runtime.
- Minecraft 1.21.1, NeoForge 21.1.268, Create 6.0.10, PG 0.6.2 and CEE 1.1.5. Optional checks used CC:Tweaked 1.121.0, Pinout 0.2.1, Gauged Wires 2.2.0, Power Components 1.3.0 and the SDK examples where applicable.

## Input details

The Yard and Workshop test profiles saved Power Grid multiTicks = 16 after
the initial startup warning. Both extracted starter profiles retained the
default of one. The starter checks cover controls and readings under that
profile. They do not establish AC behavior at 16 or 32 substeps.

The SDK uses API 1.0.0. Both API jars passed the comparison with 0.2.16.
The following hashes identify the graphical inputs from the Windows Native
jobs. Both solvers used the same three world exports.

| Input | SHA-256 |
| --- | --- |
| yard/PINOUT | `39018c4a4de4a0037f8c1ddd62233394411e8f8d7d4938a9261178d969861d67` |
| workshop/BASE | `572421873e09ac4b2a8f23c0c1da28465f902e36feab7b89882f379f4bbb0d45` |
| workshop/PINOUT | `baa58e17d01d07778dc7b6013bb610c0374484caae50a83c6a01142e7bd8e7b9` |
| api | `a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892` |
| cee_api | `d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a` |
| example | `17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef` |
| upstream_example | `5ef5ab7ed965923d89834dc9823da5e110307559e11380cb650ec28db1acca11` |

## Separate Modernized checks

The standard lanes do not install Modernized. Separate checks used Modernized 0.142.0 and the development jar whose gameplay entries match 0.2.17 apart from version metadata. Both solvers covered powered trough edits, chunk returns and cold restarts at 16 and 32 steps. Denser wiring and reconnection checks covered all 144 conductors on both solvers at 32 steps. Endpoint warnings occurred during restoration, with all tested paths recovering. Removing part of a trough can leave conduits attached to surviving boxes. This also occurred with PG and Modernized alone.

A separate Native industrial test at 32 steps covered 700 installed conductors including spares. A local multiplayer check exercised placement and removal with an unobstructed view. These reconstructed builds do not establish a performance guarantee on a player's server. The 14,650-node benchmark is the previous published save with updated labels.
