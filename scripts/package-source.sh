#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p dist
python3 - <<'PY'
from pathlib import Path
import subprocess
import zipfile

# Use the reviewed working tree, never .git or ignored local material.
paths = subprocess.check_output(['git', 'ls-files', '-z', '--cached', '--others', '--exclude-standard']).decode().split('\0')
roots = {'src', 'scripts', 'po', 'licenses', 'docs', '.github'}
files = {'README.md', 'README.pt-BR.md', 'README.fr.md', 'README.es.md',
         'LICENSE', 'THIRD_PARTY_NOTICES.md', 'CONTRIBUTING.md', 'SECURITY.md',
         'AGENTS.md', 'build.sh', '.gitignore', '.gitattributes'}
with zipfile.ZipFile('dist/fotoshi-source.zip', 'w', zipfile.ZIP_DEFLATED) as archive:
    for name in sorted(set(paths)):
        path = Path(name)
        if not path.is_file() or path.is_symlink():
            continue
        if name not in files and path.parts[0] not in roots:
            continue
        if any(part in {'screenshots', 'validation', '__pycache__'} for part in path.parts):
            continue
        archive.write(path, 'fotoshi-josm/' + name)
print('Created dist/fotoshi-source.zip (current working source; no Git history)')
PY
