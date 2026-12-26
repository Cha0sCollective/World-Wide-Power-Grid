# WWPG 0.2.16 acceptance

The tested candidate was the Modernized level-cache prototype based on tag
0.2.15, recorded locally at `63dd0f586676b504a01f090e3c2f5203d938960d`.
It identified itself as 0.2.15 and differs from that published release.
The release gate compares every entry in the gameplay and GameTest jars.
Only the version fields and matching test dependency changed for 0.2.16.
Both lanes below are reused with their original execution identities.

| Jar | SHA-256 |
| --- | --- |
| Accepted gameplay | `277e66955772cd21653cc028712643046ad0d9937a2e244fbed59d70dec465ae` |
| Released gameplay | `a61106e2abeb15744872d426cc5e8f9e787ccfd4fc410cb010f6a0bbe2c8641e` |
| Accepted test companion | `a716f32277cef0b98afe9412c2a034faf0adac80704d15a5fa06f749aef3bec8` |
| Release test companion | `236cf1333ab668df30a9c0a015c5262bba1fc5e388f4960560be6a8a42584ea4` |

## Local acceptance

Both lanes used Minecraft 1.21.1, NeoForge 21.1.268, Create 6.0.10,
Power Grid 0.6.2 and CEE 1.1.5. Optional checks used Gauged Wires 2.2.0,
CC:Tweaked 1.121.0, Pinout 0.2.1, Power Components 1.3.0 and the SDK examples
where applicable.

- Headless passed 258/258 on Windows and Ubuntu 24.04, Native and Java,
  BASE and ADDONS. An earlier attempt failed because the custom-terminal
  fixture bypassed cache eligibility. The test now uses the production
  selector. The complete passing attempt used the same gameplay jar.
- Windows graphical acceptance passed 12/12, including integrated and
  two-client Yard and Workshop sessions, BASE Workshop and extracted starter
  on both solvers. All clients and dedicated servers exited cleanly. One
  Native multiplayer Yard solve was rejected during warm-up, also observed
  in 0.2.15. Subsequent synchronization checks passed. The cause remains open.
- The three accepted demonstration saves retain their tested world data.
  The separate 14,650-node benchmark carries forward the published save
  with updated labels. No 20 TPS certification is implied.

## Modernized coverage

The standard lanes did not load Modernized. Separate checks with Modernized
0.142.0 and PG 0.6.2 compared both solvers against the unchanged implementation
on a reconstructed railway. They covered 737 block states, 188 powered
observations and 16,707 jointly valid voltage pairs, including chunk reload,
orientation, cover changes, replacement and reconnection. Some transient
readings recovered a tick apart, also seen between baseline starts.
Measured savings on that reconstruction do not predict a particular server's TPS.
