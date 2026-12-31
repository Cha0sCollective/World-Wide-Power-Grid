# World-Wide Power Grid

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
Follow the [development installation guide](docs/INSTALL.md).

**WWPG lets Create: Electro Energetics (CEE) and Power Grid (PG) work together in the same stationary factory.** Either mod can power the other's supported equipment using their native wires, controls and tools.

**[Previous CEE 1.2 alpha: 0.2.12-dev.cee120.1](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.12-dev.cee120.1)**
targets CEE 1.2.0-132 on the WWPG 0.2.12 baseline. It retains the electrocution,
contact-reading, stock transformer-voltage and wiring fixes, and quiets the
expected warning for WWPG's intentional ideal transformer models.
All **286 full headless jobs** passed on Windows/Linux, Native/Java and
BASE/ADDONS. This is an experimental alpha with an owner-approved graphical
acceptance exception. Follow the [published alpha installation guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.12-dev.cee120.1/docs/INSTALL.md) and
[publication record](release/0.2.12-dev.cee120.1/README.md).
Earlier [.3](release/0.2.11-dev.cee120.3/README.md) and
[.8](release/0.2.10-dev.cee120.8/README.md) alphas retain their original artifacts
and test scope.

**[WWPG 0.2.17](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.17)** for Minecraft 1.21.1 and NeoForge. For CEE 1.1.5, follow the [stable installation guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.17/docs/INSTALL.md) for the required mods and settings. Extension API **1.0.0** is unchanged.

0.2.17 reduces server stalls when wiring and editing troughs, breaker panels and control assemblies with Power Grid Modernized 0.142.0 and Power Grid 0.6.2. Modernized is optional. Keep PG at 16 electrical substeps. See the [acceptance record](release/0.2.17/ACCEPTANCE.md) for the verified behavior.

## What you can do

- Generate electricity, charge storage, run motors and pumps, light a factory and heat processing equipment across both mods.
- Build transformer and variac circuits, regulate voltage, use FE converters and send power through stationary Nether-transformer links.
- Wire, measure, switch and protect mixed circuits. Both handheld meters work across the two wire systems.
- Build and reuse saved circuit-board designs, use all 28 built-in PG board components and all 11 built-in CEE panel attachments, and repair native bulbs and fuses.
- Optionally add CC;CPG: Pinout 0.2.1 and CC:Tweaked 1.121.0 to control eight pins and read signed voltages with the add-on's native Lua API.
- Develop new stationary machines and instruments with the public API, or try its example machines, storage, panel attachment and board component in the API Workshop.

The [support list](docs/SUPPORT.md) gives the equipment and workflows covered by this release. It also explains each mod's built-in limits.

## Try the worlds

Open the combined **Stationary Test Yard — Pinout** from the [release downloads](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/tag/0.2.17). It includes the ordinary yard and the computer stations, and requires CC:Tweaked and Pinout. Each supported native behavior has a checked exhibit or assembly/repair workflow. Signs and books explain controls, readings and resets. Goggles and tools are at spawn. The [yard guide](docs/STATIONARY_YARD.md) points to transformers, gauges, boards, panels, storage, processing and the playable Nether route.

The three demonstration saves, the original [14,650-node benchmark](docs/BENCHMARK_YARD.md) and the optional Workshop mods are in **wwpg-0.2.17-example-worlds.zip**.
Players can download the mod jar directly; the developer SDK and verification
archive are separate optional downloads.

The separate **Extension API Workshop** has eleven stations demonstrating nine new machine models, a CEE storage indicator and a PG shunt board. Install both supplied example add-ons for this world. Its [guide](docs/EXTENSION_API_WORKSHOP.md) explains how to switch loads, change voltage, discharge storage and check readings. Ordinary factories need only WWPG and its upstream dependencies.

## Release status

Stable 0.2.17 qualification on CEE 1.1.5 covers 258 headless checks and 12 separate Windows client scenarios. They verify mixed factories, chunk reload, native tools, exact exported worlds, clean saves and real two-client play. This CEE 1.2 candidate requires separate acceptance. See [current status](docs/STATUS.md) for coverage and [release records](release/README.md) for evidence.

Existing 0.1.0-beta.5 and 0.2.2 prerelease worlds remain compatible. Focused CEE train checks cover actual movement across overhead contacts, meter recovery and dimension-owned state. Other moving contraptions, train dimension travel, train audio, broader mod-version support and large-server testing remain outside that coverage.

## How it works

Power Grid calculates the shared circuit's voltage and current. CEE keeps its machines, appearance, controls, heating and damage behavior. You connect the mods' terminals directly with their usual wire tools.

PG's native solver is the default on Windows and Linux. WWPG supplies its missing native files; install PG 0.6.2 as directed in the [installation guide](docs/INSTALL.md). The Java alternative receives the same functional checks.

## Documentation

| Reader | Start here |
| --- | --- |
| Players and server owners | [Installation and worlds](docs/INSTALL.md) |
| Anyone checking coverage | [Supported content](docs/SUPPORT.md) and [current status](docs/STATUS.md) |
| Maintainers | [Development and test commands](docs/DEVELOPMENT.md), [contributing](CONTRIBUTING.md) |
| Add-on developers | [Extension API contract and SDK](docs/EXTENSION_API.md), [independent examples](examples/), [API Workshop](docs/EXTENSION_API_WORKSHOP.md) |
| Reviewers checking release evidence | [Current acceptance](release/0.2.17/ACCEPTANCE.md), [release records](release/README.md), [changelog](CHANGELOG.md) |
| Anyone reporting a security issue | [Private reporting instructions](SECURITY.md) |
| Readers evaluating the long-term design | [Product specification](SPEC.md) |

The [documentation index](docs/README.md) separates current guides, developer references and archived release history.

## Upstream projects and licensing

WWPG builds on [Create: Electro Energetics](https://github.com/george8188625/Create-Electro-Energetics) and [Power Grid](https://github.com/patryk3211/PowerGrid). Each upstream mod retains ownership of its content and native gameplay.

**WWPG is open source under the [MIT License](LICENSE).** You can use, modify, fork, and redistribute WWPG, including in modpacks, while keeping its copyright and license notice. Contributions are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md).

The MIT license also applies to WWPG's own code and documentation in **0.1.0-beta.1**. The original published jar retains its older “All Rights Reserved” metadata label; current builds declare MIT and include the license. Bundled PG native resources retain their [Apache 2.0 license](src/main/resources/META-INF/POWER-GRID-LICENSE.txt) and [attribution notice](src/main/resources/META-INF/WWPG-NATIVE-NOTICE.txt). Other dependencies retain their own licenses.
