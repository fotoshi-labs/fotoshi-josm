# Fotoshi Official for JOSM

[Português (Brasil)](README.pt-BR.md) · [Français](README.fr.md) · [Español](README.es.md)

Browse photographed places and use their photos while editing OpenStreetMap in
[JOSM](https://josm.openstreetmap.de/). No Fotoshi account or API key is required.

**Requires Java 21+ and JOSM 19678 or newer.**

## Install

Open JOSM Preferences → Plugins, refresh the plugin list, enable `fotoshi` and restart.
Open **Imagery → Fotoshi | Place Photos**. Selecting a photo-tagged object also opens its photo.

For manual installation, download `fotoshi.jar` from [GitHub Releases](https://github.com/fotoshi-labs/fotoshi-josm/releases),
or build with `./build.sh test`. Close JOSM, copy the JAR to the JOSM user-data
`plugins/` directory, add `fotoshi` to the advanced `plugins` preference, and
restart. Open **Imagery → Fotoshi | Place Photos**.

If you installed the earlier `fotoshi_official` preview, remove that plugin entry
and its JAR when switching to `fotoshi`. The preview filename remains available
for existing testers. Install only one of the two versions.

Typical plugin directories:

- Linux: `~/.local/share/JOSM/plugins/`
- macOS: `~/Library/JOSM/plugins/`
- Windows: `%APPDATA%\JOSM\plugins\`

Custom profiles can use a different directory. To update, close JOSM and replace
the JAR. To uninstall, remove `fotoshi` from the preference and delete its JAR.

## Use

Click a photographed place to open its gallery. Place markers distinguish
OpenStreetMap, Fotoshi contributors and Overture Maps. The viewer can dock,
enlarge photos, zoom and pan, and fit the map to a place or photo. Photos load
at up to 1280 pixels by default; **Load more detail** requests a 2048-pixel rendition.
Review mode lists photographed places and tag suggestions within downloaded map areas.
Choose **Filters → Review all places** to include mapped places with no suggested changes.
Apply a username to review your own photos. **Show reviewed** also lists completed places.
Selecting an object with a Fotoshi photo tag can open its exact photo even when
its place is outside the loaded coverage.

The funnel icon inside the photo above its fit/zoom controls filters a place’s photos by scene
and photo type. All types are enabled by default. See [photo filters](docs/PHOTO_FILTERS.md)
for matching, pagination and API compatibility.

Review proposed tags before adding a place or changing an existing OSM object.
New references use `fotoshi` and `ref:fotoshi`; older feature links remain
readable. Add `survey:date` from a selected photo when appropriate. Changes use JOSM commands and support Undo. The plugin does not upload edits.
Follow OSM's [import guidelines](https://wiki.openstreetmap.org/wiki/Import/Guidelines)
when considering external datasets; a photo or suggested tag does not establish permission to import.

**Extract text** sends the selected photo crop for recognition after an explicit
request. Results are editable. **Format Opening Hours** formats the selection,
or all text when nothing is selected. It accepts supported near-OSM syntax,
not arbitrary prose; review the result before copying. Formatting has its own Undo.

Suggestions depend on available API data, supported mapping versions and photo
evidence. Some values are copy-only. Network limits, removed photos or unsupported
suggestions can make actions unavailable. Photos and source attributes may be outdated.

## Changelog

### [2.0.2](https://github.com/fotoshi-labs/fotoshi-josm/releases/tag/2.0.2)

- Added **Review → Filters → Review all places** so you can review photographed places already mapped in OpenStreetMap, even when there are no tag suggestions.

## Development and support

`./build.sh test` downloads a checksum-pinned JOSM dependency, compiles the plugin
and runs local checks. Bash, a JDK 21+ and curl are required. Ordinary builds do
not need gettext. See [contributing](CONTRIBUTING.md),
[architecture](docs/ARCHITECTURE.md), [translations](docs/LOCALIZATION.md) and
[distribution](docs/DISTRIBUTION.md). Platform instructions are not a claim of
current Windows/macOS acceptance testing.

Report reproducible problems through [GitHub issues](https://github.com/fotoshi-labs/fotoshi-josm/issues).
For security concerns, see [SECURITY.md](SECURITY.md).

## Licence and attribution

Plugin code: **GPL-2.0-or-later**, see [LICENSE](LICENSE).
Opening-hours formatting uses Simon Poole's
[OpeningHoursParser](https://github.com/simonpoole/OpeningHoursParser) (MIT),
provided by JOSM. Adapted iD mapping logic retains its ISC notice.
See [third-party notices](THIRD_PARTY_NOTICES.md) and [licence texts](licenses/).
Photos and OSM, Overture Maps and Fotoshi data retain their own licences and attribution.
