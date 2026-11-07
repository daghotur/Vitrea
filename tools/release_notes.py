#!/usr/bin/env python3
"""Print the GitHub release notes for a tag: its CHANGELOG section, the files and their checksums.

Usage: release_notes.py v0.1.0   (after build.py has filled dist/)
Fails when the tag does not match vitrea.properties or CHANGELOG.md has no section for it.
"""
import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main(tag):
    version = re.search(r'^version=(\S+)', (ROOT / 'vitrea.properties').read_text('utf-8'), re.M).group(1)
    if tag != f'v{version}':
        sys.exit(f'tag {tag} does not match vitrea.properties version {version}')
    changelog = (ROOT / 'CHANGELOG.md').read_text('utf-8')
    section = re.search(rf'^## \[{re.escape(version)}\][^\n]*\n(.*?)(?=^## |\Z)', changelog, re.S | re.M)
    if not section:
        sys.exit(f'CHANGELOG.md has no section for {version}')
    celeritas = json.loads((ROOT / 'pins.json').read_text('utf-8'))['sources']['celeritas']
    commit = celeritas['commit']
    sums = (ROOT / 'dist/SHA256SUMS').read_text('utf-8').strip()
    repo = os.environ.get('GITHUB_REPOSITORY', '<owner>/<repo>')
    print(f"""{section.group(1).strip()}

### Files

| File | Contents |
|---|---|
| `vitrea-{version}.jar` | Iris shader support (modid `iriscr`) |
| `vitrea-core-{version}.jar` | GLSM and the native LWJGL 3 backend (modid `glsmspike`) |
| `celeritas-forge-mc12.2-{celeritas['version']}-{commit[:8]}.jar` | **unofficial** build of [Celeritas](https://git.taumc.org/embeddedt/celeritas/src/commit/{commit}) `{commit[:8]}` (LGPL-3.0), made by this CI because Celeritas has no official binaries. Its author does not support third-party builds: report problems here |

All three go into `mods/` of a Cleanroom 1.12.2 instance; see the README for the full setup.

### Verify

```
{sums}
```

The jars are rebuilt byte for byte by `python3 build.py` at this tag. Their build provenance is
attested by GitHub: `gh attestation verify <jar> --repo {repo}`.
""")


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
