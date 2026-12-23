# Photographed places

The map uses redundant source cues: vivid orange circles for OpenStreetMap,
blue rounded squares for Overture Maps, and orange diamonds for Fotoshi
contributors. Markers are approximately 30 pixels across, with a single contrasting outline. The opaque **Photographed places** legend repeats these shapes with spaced
rows and a keyboard-focusable collapse/expand button. It follows layer
visibility and stays anchored at the lower left when the map resizes. New installations default
to full opacity; existing explicit opacity preferences remain adjustable.

JOSM preset icons identify categories from recorded primary tags, with the
category path as fallback. Unmatched categories show a blue location pin. Glyphs have a
white inset so multicolored preset artwork remains readable. No external
icon requests or new icon dependencies are introduced.

Photographed OSM lines and polygons retain a thick, cased outline and a place
marker. Selection uses one green outline and paints last. Markers indicate available photographs, not the ground visible in them.

The viewer's **Simplify map** toggle invokes JOSM's native Wireframe View.
It shows the configured native keyboard shortcut (normally Ctrl+W), also usable
while the photo viewer has focus. Its selected state follows the native menu
and shortcut. Wireframe simplifies OSM styling, not aerial imagery. It is a
normal global JOSM display setting; closing the viewer does not revert it.

This revision does not implement clustering or collision displacement.
Dense overlapping places still require zooming in. Marker positions and exact
place identity remain unchanged.

The layer list and activation menu use the existing Fotoshi primary-orange
SVG mark (`src/main/resources/images/fotoshi.svg`,
`#F24E1E`). Only its viewBox padding is reduced for small UI sizes; its paths
and color are unchanged. The layer icon uses JOSM's standard `LAYER` size,
including the host's display scaling.

Small pale-orange camera markers and green selection (`#57F21E`) now show recorded photo locations/directions separately from the place-source markers. The viewer actions fill adaptive, evenly spaced rows. See [camera positions and layout](PHOTO_POSITIONS.md) for the loaded-metadata scope and validation.

Unmapped Overture and Fotoshi contributor places use dashed blue/orange outlines
and white fill. Selected suggestions use a green dashed outline. JOSM preset
glyphs preserve their aspect ratio; missing glyphs use a blue location pin.
After an explicit add, the suggestion marker is hidden in favor of the native
OSM object. Undo/Redo restores/hides it with the same command, even when
reference tags were unchecked. Wireframe View still controls native OSM
symbols; native points/geometry remain editable.
