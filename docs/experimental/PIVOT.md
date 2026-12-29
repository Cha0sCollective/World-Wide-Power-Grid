# Pivot 5.12 Sustained + Yard.2

[Build and identify the jar](../../tools/experimental/pivot5/README.md) · [How the solver works](PIVOT_SOLVER.md) · [Measurements and limitations](PIVOT_RESULTS.md) · [Documentation index](../README.md)

**Experimental branch `dev/experimental-pivot`** · `0.2.17-experimental-pivot5.12-sustained-yard.2` · based on [WWPG 0.2.17](https://github.com/Cha0sCollective/World-Wide-Power-Grid/tree/0.2.17)

Pivot changes how WWPG calculates power and how it restores large networks. Power Grid (PG) still builds the circuit and schedules its electrical substeps. Create: Electro Energetics (CEE) equipment still connects through WWPG. You can use ordinary builds, without a benchmark helper or a special world.

## What changes from stable WWPG

| Area | What changes in this branch | What you might notice |
| --- | --- | --- |
| Native solver | Pivot uses KLU sparse factorization, removes eligible static wiring from the expensive part of a solve and groups independent work across up to eight threads. | Large transistor circuits can finish a solve faster. A changing load can make the solver return to the full matrix. |
| Transistor switching | The solver reuses repeated device arithmetic, keeps small conductance changes and changes its search when progress stalls. | Some difficult transitions now finish within the existing iteration budget. A switch can still take much longer than a settled tick. |
| Power and history | WWPG distinguishes a completed solve, a startup hold and a failed solve. Specific PG devices now use power sampled during the tick. | Charging, energy totals and heating can differ from a calculation based on the final reading alone. |
| Mixed networks | WWPG reuses validated terminal descriptions and reads eligible solved voltages in batches. It keeps transformer sides electrically separate and retries incomplete factory-light connections. | Readings can be unavailable while a circuit is being restored. Reconnected loads should draw power again. |
| Large saves | During restoration WWPG can recognize wiring that it has already checked in the same tick. | Loading a dense network can require fewer visits to the same terminals. Player edits still take the normal update path. |

The branch retains the [0.2.16 and 0.2.17 terminal improvements](../../CHANGELOG.md) for the optional Power Grid Modernized 0.142.0 add-on. They reuse fixed terminal IDs and layouts and reduce repeated controller lookups on conduit boxes, troughs, panels, chaseways and gear cells. Ownership, connections and readings still update live. The [stable equipment guide](../SUPPORT.md) describes the underlying integrations. The extension API remains at 1.0.0. Pivot does not add a world format or a separate solver selection to PG.

## Try it in a copied world

1. Make a separate instance and **copy your save**. Follow the [dependency list](../INSTALL.md#required-versions) for Minecraft 1.21.1, Java 21, PG 0.6.2 and CEE 1.1.5. Replace the stable WWPG jar with the [experimental jar](../../tools/experimental/pivot5/README.md#try-the-snapshot) in the test instance. Keep just one copy of WWPG on each side.
2. On the machine doing the simulation, use Windows or Linux x86-64 with AVX2. Linux also needs glibc 2.35 or newer. In `config/powergrid-server.toml` start with `solverBackend = "NATIVE"` and `multiTicks = 16`. Leave CEE `microTicks` at 1. Restart after changing settings.
3. Look for **World-Wide Power Grid (Pivot5 Gameplay Test)** in the mod list. Use `/wwpg` as an operator to check the active backend. Match the server log line containing `Loaded guarded PG native solver` to the [native hashes](../../tools/experimental/pivot5/README.md#identify-the-native-build).
4. Try the checks below. Keep the same load, source, settings and starting save when comparing builds. To reset a comparison, start again from a fresh copy. To go back to stable, use your original instance and untouched save.

**Two jars share this version string.** At `1d31503` the Windows library was Pivot 5.12 and the Linux library was Pivot 4.11k. From `b18c578` both native platforms use Pivot 5.12 Sustained + Yard.2. The Linux hash prefix changed from `472aa349` to `d9cbe17c`. Selecting Java uses PG's Java solver with the branch's applicable device and safety changes. It does not exercise KLU, matrix reduction or the native workers.

## Changes you can check in game

Use the required mods above for each check. The table identifies the devices to operate. These are ways to investigate a build, separate from the automated regression records.

| Devices | Try this | Expected result and reset |
| --- | --- | --- |
| PG switch and grounded load | Open and close a ground-side switch. Repeat with the wire endpoints in the other order. Add and remove the last explicit ground. | The circuit updates in either order. Check the load voltage and current, then restore the original ground and switch position. |
| PG contactor | Leave both poles open for more than 100 game ticks. Send a one-tick closing pulse and watch a load on each pole. | Both poles conduct on the first pulse. Release the control and check that both loads turn off. |
| PG transistor circuit | Switch a powered stage beside another stage that is slow to settle. Repeat from the same starting state. | A difficult solve elsewhere should no longer add a stronger shunt to the transistor. Check its output and any latched state. Reset the circuit before repeating. |
| PG multiblock battery and energy meter | Vary a load or reverse power during a tick with several electrical substeps. Watch stored energy and the meter total over a fixed interval. | Energy follows the power transferred over the interval. An incomplete set of usable samples must not create a new energy reading. Restore the starting charge and meter state from the copy. |
| PG factory lights with CEE wire | Break a span so the line splits, then reconnect it. Try both orders of selecting the endpoints. | The isolated section loses power. After reconnection check actual light output and current beyond the split. Leave the span connected and reload. |
| PG transformer and CEE loads | Energize the circuit, save, reload and operate a switch after the loads settle. | Readings should recover after startup, isolated windings should stay separate and the new switch position should take effect. Return the switch to its starting position. |

The battery change applies to the supported PG multiblock. The portable battery, potato battery and arbitrary add-on devices have their own behavior. The [device and solver notes](PIVOT_SOLVER.md) explain when each hook applies and how the solver handles missing information.

## What the results mean

The [measured build](PIVOT_RESULTS.md) had enough throughput for 20 ticks per second on the cooled inverter at 32 substeps on the tested host. The 14,650-node yard was close to the 50 ms tick budget on Windows and over budget in the Linux guest. On the calculator the answers agreed at 1, 16 and 32 substeps, but even at one substep a key release could stall the server. One substep was a diagnostic setting. Start with 16 for general use.

Pivot targets consistent electrical results and useful gameplay. Different step sizes, motor startup order and rounding near a switching point can change the timing of a transition. Agreement on a display alone cannot establish identical voltages, heat, stored energy or switching waveforms. The [known gaps](PIVOT_RESULTS.md#limits-and-open-questions) matter when evaluating a new circuit. Stable release acceptance covers the stable build only.

## Reporting a problem

Include the experimental version, native hash or Java backend, OS, PG and CEE versions, loader, substeps and whether the world was freshly loaded. Give the starting state, the action, what happened, what you expected and whether repeating from a fresh copy changes it. For a slow circuit, include the time to settle and separate ordinary ticks from switching or reloads. For an electrical discrepancy, include the two measurement terminals, current direction and any change in energy or heat. A small reproducible circuit helps distinguish timing, connectivity and solver failures.
