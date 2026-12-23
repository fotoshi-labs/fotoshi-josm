#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
export FOTOSHI_PLUGIN_VERSION="${FOTOSHI_PLUGIN_VERSION:-0.1.0-preview.9}"
./build.sh test
PROFILE="$PWD/.cache/ocr-opening-hours-preview-9"
mkdir -p "$PROFILE"
JOSM_JAR="${JOSM_JAR:-.cache/josm-tested.jar}"
CP_SEPARATOR=:
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) CP_SEPARATOR=';' ;; esac
java --add-exports=java.base/sun.security.action=ALL-UNNAMED \
  --add-exports=java.desktop/com.sun.imageio.plugins.jpeg=ALL-UNNAMED \
  --add-exports=java.desktop/com.sun.imageio.spi=ALL-UNNAMED \
  -Xmx512m -Djosm.home="$PROFILE" \
  -cp "$JOSM_JAR${CP_SEPARATOR}dist/fotoshi_official.jar${CP_SEPARATOR}build/test-classes" \
  org.openstreetmap.josm.plugins.fotoshi_official.OcrPreview --offline=ALL --language="${FOTOSHI_GUI_LANGUAGE:-en}"
