# Development and testing

For current suite selection, frozen inputs and separate client acceptance, use
[Choosing and recording tests](TESTING.md). The individual fixture commands
below remain useful for focused development and reproducing historical runs.

Run focused checks for the area being changed during development. Full-suite
runs are manual, including the end-of-day run: wait for the user to say they
are done and ask for the tests. Version bumps, releases, pushes and pull
requests do not authorize another full run. Keep previous passing evidence
and verify artifact equivalence when reusing it; interrupted runs remain
recorded as interrupted.

Use this guide to build WWPG and choose checks for a change. To write an add-on,
start with the [public API guide](EXTENSION_API.md). The detailed SDK manifest and
publication requirements are in [API release checks](API_RELEASE_CHECKS.md).

Run commands from the repository root with Java 21. On Windows, use
`./gradlew.bat` in place of `./gradlew`; `tools/run_checked.py` also handles the
Windows wrapper. Use a Python interpreter for the `python` commands.

## Build and launch locally

The [dependency lock](../release/artifacts.json) records the upstream inputs.
The ordinary build produces `build/libs/wwpg-0.2.13.jar`. GameTests use a
separate companion jar. Release acceptance runs on NeoForge 21.1.266 with
PG 0.6.2 and CEE 1.1.4. The independent SDK examples retain their own minimum
compile inputs. See [version compatibility](VERSION_COMPATIBILITY.md) for
focused loader probes and [testing](TESTING.md) for optional ADDONS inputs.

```sh
./gradlew build --no-daemon
./gradlew runClient
./gradlew runServer
```

Native is the primary solver backend; Java receives the same functional checks.
The build checks analytical equations, dependency and native-library hashes, and
the donor JNI interface. Use the published Minecraft 1.21.1 sources linked in the
lock record. PG's generic `v0.6.2` tag and newer CEE development APIs are different
baselines.

## Focused wire removal and failure diagnostics

The `wwpg_wire_recovery` namespace checks real PG wire removal, graph splits,
reconnection, completed GameTest assemblies, and solver configuration reloads.
It also exercises genuine rejected solves with native and addon storage held,
and ordinary warm-up without false errors. It requires both independent example
addon jars (`-PtestApiAddon=true`). Run it on `JAVA` and `NATIVE` in separate fresh
directories, against the same frozen candidate:

```sh
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestArtifact=path/to/candidate.jar -PtestNamespaces=wwpg_wire_recovery -PtestApiAddon=true -PtestBackend=JAVA -PtestDirectory=run/wire-recovery-java --offline --no-daemon -x build -x jar -x test
```

Vanilla GameTest success discards non-player entities, including wires, while
leaving the source blocks. The completed-assembly observer deliberately keeps
those blocks ticking; a success marker alone cannot establish their later health.

Repeated runtime diagnostics keep occurrence counts and first reported details
in a bounded history. Each world emits at most eight detailed warnings per 200
game ticks, with additional occurrences summarized periodically and at unload.
History eviction cannot reset that output budget. `/wwpg errors` exposes the
retained details and reports history overflow. Logging never accepts a rejected
solve or changes its measurement, storage or gameplay handling.

## Electrical lifecycle and persistence

The headless catalog assigns core electrical checks to `BASE` and checks that
exercise optional mods to `ADDONS`. For a focused direct Gradle launch,
`testProfile` still takes `BASE` or `PINOUT` and selects the world edition.

Choose a new run directory, run `SETUP` once, then run `VERIFY` three times. Each
command starts a separate server process; all three restart passes must succeed.
The example below uses the native backend and base installation:

```sh
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestBackend=NATIVE -PtestProfile=BASE -PtestDirectory=run/accept-base-native -PrestartPhase=SETUP --no-daemon
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestBackend=NATIVE -PtestProfile=BASE -PtestDirectory=run/accept-base-native -PrestartPhase=VERIFY --no-daemon
```

Repeat the second command twice more. Use separate directories for `JAVA` and
`PINOUT` runs. Actual chunk tests remove tickets and observe unload events; saved
state is checked before solving resumes, including delayed wire loading.

Keep failed attempts. After a correction, choose a fresh directory rather than
overwriting the failure. `run_checked.py` captures thread dumps on a timeout and
terminates its owned processes. A timeout or successful retry alone does not
establish a fix.

The manually requested [full headless plan](TESTING.md#inspect-a-selection-first)
covers Windows/Linux, Native/Java and BASE/ADDONS. Its catalog includes reference
circuits, API fixtures, dedicated yards and exact archive reopens. Ordinary PRs
run focused checks.

## Loading-change regression checks

The isolated `wwpg_loading` fixtures check affected-circuit pauses, retained
storage and control history, unavailable measurements, and unrelated factories
continuing to operate during restoration. They also check bounded loading
windows and weak-line, ground and transformer-port connectivity. Native pentode
reference fixtures distinguish its first operating-voltage initialization from
persistent or later solver failures, and check that rejected trials retain storage.

The stationary buzzer fixture exercises the native powered tick on a dedicated
server. Graphical yard checks require an active native buzzer sound on the client
and no sound instance on its integrated-server counterpart. This covers CEE's
physical-client helper also running during integrated-server block ticks.

```sh
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestNamespaces=wwpg_loading -PtestBackend=NATIVE -PtestDirectory=run/loading-native --no-daemon
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestNamespaces=wwpg_loading -PtestBackend=JAVA -PtestDirectory=run/loading-java --no-daemon
```

Use fresh directories and retain failed evidence. These fixtures check ordinary
gameplay correctness; they do not certify large-network loading or performance.

Run the board assembly audit separately so an earlier fixture cannot supply its
solver evidence. It retains all 28 native component assembly checks and builds
its own mixed supply/load circuit with accepted measurements:

```sh
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestNamespaces=wwpg_board_startup -PtestBackend=NATIVE -PtestDirectory=run/board-startup-native --no-daemon
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestNamespaces=wwpg_board_startup -PtestBackend=JAVA -PtestDirectory=run/board-startup-java --no-daemon
```

## Compare with upstream reference circuits

```sh
./gradlew runUpstreamReferenceServer -PtestBackend=NATIVE --no-daemon
./gradlew runReferenceCompatibilityServer -PtestBackend=NATIVE --no-daemon
```

Use `-PtestBackend=JAVA` for the other backend. Reference jars and the disposable
graphical helper are test-only and excluded from runtime downloads.

## Build and reopen a Stationary Test Yard

Use a dedicated `wwpg_yard` directory. The release exports the combined Pinout yard:

```sh
./gradlew runPackagedGameTestServer -PtestNamespaces=wwpg_yard -PtestProfile=PINOUT -PtestDirectory=run/yard-pinout --no-daemon
python tools/export_stationary_yard.py --target 0.2.13 --run run/yard-pinout --jar build/libs/wwpg-0.2.13.jar --profile PINOUT --output build/distributions/yard-pinout.zip
python tools/reopen_stationary_yard.py build/distributions/yard-pinout.zip --run run/exact-yard-pinout
```

The exporter requires matching packaged proofs, coverage records for the claimed
behaviors, native Nether chunk-loading settings, and safe native files. Verify
the extracted save with three cold `wwpg_yard` `VERIFY` runs. An acceptance pass
on the construction save does not prove the downloadable ZIP survived export.
Use the same profile, backend, and frozen jar throughout.

The [Stationary Yard guide](STATIONARY_YARD.md) explains player operation. Current
graphical and two-client API checks use the runner described below.

## Build both extension examples

Publish the SDK to the local build repository, then build each standalone project:

```sh
./gradlew build publishAllPublicationsToSdkRepository --no-daemon
./gradlew -p examples/extension-addon build --no-daemon
./gradlew -p examples/cee-addon build --no-daemon
```

The [general example](../examples/extension-addon/README.md) uses the general API.
The [upstream example](../examples/cee-addon/README.md) uses the CEE property API
and PG's native board system. Neither compiles against WWPG implementation classes.
For an independent build from downloads, use each example's own wrapper and the
extracted Maven ZIP. A build from this checkout is preliminary evidence for the
SDK archive gate.

## Run the extension fixtures

Add `-PtestApiAddon=true` so the packaged server loads both built example jars.
Run the five main namespaces together, then repeat `VERIFY` three times as for the
regression suite:

```sh
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestProfile=BASE -PtestBackend=NATIVE -PtestApiAddon=true -PtestNamespaces=wwpg_api,wwpg_api_faults,wwpg_api_restart,wwpg_api_upstream,wwpg_api_upstream_restart -PtestDirectory=run/api-base-native -PrestartPhase=SETUP --no-daemon
python tools/run_checked.py -- ./gradlew runPackagedGameTestServer -PtestProfile=BASE -PtestBackend=NATIVE -PtestApiAddon=true -PtestNamespaces=wwpg_api,wwpg_api_faults,wwpg_api_restart,wwpg_api_upstream,wwpg_api_upstream_restart -PtestDirectory=run/api-base-native -PrestartPhase=VERIFY --no-daemon
```

Run `wwpg_api_pause` separately, with its own directory. The stopped-before-ready
regression also needs a separate `wwpg_api_pending_restart` directory and three
real processes in **SETUP → ARM → VERIFY** order. Keep each phase's log before
the next launch. An ordinary restart test cannot replace that sequence.

## Check the playable API Workshop with real clients

The [API Workshop guide](EXTENSION_API_WORKSHOP.md) covers operating the example
save. For current release checks, bind the frozen exported worlds and starter
proof as described in [graphical acceptance](TESTING.md#separate-local-graphical-acceptance).
The Windows runner supports individual integrated and real TCP scenarios. List
the planned scenarios before choosing one:

```powershell
python tools/test_suites.py plan graphical
```

Use a fresh attempt directory after a failure. The runner records the exact world
ZIP and artifact hashes for each edition and backend. Run graphical sessions
serially on the Windows desktop.

## Verify and package a release

[Publishing a release](RELEASING.md) requires independently passing headless
and graphical records. [API release checks](API_RELEASE_CHECKS.md) explains SDK
builds and classfile checks. See the [0.2.13 acceptance record](../release/0.2.13/ACCEPTANCE.md)
for the exact environment and completed coverage.

`tools/package_api_release.py --release` validates the locked manifest and
assembles the bundle. Its default candidate mode does not establish publication
or API freeze. Keep earlier artifacts and failed attempts unchanged.

Follow [Publishing a release](RELEASING.md) to turn that accepted bundle into
the five public downloads, generate short notes, and upload a verified GitHub draft.
Use the release tools for future publications so SDK files and test records
stay inside their bundles.

## Historical beta.5 tooling

`tools/accept_stationary_clients.ps1` is the earlier stationary-client runner.
It refers to the local `build/pinout-native-controls.init.gradle` helper and
writes evidence under the beta.5 directory. It is not a self-contained current
release command from a clean checkout. The current API runner is documented above.

`tools/package_beta5.py --collect-ci RUN_ID --client-batch acceptance-label --build-log build/final-build.log`
requires eight successful jobs with byte-identical final jars, correct process
counts/phases, analytical checks, native/compatibility references, all exact-world
cold passes, and complete graphical/two-client evidence. After those gates, it
derives `supported-content.json`, writes final verification, and assembles the
jar, two world ZIPs, verification archive, release bundle, and checksums.

`tools/test_stationary_export.py` and `tools/test_beta5_package.py` reject
incomplete native state, unsafe extraction, and mismatched or missing acceptance.
[Beta.5 release records](../release/0.1.0-beta.5/) retain causal controls and known
attribution limits. Historical packaging scripts reproduce their named versions;
they are not 0.2.0 publication commands.
