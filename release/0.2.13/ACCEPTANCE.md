# 0.2.13 release acceptance

Both acceptance lanes passed for source `2a98c989028f7070eeafe82e2740824319398fcd`
in local campaign `261128-115234-dda381`. The tested gameplay jar SHA-256 is
`33b4a756a4cd235433e9b646189c326b24b2aacb291eb7e10dd92ed98ee7121f`. API 1.0.0 is unchanged.
Both public API jars match the published 0.2.12 artifacts byte for byte.

## Tested environment

Minecraft 1.21.1, Java 21, NeoForge 21.1.266, PG 0.6.2, CEE 1.1.4,
Create 6.0.10 and Architectury 13.0.12. The computer profile uses
CC:Tweaked 1.121.0 and Pinout 0.2.1. Test fixtures ship in the separate
companion jar in the verification bundle.

- **Full headless.** All 258 entries validated across Windows and Ubuntu 24.04,
  Native and Java, and BASE and ADDONS. This includes the combined Pinout
  Stationary Yard, both API Workshop editions, cold restarts, exact archive
  reopens and independently built SDK examples and starter.
- **Graphical.** All 12 Windows scenarios passed, including integrated play,
  real two-client TCP sessions and clean saves. Representative yard and
  Workshop screenshots were checked.

## Retained attempts

The initial NeoForge 21.1.262 run and an early 21.1.266 run that froze an
older CC:Tweaked jar were interrupted. A later attempt exposed an API
fixture that referred to the former global terminal cache. The corrected
fixture passed 36 focused ADDONS tests on each solver before the accepted
campaign. The intermittent Windows Native unload measurement failure
from a superseded attempt did not recur in the accepted cohort.

The accepted Windows lane ran through completion. The Ubuntu lane first
stopped when CC:Tweaked was denied access to a startup marker on the
Windows-mounted test filesystem. The continuation ran on G:-backed ext4
using the same artifact hashes and unchanged deadlines. It revalidated
35 already passing entries and reran the entire affected yard
sequence. The attempted runs and their outcomes remain separate.

The included 14,650-node benchmark preserves the earlier save with updated
release labels. No performance measurements were taken for this release.
