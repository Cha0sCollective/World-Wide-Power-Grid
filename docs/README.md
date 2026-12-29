# Documentation

## Experimental branch

For **Pivot 5.12 Sustained + Yard.2**, start with the [changes from stable and gameplay checks](experimental/PIVOT.md).
See [how the solver works](experimental/PIVOT_SOLVER.md) for the implementation,
[benchmarks and open issues](experimental/PIVOT_RESULTS.md) for measured results,
and [build instructions and native hashes](../tools/experimental/pivot5/README.md) to identify a jar.

## Stable reference

These guides describe **WWPG 0.2.17**, its supported stationary factories and
**extension API 1.0.0**.
Start with the page that matches what you want to do. The [circuit library](CIRCUIT_LIBRARY.md)
and [control promotion record](developer/CONTROL_PROMOTION_028.md) describe the
retained improvements; [acceptance](../release/0.2.17/ACCEPTANCE.md) preserves
the completed coverage and actual source and artifact identities.

## Play and run a server

| I want to… | Read |
| --- | --- |
| Install or update the mod | [Installation](INSTALL.md) |
| Check NeoForge versions or try newer upstream mods | [Version compatibility](VERSION_COMPATIBILITY.md) |
| See which machines and tools work together | [Supported content](SUPPORT.md) |
| Try working circuits with instructions | [Stationary Test Yard](STATIONARY_YARD.md) |
| Explore the 14,650-node capacity workload | [Benchmark yard](BENCHMARK_YARD.md) |
| Learn the native wire and repair controls | [Wiring and repair](STATIONARY_WIRING.md) |
| Copy or print a build with Power Grid wires | [Wires in Create schematics](STATIONARY_WIRING.md#power-grid-wires-in-create-schematics) |
| Try the example add-on machines, panel and board | [Extension API Workshop](EXTENSION_API_WORKSHOP.md) |
| Check current limitations and reported problems | [Current status](STATUS.md) |

The Stationary Yard demonstrates the upstream mods' supported equipment. The
API Workshop is a separate world and requires the two supplied example add-ons.
The combined Stationary Yard requires Pinout and CC:Tweaked and includes the ordinary yard. The API Workshop retains separate installation editions.

## Develop and maintain WWPG

| I want to… | Read |
| --- | --- |
| Make an add-on | [Extension API and SDK](EXTENSION_API.md) |
| Build the independent examples | [General example](../examples/extension-addon/README.md) and [CEE/PG example](../examples/cee-addon/README.md) |
| Build WWPG or run development checks | [Development](DEVELOPMENT.md) |
| Choose focused, full headless or graphical checks | [Testing process](TESTING.md) |
| See what each current GameTest actually checks | [GameTest coverage reference](GAMETEST_REFERENCE.md) |
| Build or verify the guarded native solver | [Native safety development](NATIVE_SAFETY_DEVELOPMENT.md) |
| Report a security issue privately | [Security policy](../SECURITY.md) |
| Submit a change | [Contributing](../CONTRIBUTING.md) |
| Understand preserved behavior and intentional model differences | [Upstream behavior](UPSTREAM_BEHAVIOR.md) |
| Understand API release requirements | [API release checks](API_RELEASE_CHECKS.md) and [completed API plan](EXTENSION_API_PLAN.md) |
| Package and publish the five downloads with short notes | [Release process](RELEASING.md) |
| Inspect a published release's files and test records | [Release records](../release/README.md) |
| Understand the eventual full product | [Product specification](../SPEC.md) |

The mod, public API and product specification have separate version numbers.
API 1.0.0 is a released extension contract; the full product's future 1.0 goals
include work beyond the current stationary release.

## Archived guides and investigations

- [Release history](RELEASE_HISTORY.md) explains older fixes, test failures and
  limits of what the original logs could establish.
- [First beta plan](FIRST_RELEASE.md) records the original beta.1 scope.
- [Earlier expanded fixture world](FIXTURE_WORLD.md) documents the older test
  yard for that release.
- [Changelog](../CHANGELOG.md) lists changes by version.

Old test results and development notes belong to the version named on the page.
Use the current installation, support and status guides when deciding what to
install or test today.

For add-on authors: [create an adjustable load](CREATE_ADDON.md), [build/install/debug](ADDON_WORKFLOW.md), [validation limits](API_LIMITS.md), and [testing and repair](ADDON_TESTING.md). These maintained guides clarify the published API 1.0.0 contract without changing the release snapshots.
