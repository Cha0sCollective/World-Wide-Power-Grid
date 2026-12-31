# TFMG-CEE compatibility development

For `0.2.17-dev.cee120.4`, both [focused tests](../../release/0.2.17-dev.cee120.4/tfmg-checks.json)
passed on each solver with the separately supplied 1.3.4-beta fork.
The optional fork was outside the standard 286 headless jobs.
Graphical acceptance has not been run for this build.

The development history below covers the unpublished `.2` campaign and the subsequent
`0.2.17-dev.cee120.3` physical-post correction. The published
`.1` alpha and its acceptance record are unchanged. TFMG remains a separately
obtained optional mod; its jar, sources and assets are not included in WWPG.

## Physical-post follow-up: `.3`

A saved player circuit exposed a gap in `.2`'s fixture. The native fork exposes
two node IDs on each half, but the player wires the visible node **0 on each
physical half**. The earlier fixture wired node 0 to node 1 on the main half;
node 1 is below the base in this fork. Its passing result did not establish
ordinary two-post switching. The unchanged player save reproduced a closed main
arm, a secondary angle of 900, correct owner binding and effectively zero bulb
voltage on `.2`.

`.3` stamps exactly one 1-ohm contact between the two visible posts, controlled
only by the main arm. The secondary device stamps no separate branch. A weakly
keyed scalar cache retains only partner position, facing, closed state and pairing
validation across unload, without retaining block entities/worlds or loading the
partner chunk. Loaded mismatched/missing companions do not conduct. Existing
player wires keep their identities and need no conversion.

Player SHA256: `4e22488e80fa6d422099b75a9261b78926ed4ef3c067f46daf1d7eb55c17fe4f`.
Build15 companion SHA256:
`b44208616e1d74486c07e531a6910c502ade52b3832903036dd58b428550c019`.
Compared with `.2`, the player jar changes only `TfmgCeeOwners` and version
metadata. The following passed on **both solvers with Java 21 / CEE 132**:

- The unchanged saved circuit, closed/open/closed and cold reopen: about
  79.8002 V / 0.1995004 A closed and effectively zero open, with a healthy neighbor.
- Two packaged regressions, including four facings with actual CEE/PG wire-item
  use, replacement and exactly one contact even with the secondary angle set to 0.
- An actual remote-assembly unload, retained conduction with both owner fields
  cleared and no forced reload, new owners on re-entry, controls and cold reopen.
  Long native infrastructure links isolate this test beyond the controller's
  chunk halo; this is a lifecycle fixture, not a long-spool reachability claim.
- 168 JVM checks and 55 packaging/catalog checks.

All attempts remain under `local/tfmg-switch-physical-runs` and named packaged
GameTest/build folders. Initial extended fixtures had incorrect motor-sign
assumptions and rejected long spool placement; those failed attempts are retained.
Create motor output sign depends on orientation; the corrected fixture controls
the actual switch direction.

The 48-case performance campaign below belongs to **`.2` / hash `3d768a...`**.
It contains no large-switch workload and is not relabeled fresh `.3` acceptance.
The player confirmed the switch works in Client07 with the exact `.3` jar. This is a
focused manual switch confirmation, separate from the headless results and from
complete graphical acceptance.

## Reviewed stack and implementation

The reviewed addon is **TFMG-CEE 1.3.4-cee-beta**, release `v1.3.4-beta`, with
CEE **1.21.1-1.2.0-132**, PG **0.6.2**, Create **6.0.10**, Architectury **13.0.12**
and NeoForge **21.1.268**. Compilation and primary validation use Java 21.

PG normally treats the `tfmg` mod ID as evidence that its old electrical bridge
can load. This fork removed the old `IElectric` API. WWPG checks the jar's
capabilities at PG's constructor call: a CEE fork without that API skips the old
bridge; original and unrecognized variants retain PG's normal behavior. This
does not change global mod detection or register replacement TFMG content.

The fork's polarizer and electrode holder need their live block entity before
preparation, but normally bind it only after results arrive. Their initial zero
resistance is rejected by WWPG, which prevents that later callback. WWPG now
binds the current matching owner before preparation and clears removed/unloaded
owners. Besides reflection metadata, `.3` caches only scalar switch state with
weak device keys. Five electrical machines clear
their stale voltage/current fields when a result cannot be published. Healthy
results are preserved. Numerical validation and rejection isolation are unchanged.

The owner hook recognizes the five load classes and the kinetic large-switch
device class. The reviewed switch never binds its owner in stock, and its
contact condition is reversed when that owner is supplied. `.2` corrected that
condition but still used its incorrect same-half endpoints; `.3` also joins the
actual posts as described above. Unloaded devices retain only their cached model.

## Preserved `.2` focused evidence

Local records are under `local/tfmg-compat/REPORT.md`, with fresh managed run
folders beside that study directory. Build05/07's player jar SHA256 is
`b1af02981a3ec1f842440ba5814f9c54cdb3e6dfa28dd8812de3ff91e9f75a85`.
The earlier angle-only correction is frozen in Build09 through Build13, SHA256
`3d768a449bd2c56998053de98300661c22dc5b1507c8cc47e3c9f6be06576087`.
Final-hash replay passed the first four checks below on both solvers, plus
mechanical switch transitions with CEE/PG wires, replacement and cold reopen.
The retained companion SHA256 is
`4e8c0314e3ddcec904e3de9136f806ac1e71d849bd5a044b3b0ed3bfb2f75a3d`.

The following checks passed on **both solvers on Java 21**:

- Actual packaged `wwpg_tfmg` regression: five loads powered by PG supplies and
  hanging wires, empty/refill recovery, healthy neighboring loads and replacement.
- Independent lifecycle fixture: 20/10/0/20 V, real magnet production, replacement,
  actual remote chunk unload, series-bulb continuity, re-entry and saved restart.
- Shared supply: an empty polarizer leaves its neighboring bulb powered, and
  refilling it restores the polarizer's readings.
- Freezer and graphite electrode holder operation above their configured current
  thresholds, power removal/recovery, magnet output extraction and cold restart.
- Original TFMG 1.3.0-community startup preserves the legacy API/bridge selection
  and exercises each solver on Build05/07. The selection hook is byte-identical
  in the final jar. This does not establish full original-TFMG acceptance.

All 168 JVM tests passed with the final runtime in Build08. Later builds reused
those unchanged passing outputs. Both retained packaged tests passed together on
both solvers with the actual loaded-runtime audit. The 55 packaging/catalog unit
checks also passed. The changed generated WorldBridge inner classes have identical
method bytecode; the runtime change from Build05 is confined to owner/contact
preparation and the bridge call into it.

The initial inherited server harness used **Java 25.0.1**, not Java 21. Those
results are retained under their actual runtime. The initial performance campaign
was interrupted after that discrepancy was found; its partial run is not a pass.
The primary Java 21 campaign passed all 48 cases: mixed independent circuits,
shared bulb networks, wired empty machines and repeated real magnet production.
Every measured case held approximately 20 TPS. Static final-frame voltages matched
stock within `4.7e-13 V`. This does not establish arbitrary factory scaling or
long-term memory behavior. See the local performance report for per-case hashes,
CPU, event-window times and raw logs.

At 1,024 mixed independent loads, total process CPU was 17.50–18.18 ms/tick for
Java and 22.84–22.86 for Native; stock was 17.16–17.50. At 1,024 shared bulbs, the
short repeat ranges overlapped: Java 5.36–8.44, Native 4.82–7.86, stock 5.03–5.13.
These families also differ in machine mix, so their difference cannot isolate
topology alone. Stock omits PG because its unmodified TFMG bridge crashes the fork.

Empty but wired machines are a performance boundary: the single 1,024-device
runs used 21.80 ms/tick for Java and 27.53 for Native, versus 9.92 for stock. Their
readings cleared correctly and both WWPG solvers kept 20 TPS. Zero-resistance
models repeatedly enter invalid-parameter handling. A separate diagnostic profile
recorded about 904k JVM exceptions including startup; sampled Java stacks were
led by chunk lookups, collections and result publication. It does not apportion
the exception cost. Numerical rejection and benchmark evidence are unchanged.

The player completed the separate
Build05/07 client checks: PG multimeter voltage, clamp current, emitted light,
wire cut/reconnection and reversed polarity. The closed-switch failure prompted
the switch correction. No ordinary full headless or complete graphical acceptance
is claimed.

The final jar opened a copied player world in Client05 on the Java solver, but
the native capture helper returned other windows and activation failed after its
documented recovery attempt. Capture was released without game input. Final-jar
manual switch confirmation remains pending and is not counted as a graphical pass.

## Separate optional regression

`wwpg_tfmg` is classified as an opt-in namespace. The ordinary headless matrix
does not install this fork. Put the verified, separately obtained addon jar in
the fresh test directory's `mods` folder. Freeze the player jar and test companion,
then run the packaged fixture on each solver in a different directory. For example:

```text
./gradlew runPackagedGameTestServer -PtestArtifact=path/to/frozen-player.jar -PtestFixtureArtifact=path/to/frozen-gametests.jar -PtestNamespaces=wwpg_tfmg -PtestBackend=JAVA -PtestProfile=BASE -PtestDirectory=run/tfmg-java -PceeRuntimeJar=path/to/cee132.jar -PceeDevelopmentJar=path/to/cee132.jar -PtestExpectedCeeSha256=71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7 --offline --no-daemon -x build -x jar -x test -x downloadAssets
```

Use the retained dependency cache and the workstation archive/jar policies when
running locally. The input audit checks the actual loaded runtime; do not disable
it to accommodate the CEE version. TFMG-CEE SHA256:
`becaa027e5835f3d0398ba1b9fcdc5524e6cd01fef260644a3f631bdbf3791e4`.

## Boundaries found during testing

Empty polarizers/electrode holders report zero resistance upstream. WWPG isolates
that invalid branch, clears its machine readings and keeps healthy neighbors
running. The existing bounded diagnostic log still records this condition.

With an existing magnet in a polarizer output slot, the next recipe waits at full
charge until that magnet is extracted. This was reproduced with stock CEE and
both WWPG solvers. It is not changed by this compatibility patch.

Initial direct-connection switch probes omitted normal spool placement's node
initialization. Their missing-node failures were fixture limitations, not evidence
of a stock registration defect. Correct BlockItem placement plus ordinary CEE
spool interaction creates the nodes. Stock then conducts in both arm positions;
binding the owner alone exposes the reversed contact condition. Final switch
checks cover mechanical open/closed transitions, replacement, and saved restart.

One reported negative-voltage multimeter reading of zero could not be reproduced
by the player. Actual probe selection, signed cached readings, reversed probes, source
polarity changes and rewiring passed on both solvers with PG and mixed wires in
Build05/07. No meter patch is attributed to that transient report. At 20 V a
400-ohm bulb draws slightly less than 0.05 A, which CEE's one-decimal clamp display
rounds to 0.0 A; at 80 V it reads 0.2 A. The bulb emits light, while its model glow
was not observed. A stock graphical comparison remains outstanding.

Complete vat-recipe coverage, other addon versions, moving assemblies and
arbitrary factory sizes require separate evidence.
