This WWPG 0.2.17 alpha adds support for [TFMG-CEE 1.3.4-beta](https://github.com/ShallowAssumption/Create-TFMG-CEE/releases/tag/v1.3.4-beta) alongside Power Grid on CEE 1.2.0 build 132. **Test on a copy of your world.** The fork removes some original TFMG content. All 286 required headless checks passed across two runs. TFMG-CEE passed separate checks on both solvers. Graphical acceptance has not been run.

- Power TFMG-CEE bulbs, traffic lights, freezers, polarizers and electrode holders with Power Grid sources and wires.
- Wire the large switch using one visible post on each half. Closing the arm now completes the circuit with CEE or Power Grid wires.
- Fixed a Linux Native solver issue that could leave capacitors discharged when a diode switched from blocking current to conducting it.

## Download

**For ordinary play, download the mod jar and install the required upstream mods.**

| I want to… | Download |
| --- | --- |
| Install WWPG | [Mod jar](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.17-dev.cee120.4/wwpg-0.2.17-dev.cee120.4.jar) |
| Try ready-built circuits | [Example worlds](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.17-dev.cee120.4/wwpg-0.2.17-dev.cee120.4-example-worlds.zip) |
| Develop an add-on | [Developer SDK](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.17-dev.cee120.4/wwpg-0.2.17-dev.cee120.4-developer-sdk.zip) |
| Inspect test records | [Verification archive — optional; not needed to play](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.17-dev.cee120.4/wwpg-0.2.17-dev.cee120.4-verification.zip) |

## Install

Use Minecraft 1.21.1, NeoForge 21.1.268, Java 21, Create 6.0.10, CEE 1.21.1-1.2.0-132, Power Grid 0.6.2 and Architectury 13.0.12. Set Power Grid’s `multiTicks` to 16. Match server and client mod versions. The combined Stationary Yard requires CC:Tweaked 1.121.0 and Pinout 0.2.1. Download TFMG-CEE separately if you use it.

[Installation guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.17-dev.cee120.4/docs/INSTALL.md) · [Supported equipment and limits](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/0.2.17-dev.cee120.4/docs/SUPPORT.md) · [Checksums](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.17-dev.cee120.4/wwpg-0.2.17-dev.cee120.4-checksums.txt)
