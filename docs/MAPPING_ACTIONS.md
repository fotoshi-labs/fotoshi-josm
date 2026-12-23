# Mapping actions

The viewer separates category/preset-defining tags from other attributes.
Unmapped places use dashed source outlines; selected places use a green outline.

**Add to map…** opens an editable key/value table with per-row checkboxes. Review
nearby objects and choose a new point or a compatible existing object. A line or
area requires drawing/selecting the geometry first; the plugin does not infer it.
Suggested photo-derived rows are unchecked by default. Confirmed edits use native
JOSM commands and Undo. Undo also removes local place associations.

`+ fotoshi=*` adds the viewed photo reference. `+ ref:fotoshi=*` adds
the place reference. Already-present IDs disable the action. If `fotoshi` already
contains another photo, a warning shows the existing tag and the new ID with a
Copy button. No photo value is overwritten or appended by the plugin: use JOSM's
Tags panel for that manual decision. This also protects Add to map when choosing
an existing object. Feature references retain their explicit overwrite/list choice.
Legacy feature references remain readable, but new edits use the current keys.
`+ survey:date=*` offers the selected photo’s capture date, with confirmation for
an older existing date and protection for equal, newer or uncertain dates. New
objects offer the survey date as an optional unchecked row.

The Fotoshi suggestions and Overture tags buttons become available when supported
rows exist. Existing values can be added, explicitly replaced or copied according
to the row's contract. Exact matches are disabled, stale dialogs are checked again
before changes, and reference-only attributes are copyable. A recorded GERS ID can
be reviewed independently of optional full Overture attributes.

Source attribution is added when relevant edits are uploaded through JOSM's normal
upload process. The plugin never initiates that upload. Review source permissions
and OSM community guidelines before transferring external data.

**Dock viewer** uses JOSM's side panel. Double-click the photo or use the enlargement
control for a larger view; Escape closes it. Fit, zoom and pan operate on the loaded rendition. Load more detail requests
a signed 2048-pixel rendition; the default is up to 1280 pixels.

## Compact viewer

The viewer is named Fotoshi. Unnamed places show their category once; named
places use a smaller title. Category/preset tags and OSM, Fotoshi and available
GERS references share a wrapping, selectable heading.

The photographer handle links to the public Fotoshi profile in the default
browser. Anonymous/missing handles remain plain text. Date/licence stay left
below the photo; the current photo number stays right on that same row, above
thumbnails. Browser settings determine whether an external link opens a tab
or window.

Rows contain: Enlarge/Load more detail/Extract text; Zoom to place/photo; Fotoshi suggestions/
Overture tags; photo/feature/survey date tags (or Add to map); Report/Open on
Fotoshi web; Simplify map/Dock viewer. Pairs wrap in narrow docks.
