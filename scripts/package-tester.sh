#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
./scripts/package-source.sh
python3 - <<'PY'
from pathlib import Path
import hashlib
import re
import subprocess
import zipfile

jar = Path('dist/fotoshi_official.jar')
with zipfile.ZipFile(jar) as archive:
    manifest = archive.read('META-INF/MANIFEST.MF').decode().replace('\r\n ', '')
match = re.search(r'^Plugin-Version: ([A-Za-z0-9._-]+)\r?$', manifest, re.M)
if not match:
    raise SystemExit('Build dist/fotoshi_official.jar before packaging')
version = match.group(1)
commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
name = 'fotoshi-josm-' + version
instructions = f'''Fotoshi Official for JOSM — {version} (tester preview)

Requires Java 21+ and JOSM 19678+. No Fotoshi API key/account needed.

1. Close JOSM. Copy fotoshi_official.jar into its user-data plugins directory:
   Linux: ~/.local/share/JOSM/plugins/
   macOS: ~/Library/JOSM/plugins/
   Windows: %APPDATA%\\JOSM\\plugins\\
   Create the directory if needed; custom profiles may use another location.
   If upgrading our old preview, remove its old fotoshi.jar from that folder.
2. Start JOSM. Open Preferences and enable Expert mode if Advanced is hidden.
   In Advanced, filter for plugins and double-click the plugins row.
   In the list editor, add fotoshi_official as ONE entry (not a new key).
   If upgrading, replace the old fotoshi entry with fotoshi_official.
   Keep every unrelated plugin entry. Click OK in both dialogs and restart.
3. Open an OSM data layer, then Imagery > Fotoshi | Place Photos. Click a place.

The plugin is Fotoshi Official (ID: fotoshi_official). Do not rename its JAR
or use the separate fotoshi entry from JOSM's public catalogue.

Photo zoom: wheel or +/-; fit resets the view. Extract text works on a crop.
Tag Add/Replace changes local data immediately; Ctrl+Z undoes it. Nothing
is uploaded until you use JOSM's normal Upload dialog and confirm.
Load linked OSM objects to see their current tags. Suggestions require
available service data. This is a preview; please report problems.

Update: close JOSM and replace fotoshi_official.jar. Uninstall: remove fotoshi_official from
plugins preferences and delete its JAR.

Corresponding GPL source: fotoshi-source.zip (no private Git history).
Source base commit: {commit}
The bundled source ZIP contains the exact working-tree source for this build.
Rebuild: FOTOSHI_PLUGIN_VERSION={version} ./build.sh test
Photos/source data retain their own licences. See LICENSE and notices.
'''
files = {'fotoshi_official.jar': jar.read_bytes(),
         'fotoshi-source.zip': Path('dist/fotoshi-source.zip').read_bytes(),
         'INSTALL.txt': instructions.encode(),
         'LICENSE': Path('LICENSE').read_bytes(),
         'THIRD_PARTY_NOTICES.md': Path('THIRD_PARTY_NOTICES.md').read_bytes()}
for path in sorted(Path('licenses').glob('*.txt')):
    files[str(path)] = path.read_bytes()
files['SHA256SUMS'] = ''.join(hashlib.sha256(data).hexdigest() + '  ' + path + '\n'
                            for path, data in sorted(files.items())).encode()
output = Path('dist') / (name + '.zip')
with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as archive:
    for path, data in sorted(files.items()):
        archive.writestr(name + '/' + path, data)
checksum = hashlib.sha256(output.read_bytes()).hexdigest()
output.with_suffix('.zip.sha256').write_text(checksum + '  ' + output.name + '\n')
print(f'Created {output}: {output.stat().st_size} bytes')
PY
