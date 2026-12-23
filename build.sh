#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .cache build dist
# Fresh output prevents deleted classes from leaking into later tester builds.
BUILD_DIR=$(mktemp -d "$PWD/build/run.XXXXXXXX")
mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/test-classes"
# Preserve the conventional paths used by the GUI harness.
for name in classes test-classes; do
  if [ -e "build/$name" ] || [ -L "build/$name" ]; then
    mv "build/$name" "$BUILD_DIR/previous-$name"
  fi
  ln -s "${BUILD_DIR##*/}/$name" "build/$name"
done
PLUGIN_VERSION="${FOTOSHI_PLUGIN_VERSION:-0.1.0-dev}"
if [[ ! "$PLUGIN_VERSION" =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]]; then
  echo 'Invalid plugin version' >&2; exit 1
fi
JOSM_JAR="${JOSM_JAR:-.cache/josm-tested.jar}"
if [ ! -f "$JOSM_JAR" ]; then
  curl --fail --location --silent --show-error https://josm.openstreetmap.de/download/josm-snapshot-19678.jar -o "$JOSM_JAR.tmp"
  mv "$JOSM_JAR.tmp" "$JOSM_JAR"
fi
find src/main/java -name '*.java' > build/sources
if [ -z "${JOSM_JAR_OVERRIDE:-}" ] && [ "$JOSM_JAR" = .cache/josm-tested.jar ]; then
  if command -v sha256sum >/dev/null 2>&1; then HASH_COMMAND=sha256sum; else HASH_COMMAND='shasum -a 256'; fi
  echo '9bae2b2b105002e4a948441a7e8a5fa4c184f7cfddd031d9a64d18a8d6d645fd  .cache/josm-tested.jar' | $HASH_COMMAND -c -
fi
CP_SEPARATOR=:
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) CP_SEPARATOR=';' ;; esac
javac --release 21 -Xlint:all -cp "$JOSM_JAR" -d build/classes @build/sources
cat > build/MANIFEST.MF <<MANIFEST
Manifest-Version: 1.0
Plugin-Class: org.openstreetmap.josm.plugins.fotoshi_official.FotoshiPlugin
Plugin-Mainversion: 19678
Plugin-Minimum-Java-Version: 21
Plugin-Version: $PLUGIN_VERSION
Plugin-Description: Fotoshi — photographed places and photos for mapping
Author: Fotoshi contributors
Plugin-Icon: images/fotoshi.svg
Plugin-Link: https://github.com/fotoshi-labs/fotoshi-josm
Plugin-License: GPL-2.0-or-later

MANIFEST
jar --create --file dist/fotoshi_official.jar --manifest build/MANIFEST.MF -C build/classes . -C . LICENSE -C . THIRD_PARTY_NOTICES.md -C . licenses
if [ -d src/main/resources ]; then
  jar --update --file dist/fotoshi_official.jar -C src/main/resources .
fi
cp dist/fotoshi_official.jar dist/fotoshi.jar
if [ "${1:-}" = test ]; then
  find src/test/java -name '*.java' > build/tests
  javac --release 21 -cp "$JOSM_JAR${CP_SEPARATOR}build/classes" -d build/test-classes @build/tests
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.CoreTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.TranslationSmoke
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.OpeningHoursTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.PhotoPositionsTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.SuggestionsTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.SuggestionTableTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.MappingEditsTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.ReferenceTagsTest
  java -ea -Djava.awt.headless=true -cp "$JOSM_JAR${CP_SEPARATOR}build/classes${CP_SEPARATOR}src/main/resources${CP_SEPARATOR}build/test-classes" org.openstreetmap.josm.plugins.fotoshi_official.PhotoFiltersTest
fi
