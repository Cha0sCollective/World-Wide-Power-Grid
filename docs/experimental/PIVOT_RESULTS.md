# Pivot measurements and limitations

[Gameplay guide](PIVOT.md) · [Implementation and safeguards](PIVOT_SOLVER.md) · [Identify the native build](../../tools/experimental/pivot5/README.md#identify-the-native-build)

[Live comparison](#live-dedicated-server-comparison) · [Yard](#yard-at-16-substeps) · [Inverter](#cooled-inverter-at-32-substeps) · [Calculator](#calculator-at-1-16-and-32-substeps) · [Earlier experiments](#earlier-optimization-experiments) · [Verification](#electrical-and-platform-checks) · [Open questions](#limits-and-open-questions)

**Pivot 5.12 Sustained + Yard.2** · focused local results through 29 December 2026. These are experimental measurements on specific fixtures. No release acceptance is claimed. The tables include the test conditions and outcomes so they can be read without access to private worlds or local benchmark files.

## Which build ran

The platform comparison used the same gameplay jar on Windows and Linux. The Linux update recorded at [`b18c578`](https://github.com/Cha0sCollective/World-Wide-Power-Grid/commit/b18c578a205a9d88b45578b10dc26bf7c99fff43) retained the Windows DLL and all 354 Java runtime classes. The Linux shared object, native checksum metadata and notice changed. GameTests stayed in a separate jar.

| Artifact | SHA-256 of the recorded file |
| --- | --- |
| Compared gameplay jar | `9f956a091859be6829aa15cd73df1dc8fe1570e7aa5fde1797791f1a65e133fb` |
| Windows Pivot 5.12 DLL | `8d9ab69c70721562a35d3793174d1602ccace9f0e2fc29f14a6d33f464cddd24` |
| Linux Pivot 5.12 library | `d9cbe17c5d98bc7b415f3ce91f1489b635b6e0624f62968d0529deba2ba74600` |
| Earlier Yard.2 jar at `1d31503` with Linux Pivot 4.11k | `71630e31b05d71796828c76d9aa532eb0f7bb0c1f1e948b4874e0f3a7740815a` |

The two jars have the same mod version. A local rebuild may package the same runtime differently. Use the loaded native hash as well as the jar identity.

## Live dedicated-server comparison

**The cooled inverter had enough throughput for 20 TPS on this host. The yard had little margin. The calculator still exceeded the tick budget during input.** A steady 20 TPS allows 50 ms per tick. The 95th percentile (p95) is the time at or below which 95% of measured ticks finished.

| Workload | Substeps | Windows ticks/s | Linux ticks/s | Windows mean / p95 ms | Linux mean / p95 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| 14,650-node yard | 16 | 19.98 | 15.39 | 47.74 / 59.47 | 64.49 / 79.19 |
| Cooled AC inverter, tick sprint | 32 | 25.20 | 23.78 | 39.67 / 42.86 | 42.00 / 48.47 |
| Calculator | 1 | 19.97 | 19.94 | 45.18 / 140.48 | 47.81 / 152.60 |
| Calculator | 16 | 10.42 | 8.97 | 95.65 / 279.54 | 110.88 / 311.86 |
| Calculator | 32 | 7.36 | 6.35 | 135.48 / 315.98 | 156.95 / 353.83 |

- **Host and timing.** One Ryzen 9 7900X running Windows and Linux under WSL2. Runs were serial. Logical CPUs 12–23 were selected inside each OS for the yard server thread and for the inverter and calculator JVMs. Guest CPU numbers cannot guarantee the same physical core placement. Throughput uses wall time. Tick timing includes server work. P95 uses nearest rank.
- **Runtime.** Temurin 21.0.12+8, Minecraft 1.21.1, NeoForge 21.1.266, PG 0.6.2 and Create 6.0.10. The yard used CEE 1.1.5. The inverter and calculator retained CEE 1.1.4. The inverter also used MoreGrid 1.3.0. Inputs matched within each pair. Separate compatibility checks below used NeoForge 21.1.268.
- **Sampling.** One scored launch per platform and setting for the yard and calculator on the normal clock. Two launches per platform for the inverter, in Linux, Windows, Windows, Linux order. Tick sprint measures capacity above the usual game speed. These runs compare platforms on one build. They cannot quantify a speedup over stock PG or stable WWPG.

### Yard at 16 substeps

The server restored 953 chunks into one network with 14,650 nodes, 14,925 matrix rows, 20,412 conductive edges, 275 couplings and 50 validated transformer anchors. Each launch completed 100 healthy ticks and recorded one intentional PG warm-up hold with zero rejected substeps. After 120 seconds of warm-up, the next 120 seconds contained 2,401 ticks on Windows and 1,848 on Linux. No matrix rebuilds occurred during the timed interval.

To compare the same source changes despite different wall-clock throughput, the study aligned ticks 2,801–4,000. In that common 1,200-tick window, source-active ticks averaged **50.68 / 71.50 ms** on Windows / Linux. Settled ticks averaged **46.06 / 60.04 ms**. The active window covers ticks 1–77 after a source edit and the settled window covers ticks 79–199. The transition and edit ticks stay in the overall figures.

| Phase, mean ms per sampled tick | Windows | Linux under WSL2 |
| --- | ---: | ---: |
| Save electrical history | 3.02 | 7.69 |
| Sample terminal readings | 2.05 | 5.04 |
| Process wire power | 5.36 | 7.96 |
| Prepare CEE | 6.97 | 9.21 |
| Prepare terminals | 3.88 | 5.21 |
| Native solve and callbacks | 3.85 | 3.71 |
| Entire sampled tick | 48.80 | 65.74 |

These are 114 matched samples over six cycles, including the first ticks after edits. The rows are selected counters and do not sum to the whole tick. History, terminal reads and wire power accounted for 10.26 ms of the 16.94 ms sampled gap. A separate probe counted 9,794 voltage and 9,443 current samples per substep, or 307,792 per tick. This locates expensive work. It does not isolate an OS, processor or JVM cause.

**Run variance matters.** Later unchanged controls measured 18.48 TPS (53.35 / 74.87 ms mean / p95) on Windows and 17.82 TPS (55.78 / 66.51 ms) under WSL2. The subsequent prototype that packs history references and accumulators is separate from this branch snapshot. Its timings are excluded here.

### Cooled inverter at 32 substeps

Each sequence included startup, 1,200 sustained ticks, power-down, restart and recovery. The table pools 2,400 timed ticks per platform. All four starts maintained A–B–C order at 42.67 Hz with no observed sustained gaps or overlaps. The 51 loads averaged **77,031.84–77,036.81 W** over 60 simulated seconds. No substeps were rejected and no fuses blew.

The observed switching bands agreed through power-down and restart. The 40% and 60% bands classify measurements only. The largest sustained bridge difference was 1.90 mV. Motor coil differences reached 1.56 V and 0.075 A. Initial motor update schedules differed between platforms, and the Linux starts required 16.5% more model write iterations. A matched waveform classification does not imply equal solver work.

### Calculator at 1, 16 and 32 substeps

The board has 820 transistors, 59 capacitors and 9,366 solver rows. The main table covers 696 active ticks out of 986 per launch. The release window covers 116 ticks at offsets 11–14 after a press. The settled window covers the last 100 ticks.

| Substeps | Release mean / p95 ms, Windows | Release mean / p95 ms, Linux | Settled mean ms, Windows / Linux |
| ---: | ---: | ---: | ---: |
| 1 | 106.66 / 213.70 | 114.80 / 233.86 | 0.96 / 2.04 |
| 16 | 213.89 / 483.91 | 245.38 / 521.54 | 13.89 / 15.96 |
| 32 | 272.40 / 571.12 | 309.50 / 635.86 | 27.40 / 31.69 |

All six launches passed 29 of 29 checkpoints, including `9 + 9 = 18`, `1 + 2 = 3`, `3 − 8 = −5`, `15 + 15 = 30`, `12 − 7 = 5` and six Clears. There were no rejected substeps. The observers checked lamp drive and glow. The Windows and Linux display samples agreed at all 942 sampled ticks per pair. At one substep, the largest transient base–emitter voltage difference was 4.38 mV, falling to at most 1.82 µV across the 29 checkpoints. Visible answers alone miss those differences.

## Earlier optimization experiments

These are **earlier Windows experiments** on development builds. Each row has its own control and time window. The comparisons overlap and the gains cannot be added. The six-key calculator sequence was Clear, 9, +, 9, =, Clear. It is shorter than the multi-operation run above.

| Change and control | Kind of measurement | Observed result |
| --- | --- | --- |
| Wide reduction and Shared8 vs Pivot 4.11k, 17 Dec | Live calculator, common prefix only | At 16 substeps, 1.76 → 7.18 TPS over 103 ticks. At 32, 0.90 → 4.71 over 42 ticks. The control hit the watchdog before the carry. Only the candidate completed the sequence, at 7.01 and 5.06 TPS. This comparison bundles several changes. |
| Shared workers vs Simple3, 17 Dec | Synthetic 8,192-row resistor mesh with a known solution | Mean checked call time fell from 2.887 to 1.224 ms. The shared version used seven helpers and about 65% more total process CPU time across the measured batches. |
| Winding corrections and checked row reuse vs Shared8, 18 Dec | Live yard, 16 substeps, two starts per build in opposite orders | Native work fell 1.87 ms on ticks requiring all 16 solves and 0.72 ms averaged over the source cycle. Whole ticks averaged 54.69 → 52.12 ms. |
| Nested16 vs ShortStep, 20 Dec | Live calculator, 144 active ticks at each rate | At 16 substeps, 6.58 → 7.96 TPS and p95 417.36 → 322.87 ms. At 32, 4.57 → 5.55 TPS and p95 549.36 → 457.24 ms. The worst carry still took 937 and 1,236 ms. |
| Guarded return search vs Nested16, 21 Dec | Four Darlington banks, 512 pairs each, powered network time only | The common return held the largest imbalance before 93 of 95 solves during switch-off. Mean network time fell from 396.59 to 63.48 ms at 16 and 423.17 to 95.87 ms at 32. |
| Sorted matrix lookup vs guarded search, 21 Dec | Separate Darlington network comparison | Mean network time fell from 56.73 to 35.21 ms at 16 and 67.68 to 45.16 ms at 32. The live calculator comparison showed no repeatable speedup from this change. |
| Polish1 vs the sorted lookup build, 21 Dec | Live calculator, 144 active ticks at each rate | At 16, linear solves fell from 10,306 to 9,788 and model evaluations from 24,415 to 20,413. At 32, solves fell from 16,208 to 15,416 and evaluations from 33,592 to 28,006. |
| Stream1 vs Polish1, 21 Dec | Matched calculator replay | A repeated checked solve fell from 757.1 to 587.2 µs at 16 and from 756.1 to 612.3 µs at 32. These timings omit model callbacks and other server work. |
| Stream1 vs Polish1, 21 Dec | Live calculator, two starts per build and rate, reversed order | 9.75 → 11.11 TPS at 16 and 6.58 → 7.75 at 32. All 25,520 paired lamp observations agreed on drive and glow. |
| Split24 vs Stream1, 21 Dec | Calculator replay, four pairs per rate | Parallel factorization time fell 5.2% and 7.3% at 16 and 32. Total recorded electrical work took 0.96% and 1.62% less time. The short settled window at 32 was 7.23% slower. |
| CEE preparation and collection vs Stream1 + Split24, 22 Dec | Live yard, 16 substeps, two pairs | Mean improvement was 0.36 ms per tick. The second pair reversed direction. An end-to-end gain remains uncertain. |
| Reuse of CEE node bindings vs prior CEE build, 22 Dec | Matched yard synchronization work | Avoided 9,794 duplicate map insertions and a clear per successful stable tick. Mean synchronization fell from 3.841 to 3.620 ms. Other tick variation obscured the TPS effect. |
| Yard.2 restoration with CEE 1.1.5, 28 Dec | Instrumented startup | A shadow run executed all 2,166 proposed skips and verified 10,613,400 visits. A separate enabled run skipped 2,158 of 6,200 walks, avoiding 10,574,200 endpoint visits. The other 4,042 ran normally. These are counts of avoided work. |

**Where parallelism applied.** In the earlier Shared8 study the yard, inverter and 40 transistor layouts recorded no helper use. In the separate Nested16 study, none of those workloads activated the 16-region ordering. The calculator and synthetic mesh demonstrate why these paths exist. Results from workloads that stayed on the ordinary path cannot measure a gain from enabling them.

**Restoration and warm-up.** The restoration check included nine deliberately changed cases that blocked reuse and seven intact or restored cases that allowed it. A follow-up trace resolved an apparent first-step failure. PG had consumed its pending warm-up on a successful solve. The updated observer counted **10,207 accepted calls, one warm-up and zero convergence failures** across 10,208 calls. The observer requires evidence of that transition before classifying a held result as warm-up.

## Electrical and platform checks

**29 December, two-platform build.** On NeoForge 21.1.268 with PG 0.6.2, Create 6.0.10 and CEE 1.1.5, the Windows and Ubuntu 24.04 WSL2 servers ran the same gameplay jar with Native selected.

| Focused check | Result |
| --- | --- |
| Coupled circuits, solver guards, restoration, transformer references and unloading at 16 substeps | Windows 58/58. Linux 57/58 initially, then 58/58 on a fresh retry with the same deadline. |
| Isolated restoration with both SDK examples, one part per tick and a 20 ms budget | 9/9 on each platform. |
| Eight recorded calculator windows, including overlapping starts, at 1, 16 and 32 | 66/66 accepted and 1,918 linear solves per platform. Saved voltages, transistor history and capacitor states matched byte for byte. Independent peak residual 98.21 nA against 100 nA. |
| Worker lifecycle | Three concurrent copies matched the single-network control through recovery and rebuild on each platform. A one-CPU Linux run matched 44 overlapping steps with zero helpers. Separate pool checks covered partial startup failure, cancellation and repeated teardown. |
| Build identity | Three Linux builds produced the same shared object with all 19 JNI symbols. The Windows rebuild matched the prior DLL. |

**23 December, earlier Windows Sustained study.** The same Windows DLL was exercised with an earlier Java integration. In the 32-chain and 40-chain stress families, progress memory alone completed 135/144 driven configurations. Sustained completed 144/144 across 1, 16 and 32 substeps. Reconstructed current imbalance peaked at 96.861 nA across the original and focused variant groups. Logic observations agreed on the 135 common completions.

A separate calculator replay accepted 1,400/1,400 steps, including 384 reordered steps. Of those 1,400 results, 1,388 matched the predecessor byte for byte. No sampled lamp decision changed. The maximum independently checked residual was 99.877 nA. Four intentionally restricted iteration budgets all rejected and held state. The new search used 75,417 linear solves versus 75,346. The gain in that test was completion reliability, with slightly more work.

## Limits and open questions

- The first Linux compatibility run timed out after 80 ticks waiting for chunks before alternator placement. Its cause remains open despite the passing retry.
- Earlier small-board testing retained 13 failing expectations across the compared builds, covering ten Darlington shunt cases, two latch cases and one oscillator. One 5 V cold start needed iteration index 198 of 200. A separate older-build comparison flagged a 4.520 µA stored emitter stamp difference against a 2 µA criterion. The reconstructed current difference was 0.230 µA. These checks measure different quantities.
- A locally accurate solution need not be unique. The earlier inverter edge could produce about 206 V or 493 V during switching. Neither number is a programmed target. Matching settled loads or observed switch bands cannot establish exact stock PG transients or physical realism.
- The build does not include the Xyce experiment, forced transistor settling, a junction-guided first step, frozen approximate Jacobians, arbitrary dirty-column refactoring, adaptive 4/8/16 widths or the later packed-history experiment. The implementation uses guarded current-coefficient solves and the [specific reuse rules](PIVOT_SOLVER.md) documented here.
- These focused checks cover selected circuits, hardware and starts. Bare-metal Linux performance, all third-party devices, graphical acceptance and full headless acceptance of this experimental runtime remain unverified by these results.
