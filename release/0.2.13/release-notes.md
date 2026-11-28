WWPG 0.2.13 improves electrical error recovery and separates client and server terminal data during world shutdown.

- Failed electrical callbacks roll back incomplete updates. Readings stay unavailable until valid results return, and terminal removal checks that it is safe to proceed.
- Native allocation errors clear stale solver results and identify the failed operation. Startup logs explain which timing settings control the simulation.
- Each world owns its terminal cache, so an integrated server can stop without clearing the client’s terminal data.

## Download

**For ordinary play, download the mod jar and install the required upstream mods.**

| I want to… | Download |
| --- | --- |
| Install WWPG | [Mod jar](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.13/wwpg-0.2.13.jar) |
| Try ready-built circuits | [Example worlds](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.13/wwpg-0.2.13-example-worlds.zip) |
| Develop an add-on | [Developer SDK](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.13/wwpg-0.2.13-developer-sdk.zip) |
| Inspect test records | [Verification archive — optional; not needed to play](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.13/wwpg-0.2.13-verification.zip) |

## Install

Use Minecraft 1.21.1, NeoForge 21.1.266, Java 21, Create 6.0.10, CEE 1.1.4, Power Grid 0.6.2 and Architectury 13.0.12. Set PG multiTicks to 16. Match server and client mod versions.

[Installation guide](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/main/docs/INSTALL.md) · [Supported equipment and limits](https://github.com/Cha0sCollective/World-Wide-Power-Grid/blob/main/docs/SUPPORT.md) · [Checksums](https://github.com/Cha0sCollective/World-Wide-Power-Grid/releases/download/0.2.13/wwpg-0.2.13-checksums.txt)
