# Pivot 5.12 Sustained + Yard.2

[Experimental branch](../../../README.md) · [Stable WWPG](https://github.com/Cha0sCollective/World-Wide-Power-Grid/tree/main) · [Compare the source with 0.2.17](https://github.com/Cha0sCollective/World-Wide-Power-Grid/compare/0.2.17...dev/experimental-pivot)

This is the development snapshot `0.2.17-experimental-pivot5.12-sustained-yard.2`. It combines the Windows Pivot solver with the large-network restoration changes on top of WWPG 0.2.17. The stable release's acceptance record covers the stable build only.

## Try the snapshot

1. Check out `dev/experimental-pivot` in a clean directory. With JDK 21, run `.\gradlew.bat jar` on Windows or `./gradlew jar` on Linux from the repository root. The Gradle build uses the checked-in native libraries.
2. Create a separate Minecraft 1.21.1 instance using the [WWPG installation guide](../../../docs/INSTALL.md). Use Power Grid 0.6.2. Install `build/libs/wwpg-0.2.17-experimental-pivot5.12-sustained-yard.2.jar` as the only WWPG jar. Keep a separate copy of the original save.
3. For Pivot 5.12 use Windows x86-64 with AVX2, select Native in Power Grid and start with 16 electrical substeps. Confirm that the mod list shows **World-Wide Power Grid (Pivot5 Gameplay Test)** and check the server log for the active backend. Linux x86-64 Native still uses Pivot 4.11k and requires AVX2. Selecting Java exercises a different solver.
4. Try switching a load, saving and reloading, then disconnecting and reconnecting it. Check both the device response and meter readings. Include the build, OS, backend, dependency versions, substep count and reproduction steps with any report. To return to stable, open the original instance and save.

## Where to review the changes

- [Nonlinear recovery](native/c/solver.c) follows electrical progress during difficult switching events. It can shorten a trial that would erase sustained progress and return to ordinary Newton steps. The final equation check still applies.
- [Sparse factorization](native/c/refactor_klu.c) and [nested ordering](native/c/nested.h) reduce and reorder eligible matrices. Independent column groups can use up to eight threads total, including the caller. Networks share a bounded pool. A serial path remains available when the work or available capacity does not justify parallelism.
- [Device model generation](model.gradle) uses a [build-time extractor](../c76/ExtractPointMath.java) with the pinned PG 0.6.2 jar. Gradle checks the generated transistor and diode arithmetic against the snapshot's class hash and field layout. The extractor stays out of the gameplay jar.
- [Restoration traversal](../../../src/main/java/org/cha0scollective/wwpg/wiring/RestorationWalk.java) can avoid a repeated walk of the same wiring within one restoration tick. [Ownership checks](../../../src/main/java/org/cha0scollective/wwpg/wiring/OwnerCheck.java) restrict this to PG 0.6.2 with CEE 1.1.4 or 1.1.5 and revalidate live endpoints. An uncertain connection takes the full traversal. This shortcut does not persist across ticks or apply to ordinary player edits.

## What the yard showed

Earlier focused Windows Native runs used the 14,650-node yard, 16 substeps, PG 0.6.2, CEE 1.1.5, Create 6.0.10 and NeoForge 21.1.266.

| Observation | Result |
| --- | --- |
| Startup and reload session | 10,207 accepted calls, one successful PG warm-up and zero convergence failures across 10,208 calls |
| Separate instrumented restoration | 2,158 of 6,200 eligible walks skipped, avoiding 10,574,200 endpoint visits. The other 4,042 used the full traversal. |

The warm-up counts only when PG consumes its pending warm-up step. The restoration counts measure work avoided. The guard has a cost of its own, and these counts alone cannot predict sustained TPS. These runs do not establish results for other worlds or Linux.

## Rebuild the native code

The [Windows manifest](../../native/prebuilt/windows/manifest.json) and [Linux manifest](../../native/prebuilt/linux/manifest.json) identify the packaged binaries and their source inputs. Some source files are shared with earlier experiments. Keep the recorded line endings. The scripts below require separately prepared local compiler and dependency inputs. A normal jar build skips this step.

For Windows, run [build_windows.py](native/build_windows.py) on Linux with the MinGW-w64 POSIX compiler. [windows-inputs.json](native/windows-inputs.json) lists the hashes and relative paths, including the SuperLU headers, SuperLU and OpenBLAS static libraries and [SuiteSparse revision](https://github.com/DrTimothyAldenDavis/SuiteSparse/tree/b35a1f9318f4bd42085f4b5ea56f29c89d342d4d). Pass the JDK 21 header files individually. Use an output directory that does not exist yet.

```sh
python3 tools/experimental/pivot5/native/build_windows.py \
  --compiler "$MINGW_BIN/x86_64-w64-mingw32-gcc-posix" \
  --native "$NATIVE_BUILD" --suite "$SUITESPARSE" \
  --jni "$JDK/include/jni.h" --jni-md "$WINDOWS_JDK/include/win32/jni_md.h" \
  --output "$PWD/build/pivot5-windows"
```

The builder verifies the DLL against the recorded hash. For the retained Linux build see [linux.py](../pivot4/native/linux.py) and [its inputs](../pivot4/native/linux-inputs.json). See the [experimental notice](../../../src/main/resources/META-INF/WWPG-EXPERIMENTAL-KLU.txt) and [third-party licenses](../../native/prebuilt/licenses/).

## Future prereleases

Keep development on `dev/experimental-pivot`. Give each published build a unique experimental version and use its full version for the tag. Freeze the tested branch commit and set `documentation_ref` in the release presentation to that version so links follow the tag. Follow the [release procedure](../../../docs/RELEASING.md), including fresh applicable headless and graphical acceptance for changed runtimes. The [publisher](../../release_downloads.py) targets the recorded source commit and marks versions with a hyphen as prereleases. Review the draft before publishing. The repository shares one Releases page, with stable downloads remaining on the stable track.
