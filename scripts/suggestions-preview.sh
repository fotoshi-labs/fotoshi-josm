#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
export FOTOSHI_PLUGIN_VERSION=0.1.0-preview.21
export FOTOSHI_GUI_MAIN=SuggestionsGuiSmoke
export FOTOSHI_GUI_PROFILE=suggestions-interactive-preview
export FOTOSHI_SCREENSHOTS=.cache/suggestions-interactive-preview-shots
export FOTOSHI_OSM_FIXTURE=.cache/brunnen-places.osm
export FOTOSHI_PREVIEW_INTERACTIVE=1
mkdir -p .cache
if [ ! -f "$FOTOSHI_OSM_FIXTURE" ]; then
  curl -fLsS -A 'Fotoshi-JOSM-development/0.1' 'https://api.openstreetmap.org/api/0.6/map?bbox=8.6053,46.9951,8.6083,46.9963' -o "$FOTOSHI_OSM_FIXTURE"
fi
exec ./scripts/gui-smoke.sh
