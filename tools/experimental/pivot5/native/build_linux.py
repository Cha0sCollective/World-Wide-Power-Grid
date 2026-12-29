"""Build the Linux x86-64 Pivot solver from the shared, pinned Yard sources."""
import argparse
import hashlib
import json
from pathlib import Path
import platform
import re
import runpy
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]
P4 = HERE.parents[1] / "pivot4/native"
PREBUILT = PROJECT / "tools/native/prebuilt"
LIB = "libpowergridNative7.so"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def stage(source, target, digest):
    if sha(source) != digest:
        raise ValueError(f"Unexpected SHA-256 for {source}")
    target.parent.mkdir(parents=True, exist_ok=True)
    with target.open("xb") as dest:
        dest.write(source.read_bytes())
    if sha(target) != digest:
        raise ValueError(f"Staging error for {source}")


def prepare(args, root):
    # Use the same shared sources, KLU variant and compilation order as Windows.
    # Only JNI, static libraries, OS primitives and toolchain differ.
    windows = json.loads((PREBUILT / "windows/manifest.json").read_text())
    inputs = windows["inputs"].copy()
    for relative, digest in inputs.items():
        if sha(PROJECT / relative) != digest:
            raise ValueError(f"Changed Pivot source input {relative}")
    for file in (Path(__file__), HERE / "c/linux_pool.h", P4 / "linux-inputs.json",
                 P4 / "linux.py", PROJECT / "tools/build_native_solver.py"):
        inputs[file.relative_to(PROJECT).as_posix()] = sha(file)
    plan = json.loads((HERE / "windows-inputs.json").read_text())
    deps = json.loads((P4 / "linux-inputs.json").read_text())
    if plan["suite"] != deps["suite"] or sorted(plan["suite_order"]) != sorted(
            name for name in deps["suite"] if name.endswith(".c")):
        raise ValueError("SuiteSparse inputs differ across platforms")
    for dest, source in plan["sources"].items():
        stage(PROJECT / source, root / dest, inputs[source])
    stage(HERE / "c/linux_pool.h", root / "c/linux_pool.h", inputs["tools/experimental/pivot5/native/c/linux_pool.h"])
    for group, files in deps.items():
        for name, digest in files.items():
            stage(getattr(args, group) / name, root / group / name, digest)
    jni = "tools/native/jni-linux/jni_md.h"
    stage(PROJECT / jni, root / "jdk/include/jni_md.h", inputs[jni])
    # The shared C76 profile clock and optional rejected-equation recorder
    # still use Windows system calls in the source archive.
    runpy.run_path(str(P4 / "linux.py"))["linux_glue"](root)
    return plan, dict(sorted(inputs.items())), windows["source_lock"]


def build(args, root):
    plan, inputs, lock = prepare(args, root)
    compiler = "/usr/bin/gcc"
    commands = []

    def run(*flags):
        cmd = [compiler, *flags]
        commands.append(cmd)
        subprocess.run(cmd, cwd=root, check=True)

    def read(*cmd):
        return subprocess.check_output(cmd, cwd=root, text=True)

    flags = ["-O3", "-fPIC", "-fvisibility=hidden", "-DNCHOLMOD", "-DNDEBUG", "-std=gnu11",
             "-ffp-contract=off", "-pthread", "-D_GNU_SOURCE", "-Werror=implicit-function-declaration",
             "-Werror=incompatible-pointer-types", "-Werror=array-bounds"]
    flags += ["-Isuite/" + name for name in ("SuiteSparse_config", "KLU/Include", "AMD/Include",
                                             "COLAMD/Include", "BTF/Include")]
    flags += ["-Iinclude", "-Inative/sources/superlu/SRC", "-Ijdk/include", "-Ic"]
    objects = []
    for unit in ("sparse", "refactor_klu", "solver", "mna", "exception_handler", "verify",
                 "native_profile", "rejected_capture"):
        cpu = "-mno-avx" if unit in ("exception_handler", "verify") else "-mavx2"
        obj = unit + ".o"
        run(*flags, cpu, "-DpowergridNative_EXPORTS", "-D__declspec(x)=JNIEXPORT",
            "-include", "assert.h", "-include", "string.h", "-c", f"c/{unit}.c", "-o", obj)
        objects.append(obj)
    for index, name in enumerate(plan["suite_order"]):
        source = "c/klu_kernel.c" if name == "KLU/Source/klu_kernel.c" else "suite/" + name
        obj = f"klu-{index}.o"
        run(*flags, "-mavx2", "-c", source, "-o", obj)
        objects.append(obj)
    run("-shared", "-Wl,-z,defs,-z,now,-z,relro,--exclude-libs,ALL,-soname," + LIB,
        "-o", LIB, *objects, "native/linux/superlu/SRC/libsuperlu.a",
        "native/linux/openblas/lib/libopenblas.a", "-lm", "-pthread")

    exports = sorted(s.split()[-1] for s in read("nm", "-D", "--defined-only", LIB).splitlines() if s)
    for method in ("np_LateTrial_checkpoint", "np_LateTrial_debit", "offline_OrderedStamps_apply",
                   "offline_OrderedStamps_accepted", "org_cha0scollective_wwpg_bridge_MatrixBuildScope_enableWindingPrecision",
                   "org_patryk3211_powergrid_electricity_sim_solver_NativeMNA_verifySupport"):
        if "Java_" + method not in exports:
            raise ValueError("Missing JNI symbol " + method)
    needed = re.findall(r"Shared library: \[(.*?)\]", read("readelf", "-d", LIB))
    if set(needed) - {"libc.so.6", "libm.so.6", "ld-linux-x86-64.so.2", "libpthread.so.0",
                      "libdl.so.2", "libgcc_s.so.1"}:
        raise ValueError(f"Unexpected dynamic dependencies {needed}")
    versions = re.findall(r"GLIBC_([0-9.]+)", read("readelf", "-V", LIB))
    glibc = max(versions, key=lambda v: tuple(map(int, v.split("."))))
    if tuple(map(int, glibc.split("."))) > (2, 35):
        raise ValueError(f"Requires glibc {glibc} above the previous 2.35 baseline")
    manifest = dict(platform="linux", sha256=sha(root / LIB), inputs=inputs, source_lock=lock,
                    experiment=dict(id="Pivot 5.12 Sustained + Yard.2", architecture="x86_64 AVX2",
                                    glibc=glibc, compiler=read(compiler, "--version").splitlines()[0],
                                    compiler_sha256=sha(Path(compiler))))
    shutil.copyfile(root / LIB, args.out / LIB)
    (args.out / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    (args.out / "BUILD.json").write_text(json.dumps(dict(commands=commands, exports=exports,
        needed=needed, sha256=manifest["sha256"]), indent=2) + "\n")
    print(LIB, manifest["sha256"], needed, glibc)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ("suite", "native", "jdk", "out"):
        parser.add_argument("--" + option, type=Path, required=True)
    options = parser.parse_args()
    if sys.platform != "linux" or platform.machine() != "x86_64":
        raise RuntimeError("Use a Linux x86-64 host")
    options.out.mkdir(parents=True, exist_ok=False)
    with tempfile.TemporaryDirectory(prefix="pivot5-linux-") as temp:
        build(options, Path(temp))
