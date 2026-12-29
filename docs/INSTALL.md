# Install and try WWPG

The current CEE 1.2 alpha is **`0.2.17-dev.cee120.1`**, integrating the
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

WWPG lets stationary equipment from **Create: Electro Energetics (CEE)** and **Power Grid (PG)** share power and wires. You can run mixed factories, use either mod's handheld meters, and control equipment with panels and circuit boards.

This guide targets the **`0.2.17-dev.cee120.1`** alpha for
CEE **1.2.0-132**. Use the supplied gameplay jar and copies of your saves.
The [readiness record](developer/CEE_120_READINESS.md) records this candidate's
passing full headless campaign and exact inputs. Graphical acceptance remains
pending for this candidate.

The [published `.12` alpha guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.12-dev.cee120.1/docs/INSTALL.md)
retains its NeoForge 21.1.262 / CC:Tweaked 1.120.2 inputs and 286-job result.
WWPG 0.2.17 is the stable release for CEE 1.1.5; use its
[stable installation guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.17/docs/INSTALL.md)
for ordinary play. See [supported content](SUPPORT.md).

## Required versions

Use this development dependency set, with the same mod versions on the server and every client. Use Java 21.

| Dependency | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 |
| Create | 6.0.10, published NeoForge 1.21.1 jar |
| Create: Electro Energetics | 1.21.1-1.2.0-132 |
| Power Grid | Minecraft 1.21.1, 0.6.2 |
| Architectury API | NeoForge 13.0.12 |
| WWPG | 0.2.17-dev.cee120.1 |

Power Dock 0.3.0-preview and Sable 2.0.5 are optional for moving connectors.
The published `.8` alpha's wire-coordinate checks also cover CEE 1.1.3 and 1.1.4; those are
additional compatibility observations. See [Version compatibility](VERSION_COMPATIBILITY.md).

The published `.14` alpha includes Stationary Yard and API Workshop exports
that passed its headless campaign and exact-archive reopens. Those archives
retain their original identities and have not been retested on this candidate.

Use the full Create release jar. The [historical .8 alpha verification download](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.10-dev.cee120.8/wwpg-0.2.10-dev.cee120.8-verification.zip) records its dependency versions, checksums and limited test scope. WWPG does not include these other mods; download and install them separately.

No experimental JVM flags are needed. Keep PG at **16 electrical substeps** as shown below.

## Optional computer-control profile

To control circuits with computers, also install **CC;CPG: Pinout 0.2.1** and **CC:Tweaked 1.121.0** on the server and every client. Use the **Stationary Test Yard — Pinout** world for its ready-made programs. These two mods are optional for ordinary WWPG factories; [Pinout downloads](../release/optional-artifacts.json) and [the current CC:Tweaked input](../tools/test-suites.json) identify the exact files.

Use CC:Tweaked 1.121.0 with NeoForge 21.1.266 for this development candidate.
Older-loader compatibility checks retain their separate 1.120.2 input.

## Installation

1. Download `wwpg-0.2.16-dev.cee120.1.jar` from the [alpha release](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.16-dev.cee120.1). For the published `.15` alpha, follow [its versioned guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.15-dev.cee120.1/docs/INSTALL.md).
2. Put it and the required dependency jars in the instance's `mods` directory.
3. Launch once to generate configuration, then stop the game or server.
4. In `config/powergrid-server.toml`, edit the existing solver settings to the values below. Keep the other PG solver settings at their defaults.
5. Restart and load a supported circuit or one of the downloadable worlds below. If you have operator permission, `/wwpg` shows which power-calculation engine is running.

```toml
solverBackend = "NATIVE"
multiTicks = 16
```

These settings use PG's native power-calculation engine and 16 electrical steps per game tick, matching the recommended development configuration. Leave CEE's `microTicks` at its default of 1. PG controls the electrical timing when WWPG is installed. WWPG logs a warning at startup if PG is set to a value other than 16 or 32, or if CEE's value has changed. If you see the warning, check `config/powergrid-server.toml`, set `multiTicks = 16`, restore the CEE default, and restart.

Wire batching, bounded saved-wire restoration and the other retained control
optimizations are enabled by default. No extra launcher arguments are required.
The restoration allowance reduces work between yields; it cannot guarantee a
fixed maximum tick time. The 14,650-node benchmark has no reliable 20 TPS
certification. The [circuit library](CIRCUIT_LIBRARY.md) describes the twelve
added release fixtures and their controls.


## Native solver requirements

WWPG supplies a guarded build of PG's native engine, using the same PG 0.6.2 interface and electrical settings. It rejects unsafe failed calculations and reports unavailable readings until the circuit recovers. **Install PG 0.6.2 only**; no older PG mod jar is needed.

WWPG loads its verified engine from a checksum-named folder inside `.pg-native` in the game's working directory. Existing administrator-installed files are preserved. The bundled engine is required for these safety checks; a load failure disables native support and reports the problem. PG and native-library licenses remain included.

| Tested native platform | Requirement |
| --- | --- |
| Windows | x86-64 with AVX2 |
| Linux | x86-64 with AVX2; release testing uses Ubuntu 24.04. Other distributions remain unverified. |

PG can also calculate power with its Java engine, and both engines are supported. Both engines passed this candidate's full headless campaign; earlier results remain attached to their named releases. An operator can use `/wwpg` to check which one actually loaded. Selecting `NATIVE` in the file does not guarantee that your system can run it.

## Wires and tools

Use each mod's wire, spool and cord tools as usual. Both wire systems can connect supported terminals from either mod. Length limits, material costs and cutting still follow the mod that supplied the wire. PG cords use sockets, junctions and split ends; a hidden cord connection is not an attachment point for bare wire. [The wiring guide](STATIONARY_WIRING.md) covers duplex cables, decorations and bulb repairs.

When you hold a PG wire, a registered Gauged wire or the PG multimeter in your
main hand, a CEE panel's cover opens to reveal its terminals. Aim at a pin to see
its native highlight and label. Connect or measure from the front of the panel;
walls and normal reach limits still apply. Wiring and probe clicks leave switches
and other CEE controls alone. Put the tool away to operate those controls normally.

## Handheld meters

- **Power Grid multimeter, voltage:** right-click two accessible terminals to attach the probes. These can be CEE terminals, PG terminals, or one of each. Walk around a machine if its other terminal is on the back. Shift-right-click releases the probes.
- **Power Grid multimeter, current:** right-click a wire from either mod. Selecting a wire switches to current mode; selecting a terminal switches back to voltage mode.
- **CEE clamp meter, current:** hold right-click while aiming at a wire from either mod. Release right-click or look away to stop measuring. A clamp measures a wire's current, not a terminal's voltage.

## Upgrading an existing world

Stop the game or server, back up your world, and use a copy for testing this candidate. Replace the older WWPG jar on the server and every client. Keep only one WWPG gameplay jar in `mods`; ordinary play does not need the `-gametests.jar` companion. Use the listed solver settings and matching dependency versions on the server and clients. Earlier published world exports have not been revalidated for this candidate.

An update cannot restore wires or charge that an older version already lost and saved. The original beta.1 example also has an underpowered heater; use the current Stationary Yard or revised small example for a working burner demonstration.

## Diagnostic commands

These diagnostic commands require operator permission level 2:

| Command | What it shows |
| --- | --- |
| `/wwpg` | Which power engine is running and whether circuits are being calculated |
| `/wwpg errors` | Recent compatibility errors, with timestamps |
| `/wwpg topology` | Recent connection changes and the devices involved |
| `/wwpg at x y z` | A block's terminals, voltages, loading state and any reason it cannot participate |

## Download a world to try

Download the [example-worlds bundle](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.16-dev.cee120.1/wwpg-0.2.16-dev.cee120.1-example-worlds.zip) and extract it. Its `worlds` folder has one combined `wwpg-0.2.16-dev.cee120.1-stationary-yard.zip`. It includes the ordinary yard and the computer stations. Install CC:Tweaked and Pinout on the server and every client before opening it; ordinary factories still do not require those optional mods.

Extract the named save folder into your instance's `saves` directory. Goggles and tools are at spawn. Try switching the factory lamps, watching the pump and heater, changing transformer voltages, or operating panels and boards. The [station guide](STATIONARY_YARD.md) explains what to do, what you should see and how to reset each example.

The download keeps connected wires, Nether links and the Pinout edition's computer programs. Loose construction wire drops are cleaned up before export; wires you break during play still drop normally.

## Large benchmark yard

The same bundle also contains `wwpg-0.2.8-benchmark-14650-nodes.zip`.
This is the original heavy mixed workload, separate from the playable Stationary Yard.
Read the [benchmark guide](BENCHMARK_YARD.md) before opening it. Its actual size is
14,650 electrical nodes; it is not certified to run at 20 TPS.

## Extension API Workshop

The [example-worlds bundle](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.16-dev.cee120.1/wwpg-0.2.16-dev.cee120.1-example-worlds.zip) also contains `wwpg-0.2.16-dev.cee120.1-api-workshop.zip` and its Pinout edition in `worlds`. This separate world requires both example add-ons from the bundle's `workshop-mods` folder on the server and every client:

- `wwpg-api-example-1.0.0.jar` — general API machines
- `wwpg-upstream-api-example-1.0.0.jar` — native panel and board extensions

The Pinout edition also requires the two optional mods above. Its eleven Workshop stations are the same; computer demonstrations live in the Pinout Stationary Yard. Ordinary factories do not require either example add-on.

Extract the named save folder into `saves`. Spawn is `(9004,64,8995)` and the tool chest is `(9000,64,8997)`. Wear goggles and follow the white paths. Empty-hand right-click on an API block prints readings; sneak-click changes its setting. The [Workshop guide](EXTENSION_API_WORKSHOP.md) gives expected outputs and resets. Keep a clean copy before destructive experiments.

If the PG design editor's name field or buttons are cut off, open **Options → Video Settings → GUI Scale** and reduce the scale. GUI Scale 2 displays the complete editor in a 1280 × 720 window.

If a terminal is still loading or its old wires await retirement, the wire tool displays **Device is loading. Try again in a moment.** Wait for the area to finish loading, then retry.

To write your own add-on, follow the [developer API guide](EXTENSION_API.md). Players need the ordinary WWPG jar and the two example mod jars for this world. Keep API, source and Javadoc jars out of `mods`.

## Historical small example

The older [panel-relay example](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.1.0-beta.2/wwpg-0.1.0-beta.2-example-v2.zip) is a smaller demonstration. Extract `WWPG Example - Panel Demo/` into `saves`; it appears as **WWPG - Panel Relay Demo**. The unchanged download keeps its beta.2 filename and was last verified with 0.1.0-beta.5. Use the current Stationary Yard for the candidate demonstration.

Spawn is at `(8, 64, 16)`:

- **Northern circuit:** the CEE panel controls a PG board containing a relay and capacitor. The relay routes a separate 300 V PG supply to two CEE lamps, mounted on green and red blocks and labeled **RUNNING** and **OFF**. The lamps' power passes through the board's contacts.
- **Southern circuits:** a 300 V PG source powers CEE lighting and a water pump connected to Create tanks and pipes. A separate 600 V PG source powers the CEE heater beneath a Create basin; after warming up, it reaches usable burner heat.
- **Tools at spawn:** the chest at `(6, 64, 16)` contains both meters, both wire tools, and Create's Engineer's Goggles.

To test the panel and board, right-click **Factory enable** with an empty hand:

1. **Switch on:** the green **RUNNING** lamp lights and the red **OFF** lamp goes out.
2. **Switch off:** the capacitor keeps the green lamp on for roughly three seconds. Then green goes out and red lights.
3. **Switch on again:** green returns after a short charging delay and red goes out. Repeat as often as you like.

With goggles on, the panel shows about **18.4 V** at the board's relay coil and **0.15 A** through the panel while on. The active lamp branch draws about **0.30 A**. The panel's stock meter needles move very little at these readings; use the numeric tooltip or the obvious lamp changes. Signs identify the controls and outputs in the world.

[The historical check record](../release/examples/panel-relay-v2/) documents this revision. Its small circuits do not establish large-server performance.

## Pinned upstream behavior

PG's portable battery charges a native energy item. Its placed block does not discharge into a wired circuit as a voltage source; use CEE's accumulator for reversible circuit storage.

In the pinned CEE 1.1.3 tests, the creative battery's AC mode produces a 20 Hz waveform despite its frequency selector. WWPG preserves that behavior. A PG AC source or driven CEE alternator provides other frequencies.

## Optional CIO and Sable compatibility

WWPG 0.2.17 retains support for the verified CIO 0.1.240-experimental inverter. Connect its
labelled DC input and AC outputs with the usual tools; its native controls still
apply. Redundant CIO grid couplers stay physically saved but do not transfer
power. Replace them with direct wiring when updating a build; see
[CIO integration](CIO_COMPATIBILITY.md).

Sable terminal targeting was checked with Sable 2.0.5 and Companion API 1.6.0.
Aim and connect with the normal PG/Gauged tools. This corrects coordinate picking;
it does not establish general support for every moving electrical assembly.
