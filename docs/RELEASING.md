# Publishing a release

Every release uses five downloads and short notes. Players should immediately
see the mod jar; worlds, development tools and test records each get one ZIP.

| File | Audience |
| --- | --- |
| `wwpg-VERSION.jar` | Everyone installing WWPG |
| `wwpg-VERSION-example-worlds.zip` | Players trying the Stationary Yard or API Workshop |
| `wwpg-VERSION-developer-sdk.zip` | Add-on developers |
| `wwpg-VERSION-verification.zip` | Reviewers inspecting the accepted files and test records |
| `wwpg-VERSION-checksums.txt` | Anyone checking downloaded files |

GitHub adds its source ZIP and tar archive automatically. Do not upload separate
API jars, world saves, logs, screenshots or licenses as additional release assets.
They belong inside the appropriate ZIP. Include licenses in the grouped downloads.

From beta.4, publish one combined **Pinout Stationary Yard**. It includes the
ordinary yard; do not build or test a separate BASE yard. Record actual PINOUT
executions with `stationary_yard_policy: combined-pinout-v1`, a single
`stationary_yard` descriptor and locked `stationary_yard_acceptance`. The gate
checks both backends on Windows/Linux, three cold restarts, exact archive
reopens and the retained real Windows clients. The combined yard requires
CC:Tweaked and Pinout and is covered by the headless ADDONS selection. Its
graphical edition remains PINOUT. Previous releases keep their original editions.

Release notes explain the change in plain language, provide the download table,
and link installation and support guides. They allow at most **three highlights
and 250 words total**. Keep detailed changes in the changelog and test records
in the verification archive.

## Prepare the accepted inputs

The owner authorized a one-build focused-check exception for
`0.2.10-dev.cee120.8`, the CEE 1.2 out-of-band alpha. Its exact runtime hash,
locked unit/coordinate/client-loading evidence, unchanged historical world
exports and mandatory disclosure are validated by `release_alpha_exception.py`.
This does not certify full acceptance, authorize new suites, or waive any gate
for another version. See its [alpha record](../release/0.2.10-dev.cee120.8/README.md).

The owner separately approved the focused-check-only exception for
`0.2.11-dev.cee120.3`, exact player SHA256
`8536f2efcb5b2af88b0b6757c08653ec9b7bb940e15442b5405bf80c550147d4`.
`release_alpha_0211_exception.py` locks that player, its companion, 80 focused
server checks on Native/Java, 158 JVM checks, 66 tooling checks and the approved
disclosures. Full headless and graphical acceptance remain uncompleted. Example
worlds retain their historical `.5` identities. This approval applies to this
exact alpha only; it does not authorize new suites or future-version exceptions.

The owner approved a **headless-only alpha exception** for
`0.2.12-dev.cee120.1`, exact player SHA256
`ec4980f544120e39c89002c0ee0cb936ec62194c9685177d2e40022344cc6723`.
`release_alpha_0212_exception.py` still requires all 286 fresh headless jobs,
160 passing JVM tests per OS, exact runtime/companion/SDK hashes, actual CEE 132
and PG 0.6.2 loading, and the exact tested world exports and approved notes.
Only graphical acceptance is excepted. The publisher states that limitation;
it does not manufacture client evidence or broaden earlier alpha exceptions.
This approval applies only to this exact build. See its
[release record](../release/0.2.12-dev.cee120.1/README.md).

The owner separately approved the **headless-only alpha exception** for
`0.2.13-dev.cee120.1`, exact player SHA256
`f07e8cc7aae5087ca85c9b581c3ea2ae0216f0791d419771f5044c681c3dc803`.
`release_alpha_0213_exception.py` locks this player, its companion and SDK,
all 286 headless entries from run 46193818729, 160 passing JVM tests per OS,
the exact CEE 132 / PG 0.6.2 dependency inputs, fresh world exports/reopens
and the approved notes. Only graphical acceptance is excepted, with explicit
disclosure. It does not extend prior exceptions or qualify another build.

The owner approved the edited notes, publication and a **headless-only alpha
exception** for `0.2.14-dev.cee120.1`, exact player SHA256
`22fa2320c61c219d96d658a580f7b1001a037cfd195eb1784f14e2c75b330b47`.
`release_alpha_0214_exception.py` locks this player, companion, SDK, all 286
headless entries from run 47185963616, 164 passing JVM tests per OS, exact runtime
dependencies, fresh world exports/reopens and the owner-edited notes. Only
graphical acceptance is excepted. Its scope remains explicit in the verification
archive and release record. Older exceptions are unchanged.

The owner approved the notes, publication and a **headless-only alpha
exception** for `0.2.15-dev.cee120.1`, exact player SHA256
`f4c633f6c4f510c508f48ed158197b55d3e493123b82cd1249d94ba126f4a182`.
`release_alpha_0215_exception.py` locks the player, CI companion, SDK, all 286
headless entries from run 49366865369, 164 passing JVM tests per OS, exact
runtime dependencies, three tested/reopened exports and approved notes. Only
graphical acceptance is excepted; older exact-build gates remain unchanged.

The owner approved the notes, publication and a **headless-only alpha
exception** for `0.2.16-dev.cee120.1`, exact player SHA256
`d77256ce2036ea37c91d91349cc4f859d68a6e0b5b928415872e5f6280f9793c`.
`release_alpha_0216_exception.py` locks the player, companion, SDK, three exact
exports, catalog and combined cohort. It requires all 286 entries: 285 retained
passing entries from run 51986326479 and the starter lifecycle rerun in
51990657269, with the original failure preserved. The unchanged strict validator
reparses original execution identities, both OS preparations (164 JVM tests each),
actual runtime inputs and approved notes. Only graphical acceptance is excepted;
older gates and published releases remain unchanged.

The owner approved the notes, publication and a **headless-only alpha
exception** for `0.2.17-dev.cee120.1`, exact player SHA256
`961224d1523eb6baac4e4fbf90389d62246b690706630248bf41daa75cd31f86`.
`release_alpha_0217_exception.py` locks the player, companion, SDK, exact fresh
286-entry cohort from run 52415829024, 166 passing JVM tests per OS, actual
CEE 132 / PG 0.6.2 and platform-specific runtime hashes, three tested/reopened
exports and approved notes. Only graphical acceptance is excepted; earlier
exact-build gates and published evidence remain unchanged.

The owner approved the notes, publication and a headless-only exception
for `0.2.17-dev.cee120.4` with gameplay SHA-256
`e4bae55764a4292bee74df65fd6136e4b4bd48ff7bd64fbe93af77fe424577d9`.
`release_alpha_0217_4_exception.py` checks the original 244 passes, the 42
Windows Java ADDONS continuation passes, both sets of 168 JVM tests, the
separate TFMG-CEE checks, runtime dependencies, companion, SDK, worlds
and approved notes. Only graphical acceptance is excepted.

Full-suite runs require an explicit user request, including the end-of-day
run. During development, check the changed area. A release that changes only
the runtime's version metadata may reuse preserved passing full acceptance:
record its original source/artifact identities and verify every other runtime
entry is unchanged. SDK or packaging changes still need focused checks.
Never describe carried-forward acceptance or an interrupted run as a fresh pass.

For future release campaigns, follow the [runtime dependency selection
policy](TESTING.md#select-release-runtime-dependencies): freeze the currently
recommended dependency jars and use them for the complete requested
acceptance, including the applicable graphical lane. Older-version focused or
compatibility checks remain additional coverage; they cannot replace the full
run on the current supported set. Verify actual loaded versions and hashes,
including when launcher or build defaults still select older jars. Preserve
historical release evidence and the existing requirement for explicit suite
authorization.

Under the historical acceptance policy, Windows evidence may come from a preserved full local run, combined with
the complete four-way Linux CI matrix. Use `retained_windows_acceptance` only
with version-equivalent `acceptance_reuse`. Its validator reparses the original
locked process outcomes, logs, unit XML, cold-state oracles and lifecycle markers;
four unverified summaries cannot replace CI. Preserve the original ledger and
source. Set `ci_source_sha` when the independently checked CI commit differs.
The historical Build workflow's `platforms=linux` option ran only the missing
platform. Its definition is retained under `tools/legacy/`; current selections
and independent lane collectors are described in [TESTING.md](TESTING.md).

An optional `benchmark_world` descriptor adds the original mixed capacity save
inside the example-worlds ZIP. Its inventory must bind every entry, label the
actual 14,650-node workload, and state that 20 TPS remains uncertified. It is
separate from the four playable demonstration saves. Keep private benchmark
tooling and detailed performance evidence out of the release inputs.

If installation instructions change after runtime acceptance, freeze their own
documentation commit. An optional `documentation_snapshot` file descriptor in
the manifest locks a JSON record with `schema: 1`, that commit's `source_sha`,
the accepted `runtime_source_sha`, and a `files` map for every `SDK_DOCUMENTS`
input in `package_api_release.py`. Capture raw files from the named Git commit;
the packager checks their hashes and retains them with the evidence. Runtime
source, artifact hashes, CI records and the release tag keep their tested
identities. README-only example archives need fresh independent builds with
identical compiled outputs. Starter preparation accepts `--runtime-source-sha`
for this case and records its actual project checkout separately.

1. Update `mod_version` and, when appropriate, `api_version` in `gradle.properties`.
   Keep the CI commands, independent example dependencies and API comparisons
   aligned with those versions. A mod release does not automatically change the API version.
2. Complete the [API release checks](API_RELEASE_CHECKS.md). Freeze the exact
   source commit, artifacts, worlds and acceptance evidence in the new version's
   verification record. Preserve prior records and failed attempts.
3. Edit [release/presentation.json](../release/presentation.json): write a short
   player-facing summary and up to three highlights; confirm installation versions.
   An empty highlights list is allowed. Use the changelog for the full detail.
   For a prerelease published from an isolated branch, set `documentation_ref`
   to its release version so the notes link that tag's installation and support
   guides. Omitting it keeps the existing `main` guide links.
4. Create a fresh accepted bundle:

```text
python tools/package_api_release.py --manifest release/VERSION/verification.json --output build/distributions/wwpg-VERSION-release.zip --release
```

Use the SHA256 printed by this command in the next step. A candidate package
does not qualify, even if its files can be grouped successfully.

If packaging-only commits follow runtime checks, `ci_acceptance_reuse` retains
the actual CI source and its five runtime/API/example artifact descriptors.
The gate compares every runtime entry, including native libraries, and permits
only a version declaration change; the other four jars must retain their hashes.
`sdk_acceptance_reuse` applies the same rule to all twelve SDK artifact roles.
Original proof sources stay unchanged. Neither record accepts changed runtime
code, replaced native binaries or new example sources without fresh checks.

`client_acceptance_reuse` requires `runtime_identical_tooling_only`, the same
version and five byte-identical jars to retain actual client proof sources when
only release tooling changed afterward. The release tag can
then include the final working publisher and reference fixture, while the client
records continue to name the source they actually exercised.

A `retained_ci_cohort` can combine completed Java jobs with a Native reference
continuation. It retains each run's actual source, job outcomes and uploaded
artifacts. The narrow `resume_native_from_run` workflow input accepts only a
completed failure at the isolated upstream-reference step, with every preceding
process passing and all five runtime/API/example jars byte-identical. It keeps
the original failed artifact and reruns the corrected reference and its unexecuted
successors. This records assembled coverage; it does not call the failed workflow
a passing run. Both platforms and both installation profiles remain required.

Future `separated-v2` manifests consume independently validated headless and
graphical cohorts as described in [the testing process](TESTING.md). Publishing
does not launch either suite. Missing applicable client evidence blocks
publication without changing a completed headless result.

When promoting a tested development build, a reused cohort may also bind its
original `gametest` descriptor beside the original `runtime`. The gate permits
only the companion's declared mod version and exact WWPG dependency range to
change. Every test class and fixture resource must remain identical, and the
retained process proofs still name the companion they actually executed.

A version-only promotion may add `world_metadata_reuse` with schema 1,
`scope: runtime_version_only`, the original runtime/source/version and all three
original world descriptors in `worlds`. Both reused acceptance cohorts must name
that same original runtime. The gate compares every native save byte and permits
only the top-level target/jar labels and literal version text in `WWPG_README.txt`
to change. Original inventories, saved settings, spawn metadata and captured
proofs stay unchanged. Derived archives are labelled packaging reuse, never new
world or client executions. Without this record, exact archive hashes must match.

## Stage and inspect the five downloads

```text
python tools/release_downloads.py stage --bundle build/distributions/wwpg-VERSION-release.zip --sha256 ACCEPTED_BUNDLE_SHA256 --output build/release-VERSION
python tools/release_downloads.py check --staged build/release-VERSION
```

Replace `VERSION` and `ACCEPTED_BUNDLE_SHA256` with the actual values. Use a fresh
output directory for each attempt. Staging reruns the artifact and acceptance
validators against the bundle's retained inputs; it does not launch Minecraft
or create passing evidence.

Inspect `release-notes.md` and the three ZIPs. The worlds bundle includes the
combined yard, both API Workshop editions, the two optional Workshop jars,
instructions and licenses. The
SDK contains both APIs, sources, Javadoc, Maven repository, example projects,
guides and licenses. Inner world and SDK files retain their accepted bytes.
The verification ZIP is an unchanged copy of the complete accepted bundle.

`download-layout.json` records the frozen source and all five file hashes and
sizes. Only the files in `downloads/` are uploaded. Keep the notes, presentation
and layout together; changing them requires staging a fresh attempt.

## Upload a draft, then publish

Use an authenticated GitHub CLI account with permission to create releases.
First inspect the upload plan without accessing GitHub:

```text
python tools/release_downloads.py publish --staged build/release-VERSION --plan
```

Upload the draft:

```text
python tools/release_downloads.py publish --staged build/release-VERSION
```

Review its notes and downloads on GitHub. Publish that draft with:

```text
python tools/release_downloads.py publish --staged build/release-VERSION --publish
```

The publisher checks local acceptance again, verifies the five uploaded hashes
and sizes, and only then makes the draft public. A version containing a suffix
such as `-beta.1` becomes a prerelease. The new tag targets the manifest's frozen
source commit. An existing tag must resolve to that exact commit.

If an upload stops partway, rerun the same command with the same staged directory.
It resumes a matching draft by uploading missing files. Changed files, unexpected
assets, a different draft, or an existing public release stop publication.
The tool never deletes assets, overwrites uploads, moves tags or edits public releases.

Commit the final notes, presentation and `download-layout.json` under
`release/VERSION/` as the publication record; keep large artifacts in the release
downloads. Update the installation, status, support and changelog links to the
new release. Earlier published assets and acceptance records stay unchanged.

## Check tooling changes

```text
python tools/test_release_process.py
python tools/test_api_compatibility.py
```

These checks run on Windows and Linux in the existing CI matrix. They cover
grouping, byte preservation, note limits, rejected candidates, corrupted inputs,
draft recovery and publication safeguards. They do not replace gameplay acceptance.

## Include the authoring starter in the next SDK

The existing 0.2.1 downloads remain unchanged. Future SDKs include the validation,
tutorial, workflow and troubleshooting guides with bundle-valid navigation.
Export `examples/adjustable-load` with `package_api_release.py --example-source`;
standard Unix extraction must preserve its executable wrapper.

Add an `authoring_starter` object to the new release manifest, containing locked
`source` and `proof` file descriptors (`path`, `sha256`, `bytes`). Its proof must
identify the frozen release source, `source_archive_sha256`, the actually resolved
`compiled_against_api_sha256`, `uses_wwpg_project_classes: false`, `passed: true`,
and the locked independent build, dependency and gameplay/client records described
in [API release checks](API_RELEASE_CHECKS.md#adjustable-load-starter-in-the-next-sdk).
The graphical checks deferred during documentation work remain a release gate. The accepted archive carries
this source ZIP into the existing SDK's `examples/` folder; no sixth download or
new mandatory runtime mod is introduced. All normal release gates still apply.
