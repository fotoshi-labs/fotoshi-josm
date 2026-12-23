# Architecture

The plugin uses JOSM's Swing UI, map layers, presets and native edit commands.
No additional runtime library is bundled beyond plugin classes and resources.

- `CoverageLayer`, `CoverageTile`, `Place`: viewport coverage, place identity and marker rendering.
- `PhotoViewer`, `PhotoCanvas`, `FullPhotoView`: bounded galleries, image loading, zoom and docking.
- `MappingPanel`, `MappingEdits`, `TagReviewTable`: editable proposals, explicit acceptance and native Undo.
- `FotoshiSuggestions`, `SuggestedTagsReview`: supported suggestion contracts, evidence checks and per-row review.
- `OcrTextPanel`, `OpeningHoursFormatter`: asynchronous formatting, selection preservation and guarded Undo.
- `Network`, `Photo`, `ReportLinks`: bounded requests and validated media/browser destinations.

Network work and image decoding run outside the Swing event thread. Generation
and target-state checks discard stale results. Keep metadata plain text, photo
renditions bounded and OSM edits explicit. Tests under `src/test/` include unit
checks and isolated graphical fixtures; fixture suggestions are synthetic.
