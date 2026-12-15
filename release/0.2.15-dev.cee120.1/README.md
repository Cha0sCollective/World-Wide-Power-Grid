# Prepared CEE 1.2 alpha: 0.2.15-dev.cee120.1

The owner approved the notes, publication and a headless-only alpha exception
for this exact build on 15 December 2026. Publication is being prepared through
the five-download publisher. Graphical acceptance has not been run; older
exceptions do not apply. The exact authorization is:
"those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.15-dev.cee120.1".

The [approved notes](release-notes.md) are generated from the versioned
[presentation](presentation.json). Their three highlights match the published
stable 0.2.15 notes, with the installation set changed to CEE 1.2.0-132.
The notes contain 193 words. Installation and support links target the future
alpha tag.

Tested source: `e24c04424311327c2daf081dc510cf62c3848cce`.
Documentation snapshot: `f63c664515673215e949dc90c126443689d872fa`.
The protected runtime/build inputs are unchanged between these commits.

[GitHub run 49366865369](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/49366865369)
passed all 286 headless entries across Windows/Linux, Native/Java and
BASE/ADDONS. Each OS passed 164 JVM tests and independently checked the SDK.
Preparation reused these preserved passing observations without rerunning a
headless or graphical suite or launching a local game or benchmark.

Player SHA256:
`f4c633f6c4f510c508f48ed158197b55d3e493123b82cd1249d94ba126f4a182`.
CI companion SHA256:
`198ed718e533e0837279fc43fe0db3e64a258ffc25181824742a3cb850fdf3a4`.
The gameplay jar matches the existing local build byte-for-byte. The companion
was built and frozen on GitHub, not locally.

The review set is in
`local/headless-0215-1/validation/alpha-review-0215-1/`:

- `candidate-manifest.json` locks all 13 artifact roles, ABI comparisons against
  the .14 APIs, three exact tested/reopened world exports, documentation and the
  full headless cohort.
- `review-downloads/` holds five local files in the prescribed order: gameplay
  jar, example worlds, developer SDK, verification archive and checksums.
- `REVIEW_LAYOUT.json` locks all file sizes/hashes and explicitly records
  `review_only_not_publishable` and `publication_authorized: false`.
- `PUBLICATION_GATE.txt` records the outstanding approval and graphical scope.

The original review verification archive is an SDK candidate, not an accepted release:
SHA256 `509d6a025526ebb033a1a4031037302a2fa8dd13117ef802cba90f9589a195cf`.
It cannot be published through the normal publisher. Publication uses a new
accepted bundle under `alpha-publication-0215-1/` after the exact-build gate
validates all original reports, runtime inputs, worlds and approved notes.

`local/headless-0215-1/prepare-alpha-review-01.log` records artifact validation,
byte-preserving grouping, notes generation and review checks. All 24 focused
release-process checks passed in `alpha-packaging-checks-01.log`. Historical
release assets, tags, checksums and acceptance evidence remain unchanged.
