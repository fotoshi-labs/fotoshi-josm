#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
./build.sh test
JOSM_JAR="${JOSM_JAR:-.cache/josm-tested.jar}"
PROFILE=.cache/${FOTOSHI_GUI_PROFILE:-gui-smoke}
mkdir -p "$PROFILE/plugins"
cp dist/fotoshi_official.jar "$PROFILE/plugins/"
cat > "$PROFILE/preferences.xml" <<'PREFS'
<?xml version="1.0" encoding="UTF-8"?>
<preferences xmlns='http://josm.openstreetmap.de/preferences-1.0' version='19678'>
<tag key='fotoshi.opacity' value='1.0'/>
<list key='plugins'><entry value='fotoshi_official'/></list>
<tag key='pluginmanager.version' value='19678'/>
<tag key='pluginmanager.time-based-update.policy' value='never'/>
<tag key='pluginmanager.version-based-update.policy' value='never'/>
<maps key='mappaint.style.entries'><map>
<tag key='active' value='true'/><tag key='title' value='JOSM default (MapCSS)'/>
<tag key='url' value='resource://styles/standard/elemstyles.mapcss'/>
</map></maps>
</preferences>
PREFS
if [ ! -f .cache/zurich-places.osm ]; then
  curl -fLsS -A 'Fotoshi-JOSM-development/0.1' 'https://api.openstreetmap.org/api/0.6/map?bbox=8.514,47.357,8.525,47.363' -o .cache/zurich-places.osm
fi
if [ ! -f .cache/goldau-church.osm ]; then
  curl -fLsS -A 'Fotoshi-JOSM-development/0.1' 'https://api.openstreetmap.org/api/0.6/way/204264234/full' -o .cache/goldau-church.osm
fi
CP_SEPARATOR=:
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) CP_SEPARATOR=';' ;; esac
PLUGIN_CLASSPATH="dist/fotoshi_official.jar${CP_SEPARATOR}"
if [ "${FOTOSHI_GUI_MAIN:-GuiSmoke}" = InstallSmoke ]; then PLUGIN_CLASSPATH=""; fi
java --add-exports=java.base/sun.security.action=ALL-UNNAMED \
  --add-exports=java.desktop/com.sun.imageio.plugins.jpeg=ALL-UNNAMED \
  --add-exports=java.desktop/com.sun.imageio.spi=ALL-UNNAMED \
  -Xmx512m -Djosm.home="$PWD/$PROFILE" \
  -Dfotoshi.screenshots="${FOTOSHI_SCREENSHOTS:-.cache/screenshots}" \
  -cp "$JOSM_JAR${CP_SEPARATOR}${PLUGIN_CLASSPATH}build/test-classes" \
  org.openstreetmap.josm.plugins.fotoshi_official.${FOTOSHI_GUI_MAIN:-GuiSmoke} \
  --offline=JOSM_WEBSITE,OSM_API,CACHE_UPDATES,CERTIFICATES \
  --language="${FOTOSHI_GUI_LANGUAGE:-en}" --geometry=1420x880+10+10 "${FOTOSHI_OSM_FIXTURE:-.cache/zurich-places.osm}"
