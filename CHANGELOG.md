# Changelog

## [0.2.17-dev.cee120.4](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.17-dev.cee120.4)

- Keep a stable voltage reference on floating circuits with CEE diodes. This
  fixes a Linux Native failure that could leave a capacitor discharged after
  the supply switched from reverse to forward bias.
- Restore the level cache in the upstream test jar so its reference worlds
  save cleanly when chunks unload.

### Included changes from internal build .3

- Join the visible post on each physical half of a TFMG-CEE large switch. Only
  the main arm controls its single contact; the secondary device adds no branch.
- Retain only a verified scalar contact across unload, without keeping block
  entities or worlds alive or forcing the companion chunk to load.

### Included changes from internal build .2

- Recognize the CEE edition of TFMG without activating Power Grid's incompatible
  legacy TFMG bridge. Original TFMG keeps its existing bridge.
- Bind TFMG-CEE devices to their current machine before preparing a solve, retain
  cached passive models across chunk unload and clear unavailable machine readings.
- Add a separate opt-in TFMG-CEE regression for PG wires, empty/refill recovery,
  healthy neighboring loads and machine replacement.
- Correct the TFMG-CEE large switch's reversed contact condition so its existing
  resistive contact conducts with the arm closed and disconnects with the arm open.

## [0.2.17-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.17-dev.cee120.1)

- Integrate the 0.2.17 Modernized trough/panel lookup and chaseway/gear-cell
  layout improvements while retaining CEE 1.2 wiring, contact and transformer fixes.
- Target CEE 1.2.0-132 / PG 0.6.2 / NeoForge 21.1.268. All 286 headless entries
  passed, with 166 JVM tests per OS and independent SDK checks. The owner approved
  a headless-only exception for this exact alpha; earlier records remain unchanged.

## [0.2.16-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.16-dev.cee120.1)

- Integrate the 0.2.16 Modernized terminal-preparation optimization while retaining
  the CEE 1.2 graph, results, wiring, contact and transformer implementations.
- Target NeoForge 21.1.268 with CEE 1.2.0-132 / PG 0.6.2. All 286 required
  headless entries are verified, with 164 JVM tests per OS and independent SDK
  checks. The owner approved a headless-only exception for this exact alpha;
  older published evidence remains build-specific.

## [0.2.15-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.15-dev.cee120.1) — 15 December 2026

- Integrate the 0.2.15 CEE chunk-unload and momentary-switch timing fixes while
  retaining the CEE 1.2 compatibility implementations.
- Pass all 286 full headless entries across Windows/Linux and both solvers,
  with 164 JVM tests per OS and independent SDK checks. The owner approved
  a headless-only alpha exception for this exact build. Older alpha acceptance
  remains attached to each published build.

## 0.2.17

- Reduce server stalls when wiring or editing long Power Grid Modernized
  troughs, breaker panels and control assemblies. WWPG now checks populated
  terminal positions without repeatedly looking up the same controller.
- Reuse fixed terminal layouts for chaseways and gear cells. Connections,
  controller ownership and electrical readings still update live.
- These optimizations apply to Modernized 0.142.0 with Power Grid 0.6.2.
  Modernized remains optional. No save, solver or configuration changes are needed.

## 0.2.16

- Reduce repeated terminal lookups for Power Grid Modernized 0.142.0 with
  Power Grid 0.6.2. Wall and ceiling conduit boxes, breaker panels and wire
  troughs reuse fixed terminal IDs for matching block states in the same level.
- Connections, ownership and measurements are still checked live. Other
  versions and dynamic terminals keep their existing lookup behavior.
- Update the recommended release stack to NeoForge 21.1.268 and CEE 1.1.5.
  Modernized remains optional. No configuration or save changes are needed.

## 0.2.15

- Keep CEE Creative Batteries, grounds, storage, and supported circuit
  components working after their chunks unload, consistent with stock CEE.
- Preserve unloaded CEE panel circuits, protection, and synchroscope inputs.
  Panel meters resume updating when their chunk returns.
- Keep standalone and panel momentary switches on their stock release timing.
  Short pulses may deliver less power while a circuit waits for chunk
  readiness or solver warm-up. Unavailable readings remain unavailable.

## [0.2.14-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.14-dev.cee120.1) — 3 December 2026

- Integrate the 0.2.14 Power Grid schematic placement, rotation and resumed-cannon
  duplicate prevention fixes while retaining CEE 1.2 compatibility changes.
- Keep the published `.13` alpha and its exact-build acceptance unchanged.

## 0.2.14

- Rotate Power Grid wires with Create schematics and align their rendered ends
  with the terminal tabs after rotation.
- Place saved Power Grid wires after the Schematicannon finishes the blocks.
  Survival placement consumes wire from the cannon's supplies and resumes
  when missing supplies are added.
- Keep already printed wires from being placed or charged twice when a saved
  cannon job resumes after a restart.

This covers Power Grid wires between block terminals. On mirrored schematics,
some terminal models can still render their tabs away from the connected wire.

## [0.2.13-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.13-dev.cee120.1) — 29 November 2026

- Integrate the 0.2.13 failed-frame recovery, native diagnostics and per-level
  terminal caches while retaining the CEE 1.2 graph/results adapters and fixes.
- Align development with NeoForge 21.1.266 and CC:Tweaked 1.121.0. New candidate
  acceptance passed all 286 headless entries on Windows/Linux and both solvers.
  Publication has an owner-approved graphical exception for this exact alpha.

## 0.2.13

- Restore electrical state after failed callbacks, keep incomplete readings unavailable, and check the solve phase before retiring terminals.
- Clear stale results after native allocation failures and report the operation, dimension and matrix size. Warn at startup when Power Grid or CEE timing settings need attention.
- Keep terminal caches separate for each world so shutting down an integrated server leaves the client’s cache available until it unloads.
- Document private security reporting contacts.

## CEE 1.2 development and alpha releases

### [0.2.12-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.12-dev.cee120.1) — 22 November 2026

- Align the explicit CEE 1.2 full-headless plan with main's disjoint BASE/ADDONS
  strategy: 286 planned jobs instead of 398, retaining current regressions,
  lifecycle coverage and frozen runtime identities. Historical `.5` evidence
  remains separate; this planning update does not run acceptance.
- Integrate the 0.2.12 baseline and its separated core/optional headless tooling.
  Its electrocution and transformer fixes were already present in this CEE 1.2
  branch; player runtime code and dependency inputs are unchanged from `.4`.
- Preserve the scoped ideal-transformer warning suppression and the published
  `0.2.11-dev.cee120.3` alpha with its original evidence.

### 0.2.11-dev.cee120.4

- Silence Power Grid's generic zero-resistance warning only while WWPG creates
  its intentional ideal CEE/API transformer couplings. Other callers retain the
  upstream warning; winding resistance, equations and solver behavior are unchanged.
- Add actual constructor logging controls, including failure cleanup and a
  foreign-coupling negative control. Published `.3` downloads remain unchanged.

### 0.2.11-dev.cee120.3

- Match stock CEE's individual transformer node readings by selecting separate
  numerical zero references for isolated windings. Physical grounding and native
  PG wire bonds take precedence; winding voltage and turns ratio remain intact.
- Add focused floating, grounding/removal, native PG bond and cascade regressions
  on both solvers. Historical development acceptance keeps its original scope.

### 0.2.11-dev.cee120.2

- Restore native CEE 1.2 electrocution and stable wire readings while an entity
  stays in contact. Keep the contact's body identity stable and preserve contact
  detection briefly during solver initialization. Rejected measurements still
  cannot cause damage; insulation and dielectric protection retain their native behavior.
- Add focused contact, protection and rejected-solve recovery regressions for
  both solvers. This development candidate does not claim full acceptance.

### 0.2.11-dev.cee120.1

- Integrate the 0.2.11 factory-light self-link repair into the CEE 1.2
  preparation branch, retaining the version-specific electrical contracts,
  save migration and spool preview compatibility. The moving-wire endpoint
  repair was already present in `.8`.
- New development candidate; historical `.8` and `.5` acceptance records retain
  their original scope. No new full acceptance is claimed.

## 0.2.12 — 21 November 2026

- Fix CEE wire contact so energized bare wires can shock entities and readings
  recover after contact changes. Insulation and dielectric protection still apply.
- Match stock CEE voltage readings on isolated transformer windings while
  preserving the voltage across each winding and respecting physical grounds.

## 0.2.11 — 20 November 2026

- Keep CEE wires attached and selectable when Power Grid and Power Dock
  terminals move with a Sable sublevel.
- Reject CEE spool links between connectors that lead to the same electrical
  terminal on a joined factory light. Existing saves can load with the wire
  still present and electrically inactive while both ends share a terminal.

## 0.2.10-dev.cee120.8 alpha — 19 November 2026

- Publish an out-of-band CEE 1.2.0-132 compatibility alpha while 0.2.10 remains
  stable. The owner approved focused checks and client loading for this exact
  prerelease; full headless and graphical acceptance are not claimed.
- Fix CEE wire-tool preview crashes over PG and Power Dock terminals, and route
  mixed-wire sublevel endpoints through CEE's logical and interpolated position
  conversions. In-world sublevel visuals still need confirmation.
- Keep the tested `.8` jar unchanged. The five downloads include unchanged
  historical `.5` example saves, the SDK and clearly scoped verification records.

## 0.2.10 — 19 November 2026

- Reduce brief slowdowns on CEE trains when unchanged Power Grid wire
  segments reload onto a live line. Readings still become unavailable
  when the circuit has to wait for restoration.
- Turn off WWPG's restoration listener for the stock Power Grid reference
  checks so the fixture exercises stock wire attachment.

## 0.2.9 — 18 November 2026

- Recover CEE train gauge needles when valid voltage and current return. The
  needles stay hidden while readings are unavailable, and valid zero still displays.
- Keep saved CEE overhead spans working when passive catenary holders load.
  Mixed holders and native wire dependencies still wait for restoration.
- Restore stock two-terminal and three-phase CEE alternator behavior in unloaded
  chunks. The alternators use CEE's saved drive state and resume normal electrical
  updates after reload.
- Qualify the release on NeoForge 21.1.262 with CEE 1.1.4, PG 0.6.2, Create 6.0.10
  and Architectury 13.0.12. The extension API stays at 1.0.0.

## 0.2.8 — 16 November 2026

- Enable retained PG/CEE wire batching, bounded and prioritized saved-wire
  restoration, loading work and geometry reuse. Remove duplicate CEE circuit
  scans that stalled large-world restoration while retaining rollback safeguards.
- Restore rejected CEE dynamics coherently, including shared alternator state;
  isolate unsupported addon endpoints before callbacks. Preserve valid settings
  through restoration fallback and reject invalid multimeter input safely.
- Guard native matrix allocation, growth and lifetime on Windows and Linux;
  reject duplicate entries in artifact-equivalence comparisons.
- Restore PG's original generator, rotor and clutch timing, including intended
  self-excitation oscillation. The stabilization from 0.2.7 through beta.2 is removed.
- Refresh motor shaft connections before native validation during restoration
  and power loss, preserving attached fans and externally driven motors.
- Retain twelve circuit assemblies and add motor restoration regressions in the
  separate test companion. Full acceptance uses the recommended runtime set;
  other loaders use separate focused probes, and four circuit checks share a process.

API 1.0.0, saves and sixteen electrical substeps remain unchanged. Qualification
covers 342 headless jobs and 12 graphical scenarios on NeoForge 21.1.262,
PG 0.6.2 and CEE 1.1.4. One original Windows panel-readiness timeout remains
unexplained; its unchanged-artifact continuation passed and the failed attempt
is preserved. Historical beta evidence keeps its original runtime and dependencies.

## 0.2.8-beta.3 — 13 November 2026 (prerelease)

- Remove duplicate whole-CEE circuit scans during restoration, fixing large-yard
  loading stalls while preserving coherent rollback and unavailable readings.
- Restore PG's original generator, rotor and clutch timing, including intended
  self-excitation oscillation. Remove WWPG's stabilization from 0.2.7–beta.2.
- Retain unload/regrouping, measurement, adapter isolation and native allocation
  safety. API 1.0.0 and saves are unchanged; GameTests remain a separate jar.

Qualification covers 654 headless jobs and 12 graphical scenarios on the frozen
beta.3 runtime with CEE 1.1.4 and NeoForge 21.1.266. Older loader checks remain
separate. The historical Linux motor assertion remains unexplained.

## 0.2.8-beta.2 — 12 November 2026 (prerelease)

- Restore rejected CEE dynamics coherently, including alternator windings that
  share rotor state. Isolate unsupported addon endpoints before callbacks while
  keeping healthy circuits available.
- Fall back safely when scoped restoration cannot use bounded wire batching.
  Reject nonfinite multimeter input without changing the previous selection.
- Guard native matrix allocation, growth and cleanup on Windows and Linux;
  reject duplicate archive entries in acceptance comparisons. Preserve API 1.0.0,
  saves, electrical equations and the published generator timing correction.

Completed qualification covers 558 headless jobs and 12 separate graphical
scenarios on the frozen beta.2 runtime. Publication reuses those passing records.
The historical Linux motor assertion remains unexplained; passing repeats do not
close it.

## 0.2.8-beta1 — 10 November 2026 (prerelease)

- Enable retained PG/CEE wire batching, bounded and prioritized restoration,
  extra chunk-loading work, reviewed geometry reuse and scoped holds by default.
  Preserve serial electrical substeps and conservative fallbacks.
- Retain exact native reductions and matrix/factor lifetime safeguards on both
  Windows and Linux. Add twelve circuit fixtures using thirteen schematic inputs.
- Promote the tested rc.1 build through version-only artifact comparisons. Carry
  forward 542-job headless coverage and all 12 graphical scenarios under their
  actual source identities; preserve the unexplained original motor assertion
  failure and its passing unchanged repeat. API 1.0.0 is unchanged.

### 0.2.8-rc.1 candidate (historical campaign)

- Promote the experimental control's plain-wire and CEE property-source batching,
  saved wire-tree restoration queue, cooperative work budget, unresolved-wire
  priority, extra loading service, state-only geometry reuse and scoped holds.
  Preserve serial electrical substeps and conservative fallbacks.
- Apply exact native finite/max reductions and refresh matrix storage/factor
  ownership after fitting callbacks on both Windows and Linux. Preserve rejection,
  rollback and numerical stopping criteria. Exclude the rejected residual cache
  and packed-result worker prototypes.
- Add twelve circuit assemblies to the release regression catalog, preserving
  thirteen schematic inputs and their original operation sequences at sixteen
  substeps. Record actual runtime dependency versions and hashes during tests.
- Prepare current runtime dependencies separately from minimum SDK compile inputs
  and older loader compatibility lanes. Release acceptance remains pending.

## 0.2.7 — 6 November 2026

- Stabilize self-excited PG generators by solving rotor response and field excitation together during electrical substeps. Preserve PG's original clutch timing, including carbon-pile operating points, and verify transformer, variac and other excitation controls on both solvers.
- Fix PG multimeter voltage readings on assembled medium-transformer terminals by resolving their loaded controller's accepted samples. Preserve unavailable readings during invalidation, removal and recovery; add direct-probe checks for both transformer orientations and small transformers.

## 0.2.6 — 4 November 2026

- Support CIO 0.1.240-experimental's inverter through its original waveform and measurement callbacks. Disable redundant CIO grid couplers safely while keeping saved blocks and wires intact.
- Preserve normal initialization as an unavailable frame instead of reporting a false adapter failure. Hold device history until a complete tick is accepted; retain genuine solver, callback and rollback warnings.
- Fix runaway PG-tool targeting scans on Sable sublevels. Use the correct translated, rotated and interpolated coordinates while preserving exposed CEE pins, panel covers, reach limits and native wire IDs. API 1.0.0, saves, native binaries and all 16 electrical substeps remain unchanged.

## 0.2.5 — 2 November 2026

- Support CEE 1.1.4 while retaining 1.1.3, including correct variac voltage and heating readings.
- Reveal CEE panels for PG/Gauged wires and PG multimeters. Highlight and select CEE terminals, including recessed panel pins, while preserving obstruction and reach limits.
- Prevent wiring and probe clicks from operating CEE switches, breakers and menu controls, including switches inside fuse holders. Keep normal controls, copper insertion and fuse repairs intact. API 1.0.0, saves, native solver binaries and all 16 substeps remain unchanged.

## 0.2.5-rc.1 — local candidate, 1 November 2026

- Support CEE 1.1.4 while preserving 1.1.3, including position-aware variac voltage and heating calculations.
- Reveal CEE panel terminals when holding PG or Gauged wire tools and allow front-facing selection of recessed terminals. Preserve native CEE tools, wall obstruction, reach limits and live attachment changes.
- Preserve API 1.0.0, saves, native solver binaries and all 16 electrical substeps. Reuse the passing focused Native/Java checks with explicit artifact comparisons. Full headless and live graphical acceptance remain outstanding for this candidate.

## 0.2.4 — 28 October 2026

- Keep CEE trains connected across continuous overhead-wire joints and adjacent contacts, avoiding false power drops.
- Keep train voltage, current, stored energy and traction updates in the train's dimension. Unavailable voltage cannot poison the next load calculation; genuine failed or disconnected readings remain unavailable.
- Prevent recursive CEE infrastructure loading while PG restores API terminals. Preserve terminal identity during binding and collect physical wire ownership during safe preparation.
- Add a startup regression and stabilize the ground-reload fixture's native disk-readiness boundary. Fresh Windows/Linux headless and separate Windows graphical acceptance passed; earlier failed attempts remain preserved.
- Preserve API 1.0.0, saves, native binaries, equations and all 16 substeps. The 14,650-node 20 TPS goal remains open.

## 0.2.3 — 26 October 2026

- Fix PG copper, iron, golden and insulated copper wire targeting on exposed CEE terminals, including regulator upper posts, stacked regulators and tiny capacitor pins. Use native terminal bounds for aiming, highlighting and wire selection while retaining reach and obstruction limits.
- Move GameTests, fixtures and test-only resources into a separate companion jar. Keep gameplay code, native provenance and Lua programs in the player jar; retain all previous coverage and add five targeting regressions.
- Keep API 1.0.0, saves, native solver binaries, equations and all 16 electrical substeps unchanged. Full Windows/Linux headless and separate Windows graphical acceptance passed, with additional real-client pin targeting checks. The 14,650-node 20 TPS goal remains open.

## 0.2.2 — 18 October 2026

- Prevent recursive wire-tracing crashes; batch loading and matrix updates without pausing unrelated circuits.
- Reduce network discovery, terminal/CEE preparation, wire-power, result and substep-input overhead; group addon work by network.
- Preserve storage/history and unavailable readings during restoration and rejected solves; fix stale wires, circuit regrouping and batching ownership.
- Reject unsafe factorizations, permutations and nonfinite results; keep genuine diagnostics visible.
- Restore handheld connector readings, stabilize contactors and keep buzzer audio client-side.
- Add CEE terminal highlights, fixed Workshop spawn, combined Pinout yard and the 14,650-node benchmark.
- Integrate the addon starter/SDK guides and separate manual headless/graphical acceptance.
- Promote beta.5 unchanged except version metadata. API 1.0, saves, native binary, equations and 16 substeps remain compatible. The 20 TPS goal and tiny-pin targeting remain open.

## 0.2.2-beta.5 — 17 October 2026

- Keep contactors stable while their coil readings are unavailable during circuit restoration; normal power loss still releases them after accepted solving.
- Highlight selectable CEE terminals through Power Grid's existing wire-tool and goggles behavior, using native terminal bounds and labels. Tiny capacitor-pin targeting remains a separate unresolved case.
- Separate full headless acceptance from manually requested graphical checks. Freeze campaign artifacts, share preparation, remove repeated client tours and retain distinct restart/save checks.
- Keep new Workshop players on the documented platform instead of randomizing spawn beyond its edge.
- Preserve API 1.0.0, existing saves, the native binary, equations and all 16 substeps. Independent headless and graphical acceptance passed; original failures and reused execution identities remain inspectable.

## 0.2.2-beta.4 — 16 October 2026

- Bind matrix batching to its owning solver and preserve nested builds.
- Rediscover disconnected circuits after unload and rebuild; clear retired network membership and stale source/ground bookkeeping.
- Reject failed native factorizations, invalid permutations and nonfinite results before unsafe reuse; restore rejected state and retain diagnostics.
- Hold battery/inverter energy and filter history after rejected solves; clear stale acceptance and restore callback bookkeeping on both solvers.
- Keep handheld readings on compressed wires and battery/generator device connectors consistent with accepted terminal samples, including refreshed multiblock proxies.
- Preserve API 1.0.0, saves, equations and all 16 substeps. Retain dev.94's focused and combined Pinout yard checks through a version-only comparison; record the remaining release checks separately. The combined yard includes the ordinary exhibits.

## 0.2.2-beta.3 — 15 October 2026

- Resolve built-in PG terminal identities once per block state per preparation pass; preserve custom and multiblock callbacks.
- Reuse validated CEE branch descriptions and endpoint maps, with one anchor record per position.
- Pre-size result maps and share the healthy-frame availability mask. API 1.0.0, saved energy and all 16 substeps stay unchanged.
- Include main's disconnected-wire island and repeated-diagnostics corrections since beta.2.
- Add the original benchmark save: 14,650 electrical nodes, 20,637 connections, 1,050 stateful devices and 953 chunks. The 20 TPS target remains open; benchmark tools and detailed timings remain local.
- Reuse the passing candidate72 full Windows suite after a version-only jar comparison; run missing Linux acceptance separately, preserving original sources and dates.

## [0.2.2-beta.2](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.2-beta.2)

- Faster addon preparation: group devices and samples by their final network each tick; avoid repeated provider, terminal registration and geometry work; reuse stable branch descriptions.
- Leaner native and CEE processing: reuse voltage differences for wire power, consolidate terminal and transmission-line sampling, remove duplicate current-map copies and healthy-circuit filtering, and simplify restoration pause bookkeeping.
- Cheaper substep inputs: skip endpoint and leaf-map searches when no leaves exist, preserving contribution order and changing source/storage values. Yard checks verify real display pulses across saved counter wrap. Full release acceptance passed on both solvers; exact Yard and API Workshop client archives were checked. API 1.0, saves, electrical equations and all 16 substeps remain unchanged. The 14,650-node yard has not reached 20 TPS.

## 0.2.2-alpha.1

- Trace wires iteratively to prevent stack overflows.
- Discover strong circuits once; resolve weak couplings.
- Build sparse matrices directly in Java and order native writes.
- Batch loading changes while unrelated factories keep running.
- Hold storage/history and unavailable readings until circuits are ready.
- Retire detached wires/grounds to prevent stale solver objects.
- Skip unchanged conductance writes; cache terminals, static parameters and shared line readings.
- Distinguish warm-up from failures; bound fresh pentode initialization and report circuit/terminal errors.
- Keep CEE buzzer audio on the client to prevent single-player crashes.
- Isolate powered board tests; make full suites manual and development checks focused.
- Integrate the adjustable-load starter, tutorial, workflow, validation and troubleshooting guides, sources and Javadoc. API 1.0.0 and saves stay compatible.

Large-network speed and the large Java loading stall remain open.


## 0.2.1 — expanded dependency compatibility

- Support NeoForge 21.1.248 alongside 21.1.231 with the same jar, built against the minimum supported loader.
- Allow newer NeoForge, Create, CEE and Power Grid versions for player testing. Minecraft remains 1.21.1; allowed versions beyond the listed test targets are unverified.
- Keep extension API 1.0.0, saved worlds and existing add-on identities compatible.
- Publish five grouped downloads with short notes. Freeze new artifact hashes and repeat packaged, lifecycle, SDK and real-client acceptance for this release; preserve earlier artifacts and failed-run evidence.

## 0.2.0 — extension API 1.0.0

- Publish the independently versioned general and CEE property APIs, with source/Javadoc jars, first-release classfile snapshots and a downloadable Maven repository.
- Support stable extension terminals, parallel elements, resistors, switches, sources, AC, storage, diodes, transformers and controlled sources through the shared PG schedule. Native PG add-ons retain their existing simulation route.
- Expose valid and unavailable measurements to add-ons and native handheld tools. Preserve accepted history through numerical rejection; isolate callback faults and clear paused readings.
- Persist exact PG/CEE wire retirement through machine replacement and a save made before entity readiness. Wait for safe endpoint binding with clear tool feedback.
- Ship two independently buildable examples and base/Pinout API Workshop saves with eleven playable stations. Retain the upstream Stationary Yard and its native content coverage.
- Verify the frozen artifacts across the eight-way packaged matrix, exact extracted SDK builds, cold world reopens and Windows graphical/two-client Workshop sessions. [Final verification](release/0.2.0/verification.json) records exact counts, hashes and failure closures; [CI](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/38143489285) identifies the checked-out source.

The upstream versions and optional Pinout profile are unchanged. Earlier published artifacts and evidence remain intact. Moving systems, broad version support and large-server certification remain later work.

## 0.1.0-beta.5 — 11 October 2026 — stationary completion

- Complete the stationary registry checklist, native player workflows, generation, storage, distribution, FE conversion, Nether links, instruments, loads and board/panel electronics.
- Add optional CC;CPG: Pinout 0.2.1 with CC:Tweaked 1.120.2, preserving its native Lua API and pin numbering.
- Repair native saved circuit-design loading and inventory persistence, held-fuse saving, and bare-fuse wiring through failure and repair.
- Preserve small CEE diode conductance changes and native block-ticking readiness. Validate every coupled terminal during PG nonlinear matrix updates to prevent reduced-control-node crashes during unloading.
- Add readable diagnostics and separate base/Pinout playable yards with station instructions, tools, visible outputs and native computer programs. Preserve the Nether circuit's saved native chunk-loading settings during export.
- Restore CEE's missing duplex partial-model reference using its existing native geometry.
- Make the optional computer demo switch clearly: isolate stored relay energy with a native PG diode, shorten its delay and verify actual pin lamps, board contacts and synchronized panel readings.
- Pass the packaged Windows/Linux, native/Java, base/Pinout matrix (204/208 checks), three cold restarts, five actual chunk cycles, exact exported worlds, full graphical clients and two real multiplayer clients per profile/backend. Publish the frozen jar, two playable yards, dependency manifests, verified support matrix, instructions, release evidence and checksums.

## 0.1.0-beta.4 — 10 October 2026

- Keep PG's missing-wire checks queued while a chunk's saved entities are still loading. Start the existing ten-tick cleanup grace period after entity readiness; genuinely missing wires still expire.
- Save PG board capacitors from their committed voltage history, preventing an unsolved terminal reading from overwriting retained charge with zero.
- Check saved board charge before the first solve, delay real entity-load results during restart and two actual chunk reloads, and require restored power within five ticks of entity readiness. Add cold-save and missing-wire cleanup regressions (123 packaged checks total).
- Preserve published beta.3 artifacts and historical failures. These changes address reproducible restoration defects; the old intermittent failures did not capture enough state to identify their exact cause retrospectively.

## 0.1.0-beta.3 — 10 October 2026

- Refresh PG's electrical equations when physical grounds or preferred voltage references are added, removed, or change conductance. Retain existing nodes and branches, and avoid rebuilding for unchanged grounding.
- Add regression circuits for ground changes, reference changes and physical-ground takeover, and two actual ground-rod chunk unload/reload cycles. Run them in the packaged suite on both solvers.
- Publish the grounding correction under a distinct beta.3 jar version. Retain beta.2's handheld meters, startup fix, dependency versions, native solver resources, and stationary support set.
- Verify the downloaded expanded yard in real native/Java clients, including synchronized gauges, factory switching, panel interactions, and retained wiring. Existing example worlds remain compatible; no new world revision is required.
- Keep the published beta.2 downloads and historical acceptance records unchanged. This correction does not establish the causes of the earlier intermittent reload/restart failures.

## Expanded test yard revision 1 — 10 October 2026

- Add a separate world with live exhibits for all 28 built-in PG board component types and 11 CEE panel attachment types, seven transformer/variac circuits, three meter banks, 22 device/storage stations, and the existing factory.
- Include signs, a guidebook, goggles, handheld meters, and parts cabinets. Distinguish working exhibits from inventory-only equipment.
- Remove loose collectable wire/spool items before export while checking that connected PG wire entities remain. Check native controls, readings, stored charge before recharging, and reopening with both solvers.
- Exclude a placed circuit design table after discovering a PG 0.6.2 saved-design load error; record it in current status. Preserve the published beta.2 runtime and previous downloads.

## Example world revision 2 — 9 October 2026

- Replace the quiet capacitor/resistor demonstration with a panel-controlled PG relay board that powers CEE RUN/OFF lamps from a PG supply. Its capacitor creates a visible delay after switch-off.
- Add an ammeter, instructions on signs, colored lamp bases, and goggles at spawn. Repeat native panel interactions in creation and restart checks, including saved capacitor state before recharging.
- Publish the revised world and evidence as additional downloads for the existing beta.2 jar, preserving earlier release artifacts and records.

## 0.1.0-beta.2 — 9 October 2026

- Let PG's multimeter read voltage at CEE terminals and mixed terminal pairs, with readings synchronized to the client.
- Let PG's multimeter measure current on CEE wires, and CEE's clamp meter measure current on PG wires. Retain each meter's native display and interaction workflow.
- Clear compatibility selections when probes disconnect, a selected wire is cut, or clamp measurement stops.
- Add handheld-meter regression tests and extend the real-client multiplayer fixture to check the actual item interactions and displayed readings.
- Give the example heater a separate 600 V supply so it reaches Create's working burner heat, without changing CEE's heater model. Add a basin and a chest of testing tools at spawn.
- Make Registrate's pending-callback updates and entry publication atomic per instance, addressing an intermittent startup registration failure. Add a regression that forces a callback to arrive during publication and checks that it is retained.
- Retain the unexplained chunk-reload and board-capacitor restart failure records alongside passing hotfix acceptance; neither is claimed fixed.
- Make WWPG's own code and documentation open source under MIT, including the WWPG portions of the existing beta.
- Declare MIT in mod metadata and include the license in newly built jars and release bundles.
- Preserve the bundled Power Grid native resources' Apache 2.0 license and attribution. Original published beta artifacts and checksums are unchanged.

## Documentation review — 9 October 2026

- Update publication and CI status after the beta release and merge into `main`.
- Add an overview for upstream authors and a shared status page with the unresolved chunk-reload failure.
- Clarify installation, support groups, test coverage, and the difference between beta scope and long-term requirements.
- Add navigation to the long-term specification and explain historical release records.

This review changes repository documentation. The published `0.1.0-beta.1` jar, example world, acceptance records, and hashes are unchanged.

## 0.1.0-beta.1 — 6 October 2026

First published stationary compatibility beta for CEE 1.21.1-1.1.3 and PG 0.6.2 on Minecraft 1.21.1 / NeoForge 21.1.231.

- Run prepared CEE circuits through PG's synchronous electrical lifecycle, preserving native gameplay, heat, protection, damage, and synchronization.
- Connect both native wire systems across supported terminals, including costs, resistance, cutting, cords/sockets, multiblock geometry, and sparse terminal IDs.
- Support the declared factory generation, motors, lighting, heating, pumping, controls, meters, storage, capacitors/inductors, transformers, and variacs.
- Include all 11 built-in CEE panel attachments and all 28 built-in PG board components, with native assembly, editing, configuration, and nonlinear electrical behavior.
- Retain PG objects on unchanged topology and advance electrical state once per substep.
- Restore mixed wires, capacitor/board state, and panel identities in the tested save/restart/unload paths. Track removed PG wire UUIDs to prevent unloaded entities from restoring cut connections.
- Avoid recursive network loading when saved PG wires resolve CEE terminals at world spawn.
- Adjust CEE variac and three-pole meter result lookup, frequency sampling, and motor RMS windows for PG's timestep.
- Isolate unknown or invalid CEE models with diagnostics, and provide `/wwpg`, `/wwpg errors`, and `/wwpg at x y z`.
- Queue configuration-watcher solver updates onto the server thread.
- Include verified native v7 binaries from official PG 0.6.1 to supply the resources missing from PG 0.6.2; retain PG 0.6.2 at runtime and test Java fallback.
- Add packaged tests, saved upstream reference circuits, an example world, and an opt-in two-client TCP check.

Later GitHub runs exposed an intermittent chunk-reload assertion failure. See [current status](docs/STATUS.md) for the failure and subsequent passing runs. Moving systems, optional integrations, unclaimed specialized variants, and server-wide scale testing remain deferred.
