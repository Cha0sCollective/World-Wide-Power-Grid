# Current status

[**WWPG 0.2.17-dev.cee120.4**](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.17-dev.cee120.4) is the current CEE 1.2 alpha.
Use CEE 1.2.0-132, Power Grid 0.6.2 and NeoForge 21.1.268. The alpha adds
optional TFMG-CEE support and fixes a Linux Native diode switching issue.
**Test on a copy of your save.** Graphical acceptance has not been run.

The previous CEE 1.2 alpha is **`0.2.17-dev.cee120.1`**, integrating the
0.2.17 Modernized trough, panel, chaseway and gear-cell improvements with
CEE 1.2.0-132 / PG 0.6.2 on NeoForge 21.1.268. All 286 required headless entries
passed across Windows/Linux and both solvers. Graphical acceptance has not
been run; the owner approved a headless-only exception for this exact build.
[Release downloads](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.17-dev.cee120.1).

The previous CEE 1.2 alpha is **`0.2.16-dev.cee120.1`**, integrating the
0.2.16 Modernized terminal-preparation changes with CEE 1.2.0-132 / PG 0.6.2
on NeoForge 21.1.268. All 286 required headless entries are verified across
Windows/Linux and both solvers. Graphical acceptance has not been run; the
owner approved a headless-only exception for this exact build.
[Release downloads](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.16-dev.cee120.1).

The previous CEE 1.2 alpha is **`0.2.15-dev.cee120.1`**, integrating
the 0.2.15 baseline with CEE 1.2.0-132 and PG 0.6.2 on NeoForge 21.1.266.
All 286 full headless entries passed on Windows/Linux and both solvers.
Graphical acceptance has not been run; the owner approved a headless-only
alpha exception for this exact build. See the [release downloads](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.15-dev.cee120.1).

The previous [CEE 1.2 alpha: **`0.2.14-dev.cee120.1`**](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.14-dev.cee120.1)
integrates the 0.2.14 baseline with CEE 1.2.0-132 and PG 0.6.2 on NeoForge 21.1.266.
All 286 full headless entries passed on Windows/Linux and both solvers.
Graphical acceptance has not been run; the owner approved a headless-only
alpha exception for this exact build.

The previous [CEE 1.2 alpha: **`0.2.13-dev.cee120.1`**](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.13-dev.cee120.1)
integrates the 0.2.13 baseline with CEE 1.2.0-132 and PG 0.6.2 on NeoForge 21.1.266.
All 286 full headless entries passed on Windows/Linux and both solvers.
Graphical acceptance has not been run; the owner approved a headless-only
alpha exception for this exact build.

The published `0.2.12-dev.cee120.1` alpha passed all 286 full headless jobs on
Windows/Linux and both solvers. Graphical acceptance is pending. Its
[release record](../release/0.2.12-dev.cee120.1/README.md) preserves the exact
source, artifact hashes, approved graphical exception and publication receipt.

This branch develops **0.2.17-dev.cee120.4** for CEE 1.2.0-132. It integrates
the stable 0.2.17 baseline, but does not inherit stable acceptance evidence.
The [development installation guide](INSTALL.md) lists its requirements.
The previous [.3 alpha prerelease](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.11-dev.cee120.3) uses the exact jar that passed 40 focused server checks per solver; full headless and graphical acceptance remain uncompleted.
The published [.8 alpha](../release/0.2.10-dev.cee120.8/README.md) retains its
original identity and acceptance scope.

**WWPG 0.2.17** reduces repeated controller lookups for Modernized 0.142.0 / PG 0.6.2 troughs, panels and control assemblies, and reuses fixed chaseway and gear-cell layouts. Connections and readings remain live. Extension API **1.0.0** is unchanged.

## What works

You can connect supported CEE and Power Grid equipment in the same circuit
using either mod's usual wire tools. The release covers generation, storage,
motors, pumps, lighting, heating, transformers, controls, protection and meters.
CEE panels and PG circuit boards keep their native editing and assembly
workflows. Native FE conversion and stationary Nether-transformer links are
also included. See [supported content](SUPPORT.md) for the exact equipment and
each mod's built-in limits.

The [Stationary Test Yard](STATIONARY_YARD.md) demonstrates those behaviors.
The separate [API Workshop](EXTENSION_API_WORKSHOP.md) demonstrates add-on
machines, a panel attachment and a board component; it requires both example
add-ons. The combined Stationary Yard requires CC:Tweaked and Pinout. The API
Workshop has BASE and Pinout editions.

## Saving, loading and tools

Release checks cover saving and reopening worlds, loading and unloading chunks,
both saved wire systems, retained storage, device replacement and repairs.
They also cover a save made while old wire entities are still loading, so
replacing a machine does not leave its old connections attached to a new one.

Meters report unavailable readings while an extension circuit is loading,
paused or invalid. They do not keep showing its last successful measurement.
If a wire tool says **Device is loading. Try again in a moment.**, wait for
the area to finish loading and try again.

WWPG also isolates failing add-on callbacks, preserves accepted electrical
history after rejected calculations, and allows recovery when the add-on reports
a repaired device. The [developer contract](EXTENSION_API.md) explains those rules.

## Current release checks

The stable 0.2.17 release on CEE 1.1.5 passed 258 headless entries and 12 Windows graphical scenarios, with separate Modernized checks. These results remain separate from this CEE 1.2 candidate. Its own 286-entry full headless campaign passed; graphical acceptance remains pending.

The [0.2.17 acceptance record](../release/0.2.17/ACCEPTANCE.md) records the
frozen source, tested artifacts and exact world exports. The
[0.2.8 acceptance record](../release/0.2.8/ACCEPTANCE.md) retains its historical
Windows Native/BASE sparse-panel timeout and passing continuation.

## Historical beta.3 checks

Beta.3 completed all **654 required headless jobs** across local Windows and
Ubuntu/WSL, Native/Java and BASE/PINOUT. NeoForge 21.1.266 is the complete primary
environment; 21.1.231, 21.1.248 and 21.1.265 retain compatibility lanes. All
**12 real Windows client scenarios** passed, including integrated and actual TCP
sessions, tools, powered readings and clean shutdown. The actual dependency
versions and hashes, extracted SDK builds and original execution records remain locked.

Completed passing lifecycle groups were retained after interrupted orchestration;
incomplete groups ran in fresh directories. Interrupted processes remain failed
or incomplete, never passing evidence. The historical Linux Native/BASE/.248 motor
assertion remains unexplained. See the [acceptance record](../release/0.2.8-beta.3/ACCEPTANCE.md).

## Generator and transformer fixes

PG owns generator field sampling, rotor motion, torque and clutch timing again.
The stabilization introduced in 0.2.7 through 0.2.8-beta.2 is removed following
upstream confirmation that the observed oscillation is intended. A self-excited
generator can therefore hunt under the same conditions as stock PG. WWPG keeps
16 electrical substeps and the independent restoration and failure safeguards.
Transformer, variac and carbon-pile controls retain focused comparison coverage.

Two-terminal and three-phase CEE alternators use CEE's saved drive state while
unloaded. The live drive is sampled again when it reloads. If the drive was
stopped while loaded, the recorded stopped state carries through a later unload.
Circuits still report unavailable while their electrical restoration is pending.

The PG multimeter can read assembled medium-transformer terminals through their
loaded controller. Invalidated or unavailable samples remain unavailable until
the circuit recovers. API 1.0.0 and save formats are unchanged; beta.2 updates
the guarded native libraries for allocation safety.

## Loading and ticking

The loading fixes group updates for affected circuits, preserve stored
energy while those circuits wait, and reduce repeated graph and matrix work.
Meters report unavailable readings during the pause, and devices resume without
simulating the time spent waiting. Unrelated ready factories continue operating.

Earlier improvements group add-on work by circuit, reuse accepted terminal and
wire readings, and skip empty input-assembly searches. These changes retain
electrical accuracy, stored energy and all 16 substeps. The earlier 0.2.2-beta.3 reduced
terminal preparation, CEE description rebuilding and result allocations.
The earlier 0.2.2-beta.4 corrected matrix ownership, unload/rebuild regrouping and handheld
connector samples. Failed native factors, invalid permutations and nonfinite
results are rejected before unsafe reuse; rejected circuits hold stored energy.
The original [14,650-node benchmark](BENCHMARK_YARD.md) is included
as a separate capacity save. Its beta.3 Native benchmark is recorded separately;
ordinary gameplay acceptance does not establish a 20 TPS capacity guarantee.

Fresh PG pentodes can also need a few startup calculations before measurements
become available. The checks hold their unaccepted results and stored
history, with a fixed initialization limit; persistent and later failures remain
visible. Failed calculations now identify the affected circuit and terminals.

Large-network speed remains uncertified,
and an intermittent Java solver stall during large-world reconstruction remains
under investigation. Ordinary gameplay passes do not close that separate issue.

CEE buzzer audio runs only in the client world, avoiding concurrent sound access
from single-player server ticks. The SDK includes an independently buildable
adjustable-load starter and step-by-step authoring, testing and repair guides.

## Limits and older reports

- The focused CEE train case does not certify every moving electrical system, train dimension travel or client train audio. Other moving contraptions remain future work.
- The [listed versions](INSTALL.md#required-versions) and declared optional
  integration are verified. Newer allowed dependencies need player testing.
  Large-server performance has not been certified.
- Example API components are creative demonstrations; they do not define survival
  recipes or balance for a finished add-on.
- Add-ons own their gameplay and saving. WWPG can restore its electrical history
  after a rejected calculation, but it cannot undo arbitrary inventory or world
  changes made by an add-on's callback. PG retains its own native behavior.

The 0.2.8 acceptance record retains the unexplained panel-readiness finding.
Older intermittent reports are preserved in [release history](RELEASE_HISTORY.md),
including cases where the original logs could not establish an exact cause.
Passing current checks does not retroactively explain those older failures.

The [product specification](../SPEC.md) describes the eventual full product.
Its future product 1.0 goals are separate from the released extension API 1.0.0.
