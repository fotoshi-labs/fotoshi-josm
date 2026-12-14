#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build po
find src/main/java -name '*.java' | LC_ALL=C sort > build/i18n-sources
"${XGETTEXT:-xgettext}" --language=Java --from-code=UTF-8 --sort-output \
  --keyword=tr --keyword=marktr --keyword=trn:1,2 \
  --flag=tr:1:java-format --flag=trn:1:java-format --flag=trn:2:java-format \
  --add-comments=TRANSLATORS --package-name=fotoshi --package-version=0.1.0 \
  --copyright-holder='Fotoshi contributors' \
  --msgid-bugs-address='https://github.com/fotoshi-labs/fotoshi-josm/issues' \
  --files-from=build/i18n-sources --output=po/fotoshi.pot
python3 scripts/list-translation-strings.py
