# CEE 1.2 alpha preparation: 0.2.14-dev.cee120.1

The owner approved the edited notes, publication and the headless-only alpha
exception on 3 December 2026. The local review downloads remain candidates;
publication uses a separately validated accepted bundle and five-download staging.

The player SHA256 is
`22fa2320c61c219d96d658a580f7b1001a037cfd195eb1784f14e2c75b330b47`.
The companion SHA256 is
`283ba4139277a3cf8e5838cb46386ef4393685d78d6a94bb48c92df653f995e8`.
Both retain their accepted bytes from tested source
`7a6e003c9b4a1c62eeb16a42de008f71b1a1c15d`.

[GitHub run 47185963616](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/47185963616)
passed all 286 headless entries across Windows/Linux, Native/Java and
BASE/ADDONS. Each OS passed 164 JVM tests and independently checked the SDK.
Graphical acceptance has not been run. The earlier alpha exceptions do not
apply. The approval applies only to this exact player/companion; full headless
evidence remains required. The exact authorization is:
"i updated the notes, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.14-dev.cee120.1".

Preparation preserves all 13 artifact roles, three exact tested/reopened world
exports, ABI comparisons against the published .13 APIs, original reports and
guides frozen from documentation commit
`1edd0e1456ecb803f134d6c1f1dece667bfb49d5`.

The candidate and five review downloads are under
`local/headless-0214-1/validation/alpha-review-0214-1/`.
`REVIEW_LAYOUT.json` records all hashes and the review-only state.
`prepare-alpha-review-01.log` records artifact validation, grouping, byte
preservation and the 224-word notes. All 24 focused release-process checks pass
in `alpha-packaging-checks-01.log`. No headless or graphical suite was rerun.

The three highlights match the current stable 0.2.14 notes: schematic wire
rotation, survival wire supplies and resumed cannon duplicate prevention.
The mirrored-terminal visual limitation remains explicit; graphical acceptance
is not claimed. The required runtime remains CEE 1.2.0-132 / PG 0.6.2 /
NeoForge 21.1.266, with the versions in the installation paragraph.

Intended uploads are the player jar first, example-worlds ZIP, developer SDK
ZIP, verification ZIP and checksums file. The versioned
[presentation](presentation.json) generates the exact [notes](release-notes.md).
Their download/tag links become usable after publication. A future approved
publication must create an accepted bundle and stage it through
`tools/release_downloads.py`; the local candidates cannot be uploaded as accepted
releases. All earlier published records remain unchanged.

The owner-edited notes supersede the first review text. Their wording is locked
by the new exact-build gate. The publisher uses canonical Markdown table spacing
and an unescaped colon; the rendered wording is identical to the edited snapshot.
`owner-edited-notes.md` and `approved-notes-comparison.json` preserve that comparison.
