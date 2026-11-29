# CEE 1.2 alpha preparation: 0.2.13-dev.cee120.1

Prepared locally on 29 November 2026. The owner approved the revised notes,
the headless-only graphical exception and publication for this exact build.
The review downloads remain candidates; publication uses a separately validated
accepted bundle and the normal five-download publisher.

The exact player SHA256 is
`f07e8cc7aae5087ca85c9b581c3ea2ae0216f0791d419771f5044c681c3dc803`.
The exact companion SHA256 is
`b1dbf5929714a85fa7bb1ffe625b20389dc638e8671b0621b371eb41285445e1`.
Both retain their original accepted bytes from tested source
`846cafa07624283a0889f87d36be0c01cc136dc0`.

[GitHub run 46193818729](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/46193818729)
passed all 286 headless entries across Windows/Linux, Native/Java and
BASE/ADDONS. Each OS passed 160 JVM tests and independently checked the SDK.
Graphical acceptance has not been run. Earlier alpha exceptions do not apply.
The approved exception applies only to this exact player and companion;
all full headless evidence remains required. The exact authorization is:
"those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.13-dev.cee120.1".

Preparation preserves all 13 artifact roles, three exact tested/reopened world
exports, ABI comparisons against the published .12 APIs, original headless
reports and documentation frozen at commit
`87dbceeb59d553b6fd1c7d8f9966a0e686b7fde5`.

The candidate and five local review downloads are under
`local/headless-0213-1/validation/alpha-review-0213-1-notes-02/`.
`REVIEW_LAYOUT.json` records their hashes and their review-only state.
`prepare-alpha-review-notes-02.log` records artifact validation, package construction,
byte-preserving world/SDK grouping, checksum checks and the 174-word note limit.
All 24 focused release-process checks passed in `alpha-packaging-checks-01.log`.
These preparation checks did not rerun headless acceptance or launch a client.

The revised highlights match the owner's updated public 0.2.13 notes: electrical
error handling, the startup warning for PG substeps outside 16/32, and the
shutdown hang correction. The CEE 1.2 dependency set and graphical disclosure
remain intact. The original review directory is preserved unchanged; it is
superseded by the notes-02 review set, without changing the tested artifacts.

The five intended public assets are the mod jar, example-worlds ZIP, developer
SDK ZIP, verification ZIP and checksums file, with the mod jar first. The
versioned [presentation](presentation.json) generates the exact
[review notes](release-notes.md). Their download/tag links become usable after
publication. Approved publication will require a fresh accepted bundle and
normal staging through `tools/release_downloads.py`; these candidates cannot
be uploaded as accepted releases.
