# Published CEE 1.2 alpha: 0.2.16-dev.cee120.1

Published through the five-download publisher with the approved 188-word notes
and exact-build headless-only graphical exception.
[Public prerelease](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.16-dev.cee120.1)
was authored and uploaded by `Cha0sArbiter`. All five public downloads were
downloaded again and verified byte-for-byte against staging. See the
[publication receipt](publication-receipt.json), [verified file list](download-layout.json),
[approved notes](release-notes.md), [presentation](presentation.json) and
[exception record](alpha-exception.json).

The immutable release tag targets `4f6cd036449c3c75cd0a00f1ec0f6aaa558fb7fe`.
The tested runtime source remains `8386bb4aafdbbe689dded329a2b3920b6618051a`;
only documentation and release/test tooling changed afterward. Protected
runtime/build inputs and the player/companion retain their accepted bytes.
Test-only fixture source is `c11d7077017d52dbe6dce674898bf945f2078391`.
Guides in the accepted SDK are frozen from the tag source.

Accepted verification bundle SHA256:
`7bff86c8b5073080aed76c0b1dcaa92d063bc27fb43fb56ae1e817a9cf09ed31`.
Player SHA256:
`d77256ce2036ea37c91d91349cc4f859d68a6e0b5b928415872e5f6280f9793c`.
Companion SHA256:
`1206767798bcdaf19206e8ec35e5a3b6f8cb2fc3de45360001030ead993973ab`.
Both jars match the existing local build outputs.

[Original run 51986326479](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/51986326479)
and [continuation 51990657269](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/51990657269)
together provide passing evidence for all 286 required headless entries:
285 preserved entries and the rerun starter lifecycle. The original workflow
remains failed. Its Windows/Java starter failed at the first wire placement
after a fixed ten-tick delay. The fixture now checks chunk readiness before
wiring; its rerun passed both cold phases without reproducing a wait, so the
readiness race remains an inference. No failed attempt is relabeled as passing.

Each OS's original preparation passed 164 JVM tests and independently checked
the extracted SDK. Separate initial Modernized checks covered 737 states and
94 powered observations per solver; the ordinary full matrix does not load
Modernized. Publication reused preserved acceptance and launched no gameplay,
graphical or benchmark run.

The new exact-build gate locks all 13 SDK/runtime artifact roles, catalog,
combined cohort, original failure history, actual CEE 132 / PG 0.6.2 dependency
inputs, three exact tested/reopened worlds and approved notes. The unchanged
strict validator checks all execution identities and complete coverage. All
44 alpha-boundary checks, 24 publisher checks and 23 API checks passed under
the archive launcher. An earlier launcher invocation was blocked by an archive
lock before creating a run folder or starting tests; the later invocation
completed normally. Older gates and published releases remain unchanged.

Graphical acceptance has not been run. The owner approved this exact-build
headless-only exception with the authorization:
"those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.16-dev.cee120.1".

The two release highlights match stable 0.2.16: fixed terminal-layout reuse for
Modernized 0.142.0 / PG 0.6.2, with live connections and readings and no required
configuration changes. Runtime requirements are CEE 1.21.1-1.2.0-132,
NeoForge 21.1.268, Create 6.0.10, PG 0.6.2 and Architectury 13.0.12. The combined
yard also requires CC:Tweaked 1.121.0 and Pinout 0.2.1.

The pinned original review set remains under
`local/headless-0216-1/validation/alpha-review-0216-1/`. Its candidate verification
SHA256 is `2d82007906a2d018e319ab69cdbb119c2e8f7cc7ffbbabd675b48fcd033cd75c`.
That review-only archive was not published as accepted verification. Its
`REVIEW_LAYOUT.json` retains the historical unapproved state.

The accepted bundle and inputs are preserved in
`local/headless-0216-1/validation/alpha-publication-0216-1/`; staged files and
their layout remain in `build/r16/`. `public-downloads-01/` retains the public
download comparison. Full headless originals and preserved failure summaries
remain under `local/headless-0216-1/`. Fresh packaging/check folders followed
the workstation archive policy; reusable inputs, exports and release evidence
remain separate from disposable runners. No originals were deleted.
