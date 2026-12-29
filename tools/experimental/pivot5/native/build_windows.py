"""Rebuild the retained Windows Pivot solver from pinned local inputs on Linux."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[3]
DLL = "libpowergridNative7.dll"


def verify(path, expected):
    found = hashlib.sha256(path.read_bytes()).hexdigest()
    if expected != found:
        raise ValueError(f"Unexpected SHA-256 for {path}: {found}")


def stage(src, dest, expected):
    verify(src, expected)
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(src, dest)
    verify(dest, expected)


def build(args):
    pins = json.loads((HERE / "windows-inputs.json").read_text())
    manifest = json.loads((PROJECT / "tools/native/prebuilt/windows/manifest.json").read_text())
    for name, digest in manifest["inputs"].items():
        verify(PROJECT / name, digest)
    compiler = args.compiler.absolute()
    verify(compiler, pins["compiler_sha256"])
    out = args.output.absolute()
    out.mkdir(parents=True, exist_ok=False)
    for group in ("native", "suite"):
        for name, digest in pins[group].items():
            stage(getattr(args, group) / name, out / group / name, digest)
    for name, src in (("jni.h", args.jni), ("jni_md.h", args.jni_md)):
        stage(src, out / "jdk" / name, pins["jni"][name])
    for name, src in pins["sources"].items():
        stage(PROJECT / src, out / name, manifest["inputs"][src])

    env = dict(os.environ, SOURCE_DATE_EPOCH=str(pins["source_date_epoch"]),
               TMPDIR=str(out), PATH=str(compiler.parent) + os.pathsep + os.environ["PATH"])
    commands = []

    def run(*params):
        commands.append(params)
        subprocess.run([str(compiler), *params], env=env, cwd=out, check=True)

    flags = ["-O3", "-DNDEBUG", "-DNCHOLMOD", "-mavx2", "-ffp-contract=off", "-std=gnu11"]
    for folder in ("SuiteSparse_config", "KLU/Include", "AMD/Include", "COLAMD/Include", "BTF/Include"):
        flags.append("-Isuite/" + folder)
    flags.extend(["-Iinclude", "-Inative/sources/superlu/SRC", "-Ijdk", "-Ic"])
    klu = []
    for index, name in enumerate(pins["suite_order"]):
        obj = f"klu-{index}.o"
        # The modified KLU kernel supports a prevalidated permutation in one block.
        source = "c/klu_kernel.c" if name == "KLU/Source/klu_kernel.c" else "suite/" + name
        run(*flags, "-c", source, "-o", obj)
        klu.append(obj)
    objects = []
    for unit in ("sparse", "refactor_klu", "solver", "mna", "exception_handler", "verify",
                 "native_profile", "rejected_capture"):
        extra = ["-DpowergridNative_EXPORTS"]
        if unit in ("exception_handler", "verify"):
            extra.append("-mno-avx2")
        if unit in ("sparse", "refactor_klu", "solver", "mna", "native_profile"):
            extra += ["-Werror=implicit-function-declaration", "-Werror=incompatible-pointer-types",
                      "-Werror=array-bounds"]
        obj = unit + ".o"
        run(*flags, *extra, "-c", f"c/{unit}.c", "-o", obj)
        objects.append(obj)
    run("-Wl,--image-base,0x2c0430000", "-shared", "-static-libgcc", "-static", "-o", DLL,
        *objects[:-1], *klu, "native/windows/superlu/SRC/libsuperlu.a",
        "native/windows/openblas/lib/libopenblas.a", objects[-1])
    (out / "commands.json").write_text(json.dumps(commands, indent=2) + "\n")
    verify(out / DLL, pins["sha256"])
    verify(out / DLL, manifest["sha256"])
    print(f"Verified {DLL} {pins['sha256']}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ("compiler", "native", "suite", "jni", "jni-md", "output"):
        parser.add_argument("--" + arg, type=Path, required=True)
    build(parser.parse_args())
