# Published CEE 1.2 alpha: 0.2.15-dev.cee120.1

Published on 15 December 2026 through the five-download publisher with the
approved notes and exact-build headless-only graphical exception.
[Public prerelease](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.15-dev.cee120.1)
was authored and uploaded by `Cha0sArbiter`. All five public files were downloaded
again and verified byte-for-byte against staging. See the
[publication receipt](publication-receipt.json), [verified file list](download-layout.json),
[approved notes](release-notes.md), [presentation](presentation.json) and
[exception record](alpha-exception.json).

The immutable tag targets `c6b86672db869fe201d6a5ee7940798db1f2cba9`.
Only documentation and exact-build release tooling changed after runtime
acceptance; protected runtime/build inputs are unchanged from tested source
`e24c04424311327c2daf081dc510cf62c3848cce`.

Accepted verification bundle SHA256:
`2b729a8943bf71af8e4464ce2c1760b1a8134f4c14a52a5003f41c2074e77a8d`.
Player SHA256:
`f4c633f6c4f510c508f48ed158197b55d3e493123b82cd1249d94ba126f4a182`.
CI companion SHA256:
`198ed718e533e0837279fc43fe0db3e64a258ffc25181824742a3cb850fdf3a4`.
The player retains its accepted bytes and matches the existing local gameplay
jar. The companion was built and frozen on GitHub, not locally.

[GitHub run 49366865369](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/49366865369)
passed all 286 full headless entries across Windows/Linux, Native/Java and
BASE/ADDONS. Each OS passed 164 JVM tests and independently checked the SDK.
The exact-build gate reparses the original reports and requires the actual
CEE 1.2.0-132 / PG 0.6.2 dependency inputs, locked SDK, three exact world
exports/reopens and approved notes. All 36 alpha-boundary, 24 publisher and
23 API packaging checks passed. No headless or graphical suite was rerun.

Graphical acceptance has not been run. The owner approved a headless-only
alpha exception for this exact build with this authorization:
"those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.15-dev.cee120.1".
Older exceptions and published releases remain unchanged.

The 193-word notes match the published stable 0.2.15 highlights: chunk-unload
electrical participation, panel behavior and stock momentary-switch timing.
The required runtime is CEE 1.21.1-1.2.0-132, PG 0.6.2, NeoForge 21.1.266,
Create 6.0.10 and Architectury 13.0.12; the combined yard additionally requires
CC:Tweaked 1.121.0 and Pinout 0.2.1. Guides are frozen from the tag source.

The original review-only candidate remains under
`local/headless-0215-1/validation/alpha-review-0215-1/`. Its
`REVIEW_LAYOUT.json` retains the historical unapproved state and original
candidate hashes; it was not uploaded as accepted verification.

Publication used `C:/Users/Parker/AppData/Local/Temp/wwpg-cee0215-alpha/`, with
`staged/`, `public-downloads/` and the original verification inputs. The marker
`local/headless-0215-1/PUBLICATION_WORKSPACE.json` records that location.
G: filled during the first archive write; the interrupted ZIP and its log were
preserved separately on C:. The shorter C: workspace also avoids Windows'
extraction path limit. The staging output boundary was anchored to that
dedicated workspace; all acceptance and byte validators remained unchanged.
The first API-tool check inherited Java 11 and failed to compile Java 21 test
fixtures; the explicit Java 21 rerun passed. Both attempts remain preserved,
including their scope in the accepted verification archive. No gameplay test
failed or was restarted for either packaging environment issue.
