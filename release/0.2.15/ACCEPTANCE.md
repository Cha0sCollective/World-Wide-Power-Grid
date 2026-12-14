# WWPG 0.2.15 release acceptance

The tested unload-fix source is `80f9eb7db21024c6dd568461e6a5685b8accd02c`.
Both acceptance lanes used the same gameplay jar, with SHA-256
`7a986fed3894eb203dae4a6a3a188dd9f94410b4e7e96d90bfa5e33db6c50190`.
The versioned 0.2.15 release jar has SHA-256
`0930b44cc6a3e838275f372e72fe5c7989b6f1cd7c1ba617d6e3c580a4124854`.
The package comparison verified that only declared version metadata changed
in the gameplay and GameTest jars. Both API 1.0.0 jars are byte-identical.

- [GitHub headless acceptance](https://github.com/Cha0sCollective/World-Wide-Power-Grid/actions/runs/47986139144)
  passed all 258 entries across Windows and Ubuntu 24.04, Native and Java,
  and BASE and ADDONS. The release reuses those original results.
- A fresh local Windows run passed all 12 graphical scenarios on Native and
  Java. It used the exact checked world exports and covered integrated play,
  two-client synchronization, the extracted SDK starter and clean shutdown.
- The stack used Minecraft 1.21.1, NeoForge 21.1.266, Power Grid 0.6.2,
  Create: Electro Energetics 1.1.4, Create 6.0.10 and Architectury 13.0.12.
  The graphical fixtures used one electrical substep. Normal play uses the
  [recommended timing](../../docs/INSTALL.md).

The three playable world archives received updated release labels. Their saved
world data matches the checked exports. The original 14,650-node benchmark
also received updated labels. This campaign did not measure its performance.

Short pulses can still deliver less power during chunk transitions or solver
warm-up. Measurements remain unavailable when the circuit cannot provide an
accepted reading.
