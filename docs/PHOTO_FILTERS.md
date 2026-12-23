# Gallery photo filters

The funnel icon inside the photo, above its fit/zoom controls, opens a modeless
checkbox popover upward over the image.
All options start checked for each newly loaded place. Checked options match
with OR semantics; a photo is shown once even if it matches several options.
Unclassified includes photos without a match in the current manifest (including
mixed/unknown scenes and unknown future labels). Clearing every checkbox shows
an empty state. The camera counter is the selected position / filtered total;
its tooltip and accessible name retain the full description.

The JOSM detail API returns `photo_filter_manifest` version 1, `scene_type`, and
`photo_types`. The service manifest is authoritative for option IDs, ordering,
English fallback labels and matching fields. The bundled
`src/main/resources/data/photo-filter-manifest.json` is the versioned fallback;
keep it synchronized with the API's `photo_filter_manifest.json`. IDs are never
translated. Labels and all controls use JOSM's existing gettext catalogues.
Unknown manifest versions fail closed. Legacy responses without a manifest
retain normal browsing with filtering disabled and an explanatory tooltip.

Filtering first collects the complete cursor-paged gallery on a background
worker. It rejects repeated cursors, duplicate identities, changing manifests,
missing pages, count mismatches and galleries exceeding 100 server pages.
Only a successful complete load replaces the displayed gallery. An error leaves
the previous gallery and filter selection intact. Subsequent checkbox changes
use the cached complete gallery. Loading another page/place or closing the
viewer invalidates pending filter work. No tags or OSM data are changed.

API labels reuse the web gallery's snapshot reader, with exact place and photo
revision checks. Missing/unavailable labels are not invented. The API and edge
worker changes must be deployed before live photo-type filtering is available.

Run `./build.sh test` for parsing, matching, pagination and UI model checks.
`PhotoFiltersGuiSmoke` accepts `-Dfotoshi.fixturePhoto=/path/to/public-place.json`
and uses explicit synthetic labels over two pages to exercise the real viewer,
checkbox events, filtered counts and empty/reset states. It does not upload edits.
