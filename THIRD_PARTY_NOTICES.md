# Third-party acknowledgements

Opening-hours formatting uses **OpeningHoursParser 0.29.0**, by **Simon Poole**
(Copyright © 2015 Simon Poole), under the MIT licence:
https://github.com/simonpoole/OpeningHoursParser

The plugin calls the parser already supplied by JOSM 19678; it does not bundle
or modify the library. The parser normalizes near-OSM opening-hours syntax.
The Fotoshi selection adapter, conservative input checks, editing history and
UI are separate GPL-2.0-or-later plugin code. The library is not an OCR or
natural-language interpretation engine.

The complete upstream notice is retained in
[licenses/OpeningHoursParser-MIT.txt](licenses/OpeningHoursParser-MIT.txt).
This notice and licence text are also included in the plugin JAR and preview
source bundle. The plugin itself remains GPL-2.0-or-later; see [LICENSE](LICENSE).

JOSM is the separately installed host and is not bundled. Photos and OSM,
Overture Maps and Fotoshi source data retain their own licences and attribution.

The provider mapping behavior and suggestion allowlist are adapted from Fotoshi's
iD integration, based on [iD](https://github.com/openstreetmap/iD).
Copyright (c) iD Contributors, ISC licence; the full notice is retained in
[licenses/iD-ISC.txt](licenses/iD-ISC.txt). The Java implementation uses JOSM's
native commands and docking APIs.
