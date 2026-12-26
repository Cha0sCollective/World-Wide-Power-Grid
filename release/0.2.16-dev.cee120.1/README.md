# Prepared CEE 1.2 alpha: 0.2.16-dev.cee120.1

The owner approved the notes, publication and a headless-only alpha exception
for this exact build. Publication is being prepared through the five-download
publisher. Older exceptions do not apply; graphical acceptance has not been run.
The exact authorization is:
"those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.16-dev.cee120.1".

The [approved notes](release-notes.md) are generated from the versioned
[presentation](presentation.json). The two highlights match the published
stable 0.2.16 notes. The alpha targets CEE 1.21.1-1.2.0-132, PG 0.6.2 and
NeoForge 21.1.268. The notes contain 188 words; their download and guide links
target the future alpha tag.

Runtime source: `8386bb4aafdbbe689dded329a2b3920b6618051a`.
Test-only fixture source: `c11d7077017d52dbe6dce674898bf945f2078391`.
Documentation snapshot: `db49d061c3e930ef9d23f769aabd5677601a1c23`.
Protected runtime/build inputs are unchanged after the runtime source.

Player SHA256:
`d77256ce2036ea37c91d91349cc4f859d68a6e0b5b928415872e5f6280f9793c`.
Companion SHA256:
`1206767798bcdaf19206e8ec35e5a3b6f8cb2fc3de45360001030ead993973ab`.
Both retain their accepted bytes and match the existing local jars.

[Original run 51986326479](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/51986326479)
and [continuation 51990657269](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/51990657269)
together provide passing evidence for all 286 required headless entries:
285 preserved entries and the rerun starter lifecycle. The original workflow
remains failed. Its Windows/Java starter failed at the first wire placement
after a fixed ten-tick delay. The fixture now checks chunk readiness before
wiring; the rerun passed without reproducing a wait, so the race remains an
inference. The failed attempt has not been relabeled as passing.

Both operating systems passed 164 JVM tests and independently checked the SDK.
Separate initial Modernized checks covered 737 states and 94 powered observations
per solver; the ordinary full matrix does not load Modernized. Preparation
reuses these preserved observations without launching new gameplay, graphical
or benchmark runs.

The pinned review set is under
`local/headless-0216-1/validation/alpha-review-0216-1/`:

- `candidate-manifest.json` locks all 13 artifact roles, ABI comparisons with
  the .15 APIs, three exact tested/reopened world exports, documentation,
  authoring starter and strict combined headless cohort.
- `evidence/acceptance-history.json` preserves both workflow outcomes, original
  summaries, preparation records and the original/repaired fixture sources.
- `review-downloads/` contains the five local files, with the gameplay jar first
  in `REVIEW_LAYOUT.json`, followed by worlds, SDK, verification and checksums.
- `REVIEW_LAYOUT.json` and `PUBLICATION_GATE.txt` explicitly retain the
  review-only state and missing publication approval.

Review verification archive SHA256:
`2d82007906a2d018e319ab69cdbb119c2e8f7cc7ffbbabd675b48fcd033cd75c`.
This original review file is a candidate, not an accepted release bundle. The
normal publisher rejects it. Publication uses a separate accepted bundle under
`alpha-publication-0216-1/` after the exact-build gate validates the full cohort,
retained execution identities, actual inputs, worlds and notes. Older gates and
acceptance records remain unchanged.

Artifact validation and byte-preserving grouping passed, as did 24 focused
release-process checks and independent verification of all five review files.
Both preparation and checks used the workstation archive launcher, with fresh
folders; the release inputs and packages are pinned separately from disposable
runners. See `local/headless-0216-1/prepare-alpha-review-01.log` and
`local/cee16-checks/alpha-packaging-01/`. Published assets, tags, checksums and
captured acceptance evidence remain unchanged.
