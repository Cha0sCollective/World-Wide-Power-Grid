"""Build Pivot4 for glibc Linux x86-64 from the same verified sources as the Windows DLL."""
import argparse
import hashlib
import json
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
SO = 'libpowergridNative7.so'


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def stage(src, dst, expected):
    data = src.read_bytes()
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError(f'Changed native input {src}')
    dst.parent.mkdir(parents=True, exist_ok=True)
    with dst.open('xb') as stream:
        stream.write(data)


def linux_glue(root):
    # Keep the byte-locked Windows/C76 sources intact. Only translate the OS
    # primitives for optional timing and failed-equation capture in the staging tree.
    timer = root / 'c/native_profile.c'
    prefix, jni = timer.read_text().split('JNIEXPORT void JNICALL', 1)
    if prefix.count('QueryPerformance') != 2 or len(prefix.splitlines()) != 4:
        raise ValueError('Review changed native profiler preamble')
    timer.write_text('''#include "solver.h"
#include <time.h>
#include <string.h>
uint64_t wwpg_profile_clock(void) {
    struct timespec t = {0};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (uint64_t)t.tv_sec * UINT64_C(1000000000) + t.tv_nsec;
}
uint64_t wwpg_profile_frequency(void) { return UINT64_C(1000000000); }
JNIEXPORT void JNICALL''' + jni)
    capture = root / 'c/rejected_capture.c'
    code = capture.read_text()
    for before, after in (
        ('#include <io.h>', '#include <unistd.h>'),
        ('_open(filename, _O_WRONLY | _O_CREAT | _O_EXCL | _O_BINARY,',
         'open(filename, O_WRONLY | O_CREAT | O_EXCL,'),
        ('_S_IREAD | _S_IWRITE', 'S_IRUSR | S_IWUSR'),
        ('_fdopen(fd,', 'fdopen(fd,'), ('_close(fd)', 'close(fd)'),
    ):
        if code.count(before) != 1:
            raise ValueError(f'Review changed capture code: {before}')
        code = code.replace(before, after)
    capture.write_text(code)


def build(args, folder):
    project = args.project.resolve()
    native = project / 'tools/experimental/pivot4/native'
    sys.path.insert(0, str(native))
    import baseline
    files = baseline.sources()
    hashes = {k: sha(v) for k, v in files.items()}
    baseline.check(baseline.fingerprint(hashes), baseline.SOURCE_SHA, 'Pivot4 sources')
    for key, path in files.items():
        stage(path, folder / key, hashes[key])
    linux_glue(folder)
    pins = json.loads((HERE / 'linux-inputs.json').read_text())
    for group, entries in pins.items():
        for file, expected in entries.items():
            stage(getattr(args, group) / file, folder / group / file, expected)
    jni = project / 'tools/native/jni-linux/jni_md.h'
    stage(jni, folder / 'jdk/include/jni_md.h', sha(jni))
    flags = ['-fPIC', '-O3', '-DNDEBUG', '-DNCHOLMOD', '-std=gnu11',
             '-ffp-contract=off', '-fvisibility=hidden', '-Werror=implicit-function-declaration',
             '-Werror=incompatible-pointer-types', '-Werror=array-bounds']
    includes = sorted({str(Path('suite', path).parent) for path in pins['suite'] if path.endswith('.h')})
    includes += ['include', 'c', 'jdk/include', 'native/sources/superlu/SRC']
    flags.extend('-I' + name for name in includes)
    compiler = '/usr/bin/gcc'
    commands = []
    def run(*cmd):
        commands.append(cmd)
        subprocess.run(cmd, cwd=folder, check=True)
    objects = []
    for unit in ['sparse','refactor_klu','solver','mna','exception_handler','verify','native_profile','rejected_capture']:
        obj = unit + '.o'
        cpu = '-mno-avx' if unit in ('exception_handler','verify') else '-mavx2'
        run(compiler, *flags, cpu, '-DpowergridNative_EXPORTS', '-D__declspec(x)=JNIEXPORT',
            '-include', 'assert.h', '-include', 'string.h', '-c', f'c/{unit}.c', '-o', obj)
        objects.append(obj)
    for path in pins['suite']:
        if path.endswith('.c'):
            obj = Path(path).stem + '.o'
            if obj in objects:
                raise ValueError(obj)
            run(compiler, *flags, '-mavx2', '-c', 'suite/' + path, '-o', obj)
            objects.append(obj)
    run(compiler, '-shared', '-Wl,-z,defs,-z,now,-z,relro,--exclude-libs,ALL,-soname,' + SO,
        '-o', SO, *objects, 'native/linux/superlu/SRC/libsuperlu.a',
        'native/linux/openblas/lib/libopenblas.a', '-lm', '-lpthread')
    def read(*cmd):
        return subprocess.check_output(cmd, cwd=folder, text=True)
    symbols = sorted(x.split()[-1] for x in read('nm','-D','--defined-only',SO).splitlines() if x.strip())
    for key in ('np_LateTrial_checkpoint', 'np_LateTrial_debit', 'offline_OrderedStamps_apply',
                'offline_OrderedStamps_accepted', 'org_cha0scollective_wwpg_bridge_MatrixBuildScope_enableWindingPrecision',
                'org_patryk3211_powergrid_electricity_sim_solver_NativeMNA_verifySupport'):
        if 'Java_' + key not in symbols:
            raise ValueError('Missing JNI method ' + key)
    needed = re.findall(r'Shared library: \[(.*?)\]', read('readelf','-d',SO))
    if not set(needed) <= {'libc.so.6','libm.so.6','ld-linux-x86-64.so.2','libpthread.so.0','libdl.so.2','libgcc_s.so.1'}:
        raise ValueError(needed)
    glibc = sorted(set(re.findall(r'GLIBC_([0-9.]+)', read('readelf','-V',SO))),
                   key=lambda s: tuple(map(int,s.split('.'))))
    report = dict(sha256=sha(folder / SO), platform='linux', machine=platform.machine(),
                  inputs={v.relative_to(project).as_posix(): hashes[k] for k, v in files.items()},
                  source_sha256=baseline.SOURCE_SHA, builder=sha(Path(__file__)),
                  dependencies=sha(HERE / 'linux-inputs.json'), jni=sha(jni),
                  cc=read(compiler,'--version').splitlines()[0], compiler_sha256=sha(Path(compiler)),
                  commands=commands, symbols=symbols, needed=needed, glibc=glibc)
    shutil.copyfile(folder / SO, args.out / SO)
    (args.out / 'BUILD.json').write_text(json.dumps(report, indent=2)+'\n')
    print(SO, report['sha256'], needed, glibc[-1], flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--project', type=Path, default=HERE.parents[3])
    for group in ('suite','native','jdk','out'):
        parser.add_argument('--' + group, type=Path, required=True)
    options = parser.parse_args()
    if sys.platform != 'linux' or platform.machine() != 'x86_64':
        raise RuntimeError('Use a Linux x86-64 host')
    options.out.mkdir(parents=True, exist_ok=False)
    with tempfile.TemporaryDirectory(prefix='pivot4-linux-') as tmp:
        build(options, Path(tmp))
