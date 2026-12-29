"""Verify or reconstruct the retained Pivot4 adaptive Windows native build."""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
C76 = HERE.parents[2] / "native/experimental-c76"
DLL = "libpowergridNative7.dll"
ARCHIVE_DLL_SHA = "55d660b6749701011cf5c5104b3cd58667eebb2c0969de9e9240fbab7a41db8d"
DLL_SHA = "61d3fedf678a4adffb09741a99e12bc8d59fea68427fed21ca0205ef37926769"
# MinGW derives the default image base from the output path. Pin it for repeatable builds.
IMAGE_BASE = "-Wl,--image-base,0x2c0430000"
RETAINED_SOURCES = {
    "c/solver.c": "07f72cfab6b3cd8ddff24419919a93bc6f3532a07e5134cd6f2dcc357c260523",
    "c/cells.h": "77d23a2fced9e99ca500264fcfa66e675def121f33cd2dd3646a96256b0c0d60",
    "c/full_low.h": "447d8c8020050565c93cea8c82fd704962d73e43567dc8b713aa049af00c0752",
    "c/live_klu.c": "8233a38778db4baeb768d167f924bc694d45a61850911266ddad93a17ee54381",
    "c/refactor_klu.c": "aa54a948679dc0d9ff672714a3cd2d931eb9b65006ba80056d39d38ad146b8a3",
    "c/slots.h": "592f52ae0b100978e22132d211f96b1af674109d34efbced1b0e43568702a5e7",
    "include/live_klu.h": "c5c34061f04aea4e327ab700eaa49a0aef0032d16dfe398916835af31fc89823",
}
RETAINED_OBJECTS = {
    "refactor_klu.o": "40782366e0ed8f4c2f42ce28eb547b4cd5bf5535afba045dadbfc1ba48418bd0",
    "solver.o": "b039cf23a9a3bf56db679e75b25e7a4b7b64a0539bc2e79b59f82e9a217335b3",
}
RECORD_SHA = "647b329080301c36859a2e3f80b3b9e5af5e8981c470936983fa77583423f41e"
SOURCE_SHA = "ad07eaed9d299e923c6e6814c5ffbdae3131ff4548d919ec18ee563d92233662"
ARCHIVE_SOURCE_SHA = "f8a1220295324bfd07433a0048490f5805a4036d916d086d5a904045e8e87383"
# Snapshot of the external -I roots on the Pivot4 host. The old record omitted these.
HEADERS_SHA = "b9318a431630110473ab3e0cfbe96a9de357bd99b5374bd3a7bfd02c63723ffb"
PE_EPOCH = "1797289820"  # COFF TimeDateStamp of the preserved DLL
SHARED = (
    "c/coupled_repair.h", "c/exception_handler.c", "c/native_profile.c",
    "c/rejected_capture.c", "c/rejected_capture.h", "c/verify.c",
    "include/blas.h", "include/exception_handler.h", "include/native_profile.h",
    "include/reduction.h", "include/util.h", "tests/coupled_checks.c",
)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fingerprint(hashes):
    data = json.dumps(hashes, sort_keys=True, separators=(",", ":")).encode()
    return hashlib.sha256(data).hexdigest()


def check(actual, expected, label):
    if actual != expected:
        raise ValueError(f"{label}: expected {expected}, found {actual}")


def sources(overlay=HERE, shared=C76):
    files = {name: shared / name for name in SHARED}
    for folder in ("c", "include"):
        for path in sorted((overlay / folder).iterdir()):
            name = path.relative_to(overlay).as_posix()
            if name in files or not path.is_file() or path.suffix not in (".c", ".h"):
                raise ValueError(f"Unexpected overlay entry {name}")
            files[name] = path
    return files


def differences(actual, expected):
    return sorted(k for k in actual.keys() | expected.keys() if actual.get(k) != expected.get(k))


def verify_sources(hashes, record=None, variant=False):
    # Diff experiments against the retained layout, keeping the original record intact.
    expected = {**record["source"], **RETAINED_SOURCES} if record else None
    if not variant:
        if record:
            check(differences(hashes, expected), [], "Changed sources")
        check(fingerprint(hashes), SOURCE_SHA, "Baseline source SHA-256")
        return []
    if not record:
        raise ValueError("A variant requires the pinned --record")
    changed = differences(hashes, expected)
    if not changed:
        raise ValueError("Variant source is identical to the baseline")
    for name in changed:
        # The reused native_profile and rejected_capture objects access these structs.
        if name in SHARED or name in ("include/solver.h", "include/sparse.h"):
            raise ValueError(f"Rebuild the dependent objects before changing {name}")
        if name not in hashes or (name not in record["source"] and not name.endswith(".h")):
            raise ValueError(f"Source set changed outside the recorded build: {name}")
    return changed


def materialize(out, files, hashes):
    out.mkdir(parents=True, exist_ok=False)
    for name, path in files.items():
        target = out / "source" / name
        target.parent.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(path, target)
        check(sha(target), hashes[name], name)


def host_path(name):
    """Read WSL drive paths on Windows for a static audit."""
    if os.name == "nt" and name.startswith("/mnt/"):
        drive, tail = name[5:].split("/", 1)
        return Path(f"{drive}:/{tail}")
    return Path(name)


def read_record(path):
    # The hash covers every argument, including the old output directory.
    data = path.read_bytes()
    check(hashlib.sha256(data).hexdigest(), RECORD_SHA, "BUILD.json SHA-256")
    record = json.loads(data)
    check(fingerprint(record["source"]), ARCHIVE_SOURCE_SHA, "Archived source SHA-256")
    check(record["library"], ARCHIVE_DLL_SHA, "Archived DLL SHA-256")
    return record


def old_root(record):
    link = record["commands"][-1]
    return str(PurePosixPath(link[link.index("-o") + 1]).parent)


def verify_inputs(record, audit):
    old = old_root(record)
    compile_cmd = record["commands"][0]
    check(sha(host_path(compile_cmd[0])), record["compiler"], "Compiler")
    external = [host_path(s[2:]) for s in compile_cmd
                if s.startswith("-I") and not s.startswith("-I" + old)]
    headers = {f"{i}/{p.name}": sha(p) for i, root in enumerate(external) for p in root.glob("*.h")}
    check(fingerprint(headers), HEADERS_SHA, "External include directories")
    for name, expected in record["objects"].items():
        if audit or not name.startswith(old + "/"):
            check(sha(host_path(name)), expected, PurePosixPath(name).name)
    if audit:
        original = host_path(old)
        tree = original / "source"
        archived = {p.relative_to(tree).as_posix(): sha(p) for p in tree.rglob("*") if p.is_file()}
        check(differences(archived, record["source"]), [], "Archived sources")
        check(sha(original.parent / "qualified.py"), record["driver"], "Original driver")
        for folder in (original, original.parent / "d0local0adapt"):
            check(sha(folder / "BUILD.json"), RECORD_SHA, folder.name)
            check(sha(folder / DLL), ARCHIVE_DLL_SHA, folder.name)


def commands(record, out):
    old = old_root(record)
    result = []
    for argv in record["commands"]:
        cmd = [arg.replace(old, out.as_posix()) for arg in argv]
        output = cmd[cmd.index("-o") + 1]
        check(Path(output).parent, out, "Compiler output directory")
        result.append(cmd)
    result[-1].insert(1, IMAGE_BASE)
    return result


def check_build(record, plan, out):
    old = old_root(record)
    linked = {p.replace(old, out.as_posix()): h for p, h in record["objects"].items()}
    for name, digest in RETAINED_OBJECTS.items():
        path = (out / name).as_posix()
        if path in linked:
            linked[path] = digest
    check(sorted(plan["objects"]), sorted(linked), "Link inputs")
    for name, expected in linked.items():
        if not plan["changed"] or Path(name).parent != out:
            check(plan["objects"][name], expected, Path(name).name)
    if not plan["changed"]:
        check(plan["library"], DLL_SHA, "Rebuilt baseline DLL")


def compile_native(out, plan, record):
    env = dict(os.environ, TMPDIR=str(out))
    env["PATH"] = str(Path(plan["commands"][0][0]).parent) + os.pathsep + env["PATH"]
    if not plan["changed"]:
        env["SOURCE_DATE_EPOCH"] = PE_EPOCH
    plan["source_date_epoch"] = env.get("SOURCE_DATE_EPOCH")
    for i, argv in enumerate(plan["commands"]):
        with (out / f"compile{i}.log").open("xb") as log:
            subprocess.run(argv, cwd=out, env=env, check=True, stdout=log, stderr=subprocess.STDOUT)
    verify_inputs(record, False)
    for name, expected in plan["source"].items():
        check(sha(out / "source" / name), expected, name)
    plan["objects"] = {p: sha(Path(p)) for p in plan["commands"][-1] if p.endswith((".o", ".a"))}
    plan["library"] = sha(out / DLL)
    (out / "BUILD.json").write_text(json.dumps(plan, indent=2) + "\n", encoding="utf-8")
    check_build(record, plan, out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--record", type=Path, help="preserved d0local0adapt/BUILD.json")
    parser.add_argument("--audit", action="store_true", help="also verify the old outputs and source tree")
    parser.add_argument("--dll", type=Path, help="also check the Pivot4 DLL by raw SHA-256")
    parser.add_argument("--out", type=Path, help="create a new, private working directory")
    parser.add_argument("--variant", action="store_true", help="allow explicit edits to the overlay")
    parser.add_argument("--build", action="store_true", help="invoke the archived Linux cross-toolchain")
    args = parser.parse_args()
    if (args.audit or args.variant or args.build) and not args.record:
        parser.error("--audit, --variant and --build require --record")
    if args.build and (os.name != "posix" or not args.out):
        parser.error("--build requires --out on the Linux cross-build host")
    if args.variant and args.dll:
        parser.error("--dll checks only the baseline")
    files = sources()
    hashes = {name: sha(path) for name, path in files.items()}
    record = read_record(args.record) if args.record else None
    changed = verify_sources(hashes, record, args.variant)
    if args.dll:
        check(sha(args.dll), DLL_SHA, args.dll)
        print(f"Verified {args.dll.name}, SHA-256 {DLL_SHA}")
    if record:
        verify_inputs(record, args.audit)
        print("Verified build record, compiler, external headers and reused link inputs")
        if args.audit:
            print("Verified archived source, driver, both DLLs and all original link inputs")
    print(f"{len(files)} sources, SHA-256 {fingerprint(hashes)}")
    if changed:
        print("Variant changes: " + ", ".join(changed))
    if args.out:
        out = args.out.resolve()
        protected = [HERE, C76]
        if record:
            protected.append(host_path(old_root(record)).parent.resolve())
        if any(out.is_relative_to(folder) for folder in protected):
            parser.error("Use a new output directory outside the sources and archive")
        plan = dict(source=hashes, changed=changed, driver=sha(Path(__file__)))
        if record:
            plan.update(record=RECORD_SHA, compiler=record["compiler"], headers=HEADERS_SHA,
                        commands=commands(record, out))
        materialize(out, files, hashes)
        (out / "INPUTS.json").write_text(json.dumps(plan, indent=2) + "\n", encoding="utf-8")
        if args.build:
            compile_native(out, plan, record)
            print(f"Built {DLL}, SHA-256 {plan['library']}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
