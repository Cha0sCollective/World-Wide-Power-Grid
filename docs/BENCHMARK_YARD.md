# Mixed benchmark yard: 14,650 electrical nodes

The 0.2.16 example-worlds bundle includes `wwpg-0.2.16-benchmark-14650-nodes.zip`.
This retains the original save. Beta.3 includes a separate focused Native/16
capacity run; results and limits are recorded in its [acceptance summary](../release/0.2.8-beta.3/ACCEPTANCE.md). It is separate from the guided
[Stationary Test Yard](STATIONARY_YARD.md) and [API Workshop](EXTENSION_API_WORKSHOP.md).

It contains **14,650 electrical nodes, 20,637 connections, 1,050 stateful devices
and 953 chunks**. The connections comprise 20,362 wires and 275 couplings.
Its former “10000 nodes” name referred to the requested construction tier;
it understated the completed workload. The export preserves that workload.

Install the base [required mods](INSTALL.md#required-versions), Java 21 and
WWPG 0.2.16. Pinout, the SDK example add-ons and a benchmark helper are not
required. Reference measurements used an 8 GiB game heap. Follow the
[installation guide](INSTALL.md#installation) and set `solverBackend = "NATIVE"`
and `multiTicks = 16` under `[electricity.solver]` in the active
`config/powergrid-server.toml` (or the world's `serverconfig/powergrid-server.toml`
if it overrides the instance). Restart the game or server.

Extract the ZIP's named folder into your instance's `saves` directory and open
it in Creative mode. Spawn is near `(1038,64,1038)`. Saved forced chunk tickets
load the whole yard. Allow loading and electrical restoration to finish before
judging speed. Use native switches, meters and goggles to inspect circuits.
This layout has no guided sequence of stations and does not exercise API add-on
devices. Use the separate Workshop for those devices.

Save and Quit normally and allow saving to finish. Keep the ZIP unchanged;
reset by extracting a fresh copy into a different save folder. Edits and stored
energy affect later comparisons.

The original yard has **not** achieved a certified 19.9 TPS with p95 tick time
at or below 50 ms. This is a heavy workload, not a server-capacity guarantee.
The export preserves the reference save; a Native run does not establish Java
capacity acceptance or a general server-capacity guarantee. Benchmark tools and detailed timing
results are kept local.
