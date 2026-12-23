# Camera positions and viewer layout

Small pale-orange (`#FFD98A`) markers show recorded camera positions. The
selected photo is bright green (`#57F21E`) and paints last. Only the **selected
place’s current gallery page** contributes camera markers and direction cones.
Other places never contribute preview-photo markers. Nothing appears before
selecting a place, and changing/clearing the gallery replaces/clears its markers.

Translucent wedges use the recorded `compass_angle`; negative angles normalize
modulo 360, while missing/invalid headings remain dots. The fixed visual wedge
indicates direction, not a measured camera field of view or a footprint. Source
place markers use one green outline when selected and one white outline otherwise.

Photo IDs are deduplicated. Records without a usable recorded location are
omitted; place/target coordinates are never substituted for camera positions.
Layer visibility, opacity and removal apply to both places and cameras.

Clicking a camera marker opens that exact photo/FID. For a photo already in
the current metadata page, the matching five-thumbnail strip is shown. Explicit photo links outside the first gallery page are searched sequentially through at most ten metadata pages, without choosing another photo when the ID is absent.
The selected gallery's positions remain available while panning to its camera
locations. No sequence/trip lines or new API endpoints are introduced.

The viewer packs each action row independently, with up to three buttons. A long
Simplify map label no longer forces shorter zoom/report/text buttons onto separate
full-width rows. Rows share the available width without clipping translated labels;
hidden Reload takes no space.

## Validation

`PhotoPositionsTest` covers exact metadata, no place-location fallback,
deduplication, page replacement/reset, known/unknown headings, pale/selected
colors, clickable directional geometry and adaptive action layout.

`PhotoMapGuiSmoke` uses the real public Barber Zone gallery and recorded camera
coordinates at the reported Brunnen location. It asserts actual screen pixels
for both photo colors, clicks a camera and checks exact photo/FID identity,
checks all visible controls at 510/560/900-pixel viewer widths (including
Reload), and formats the captured Barber Zone OCR response with exact Undo.
No paid OCR request is made by this repeatable GUI test.

Run in a graphical session after saving the small public OSM fixture locally:

```sh
curl -fLsS -A Fotoshi-JOSM-development/0.1 \
  'https://api.openstreetmap.org/api/0.6/map?bbox=8.6048,46.9949,8.6090,46.9972' \
  -o .cache/brunnen-places.osm
FOTOSHI_GUI_MAIN=PhotoMapGuiSmoke FOTOSHI_GUI_PROFILE=photo-map-proof \
FOTOSHI_OSM_FIXTURE=.cache/brunnen-places.osm \
FOTOSHI_SCREENSHOTS=.cache/photo-map-proof ./scripts/gui-smoke.sh
```

Generated screenshots stay in `.cache/` and are excluded from source and tester packages.

Screenshots include photos by strabo - [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/): [Barber Zone](https://www.fotoshi.com/photo/HO2jXBJN8HeHSyA1ujlHag0m) and [the hydrant](https://www.fotoshi.com/photo/BiRUz6Hzg8sdf38L6CPfudN2).

## Photo zoom and OCR crops

Use the bottom-right vertical controls (fit-frame icon, +, −) or the mouse wheel over the photo to zoom (fit to 16× fit).
Wheel zoom follows the pointer. “Fit photo” resets framing. Shift-drag or
right-drag pans; ordinary left-drag selects the OCR crop. Crop coordinates
remain tied to the source photo when zooming, panning or resizing. Switching
photos resets framing and crop. Zoom uses the already loaded public rendition;
it does not fetch a higher-resolution or private original.
