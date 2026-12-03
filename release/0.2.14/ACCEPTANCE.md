# WWPG 0.2.14 release acceptance

The tested source is `5074a3e812357853b5510d38184d40843f611bd5`.
The gameplay jar SHA-256 is
`53a70425e3925b97ee608f9f55f57fe1411d3c57537eaf2c1e73239e9303ed42`.

- Full headless acceptance passed all 258 entries on Windows and Ubuntu 24.04,
  covering Native and Java with BASE and ADDONS.
- All 12 Windows graphical scenarios passed, including integrated play,
  two-client synchronization and clean saves.
- The stack used Minecraft 1.21.1, NeoForge 21.1.266, Power Grid 0.6.2,
  Create: Electro Energetics 1.1.4, Create 6.0.10 and Architectury 13.0.12.
- The previous targeted schematic client and server checks used the same
  gameplay jar contents with the development version label on NeoForge
  21.1.262. Windows also ran all four schematic transform unit tests
  during preparation for this campaign.
- API 1.0.0 and both independent example jars match 0.2.13 byte for byte.

Rotated Power Grid wires line up with their terminal tabs. Some mirrored
terminal models can still draw their tabs away from an electrically
connected wire. The retained 14,650-node benchmark world carries updated
release labels. This campaign did not measure its performance.
