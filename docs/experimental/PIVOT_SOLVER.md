# Inside the Pivot solver

[Snapshot and gameplay changes](PIVOT.md) · [Measurements](PIVOT_RESULTS.md) · [Build, binaries and licenses](../../tools/experimental/pivot5/README.md)

[Assembly](#1-build-the-right-network) · [Devices](#2-evaluate-nonlinear-devices-in-order) · [Reduction](#3-reduce-the-matrix-when-the-wiring-permits-it) · [Workers](#4-schedule-factorization-work) · [Accuracy](#5-check-a-linear-solution-before-using-it) · [Convergence](#6-recover-from-difficult-switching) · [Power](#7-commit-results-once) · [Restoration](#8-prepare-mixed-networks-and-restore-wiring)

This guide follows a circuit through the **Pivot 5.12 Sustained + Yard.2** implementation at `b18c578`. The comparison point is WWPG 0.2.17. Implementation limits below describe this snapshot. They are internal eligibility checks and require no player configuration.

**A tick can contain many solves.** At 16 substeps PG advances the electrical simulation 16 times per game tick. Within one substep, a switching transistor can require many guesses at the next voltages. A Newton iteration computes a direction from a linear system. Testing a shorter move can require another device evaluation without another factorization. Only an accepted state advances usable history. This is why the benchmark counts ticks, substeps, model evaluations and solves separately.

## Who owns each decision

| Layer | Responsibility | Boundary |
| --- | --- | --- |
| PG and WWPG scheduling | Live graph, device order, electrical substeps, accepted history and final gameplay updates | World interaction stays on the server thread. |
| Common integration | Grounding, transistor stamps, frame accounting, supported power consumers, CEE and terminal preparation, restoration | Applies where the corresponding PG classes and hooks are eligible on either backend. |
| Native | Replace stable's SuperLU-based numerical path with Pivot's guarded KLU solve through PG's existing native interface. Run the packed device path where possible. | Both native builds use the same numerical sources. Selection is per matrix and can change as the circuit changes. |
| Java | Run PG's Java matrix solver with branch checks on the evaluated trial and eligible recovery | No native KLU, matrix reduction or native worker pool. |

Three kinds of reuse matter here. A wiring description can stay valid while a coefficient changes. A factorization pattern can stay valid while its numerical factors need replacing. A voltage estimate can be useful even when it fails the final accuracy check. Pivot validates each separately.

## 1. Build the right network

- **Ground and switching.** [Grounding](../../src/main/java/org/cha0scollective/wwpg/mixin/PgGroundingMixin.java) handles a real connection to ground represented by a missing node on either end. A conductance change can update the connected diagonal. Adding the first explicit ground or removing the last can require rebuilding an automatic reference. Normal membership, leaf and dirty-state checks remain in force.
- **Long-open contacts.** PG can retire the internal wires of an idle open contactor. [Rebuild handling](../../src/main/java/org/cha0scollective/wwpg/mixin/PgContactorRebuildMixin.java) initializes recreated contacts to the requested state so the first short closing pulse reaches both poles.
- **Matrix ownership.** [Assembly scope](../../src/main/java/org/cha0scollective/wwpg/bridge/MatrixBuildScope.java) associates contributions with the solver being built. Distinct nested builds restore the previous scope on exit. Recursion on the same solver is rejected. Assembly retains structural entries whose sum cancels to zero and keeps small winding contributions available for more precise correction when the original sum can be accounted for. Excess cancellation keeps PG's original assembly for that matrix.
- **Frequently changed entries.** [Coupled node updates](../../src/main/java/org/cha0scollective/wwpg/mixin/CoupledNodeConductanceMixin.java) resolve known child wires and pin roles directly. An inconsistency in ownership, row identity or a removed endpoint can force a rebuild. Custom wires retain their own handling.

[Compatibility checks](../../src/main/java/org/cha0scollective/wwpg/compat/pg/PgGroundingPlugin.java) check PG 0.6.2 and fingerprints of the targeted classes before installing the associated patches. [Scheduled network scope](../../src/main/java/np/PointScope.java) separately checks the pinned PG input and tracks the exact network during scheduled work. A changed jar or an unsupported hook can therefore change which optimizations are available.

## 2. Evaluate nonlinear devices in order

A transistor or diode changes its current as its pin voltages change. Each trial evaluates those devices and writes contributions to the matrix and current vector. These contributions are called **stamps**. Repeated lookups, temporary objects and crossings of the Java/native boundary all cost time on a large board.

1. [Build-time model extraction](../../tools/experimental/pivot5/model.gradle) uses the [pinned PG arithmetic](../../tools/experimental/c76/ExtractPointMath.java) for transistor and diode evaluation. The build checks the generated class and [field layout](../../src/main/resources/nonlinear-points-schema.json). The extractor stays out of the gameplay jar.
2. [NativePointOwner](../../src/main/java/offline/NativePointOwner.java) binds eligible PG `BJTWire` and `PNJunctionWire` callbacks in their original order. It checks the live network, solver, hooks, child wires and pin rows. Unsupported combinations keep ordinary callback handling. A dirty or replaced network cannot keep using the old binding.
3. [OwnedPointEngine](../../src/main/java/offline/OwnedPointEngine.java) reads pins directly from the current voltage buffer. Equal eligible transistor inputs within a batch can share arithmetic. History, write order and acceptance remain per device. The five transistor stamp positions retain their order even when the edit is exactly zero. Diodes retain their distinct update rule.
4. [OrderedStamps](../../src/main/java/offline/OrderedStamps.java) can submit verified changes together for eligible matrices of 32–2,048 rows with room for up to 204 complete five-stamp groups. A declined submission leaves the writes for normal ordered application, without evaluating the models twice. Larger circuits can still use the model binding and the separate wide reduction below.
5. The [native matrix writer](../../tools/experimental/pivot5/native/c/sparse.c) scans short columns directly. In long sorted columns it first narrows the range by binary search, then scans at most eight remaining positions. This helps when hundreds of devices write to a shared return. It saves little when nearly every column is already short.

**Intentional electrical change.** In scheduled PG transistor work the branch [holds the nominal shunt](../../src/main/java/org/cha0scollective/wwpg/mixin/PgBjtConductanceMixin.java) at 1 µS (1 MΩ). PG's late 1 mS (1 kΩ) shunt could put a much stronger load on every transistor when another part of the network struggled. [Conductance updates](../../src/main/java/org/cha0scollective/wwpg/mixin/PropertyConductanceMixin.java) retain tiny nonzero scheduled transistor changes and small changes to grounded switches. An approximate conductance deadband could suppress these edits.

## 3. Reduce the matrix when the wiring permits it

The native path stores sparse columns, including their row indices. KLU factors this system into lower and upper triangular matrices. Solving those two triangular systems gives the voltage and current update. It can solve a new right-hand side with valid factors if the matrix is unchanged. When coefficients change, a known pattern can save analysis work, but the numerical factors must reflect the new values. A changed structure or invalid pivot can require a fresh factorization.

Eliminating an interior node combines its effect into the remaining equations. The resulting smaller system is the **Schur complement**. Pivot solves it and reconstructs the removed voltages before checking the original equations. This keeps the effects of wire resistance and attached loads. Eliminating a node with many neighbors can create so many new entries that the smaller system costs more.

| Path | Entry conditions and work | What breaks reuse |
| --- | --- | --- |
| [Small adaptive reduction](../../tools/experimental/pivot4/native/c/game_tracker.h) | The ordered path can track changing stamp locations for 32–2,048 rows and up to 8,192 entries. It protects affected pins, including positions that currently contribute zero, and learns which wiring stays fixed. | A change outside the protected set can widen the set, suspend reduction for relearning or require a full solve. |
| [Wide reduction](../../tools/experimental/pivot5/native/c/wide.h) | Over 2,048 through 32,768 rows, at most 262,144 entries and at most 20 entries per row on average. Protect directed or asymmetric connections. Eliminate eligible low-degree nodes, starting with degree two or less and allowing degree three under guards. | Reject unsafe pivots, excess fill or too little benefit. The plan must remove at least roughly one eighth of the rows and a quarter of stored entries after fill. |
| [Full KLU](../../tools/experimental/pivot5/native/c/live_klu.c) | Solve the original system when reduction does not apply or a reduced attempt proves unreliable. | A failed or inaccurate result must still pass through recovery or rejection. |

**Stream1** separates entries with both endpoints retained from inputs to the eliminated wiring. It refreshes the retained coefficients and compares the other inputs byte for byte. When those match, it can reuse the wiring contribution and repeat just the required subtractions. When recovery changes eliminated diagonals, it must recompute that work. A flat scaling pass and compact indices for short rows reduce the cost of equilibration and checking. Each row still participates.

In one calculator recording the wide path kept **3,081 of 9,366 rows** in the factored system. The eliminated inputs matched on 1,962 of 2,242 transitions. On the remaining 280, recovery changed all 6,285 eliminated diagonals. Reusing the old wiring contribution unconditionally would solve a different circuit.

## 4. Schedule factorization work

- **Nested16.** On the first suitable wide refactor, [nested ordering](../../tools/experimental/pivot5/native/c/nested.h) can try a [16-region partition](../../tools/experimental/pivot5/native/c/nested_graph.h). It groups interiors before shared boundaries to limit new entries. The candidate requires one eligible block, 1,536–6,144 reduced rows, at most eight entries per row on average and at least 1.5 million estimated lower-factor reads through upper-factor dependencies. Keep it only if valid and estimated work falls at least 15%. If the restricted pivot layout fails, discard it and allow ordinary pivoting.
- **Eight-column groups.** The [numeric refactor](../../tools/experimental/pivot5/native/c/refactor_klu.c) records dependency-safe column work for a validated layout. Groups of up to eight columns improve data reuse. Each column still respects its predecessors. Group size and thread count are independent.
- **Shared8 and Split24.** The solver considers parallel work when the column plan reaches a separate threshold of one million estimated work units. Workers process private tasks, then claim shared tasks. In the last 24 shared tasks, expensive eight-column groups can split into two four-column tasks. This reduces the time other workers spend waiting for a final group.
- **Multiple networks.** A library-wide pool accounts for active callers and lends up to seven helpers, targeting eight execution lanes including callers. Each matrix owns its scratch space. Workers handle numerical work only. The pool limits extra workers even when several networks ask at once. It cannot limit callers created outside the library. Callbacks drain before buffers are reused or released. A small job, a single available CPU or an unavailable pool can leave execution serial. The [Linux pool](../../tools/experimental/pivot5/native/c/linux_pool.h) uses the calling thread's available CPU mask at startup.

A large node count alone does not predict parallel speedup. Many yard ticks can reuse a matrix. A smaller transistor circuit may change its coefficients dozens of times in a single substep.

## 5. Check a linear solution before using it

The [sparse writer](../../tools/experimental/pivot5/native/c/sparse.c), [KLU kernel](../../tools/experimental/pivot5/native/c/klu_kernel.c) and [refactor path](../../tools/experimental/pivot5/native/c/refactor_klu.c) validate the matrix layout, indices, permutations, factor status and finite values. Scaling helps the solve. The original unscaled equations decide whether the result is usable.

- Solve with current coefficients and the current right-hand side. A previous certified vector can seed a correction when still eligible. This permission is consumed before the attempt so an error cannot authorize later reuse.
- Reconstruct eliminated nodes. Compute the row residual `r = b − Ax` with the [winding terms](../../tools/experimental/pivot5/native/c/full_low.h) where applicable. The relative row check uses a scale based on `|b| + Σ|aᵢxᵢ|` and a bound of four times double machine epsilon times that scale. Small winding terms must survive cancellation. Compact row indices and guarded reuse of [unchanged row work](../../tools/experimental/pivot4/native/c/step_error.h) reduce repeated reads.
- If necessary, solve for a correction, recheck the original equations and allow a fresh factorization with different pivots. Reduced or restricted attempts can fall back to the full system. A final refinement has a bounded budget. A failed check cannot publish a stale vector.

This check answers **whether the linear equations for one trial were solved accurately**. A transistor changes its current when that trial voltage changes. A second check has to establish that the device currents actually balance at the proposed voltages.

## 6. Recover from difficult switching

The [native nonlinear loop](../../tools/experimental/pivot5/native/c/solver.c) starts from the available state, evaluates the devices, solves for a Newton update and tests how much of that update to take. A voltage step that crosses a junction's steep operating region can make the current imbalance worse. Repeated tiny steps can also run out the iteration budget.

| Mechanism | What it does | Safeguard |
| --- | --- | --- |
| Trial checking | Reuse a previously evaluated norm only when the state and right-hand side still match after callbacks, the matrix revision agrees and the floating-point environment permits it. | An exposed buffer or another change prevents reuse. A quick rejection hint cannot authorize acceptance. |
| Short steps and progress memory | Track reductions in imbalance, repeated setbacks and severe cuts within one substep. Each halving resets a progress clock. A drop below 1/256 of the entry norm records substantial progress. | Avoid restarting productive searches or pulling a cold start back to an unconfirmed state. The record expires with the substep. |
| Shared returns and Polish1 | A common return can add up the errors of hundreds of devices. After repeated failed backtracks, a bounded move may improve the individual devices while the total briefly rises. | A near-limit result can receive an extra Newton correction when the budget permits. The aggregate return still has to balance. |
| Sustained recovery | On eligible searches, try a bounded change of direction or shorten an overshoot. A verified ideal source holding a return at zero can allow a temporary increase in the worst error while the other rows improve. | Verify the reciprocal source stamps. Keep the return equation in the final check. The late intervention requires a 16-iteration stall window. Eligible long recoveries return to ordinary Newton for the last fifth. |
| Small-circuit late trial | On either backend, [LateTrial](../../src/main/java/np/LateTrial.java) may offer one candidate at iteration index 128. [LateInputs](../../src/main/java/np/LateInputs.java) reconstructs a known circuit with at most 128 rows and 64 transistors, including the already stamped capacitor history. | Unknown hooks, edits or incomplete inputs decline the offer. [LateDirection](../../src/main/java/np/LateDirection.java) spends at most 67 iterations from the existing allowance, leaving room to re-evaluate. Work is charged even on an unsuccessful attempt. |
| Last evaluated trial | The [Java trial guard](../../src/main/java/org/cha0scollective/wwpg/mixin/PgJavaTrialMixin.java) and native loop check the actual final evaluated state. | Finite values, configured convergence checks and the existing iteration budget still apply. |

The progress rules use electrical evidence. They do not look for a calculator key, a particular tick or an inverter voltage. Structural eligibility and solver settings still matter. For example, the native long-search logic checks for sufficient iteration budget and excludes unsafe conditions such as externally exposed residuals, changing structure or specialized winding precision.

Three different tests appear in the records. The linear check limits rounding error in a matrix solution. The nonlinear solver checks PG's convergence conditions. The **100 nA independent audit** reconstructs currents for particular recorded fixtures. It applies to those experiments. The runtime retains PG's settings. Multiple switching sequences can still satisfy local equation checks.

## 7. Commit results once

[ServerElectricalSchedule](../../src/main/java/org/cha0scollective/wwpg/bridge/ServerElectricalSchedule.java) and [PgPowerOutcomeMixin](../../src/main/java/org/cha0scollective/wwpg/mixin/PgPowerOutcomeMixin.java) distinguish the numerical outcome from PG's startup mask. A trial is provisional. Committing or discarding it must preserve the order seen by device hooks.

| Outcome | Consequence |
| --- | --- |
| Accepted substep | Advance the applicable history and accumulate samples for the frame. Publish usable results once the required samples are complete. |
| Confirmed PG warm-up | PG consumed its pending startup hold even though the numerical solve succeeded. Ordinary held readings stay unavailable. The battery exception below is narrow. |
| Rejected solve | Discard provisional results. Suppress invalid aggregate heating, keep affected readings unavailable and use the existing recovery or rollback path. An unsuccessful attempt inside a subsequently accepted solve is a retry. |

[Plain wire batching](../../src/main/java/org/cha0scollective/wwpg/experimental/PlainWireBatch.java) reads a compact set of required rows in sorted order and preserves the original hook slots for thermal and other updates. [SolvedRows](../../src/main/java/org/cha0scollective/wwpg/experimental/SolvedRows.java) checks solver and row ownership, live assignments and usable network state. A missed check uses ordinary reads. Custom callbacks keep their order.

[Tick power](../../src/main/java/org/cha0scollective/wwpg/experimental/PgTickPower.java) samples simultaneous current and voltage. At equal substep spacing, the applicable frame value is the arithmetic mean of the individual powers. For example, two samples of +10 V at +2 A and −10 V at −2 A both deliver 20 W. Multiplying the two means would give zero.

- The [PG multiblock battery](../../src/main/java/org/cha0scollective/wwpg/mixin/PgBatteryPowerMixin.java) uses mean `−I × V` with PG's sign convention and mean `I²R` for heating. A numerically successful first warm-up sample stays provisional until the scheduler confirms the frame and the remaining samples are usable.
- The [PG energy meter](../../src/main/java/org/cha0scollective/wwpg/mixin/PgEnergyMeterMixin.java) uses the mean of series current times shunt voltage difference. The shunt retains its own thermal calculation.
- Network changes, out-of-order or missing samples and nonfinite values invalidate the accumulation. The affected battery update is held or the meter skips the increment. The one-step path and PG's capacity, conversion and notification rules remain in place.

## 8. Prepare mixed networks and restore wiring

[WorldBridge](../../src/main/java/org/cha0scollective/wwpg/bridge/WorldBridge.java) separates reusable descriptions from live results. It validates the identities and properties needed for a binding, refreshes sample locations after reference selection and discards stale descriptions on rebuild. Stable CEE bindings also avoid clearing and filling a second node map on every successful tick. [ReferenceIslands](../../src/main/java/org/cha0scollective/wwpg/bridge/ReferenceIslands.java) partitions connected sides during preparation. Separate transformer windings can have their own voltage references without acquiring a conductive connection.

[Terminal lookup](../../src/main/java/org/cha0scollective/wwpg/wiring/Terminals.java) can reuse an already loaded chunk for nearby reads. [NativeApiReadings](../../src/main/java/org/cha0scollective/wwpg/extension/NativeApiReadings.java) reuses frame slots with identity checks and a lookup fallback when bindings move. Waveform samples, unavailable results and end-of-frame failure handling still matter. This work reduces lookups without assuming a block entity, a pin or a row will stay valid after a rebuild.

**Factory-light split.** PG can temporarily attach only one endpoint while a line is being rebuilt. WWPG checks both live endpoints, holds the incomplete connection and retries the saved span on a later frame. It avoids creating a connection back to the same pin. The [split tests](../../src/gameTest/java/org/cha0scollective/wwpg/gametest/FactoryLightWireGameTests.java) exercise both orders and check electrical continuity beyond the split.

**Yard.2 restoration.** Many `nodeHolderAdded` calls can walk the same restored network from different roots within one tick. The optimization reuses proof of a completed walk only under all of these conditions.

1. [RestorationWalk](../../src/main/java/org/cha0scollective/wwpg/wiring/RestorationWalk.java) is in the server restoration window, on the same thread, level and tick. An original full traversal has already established coverage. Planning is bounded to four attempts and walks of 64–32,768 endpoints.
2. [OwnerCheck](../../src/main/java/org/cha0scollective/wwpg/wiring/OwnerCheck.java) recognizes PG 0.6.2 with CEE 1.1.4 or 1.1.5 and the relevant implementations. It checks loaded chunks, pending block entity data, block states, owners and live pin identities. Only verified cases such as supported panels, state-derived CEE terminals and specific PG resistor or circuit-board endpoints qualify.
3. [RingCoverage](../../src/main/java/org/cha0scollective/wwpg/wiring/RingCoverage.java) and the walk checks verify membership, ordered adjacency, linked state and coverage from the new root. The supported shapes include trees and vertex-disjoint cycles. Unresolved work, protected API endpoints, reentry, uncertain topology or a changed connection take the full path.
4. Only the redundant traversal can be skipped. Required root migration and split handling still run. The proof expires at the tick boundary. Ordinary edits never acquire a persistent shortcut.

## Where to verify behavior

The [GameTest source directory](../../src/gameTest/java/org/cha0scollective/wwpg/gametest/) contains focused examples. This is a source map, separate from the [record of executed checks](PIVOT_RESULTS.md).

| Concern | Tests to inspect |
| --- | --- |
| Stamps, temperature and recovery boundaries | `BjtStampGameTests`, `BjtThermalGameTests`, `BjtLateSearchGameTests`, `BjtLateDeclineGameTests` |
| Switching and energy | `PgGroundingGameTests`, `PgContactorPulseGameTests`, `PgTickEnergyGameTests` |
| Rebuilds and endpoints | `FactoryLightWireGameTests`, `MatrixOwnershipGameTests`, `CoupledNodeRemovalGameTests`, `SolverEndpointGameTests`, `AuditEndpointGameTests` |

Some names reflect the implementation's history. Source files under `c76` or `pivot4` still supply shared code. Use the [loaded library hash](../../tools/experimental/pivot5/README.md#identify-the-native-build) to identify the running backend.

| Diagnostic | What it establishes |
| --- | --- |
| [`WWPG C40 model handling active`](../../src/main/java/np/ProbeOutput.java) | The first eligible device binding was created. The message appears once. It does not count reduced solves or workers. |
| [`WWPG Pivot3 confirmed a reduced solve against the original equations`](../../src/main/java/offline/OrderedStamps.java) | The optional `-Dwwpg.pivot3.report=true` diagnostic confirmed a reduced solve on the small ordered path. Its absence says nothing about wide reduction. |
| [`Loaded guarded PG native solver`](../../src/main/java/org/cha0scollective/wwpg/mixin/NativeResourceMixin.java) | The server loaded the library in the logged hash directory. This identifies the binary independently of the model names. |
