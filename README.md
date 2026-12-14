# Fotoshi Official for JOSM

Browse photographed places in JOSM, review photos for a downloaded map area, and use a preset to review tags for a point, line, or area. Java 21 and JOSM 19678 or later are required.

## Install the preview

1. Download `fotoshi_official.jar` from [Releases](https://github.com/fotoshi-labs/fotoshi-josm/releases).
2. Close JOSM and copy the JAR into the `plugins` folder of your JOSM user-data directory.
3. Start JOSM. In Expert mode, open Preferences → Advanced, edit the `plugins` list, and add `fotoshi_official` as one entry. Restart and open Imagery → Fotoshi Coverage.

Select **Review** in the viewer to scan your downloaded OSM area. For an unmapped place, **Add place to OSM…** offers the preset's compatible geometry. Review the tags after drawing and use JOSM's normal upload flow to submit edits.

Explore defaults to the shared z14 feed. To switch to z15 JSON, restart JOSM with `-Dfotoshi.explore.discovery=json` before `-jar`.

Build and test with `./build.sh test`. The resulting JAR is `dist/fotoshi_official.jar`.

GPL-2.0-or-later. See [LICENSE](LICENSE). Photos and map data retain their own licenses and attribution.
