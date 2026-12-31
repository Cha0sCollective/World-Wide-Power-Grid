# WWPG 0.2.17-dev.cee120.4 for CEE 1.2

[Approved notes](release-notes.md) · [Presentation](presentation.json) · [Acceptance history](acceptance-history.json)

The owner approved publication and a headless-only alpha exception for
this exact build. Graphical acceptance has not been run.

## Tested build

- [Runtime source](https://github.com/Cha0sCollective/World-Wide-Power-Grid/commit/3eb5a341a260aa9a59d38eed50c9a20d89bf8c3b)
- Gameplay SHA-256 `e4bae55764a4292bee74df65fd6136e4b4bd48ff7bd64fbe93af77fe424577d9`
- Companion SHA-256 `49e0af11ace05d12e913dd306c63f4f742c013391feb49eba1a239e68bc49d43`
- Minecraft 1.21.1, Java 21, NeoForge 21.1.268, Create 6.0.10,
  CEE 1.21.1-1.2.0-132, Power Grid 0.6.2 and Architectury 13.0.12.

All 286 required jobs passed across two runs on the same frozen inputs.
The [first run](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/53007405808) failed during Pinout setup
on Windows Java ADDONS. Two Lua restart checks timed out for an
unconfirmed reason. Seven environments supplied 244 passing jobs.
The [continuation](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/53013888166) passed all 42 remaining
jobs, including the Pinout setup checks. Both platforms passed 168 JVM
tests and the independent SDK checks.

The [separate TFMG-CEE tests](tfmg-checks.json) passed 2/2 on Native
and 2/2 on Java. The optional fork is distributed separately.

The [original review layout](review-layout.json) records the nonpublishable
candidate. The publication bundle uses the same tested player and companion
with updated documentation and the exact approval record.
