#!/usr/bin/env python3
"""Build Vitrea from pinned inputs.

Stages run in this order; each one verifies what it consumes:

  deps       download the Maven artifacts listed in pins.json, check SHA-256
  sources    fetch Angelica and Celeritas at the pinned commits, apply patches/
  glsm       rebuild the GLSM classes touched by patches/glsm over the released jar
  backend    compile the LWJGL 3 render backend touched by patches/lwjgl3-backend
  celeritas  build Celeritas forge122 at its pin (cached in build/upstream)
  core       Gradle build of core/  -> vitrea-core-<version>.jar
  iris       Gradle build of iris/  -> vitrea-<version>.jar, with data checks
  verify     compare every jar entry with the reference recorded after in-game testing
  dist       copy the jars to dist/ with SHA256SUMS and build-info.json

`python3 build.py` runs all stages. `python3 build.py core iris` runs only the named ones.
`python3 build.py bless --note "..."` records the current jars as the new tested reference.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import time
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
BUILD = ROOT / 'build'
DEPS = BUILD / 'deps'
SRC = BUILD / 'src'
UPSTREAM = BUILD / 'upstream'
DIST = ROOT / 'dist'
REFERENCE = ROOT / 'reference'
PINS = json.loads((ROOT / 'pins.json').read_text('utf-8'))
STAGES = ['deps', 'sources', 'glsm', 'backend', 'celeritas', 'core', 'iris', 'verify', 'dist']
ANY_JDK = False


def properties(path):
    result = {}
    for line in path.read_text('utf-8').splitlines():
        line = line.strip()
        if line and not line.startswith('#'):
            key, _, value = line.partition('=')
            result[key.strip()] = value.strip()
    return result


VERSION = properties(ROOT / 'vitrea.properties')['version']


def log(message):
    print(f'[vitrea] {message}', flush=True)


def sha256(path):
    digest = hashlib.sha256()
    with open(path, 'rb') as stream:
        for block in iter(lambda: stream.read(1 << 20), b''):
            digest.update(block)
    return digest.hexdigest()


def run(cmd, **kwargs):
    log('$ ' + ' '.join(map(str, cmd)))
    subprocess.run(list(map(str, cmd)), check=True, **kwargs)


# ---------------------------------------------------------------- JDKs

def jdk(major):
    """Home of the pinned Zulu JDK: VITREA_JDK_<n>, JAVA_HOME_<n>_X64 (setup-java) or SDKMAN."""
    want = PINS['jdk'][str(major)]
    home = None
    for var in (f'VITREA_JDK_{major}', f'JAVA_HOME_{major}_X64', f'JAVA_HOME_{major}_ARM64'):
        if os.environ.get(var):
            home = Path(os.environ[var])
            break
    if home is None:
        home = Path.home() / f'.sdkman/candidates/java/{want}-zulu'
    release = home / 'release'
    if not release.is_file():
        raise SystemExit(f'JDK {major} not found at {home}; set VITREA_JDK_{major}')
    info = properties(release)
    version = info.get('JAVA_VERSION', '').strip('"')
    if version.startswith('1.8.0_'):
        version = '8.0.' + version[len('1.8.0_'):]
    vendor = info.get('IMPLEMENTOR', '').strip('"')
    if (version != want or 'Azul' not in vendor) and not ANY_JDK:
        raise SystemExit(f'JDK {major} at {home} is {vendor} {version}; the build is pinned to Zulu {want}. '
                         'Bytecode is compared with the tested jars, so other compilers are refused '
                         '(--any-jdk overrides for local experiments).')
    return home


def gradle_toolchain_args():
    homes = ','.join(str(jdk(major)) for major in (8, 17, 21, 25))
    return [f'-Porg.gradle.java.installations.paths={homes}',
            '-Porg.gradle.java.installations.auto-detect=false',
            '-Porg.gradle.java.installations.auto-download=false']


# ---------------------------------------------------------------- deps

def artifact_file(key):
    group, name, version, *classifier = PINS['artifacts'][key]['coordinate'].split(':')
    suffix = f'-{classifier[0]}' if classifier else ''
    return f'{name}-{version}{suffix}.jar'


def dep(key):
    return DEPS / artifact_file(key)


def download(url, dest, expected):
    for attempt in range(1, 4):
        part = dest.with_name(dest.name + '.part')
        try:
            request = urllib.request.Request(url, headers={'User-Agent': 'vitrea-build'})
            with urllib.request.urlopen(request, timeout=120) as response, open(part, 'wb') as out:
                shutil.copyfileobj(response, out)
        except OSError as error:
            log(f'download failed ({attempt}/3): {url}: {error}')
            time.sleep(2 * attempt)
            continue
        actual = sha256(part)
        if actual != expected:
            part.unlink()
            raise SystemExit(f'SHA-256 mismatch for {url}: expected {expected}, got {actual}')
        part.replace(dest)
        return
    raise SystemExit(f'could not download {url}')


def stage_deps():
    DEPS.mkdir(parents=True, exist_ok=True)
    for key, spec in PINS['artifacts'].items():
        dest = dep(key)
        if dest.is_file() and sha256(dest) == spec['sha256']:
            continue
        group, name, version, *classifier = spec['coordinate'].split(':')
        url = f"{PINS['repositories'][spec['repository']]}/{group.replace('.', '/')}/{name}/{version}/{dest.name}"
        log(f'fetch {spec["coordinate"]}')
        download(url, dest, spec['sha256'])
    log(f'{len(PINS["artifacts"])} artifacts verified in {DEPS.relative_to(ROOT)}')


# ---------------------------------------------------------------- sources

def git(path, *args, capture=False):
    cmd = ['git', '-C', str(path), *args]
    if capture:
        return subprocess.run(cmd, check=True, capture_output=True, text=True).stdout.strip()
    run(cmd)


def checkout(name):
    """Shallow checkout of a pinned commit; reset to pristine on every run."""
    spec = PINS['sources'][name]
    dest = SRC / name
    if not (dest / '.git').is_dir() or git(dest, 'rev-parse', 'HEAD', capture=True) != spec['commit']:
        shutil.rmtree(dest, ignore_errors=True)
        dest.mkdir(parents=True)
        git(dest, 'init', '-q')
        if spec.get('paths'):
            git(dest, 'sparse-checkout', 'set', '--no-cone', *spec['paths'])
        git(dest, 'fetch', '-q', '--depth', '1', spec['url'], spec['commit'])
        git(dest, '-c', 'advice.detachedHead=false', 'checkout', '-q', '--detach', 'FETCH_HEAD')
    git(dest, 'reset', '-q', '--hard', spec['commit'])
    git(dest, 'clean', '-q', '-fdx')
    head = git(dest, 'rev-parse', 'HEAD', capture=True)
    if head != spec['commit']:
        raise SystemExit(f'{name}: expected {spec["commit"]}, checked out {head}')
    return dest


def patches(component):
    return sorted((ROOT / 'patches' / component).glob('*.patch'))


def touched_files(component):
    files = set()
    for patch in patches(component):
        for line in patch.read_text('utf-8').splitlines():
            if line.startswith('+++ b/'):
                files.add(line[len('+++ b/'):])
    return sorted(files)


def stage_sources():
    angelica = checkout('angelica')
    for component in ('glsm', 'lwjgl3-backend'):
        for patch in patches(component):
            git(angelica, 'apply', '--whitespace=nowarn', str(patch))
    checkout('celeritas')
    log('sources at pinned commits, patches applied')


# ---------------------------------------------------------------- glsm and backend

def javac(major, sources, classpath, release=None):
    out = Path(tempfile.mkdtemp(prefix='vitrea-javac-'))
    args = ['--release', release] if release else []
    run([jdk(major) / 'bin/javac', *args, '-g', '-encoding', 'UTF-8', '-implicit:none', '-proc:none',
         '-cp', os.pathsep.join(map(str, classpath)), '-d', out, *sources])
    classes = {p.relative_to(out).as_posix(): p.read_bytes() for p in sorted(out.rglob('*.class'))}
    shutil.rmtree(out)
    return classes


ZIP_TIME = (2026, 11, 7, 0, 0, 0)


def write_entry(jar, name, data):
    info = zipfile.ZipInfo(name, ZIP_TIME)
    info.compress_type = zipfile.ZIP_DEFLATED
    jar.writestr(info, data)


def patch_record(component):
    return {f'patches/{component}/{p.name}': sha256(p) for p in patches(component)}


def glsm_jar():
    return UPSTREAM / f"glsm-{PINS['sources']['angelica']['version']}-p{len(patches('glsm')):04d}.jar"


LWJGL3_AWARE = 'me/eigenraven/lwjgl3ify/api/Lwjgl3Aware.class'


def lwjgl3ify_api():
    """GLSM is annotated with lwjgl3ify's Lwjgl3Aware; the rest of lwjgl3ify shadows LWJGL 2 classes."""
    out = DEPS / 'lwjgl3ify-3.0.31-api.jar'
    with zipfile.ZipFile(dep('lwjgl3ify')) as full, zipfile.ZipFile(out, 'w') as api:
        write_entry(api, LWJGL3_AWARE, full.read(LWJGL3_AWARE))
    return out


def stage_glsm():
    angelica = SRC / 'angelica'
    base = dep('glsm')
    classpath = [base, *(dep(k) for k in ('gtnhlib-dev', 'eventbus', 'celeritas-common', 'joml',
                 'glsl-transformation-lib', 'antlr4-runtime', 'jcpp')), lwjgl3ify_api(),
                 *(dep(k) for k in ('lwjgl', 'lwjgl2', 'fastutil', 'guava', 'commons-lang3', 'log4j-api-beta9',
                                    'jsr305', 'asm', 'asm-tree'))]
    sources = touched_files('glsm')
    classes = javac(21, [angelica / s for s in sources], classpath, release='21')
    out = glsm_jar()
    UPSTREAM.mkdir(parents=True, exist_ok=True)
    provenance = {
        'version': out.stem.removeprefix('glsm-'),
        'source': PINS['sources']['angelica']['url'], 'source_pin': PINS['sources']['angelica']['commit'],
        'base': PINS['artifacts']['glsm']['coordinate'], 'base_sha256': PINS['artifacts']['glsm']['sha256'],
        'patches': patch_record('glsm'), 'rebuilt': sorted(classes),
    }
    with zipfile.ZipFile(base) as old, zipfile.ZipFile(out, 'w') as new:
        for info in old.infolist():
            new.writestr(info, classes.pop(info.filename, None) or old.read(info))
        for name, data in sorted(classes.items()):
            write_entry(new, name, data)
        name = f"META-INF/glsm-{provenance['version'].split('-')[-1]}-source.json"
        write_entry(new, name, json.dumps(provenance, sort_keys=True, indent=2) + '\n')
    log(f'{out.name}: {len(provenance["rebuilt"])} classes rebuilt from {len(provenance["patches"])} patches')


BACKEND_SERVICE = 'META-INF/services/com.gtnewhorizons.angelica.glsm.backend.RenderBackend'
BACKEND_PROVIDER = 'com.gtnewhorizons.angelica.lwjgl3.Lwjgl3GLRenderBackend\n'


def backend_jar():
    return UPSTREAM / (f"lwjgl3-backend-{PINS['sources']['angelica']['version']}"
                       f"-cleanroom-p{len(patches('lwjgl3-backend')):04d}.jar")


def stage_backend():
    angelica = SRC / 'angelica'
    classpath = [glsm_jar(), *(dep(k) for k in ('lwjgly', 'foundation', 'lwjgl', 'lwjgl-opengl', 'lwjgl-sdl',
                                                 'log4j-api'))]
    # Foundation ships Java 25 class files, so this module needs javac 25 targeting Java 21.
    classes = javac(25, [angelica / s for s in touched_files('lwjgl3-backend')], classpath, release='21')
    out = backend_jar()
    version = out.stem.removeprefix('lwjgl3-backend-')
    angelica_pin = PINS['sources']['angelica']
    source_txt = (f"Angelica {angelica_pin['version']} {angelica_pin['commit']}\n"
                  + ''.join(f'Patch: {p}\n' for p in patch_record('lwjgl3-backend'))
                  + f"GLSM: {glsm_jar().stem.removeprefix('glsm-')}; LWJGL: 3.4.3; LWJGLY: 2.3.0; Foundation: 0.22.2\n")
    entries = dict(classes)
    entries[BACKEND_SERVICE] = BACKEND_PROVIDER.encode()
    entries['META-INF/MANIFEST.MF'] = f'Manifest-Version: 1.0\r\nImplementation-Version: {version}\r\n\r\n'.encode()
    entries['META-INF/angelica-source.txt'] = source_txt.encode()
    with zipfile.ZipFile(out, 'w') as jar:
        for name, data in sorted(entries.items()):
            write_entry(jar, name, data)
    log(f'{out.name}: {", ".join(sorted(classes))}')


# ---------------------------------------------------------------- celeritas

CELERITAS_JAR = 'celeritas-forge-mc12.2-2.5.0-dev.jar'


def celeritas_jar():
    return UPSTREAM / CELERITAS_JAR


def stage_celeritas():
    out = celeritas_jar()
    stamp = out.with_suffix('.commit')
    commit = PINS['sources']['celeritas']['commit']
    if out.is_file() and stamp.is_file() and stamp.read_text().strip() == commit:
        log(f'{out.name}: reusing build of {commit[:10]}')
        return
    source = SRC / 'celeritas'
    env = dict(os.environ, JAVA_HOME=str(jdk(25)))
    run([source / 'gradlew', '--console=plain', '--no-daemon', '-Pceleritas_target_versions=1.12.2',
         *gradle_toolchain_args(), 'packageJar'], cwd=source, env=env)
    built = source / 'build/libs' / PINS['sources']['celeritas']['version'] / CELERITAS_JAR
    UPSTREAM.mkdir(parents=True, exist_ok=True)
    shutil.copy2(built, out)
    stamp.write_text(commit + '\n')
    log(f'{out.name}: {sha256(out)}')


# ---------------------------------------------------------------- gradle modules

def gradle(project):
    # A fresh JVM per module: RFG's reobf reads the reference jars through the JDK's global JarFile cache,
    # and a daemon that saw an older copy of a rewritten jar leaves Minecraft calls unmapped.
    env = dict(os.environ, JAVA_HOME=str(jdk(21)))
    run([ROOT / 'gradlew', '--console=plain', '--no-daemon', '-p', project, *gradle_toolchain_args(), 'build'],
        cwd=ROOT, env=env)


def check_versions():
    for path in ('core/src/main/java/glsmspike/GlsmSpikeMod.java', 'iris/src/main/java/iriscr/BuildInfo.java'):
        found = re.search(r'\bVERSION = "([^"]+)"', (ROOT / path).read_text('utf-8')).group(1)
        if found != VERSION:
            raise SystemExit(f'{path} says {found}, vitrea.properties says {VERSION}')


def stage_core():
    check_versions()
    gradle('core')


def stage_iris():
    gradle('iris')


# ---------------------------------------------------------------- verify, dist, bless

def outputs():
    return {
        'vitrea-core': ROOT / f'core/build/libs/vitrea-core-{VERSION}.jar',
        'vitrea': ROOT / f'iris/build/libs/vitrea-{VERSION}.jar',
        'celeritas': celeritas_jar(),
    }


def entries(jar):
    with zipfile.ZipFile(jar) as archive:
        return {i.filename: hashlib.sha256(archive.read(i)).hexdigest()
                for i in archive.infolist() if not i.is_dir()}


def stage_verify():
    failed = False
    for artifact, jar in outputs().items():
        reference = json.loads((REFERENCE / f'{artifact}.json').read_text('utf-8'))
        want, got = reference['entries'], entries(jar)
        changed = {n for n in want.keys() & got.keys() if want[n] != got[n]}
        added, removed = got.keys() - want.keys(), want.keys() - got.keys()
        expected = reference.get('expected_changes', {})
        differing = changed | added | removed
        unexpected = sorted(differing - expected.keys())
        stale = sorted(expected.keys() - differing)
        same = len(want.keys() & got.keys()) - len(changed)
        log(f'{artifact}: {same} entries identical to {reference["jar"]} ({reference["tested"]}); '
            f'{len(differing)} differ, all expected: {not unexpected}')
        for name in sorted(differing & expected.keys()):
            log(f'  expected  {name}: {expected[name]}')
        for name in unexpected:
            kind = 'added' if name in added else 'removed' if name in removed else 'changed'
            log(f'  UNEXPECTED {kind}: {name}')
        for name in stale:
            log(f'  STALE expectation, entry is identical: {name}')
        failed |= bool(unexpected or stale)
    if failed:
        raise SystemExit('jars differ from the in-game tested reference; test them in game, then run '
                         '`python3 build.py bless --note "..."`')


def dos_time(year, month, day, hour, minute, second):
    return (hour << 11) | (minute << 5) | (second // 2), ((year - 1980) << 9) | (month << 5) | day


def normalize_jar(source, dest):
    """Copy a jar with fixed timestamps and no extra fields, keeping entry order and compressed bytes.

    RFG writes the reobfuscated jar through SpecialSource with the current time; everything else in it
    is deterministic, so this makes release checksums reproducible from source.
    """
    time_, date = dos_time(1980, 2, 1, 0, 0, 0)
    raw = source.read_bytes()
    out, central = bytearray(), bytearray()
    with zipfile.ZipFile(source) as jar:
        infos = jar.infolist()
    for info in infos:
        o = info.header_offset
        signature, needed, flags, _, _, _, _, _, _, name_len, extra_len = struct.unpack('<IHHHHHIIIHH', raw[o:o + 30])
        if signature != 0x04034b50 or info.flag_bits & 0x1:
            raise SystemExit(f'{source.name}: unsupported entry {info.filename}')
        name = raw[o + 30:o + 30 + name_len]
        start = o + 30 + name_len + extra_len
        flags &= ~0x8  # sizes go into the headers, so no data descriptor follows
        offset = len(out)
        out += struct.pack('<IHHHHHIIIHH', 0x04034b50, needed, flags, info.compress_type, time_, date, info.CRC,
                           info.compress_size, info.file_size, len(name), 0) + name
        out += raw[start:start + info.compress_size]
        central += struct.pack('<IHHHHHHIIIHHHHHII', 0x02014b50, (info.create_system << 8) | info.create_version,
                               needed, flags, info.compress_type, time_, date, info.CRC, info.compress_size,
                               info.file_size, len(name), 0, 0, 0, info.internal_attr, info.external_attr,
                               offset) + name
    end = struct.pack('<IHHHHIIH', 0x06054b50, 0, 0, len(infos), len(infos), len(central), len(out), 0)
    dest.write_bytes(bytes(out + central + end))
    if entries(dest) != entries(source):
        raise SystemExit(f'{source.name}: normalized copy changed entry contents')


def stage_dist():
    shutil.rmtree(DIST, ignore_errors=True)
    DIST.mkdir()
    commit = PINS['sources']['celeritas']['commit']
    names = {'vitrea-core': f'vitrea-core-{VERSION}.jar', 'vitrea': f'vitrea-{VERSION}.jar',
             'celeritas': CELERITAS_JAR.replace('.jar', f'-{commit[:8]}.jar')}
    for artifact, jar in outputs().items():
        if artifact == 'celeritas':
            shutil.copy2(jar, DIST / names[artifact])  # its own build is already reproducible
        else:
            normalize_jar(jar, DIST / names[artifact])
    sums = ''.join(f'{sha256(DIST / n)}  {n}\n' for n in sorted(names.values()))
    (DIST / 'SHA256SUMS').write_text(sums)
    info = {'version': VERSION, 'jdk': PINS['jdk'], 'sources': PINS['sources'],
            'patches': {c: patch_record(c) for c in ('glsm', 'lwjgl3-backend')},
            'jars': {names[a]: sha256(DIST / names[a]) for a in names}}
    (DIST / 'build-info.json').write_text(json.dumps(info, indent=2) + '\n')
    log('dist/:\n' + sums.rstrip())


def bless(note):
    REFERENCE.mkdir(exist_ok=True)
    for artifact, jar in outputs().items():
        record = {'artifact': artifact, 'jar': jar.name, 'sha256': sha256(jar), 'tested': note,
                  'expected_changes': {}, 'entries': dict(sorted(entries(jar).items()))}
        (REFERENCE / f'{artifact}.json').write_text(json.dumps(record, indent=1) + '\n')
        log(f'reference/{artifact}.json <- {jar.name}')


def main():
    global ANY_JDK
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('stages', nargs='*', help=f'subset of: {" ".join(STAGES)}; or "bless"')
    parser.add_argument('--note', help='bless: where and how the jars were tested in game')
    parser.add_argument('--any-jdk', action='store_true', help='accept JDKs other than the pinned Zulu builds')
    args = parser.parse_args()
    ANY_JDK = args.any_jdk
    if args.stages == ['bless']:
        if not args.note:
            raise SystemExit('bless needs --note describing the in-game test')
        return bless(args.note)
    unknown = set(args.stages) - set(STAGES)
    if unknown:
        raise SystemExit(f'unknown stage(s): {" ".join(sorted(unknown))}')
    for stage in [s for s in STAGES if not args.stages or s in args.stages]:
        log(f'== {stage}')
        globals()[f'stage_{stage}']()


if __name__ == '__main__':
    main()
