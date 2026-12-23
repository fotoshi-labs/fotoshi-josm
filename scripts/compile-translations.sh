#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .cache src/main/resources/data
# Official JOSM compiler, pinned to the audited bytes (no vendored Perl dependencies).
compiler=.cache/josm-i18n.pl
if [ ! -f "$compiler" ]; then
  curl -fsSL https://josm.openstreetmap.de/export/HEAD/osm/applications/editors/josm/i18n/i18n.pl -o "$compiler"
fi
if command -v sha256sum >/dev/null 2>&1; then hash_command=sha256sum; else hash_command='shasum -a 256'; fi
echo "b6bd1698f49de31cb2efe37d19084c3f5ce9daf0439ae8c136bf10520051e523  $compiler" | $hash_command -c -
for catalogue in po/*.po; do
  "${MSGFMT:-msgfmt}" --check-format --check-header "$catalogue" -o /dev/null
done
perl "$compiler" --potfile=po/fotoshi.pot --basedir=src/main/resources/data po/*.po
