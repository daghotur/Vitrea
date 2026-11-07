#!/usr/bin/env python3
"""Fail if a tracked file carries a secret, a personal path, a stray binary or too many bytes.

Runs in CI over `git ls-files`; run it locally before pushing.
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SECRETS = {
    'GitHub token': r'\b(gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{50,})\b',
    'GitLab token': r'\bglpat-[A-Za-z0-9_-]{20,}\b',
    'Slack token': r'\bxox[abposr]-[A-Za-z0-9-]{10,}\b',
    'AWS access key': r'\bAKIA[0-9A-Z]{16}\b',
    'private key': r'-----BEGIN [A-Z ]*PRIVATE KEY-----',
    'Modrinth token': r'\bmrp_[A-Za-z0-9]{30,}\b',
    'Discord webhook': r'discord(?:app)?\.com/api/webhooks/\d+/[\w-]+',
    'Minecraft session': r'(?i)\b(access_?token|client_?token|session_?id)\b\s*[:=]\s*["\']?[A-Za-z0-9._-]{20,}',
}
PERSONAL = r'(/home/[a-z_][\w-]*/|/Users/[\w.-]+/|[A-Za-z]:\\+Users\\+)'
BINARIES = ('gradle/wrapper/gradle-wrapper.jar', 'iris/src/main/resources/assets/', 'docs/images/')
MAX_BYTES = 1 << 20


def main():
    # tracked files plus the untracked ones a commit would pick up
    files = subprocess.run(['git', 'ls-files', '-z', '--cached', '--others', '--exclude-standard'],
                           cwd=ROOT, check=True, capture_output=True).stdout
    problems = []
    for name in filter(None, files.decode().split('\0')):
        path = ROOT / name
        if not path.is_file() or name == 'tools/check_hygiene.py':
            continue
        data = path.read_bytes()
        if len(data) > MAX_BYTES:
            problems.append(f'{name}: {len(data)} bytes, limit {MAX_BYTES}')
        if b'\0' in data[:8192]:
            if not name.startswith(BINARIES):
                problems.append(f'{name}: binary file outside {", ".join(BINARIES)}')
            continue
        text = data.decode('utf-8', errors='replace')
        for label, pattern in SECRETS.items():
            for match in re.finditer(pattern, text):
                line = text.count('\n', 0, match.start()) + 1
                problems.append(f'{name}:{line}: looks like a {label}')
        for match in re.finditer(PERSONAL, text):
            line = text.count('\n', 0, match.start()) + 1
            problems.append(f'{name}:{line}: personal path {match.group(0)!r}')
    for problem in problems:
        print(problem)
    print(f'hygiene: {len(problems)} problem(s)')
    return 1 if problems else 0


if __name__ == '__main__':
    sys.exit(main())
